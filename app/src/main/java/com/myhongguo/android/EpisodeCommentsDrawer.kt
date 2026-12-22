// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myhongguo.android.comments.EpisodeComment
import com.myhongguo.android.comments.EpisodeCommentPage
import com.myhongguo.android.comments.EpisodeCommentProtocol
import com.myhongguo.android.comments.EpisodeCommentSendUnconfirmedException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.roundToInt

internal val EpisodeCommentsFooterColor = Color(0xFF181719)
internal val DrawerTopColor = Color(0xFF211D20)
internal val DrawerInk = Color(0xFFF7F0ED)
internal val DrawerMuted = Color(0xFFB9ADB0)
internal val DrawerAccent = Color(0xFFF3AD97)
internal val DrawerControl = Color.White.copy(alpha = .075f)
internal val DrawerDivider = Color.White.copy(alpha = .09f)

internal fun episodeCommentsDrawerHeight(availableHeight: Dp): Dp =
    minOf(maxOf(availableHeight * .62f, 220.dp), maxOf(availableHeight - 40.dp, 0.dp))

@Composable
internal fun EpisodeCommentsDrawer(
    seriesId: String,
    episodeId: String,
    episodeNumber: Int,
    accountKey: String?,
    onLogin: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    loadPage: suspend (String?) -> EpisodeCommentPage,
    sendComment: suspend (String) -> EpisodeComment?,
) {
    val thread = remember(seriesId, episodeId, accountKey) { EpisodeCommentsThread() }
    val activeThread by rememberUpdatedState(thread)
    val scope = rememberCoroutineScope()
    val emojiReady = rememberEpisodeEmojiPackReady()
    var draft by rememberSaveable(seriesId, episodeId) { mutableStateOf("") }
    var sending by remember(seriesId, episodeId) { mutableStateOf(false) }
    var sendStatus by remember(seriesId, episodeId) { mutableStateOf<SendStatus?>(null) }
    val trimmed = draft.trim()
    val length = trimmed.codePointCount(0, trimmed.length)
    val canSend = accountKey != null && !sending && length in 1..EpisodeCommentProtocol.MAX_TEXT_LENGTH

    BackHandler(enabled = sending) { /* Keep the pending result visible. */ }
    val readVersion = thread.readVersion
    LaunchedEffect(thread, readVersion) { thread.load(readVersion, loadPage) }

    fun send() {
        if (!canSend || sending) return
        val submitted = draft
        sending = true
        sendStatus = null
        scope.launch {
            try {
                // Leaving the drawer cancels reads. A write that has started still receives at most one attempt.
                val posted = withContext(NonCancellable) { sendComment(trimmed) }
                if (activeThread === thread) thread.record(posted)
                if (draft == submitted) draft = ""
                sendStatus = SendStatus("已发送", failed = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: EpisodeCommentSendUnconfirmedException) {
                sendStatus = SendStatus("发送结果未确认，草稿已保留。请先刷新确认是否已发布，再决定是否重发。", failed = true)
            } catch (e: Exception) {
                sendStatus = SendStatus(e.message ?: "暂时无法发表评论，请稍后重试。", failed = true)
            } finally {
                sending = false
            }
        }
    }

    BoxWithConstraints(modifier = modifier) {
        val compact = maxHeight < 220.dp
        EpisodeDrawerFrame(
            episodeLabel = "第 $episodeNumber 集",
            canClose = !sending,
            onRefresh = if (thread.loading) null else thread::refresh,
            onDismiss = onDismiss,
        ) {
            EpisodeCommentsList(thread, emojiReady, Modifier.weight(1f))
            EpisodeCommentComposer(
                draft = draft,
                onDraft = {
                    if (it != draft) {
                        draft = it
                        sendStatus = null
                    }
                },
                length = length,
                signedIn = accountKey != null,
                sending = sending,
                sendStatus = sendStatus,
                canSend = canSend,
                compact = compact,
                onLogin = onLogin,
                onSend = ::send,
            )
        }
    }
}

@Composable
internal fun EpisodeCommentsDrawerPlaceholder(
    message: String,
    loading: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    EpisodeDrawerFrame("试播", canClose = true, onRefresh = if (loading) null else onRetry,
        onDismiss = onDismiss, modifier = modifier) {
        Box(Modifier.fillMaxWidth().weight(1f).padding(horizontal = 16.dp), contentAlignment = Alignment.Center) {
            if (loading) DrawerLoading(message) else DrawerFailure(message, onRetry)
        }
    }
}

@Composable
internal fun EpisodeDrawerFrame(
    episodeLabel: String,
    canClose: Boolean,
    onRefresh: (() -> Unit)?,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    content: @Composable ColumnScope.() -> Unit,
) {
    var dragOffset by remember { mutableFloatStateOf(0f) }
    val density = LocalDensity.current
    val flingVelocity = with(density) { 650.dp.toPx() }
    val dismissDistance = with(density) { 64.dp.toPx() }
    val minimumFlingDistance = with(density) { 20.dp.toPx() }
    val dragState = rememberDraggableState { delta -> dragOffset = (dragOffset + delta).coerceAtLeast(0f) }
    Column(
        modifier.fillMaxSize()
            .offset { IntOffset(0, dragOffset.roundToInt()) }
            .clip(RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp))
            .background(Brush.verticalGradient(listOf(DrawerTopColor, EpisodeCommentsFooterColor)))
            .testTag("episodeComments.drawer"),
    ) {
        Column(
            Modifier.fillMaxWidth().testTag("episodeComments.header").draggable(
                dragState, Orientation.Vertical, enabled = canClose,
                onDragStopped = { velocity ->
                    if (dragOffset >= dismissDistance || (dragOffset >= minimumFlingDistance && velocity >= flingVelocity)) {
                        onDismiss()
                    } else {
                        animate(dragOffset, 0f, animationSpec = tween(180)) { value, _ -> dragOffset = value }
                    }
                },
            ),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Box(Modifier.padding(top = 8.dp).width(34.dp).height(4.dp)
                .background(DrawerInk.copy(alpha = .28f), CircleShape))
            Row(Modifier.fillMaxWidth().padding(start = 16.dp, end = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                Row(Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    Text("本集评论", color = DrawerInk, fontSize = 17.sp, fontWeight = FontWeight.SemiBold,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false))
                    Text(episodeLabel, color = DrawerAccent, fontSize = 11.sp, fontWeight = FontWeight.Medium, maxLines = 1,
                        overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 8.dp, end = 4.dp)
                            .background(DrawerAccent.copy(alpha = .11f), CircleShape).padding(horizontal = 7.dp, vertical = 4.dp))
                }
                DrawerIconButton(AppIcons.Refresh, "刷新评论", onRefresh != null, { onRefresh?.invoke() })
                DrawerIconButton(AppIcons.Close, "关闭本集评论", canClose, onDismiss, Modifier.testTag("episodeComments.done"))
            }
        }
        content()
    }
}

