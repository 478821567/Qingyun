package com.hongguo.account

import com.hongguo.account.protocol.AccountCredentials
import com.hongguo.account.protocol.CloudReservation
import com.hongguo.account.protocol.RelatedWork
import com.hongguo.account.protocol.ReservationOrigin
import com.myhongguo.android.DramaCard
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.launch
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.sync.withLock

/**
 * 预约通道：预约/取消预约的提交、回读与结果回执，全部按登录会话代次加栅栏。
 */

    internal fun AccountRepository.reservationResult(g: Long, id: String, title: String, message: String) = synchronized(lock) {
        if (generation == g) mutableState.value = mutableState.value.copy(message = message,
            reservationResult = ReservationResult(id, title, message))
    }

    fun AccountRepository.reserve(work: RelatedWork, expectedOwner: String? = ownerKey) {
        if (!work.upcoming) return
        changeReservation(work.series.id, work.series.title, expectedOwner, work)
    }

    fun AccountRepository.cancelReservation(card: DramaCard, expectedOwner: String? = ownerKey, origin: ReservationOrigin = ReservationOrigin.DEFAULT) {
        changeReservation(card.id, card.title, expectedOwner, workToReserve = null, cancelOrigin = origin)
    }

    internal fun AccountRepository.changeReservation(displayId: String, title: String, expectedOwner: String?, workToReserve: RelatedWork?,
                                  cancelOrigin: ReservationOrigin = ReservationOrigin.DEFAULT) {
        val id = displayId.removePrefix("reservation:")
        val action = if (workToReserve == null) "取消预约" else "预约"
        val key = "reserve:$id"
        val job = synchronized(lock) {
            if (expectedOwner == null || expectedOwner != ownerKey) {
                state { it.copy(message = "账号已变化，请重新确认$action") }
                return
            }
            if (!validContentId(id) || id in mutableState.value.reservationBusyIds) return
            val g = generation
            val credentials = disk.credentials ?: return
            val itemIdHint = mutableState.value.reservationItemIds[displayId]
            reservationRevision++
            mutableState.value = mutableState.value.copy(reservationBusyIds = mutableState.value.reservationBusyIds + id)
            scope.launch(io, start = CoroutineStart.LAZY) {
                try {
                    reservationWrites.withLock {
                        if (current(g)) updateReservation(g, credentials, displayId, title, itemIdHint, workToReserve, cancelOrigin)
                    }
                } finally {
                    synchronized(lock) {
                        if (generation == g) {
                            reservationRevision++
                            mutableState.value = mutableState.value.copy(reservationBusyIds = mutableState.value.reservationBusyIds - id)
                            favoriteJobs.remove(key)
                        }
                    }
                }
            }.also { favoriteJobs[key] = it }
        }
        job.start()
    }

    internal suspend fun AccountRepository.updateReservation(
        g: Long,
        credentials: AccountCredentials,
        displayId: String,
        title: String,
        itemIdHint: String?,
        workToReserve: RelatedWork?,
        cancelOrigin: ReservationOrigin,
    ) {
        val id = displayId.removePrefix("reservation:")
        val cancelling = workToReserve == null
        val action = if (cancelling) "取消预约" else "预约"
        var submitted = false
        var acknowledged = false
        try {
            val currentRows = readReservations(g, credentials, requireComplete = cancelling)
            val matchingRows = currentRows.filter { it.itemId == itemIdHint }
                .ifEmpty { currentRows.filter { it.series.id == displayId } }
                .ifEmpty { currentRows.filter { it.series.id.removePrefix("reservation:") == id || it.itemId == id } }
            val existing = matchingRows.firstOrNull()
            if (if (cancelling) existing == null else existing != null) {
                reservationResult(g, id, title, if (cancelling) "云端已没有此预约" else "已在云端预约")
                return
            }
            if (cancelling) {
                if (matchingRows.map { it.itemId to it.online }.distinct().size > 1) {
                    reservationResult(g, id, title, "红果返回多项匹配的预约，请刷新后重试")
                    return
                }
                if (cancelOrigin == ReservationOrigin.DRAMA_CALENDAR && existing?.itemId != (itemIdHint ?: id)) {
                    reservationResult(g, id, title, "这项预约的编号已变化，请刷新后重新确认")
                    return
                }
                if (existing?.itemId.isNullOrBlank()) {
                    reservationResult(g, id, title, "红果未返回这项预约的编号，请刷新后重试")
                    return
                }
            }
            if (!current(g)) return
            submitted = true
            runInterruptible(io) {
                if (workToReserve != null) gateway.reserve(credentials, workToReserve)
                else gateway.cancelReservation(credentials, checkNotNull(existing), cancelOrigin)
            }
            acknowledged = true
            if (!current(g)) return
            val reserved = readReservations(g, credentials, requireComplete = cancelling)
                .any { row ->
                    row.series.id.removePrefix("reservation:") == id || row.itemId == id ||
                        (cancelling && (row.itemId == existing?.itemId || row.series.id == existing?.series?.id))
                }
            reservationResult(g, id, title, if (reserved != cancelling) "已确认云端${action}成功"
                else "云端未确认本次$action，请稍后刷新核对；不会自动重试")
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (error: Exception) {
            if (requiresLogin(error)) synchronized(lock) {
                if (generation == g) {
                    invalidate(g)
                    reservationResult(generation, id, title, mutableState.value.message.orEmpty() +
                        if (acknowledged) "；${action}结果不确定，请在官方 App 核对" else "；本次${action}未完成，请重新登录后核对")
                }
            } else reservationResult(g, id, title, AccountRepository.reserveFailure(error, submitted, acknowledged, action))
        }
    }

    internal suspend fun AccountRepository.readReservations(g: Long, credentials: AccountCredentials, requireComplete: Boolean): List<CloudReservation> {
        val (upcoming, online) = runInterruptible(io) {
            if (requireComplete) gateway.reservationsForConfirmation(credentials, false) to gateway.reservationsForConfirmation(credentials, true)
            else gateway.reservations(credentials, false) to gateway.reservations(credentials, true)
        }
        synchronized(lock) {
            if (generation == g) {
                if (!saveReservations(g, upcoming, online)) throw java.io.IOException("本机预约列表保存失败")
                state { it.copy(reservationsError = null) }
            }
        }
        return upcoming + online
    }

    internal fun AccountRepository.saveReservations(g: Long, upcoming: List<CloudReservation>, online: List<CloudReservation>): Boolean {
        val rows = (upcoming + online).distinctBy { it.series.id }
        if (!cacheChange(g) { it.copy(reservations = rows.map(AccountRepository::reservationEntry),
            reservationOnlineIds = online.map { row -> row.series.id }.toSet(), reservationReleaseTexts = AccountRepository.releaseTexts(upcoming)) }) return false
        state { it.copy(reservationItemIds = rows.filter { row -> row.itemId.isNotBlank() }.associate { row -> row.series.id to row.itemId }) }
        return true
    }
