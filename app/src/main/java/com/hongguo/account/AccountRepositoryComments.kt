package com.hongguo.account

import com.hongguo.account.protocol.AccountCredentials
import com.hongguo.account.protocol.AccountProtocolException
import com.myhongguo.android.comments.EpisodeComment
import com.myhongguo.android.comments.EpisodeCommentPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible

/**
 * 剧集评论通道：把评论请求绑定到发起时的登录会话，账号切换后立即作废在途请求。
 */

    internal suspend fun AccountRepository.loadEpisodeComments(seriesId: String, episodeId: String, cursor: String?, expectedOwner: String?): EpisodeCommentPage =
        withEpisodeCommentSession(expectedOwner, sending = false) { credentials, checkSession ->
            episodeComments.page(seriesId, episodeId, cursor, credentials, checkSession)
        }

    internal suspend fun AccountRepository.sendEpisodeComment(seriesId: String, episodeId: String, text: String, expectedOwner: String?): EpisodeComment? =
        withEpisodeCommentSession(expectedOwner, sending = true) { credentials, checkSession ->
            episodeComments.send(seriesId, episodeId, text, checkNotNull(credentials), checkSession)
        }

    private suspend fun <T> AccountRepository.withEpisodeCommentSession(expectedOwner: String?, sending: Boolean,
                                                       operation: (AccountCredentials?, () -> Unit) -> T): T {
        val (ticket, credentials) = synchronized(lock) {
            if (expectedOwner != ownerKey) throw CancellationException("评论账号已切换。")
            val credentials = if (expectedOwner == null) null else
                disk.credentials ?: throw CancellationException("评论账号已切换。")
            if (sending && credentials == null) throw AccountProtocolException("请先登录红果账号再发表评论。")
            generation to credentials
        }
        fun checkSession() = synchronized(lock) {
            if (ticket != generation || expectedOwner != ownerKey) throw CancellationException("评论账号已切换。")
        }

        return try {
            val result = runInterruptible(io) { checkSession(); operation(credentials, ::checkSession) }
            currentCoroutineContext().ensureActive()
            checkSession()
            result
        } catch (error: Exception) {
            currentCoroutineContext().ensureActive()
            checkSession()
            if (credentials != null && requiresLogin(error)) invalidate(ticket)
            throw error
        }
    }
