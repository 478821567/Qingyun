package com.hongguo.account

import com.hongguo.account.protocol.AccountCredentials
import com.hongguo.account.protocol.AccountCredentialSource
import com.hongguo.account.protocol.AccountProtocolException
import com.hongguo.account.protocol.AccountVerificationStage
import com.hongguo.account.protocol.PhoneLogin
import com.hongguo.account.protocol.WebsiteProfile
import com.hongguo.account.protocol.validBusinessAccountId
import com.myhongguo.android.LibraryCodec
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import com.hongguo.account.AccountRepository.Companion.favoriteEntry
import com.hongguo.account.AccountRepository.Companion.backfilled
import com.hongguo.account.AccountRepository.Companion.normalizeHistory
import com.hongguo.account.AccountRepository.Companion.historyEntry
import com.hongguo.account.AccountRepository.Companion.normalizeFavorites
import com.hongguo.account.AccountRepository.Companion.likeEntry
import com.hongguo.account.AccountRepository.Companion.card
import com.hongguo.account.AccountRepository.Companion.cloudProgress
import com.hongguo.account.AccountRepository.Companion.reservationEntry
import com.hongguo.account.AccountRepository.Companion.releaseTexts

    internal fun AccountRepository.cancelLogin() = synchronized(lock) {
        // Leaving the account screen after success must not invalidate an active player's owner.
        if (activeLogin == null) return@synchronized
        generation++
        resetRequestsLocked()
    }

    internal fun AccountRepository.beginLogin(): Pair<Long, AccountLogin> = synchronized(lock) {
        generation++
        resetRequestsLocked()
        val login = loginFactory()
        activeLogin = login
        mutableState.value = mutableState.value.copy(message = null, loginDiagnostic = null, busy = true)
        generation to login
    }

    internal fun AccountRepository.startQrLogin() {
        val (g, login) = beginLogin()
        loginJob = scope.launch(io) {
            try {
                val qr = runInterruptible(io) { login.qr() }
                val expires = now() + qr.expiresIn.coerceIn(0, 600) * 1000L
                if (!current(g)) return@launch
                state { it.copy(busy = false, qrBytes = qr.image, qrExpiresAt = expires, qrRemainingSeconds = qr.expiresIn.coerceAtLeast(0)) }
                while (isActive && current(g) && now() < expires) {
                    delay(2_000)
                    if (!current(g) || now() >= expires) break
                    state { it.copy(qrRemainingSeconds = ((expires - now() + 999) / 1000).coerceAtLeast(0).toInt()) }
                    if (runInterruptible(io) { login.poll() }) {
                        val credentials = runInterruptible(io) { login.credentials() }
                        finishLogin(g, credentials)
                        return@launch
                    }
                }
                if (current(g)) state { it.copy(qrBytes = null, qrRemainingSeconds = 0, message = "二维码已过期，请手动重新获取") }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { handleLoginFailure(g, error, "扫码登录未完成，请重新获取二维码后再试") }
        }
    }

    internal fun AccountRepository.sendSms(phone: String) {
        val number = try {
            PhoneLogin.parse(phone)
        } catch (error: IllegalArgumentException) {
            state { it.copy(message = error.message ?: "请输入有效手机号") }; return
        }
        val (g, login) = synchronized(lock) {
            if (mutableState.value.busy || now() < disk.smsRetryAt) {
                updatePhoneCountdownLocked(); return
            }
            // Guard is persisted BEFORE the request, including uncertain delivery and process restarts.
            if (!saveLocked(disk.copy(smsRetryAt = now() + 60_000))) return
            updatePhoneCountdownLocked()
            beginLogin()
        }
        startCountdown()
        loginJob = scope.launch(io) {
            try {
                val sent = runInterruptible(io) { login.send(number) }
                if (!current(g)) return@launch
                synchronized(lock) {
                    if (generation != g) return@synchronized
                    saveLocked(disk.copy(smsRetryAt = maxOf(disk.smsRetryAt, now() + sent.retrySeconds.coerceIn(1, 3600) * 1000L)))
                    updatePhoneCountdownLocked()
                    mutableState.value = mutableState.value.copy(busy = false, phoneStep = PhoneStep.CODE_SENT,
                        phoneMasked = sent.maskedMobile)
                }
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { handleLoginFailure(g, error, "验证码发送未获确认，请稍后重新获取") }
        }
    }

    internal fun AccountRepository.verifySms(code: String) {
        val value = code.trim()
        if (!value.matches(Regex("[0-9]{4,8}"))) { state { it.copy(message = "请输入短信中的验证码") }; return }
        val pair = synchronized(lock) {
            if (mutableState.value.busy || mutableState.value.phoneStep != PhoneStep.CODE_SENT) return
            val login = activeLogin ?: return
            mutableState.value = mutableState.value.copy(busy = true, phoneStep = PhoneStep.IDLE, message = null)
            generation to login
        }
        loginJob = scope.launch(io) {
            try { finishLogin(pair.first, runInterruptible(io) { pair.second.verify(value) }) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (error is PhoneLogin.Failure && error.canRetryCode) {
                    if (current(pair.first)) state { it.copy(busy = false, phoneStep = PhoneStep.CODE_SENT, message = error.message) }
                } else handleLoginFailure(pair.first, error, "本次验证未完成，请稍后重新获取验证码")
            }
        }
    }

    internal fun AccountRepository.importCookie(cookie: String) = completeWebLogin(cookie)

    /** An explicit App import has its own authentication proof; a website session is not required. */
    internal fun AccountRepository.importAppCookie(cookie: String) = completeImportedLogin(cookie, AccountCredentialSource.APP)

    /** Called only with cookies captured from the official HTTPS website or entered by the user. */
    internal fun AccountRepository.completeWebLogin(cookie: String) = completeImportedLogin(cookie, AccountCredentialSource.WEBSITE)

    internal fun AccountRepository.completeImportedLogin(cookie: String, source: AccountCredentialSource) {
        val clean = cookie.trim()
        if (clean.length !in 1..65_536 || clean.any { it == '\r' || it == '\n' || it == '\u0000' } ||
            clean.split(';').none { part -> part.substringBefore('=').trim() in setOf("sessionid", "sessionid_ss") && part.substringAfter('=', "").trim().isNotBlank() }) {
            state { it.copy(message = "未取得完整的登录态，请重新登录") }; return
        }
        val (g, _) = beginLogin()
        loginJob = scope.launch(io) {
            try { finishLogin(g, AccountCredentials(clean, source = source)) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { handleLoginFailure(g, error, "账号验证请求未完成，请检查网络后重试") }
        }
    }

    internal fun AccountRepository.retryWebsiteAccount() {
        val (g, saved) = synchronized(lock) {
            if (mutableState.value.busy || disk.profile != null) return
            val credentials = disk.websiteCredentials ?: return
            beginLogin().first to credentials
        }
        loginJob = scope.launch(io) {
            try { finishLogin(g, saved) }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) { handleLoginFailure(g, error, "账号资料读取未完成，请稍后重试", saved) }
        }
    }

    internal suspend fun AccountRepository.finishLogin(g: Long, web: AccountCredentials) {
        if (!current(g)) return
        val credentials = runInterruptible(io) { gateway.prepareCredentials(web) }
        if (!current(g)) return
        var website: WebsiteProfile? = null
        val profile = try { runInterruptible(io) { gateway.profile(credentials) { website = it } } }
        catch (cancelled: CancellationException) { throw cancelled }
        catch (error: Exception) {
            // PROFILE is reached only after the website has proved its session. Keep that proof
            // separate from an active cloud owner; retry never requests another SMS or QR.
            if (credentials.source == AccountCredentialSource.WEBSITE && error is AccountProtocolException &&
                error.verificationStage == AccountVerificationStage.PROFILE) synchronized(lock) {
                if (generation == g && disk.profile == null) {
                    if (!saveLocked(disk.copy(websiteCredentials = credentials, websiteProfile = website))) {
                        throw AccountProtocolException("官网会话未能保存，请检查本机空间后重试",
                            verificationStage = AccountVerificationStage.PROFILE, diagnostic = error.diagnostic)
                    }
                    mutableState.value = mutableState.value.copy(sessionStatus = AccountSessionStatus.WEBSITE_ONLY,
                        websiteProfile = website, localClearFailed = false)
                }
            }
            throw error
        }
        if (!validBusinessAccountId(profile.id)) throw AccountProtocolException("未取得有效的红果账号身份，请重新验证",
            verificationStage = AccountVerificationStage.PROFILE)
        synchronized(lock) {
            if (generation != g) return
            if (!saveLocked(disk.copy(credentials = credentials, profile = profile, websiteCredentials = null, websiteProfile = null))) {
                mutableState.value = mutableState.value.copy(busy = false); return
            }
            ownerGeneration++
            lastUploaded.clear(); lastObserved.clear(); lastProgressUploadAt = 0
            activeLogin?.cancel(); activeLogin = null
            showCacheLocked(mutableState.value.copy(websiteProfile = null, sessionStatus = AccountSessionStatus.LOGGED_IN,
                busy = false, qrBytes = null, qrExpiresAt = 0, qrRemainingSeconds = 0, phoneStep = PhoneStep.IDLE,
                historyError = null, favoritesError = null, reservationsError = null, loginDiagnostic = null, localClearFailed = false,
                message = null))
        }
        refresh()
    }

    internal fun AccountRepository.restore() {
        val g = synchronized(lock) { generation }
        refreshJob?.cancel()
        refreshJob = scope.launch(io) {
            val credentials = synchronized(lock) { disk.credentials } ?: return@launch
            try {
                val profile = runInterruptible(io) { gateway.profile(credentials) }
                synchronized(lock) {
                    if (generation != g) return@launch
                    if (!validBusinessAccountId(profile.id) || profile.id != disk.profile?.id) throw AccountProtocolException("账号身份已变化", requiresLogin = true)
                    if (!saveLocked(disk.copy(profile = profile))) return@launch
                    mutableState.value = mutableState.value.copy(sessionStatus = AccountSessionStatus.LOGGED_IN, profile = profile,
                        message = null, loginDiagnostic = null, localClearFailed = false)
                }
                refreshLists(g, credentials)
                scheduleProgress(false)
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (!current(g)) return@launch
                if (requiresLogin(error)) invalidate(g)
                else state { it.copy(sessionStatus = AccountSessionStatus.NEEDS_VERIFICATION, busy = false,
                    loginDiagnostic = (error as? AccountProtocolException)?.diagnostic,
                    message = loginFailureMessage(error, "账号验证未完成") + "；已保留本机登录态与片单，可点击重新验证") }
            }
        }
    }

    internal fun AccountRepository.refresh() {
        if (mutableState.value.sessionStatus == AccountSessionStatus.WEBSITE_ONLY) { retryWebsiteAccount(); return }
        if (mutableState.value.sessionStatus in setOf(AccountSessionStatus.NEEDS_VERIFICATION, AccountSessionStatus.RESTORING)) { restore(); return }
        val pair = synchronized(lock) {
            if (mutableState.value.sessionStatus != AccountSessionStatus.LOGGED_IN) return
            generation to (disk.credentials ?: return)
        }
        refreshJob?.cancel()
        refreshJob = scope.launch(io) {
            refreshLists(pair.first, pair.second)
            if (current(pair.first)) scheduleProgress(true)
        }
    }

    internal suspend fun AccountRepository.refreshLists(g: Long, credentials: AccountCredentials) {
        if (!current(g)) return
        state { it.copy(busy = true) }
        var anySuccess = false
        for (section in AccountSection.entries) {
            if (!current(g)) return
            try {
                when (section) {
                    AccountSection.HISTORY -> {
                        val progress = runInterruptible(io) { gateway.history(credentials) }
                        // Watch records add works the progress list leaves out; a failure there keeps the progress list.
                        val records = try { runInterruptible(io) { gateway.readHistory(credentials) } }
                            catch (cancelled: CancellationException) { throw cancelled }
                            catch (_: Exception) { emptyList() }
                        val rows = (progress + records).map(::historyEntry)
                        cacheChange(g) { cache ->
                            // Preserve a newer local observation and any queued update while reads are in flight.
                            // A detail batch can miss series; known names and posters survive, placeholders do not.
                            cache.copy(history = normalizeHistory(LibraryCodec.latestHistory(cache.history + rows)))
                        }
                        if (current(g)) state { it.copy(historyError = null) }
                    }
                    AccountSection.FAVORITES -> {
                        val readRevision = synchronized(lock) { favoriteRevision }
                        val rows = runInterruptible(io) { gateway.favorites(credentials) }.map(::favoriteEntry)
                        synchronized(lock) {
                            // A list read started before/during a confirmed write must not restore the old shelf.
                            if (generation == g && favoriteRevision == readRevision && mutableState.value.favoriteBusyIds.isEmpty()) {
                                cacheChange(g) { it.copy(favorites = normalizeFavorites(rows, it.favorites)) }
                            }
                        }
                        if (current(g)) state { it.copy(favoritesError = null) }
                    }
                    AccountSection.LIKES -> {
                        val rows = runInterruptible(io) { gateway.likes(credentials) }.map(::likeEntry).take(200)
                        cacheChange(g) { it.copy(likes = backfilled(rows, it.likes)) }
                        if (current(g)) state { it.copy(likesError = null) }
                    }
                    AccountSection.RESERVATIONS -> {
                        val readRevision = synchronized(lock) { reservationRevision }
                        val upcoming = runInterruptible(io) { gateway.reservations(credentials, false) }
                        val online = runInterruptible(io) { gateway.reservations(credentials, true) }
                        synchronized(lock) {
                            // A refresh begun before a reservation change must not restore the old list.
                            if (generation == g && reservationRevision == readRevision && mutableState.value.reservationBusyIds.isEmpty()) {
                                if (saveReservations(g, upcoming, online)) state { it.copy(reservationsError = null) }
                            }
                        }
                    }
                }
                anySuccess = true
            } catch (cancelled: CancellationException) { throw cancelled }
            catch (error: Exception) {
                if (!current(g)) return
                if (requiresLogin(error)) { invalidate(g); return }
                state { current -> when (section) {
                    AccountSection.HISTORY -> current.copy(historyError = "历史读取失败，已保留上次记录")
                    AccountSection.FAVORITES -> current.copy(favoritesError = "收藏读取失败，已保留上次记录")
                    AccountSection.LIKES -> current.copy(likesError = "点赞读取失败，已保留上次记录")
                    AccountSection.RESERVATIONS -> current.copy(reservationsError = "预约读取失败，已保留上次记录")
                } }
            }
        }
        val stats = try { runInterruptible(io) { gateway.stats(credentials) } }
            catch (cancelled: CancellationException) { throw cancelled }
            catch (_: Exception) { null }
        if (current(g)) {
            if (stats != null) state { it.copy(stats = stats) }
            if (anySuccess) cacheChange(g) { it.copy(lastSyncAt = now()) }
            state { it.copy(busy = false) }
        }
    }