@Composable
internal fun DrawerIconButton(icon: ImageVector, label: String, enabled: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier) {
    IconButton(onClick = onClick, enabled = enabled, modifier = modifier.size(44.dp)) {
        Box(Modifier.size(30.dp).background(DrawerControl, CircleShape), contentAlignment = Alignment.Center) {
            Icon(icon, label, tint = DrawerMuted.copy(alpha = if (enabled) 1f else .40f), modifier = Modifier.size(15.dp))
        }
    }
}

internal enum class ReadMode { Refresh, More }

internal const val MAX_EMPTY_COMMENT_PAGES = 2

internal class EpisodeCommentsThread {
    var rows by mutableStateOf<List<EpisodeComment>>(emptyList()); private set
    var loading by mutableStateOf(true); private set
    var nextCursor by mutableStateOf<String?>(null); private set
    var error by mutableStateOf<String?>(null); private set
    var readVersion by mutableIntStateOf(0); private set
    private var readMode = ReadMode.Refresh
    private var sentRows = emptyList<EpisodeComment>()
    private val cursors = mutableSetOf<String>()

    fun refresh() = request(ReadMode.Refresh)
    fun prefetch(cursor: String) {
        if (error == null && nextCursor == cursor) request(ReadMode.More)
    }
    fun retry() = request(readMode)

    private fun request(mode: ReadMode, replace: Boolean = false) {
        if (loading && !replace) return
        readMode = mode
        loading = true
        error = null
        readVersion += 1
    }

    suspend fun load(version: Int, fetch: suspend (String?) -> EpisodeCommentPage) {
        try {
            repeat(MAX_EMPTY_COMMENT_PAGES) {
                val replacing = readMode == ReadMode.Refresh
                val cursor = if (replacing) null else nextCursor
                val page = fetch(cursor)
                currentCoroutineContext().ensureActive()
                if (version != readVersion) return
                if (replacing) cursors.clear()
                if (cursor != null) cursors.add(cursor)
                nextCursor = page.nextCursor?.takeIf { it.isNotBlank() && it !in cursors }
                val previous = if (replacing) sentRows else rows
                rows = (previous + page.comments).distinctBy(EpisodeComment::id)
                if (rows.size > previous.size || nextCursor == null) return
                // A retry after a failed continuation can resume from this cursor.
                readMode = ReadMode.More
            }
            nextCursor = null
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (version == readVersion) error = e.message ?: "暂时无法读取评论，请稍后重试。"
        } finally {
            if (version == readVersion) loading = false
        }
    }

    fun record(comment: EpisodeComment?) {
        if (comment == null) {
            request(ReadMode.Refresh, replace = true)
        } else {
            sentRows = (listOf(comment) + sentRows).distinctBy(EpisodeComment::id)
            rows = (listOf(comment) + rows).distinctBy(EpisodeComment::id)
        }
    }
}

internal data class SendStatus(val message: String, val failed: Boolean)
