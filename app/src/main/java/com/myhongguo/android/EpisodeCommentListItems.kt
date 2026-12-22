package com.myhongguo.android

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.InlineTextContent
import androidx.compose.foundation.text.appendInlineContent
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.Placeholder
import androidx.compose.ui.text.PlaceholderVerticalAlign
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.myhongguo.android.comments.EpisodeComment
import com.myhongguo.android.comments.EpisodeCommentProtocol
import com.myhongguo.android.comments.SeriesReviewFormat
import com.myhongguo.android.danmaku.DanmakuEmoji
import com.myhongguo.android.danmaku.DanmakuEmojiPack
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
internal fun EpisodeCommentsList(thread: EpisodeCommentsThread, emojiReady: Boolean, modifier: Modifier) {
    val listState = key(thread) { rememberLazyListState() }
    LaunchedEffect(thread, listState) {
        snapshotFlow {
            if (thread.loading || thread.error != null) return@snapshotFlow null
            thread.nextCursor?.takeIf {
                val rows = thread.rows
                val lastVisible = listState.layoutInfo.visibleItemsInfo.lastOrNull { item ->
                    rows.getOrNull(item.index)?.id == item.key
                }
                lastVisible != null && (lastVisible.index + 1L) * 5 >= rows.size * 4L
            }
        }.collect { cursor ->
            if (cursor != null) thread.prefetch(cursor)
        }
    }
    LazyColumn(
        modifier.fillMaxWidth().testTag("episodeComments.list"),
        state = listState,
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 10.dp, bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp),
    ) {
        items(thread.rows, key = EpisodeComment::id) { EpisodeCommentRow(it, emojiReady) }
        val error = thread.error
        if (error != null || thread.loading || thread.rows.isEmpty()) {
            // Keep the list anchored to comments when a page moves the footer.
            item(key = "thread-footer-${thread.rows.size}") {
                Box(Modifier.fillMaxWidth().heightIn(min = 44.dp), contentAlignment = Alignment.Center) {
                    when {
                        error != null -> DrawerFailure(error, thread::retry)
                        thread.loading -> DrawerLoading("正在读取评论")
                        else -> Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(7.dp),
                        ) {
                            Icon(AppIconsMedia.Comment, contentDescription = null, tint = DrawerMuted, modifier = Modifier.size(16.dp))
                            Text("本集暂无评论", color = DrawerMuted, fontSize = 13.sp)
                        }
                    }
                }
            }
        }
    }
}

@Composable
internal fun DrawerLoading(message: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = DrawerAccent)
        Text(message, color = DrawerMuted, fontSize = 13.sp)
    }
}

@Composable
internal fun DrawerFailure(message: String, onRetry: () -> Unit) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(message, color = DrawerMuted, fontSize = 13.sp, textAlign = TextAlign.Center)
        TextButton(onClick = onRetry, colors = drawerTextButtonColors()) { Text("重新加载") }
    }
}

@Composable
internal fun drawerTextButtonColors() = ButtonDefaults.textButtonColors(
    contentColor = DrawerAccent,
    disabledContentColor = DrawerMuted,
)

@Composable
internal fun EpisodeCommentRow(comment: EpisodeComment, emojiReady: Boolean) {
    val name = comment.author.ifBlank { "红果用户" }
    val initial = name.substring(0, name.offsetByCodePoints(0, 1))
    Row(Modifier.fillMaxWidth().testTag("episodeComments.row.${comment.id}"), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(34.dp).clip(CircleShape).background(DrawerControl).clearAndSetSemantics {},
            contentAlignment = Alignment.Center) {
            Text(initial, color = DrawerAccent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
            AccountAvatarImage(comment.avatarUrl)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(name, color = DrawerInk, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
            EpisodeCommentText(comment.text, emojiReady)
            val metadata = listOfNotNull(
                comment.createdAtMillis?.let { SeriesReviewFormat.time(it / 1000L) }?.takeIf { it.isNotBlank() },
                comment.likes.takeIf { it > 0 }?.let { "$it 赞" },
            ).joinToString(" · ")
            if (metadata.isNotEmpty()) Text(metadata, color = DrawerMuted, fontSize = 11.sp)
        }
    }
}

@Composable
internal fun EpisodeCommentText(text: String, emojiReady: Boolean) {
    val annotated = remember(text, emojiReady) {
        val icons = mutableMapOf<String, InlineTextContent>()
        val rich = buildAnnotatedString {
            val segments = DanmakuEmoji.tokenize(text) { if (emojiReady) DanmakuEmojiPack.imageName(it) else null }
            for (segment in segments) {
                when (segment) {
                    is DanmakuEmoji.Segment.Text -> append(segment.text)
                    is DanmakuEmoji.Segment.Icon -> {
                        val fallback = DanmakuEmoji.display("[${segment.code}]")
                        val id = "${segment.imageName}:${segment.code}"
                        appendInlineContent(id, fallback)
                        icons[id] = InlineTextContent(Placeholder(17.sp, 17.sp, PlaceholderVerticalAlign.TextCenter)) {
                            EpisodeInlineEmoji(segment.imageName, fallback)
                        }
                    }
                }
            }
        }
        rich to icons
    }
    Text(annotated.first, inlineContent = annotated.second, color = DrawerInk.copy(alpha = .91f), fontSize = 14.sp, lineHeight = 20.sp)
}

@Composable
internal fun EpisodeInlineEmoji(imageName: String, fallback: String) {
    val bitmap by produceState<ImageBitmap?>(null, imageName) {
        value = withContext(Dispatchers.IO) { DanmakuEmojiPack.bitmap(imageName)?.asImageBitmap() }
    }
    val image = bitmap
    if (image == null) {
        Text(fallback, color = DrawerInk, fontSize = 14.sp, maxLines = 1)
    } else {
        Image(image, contentDescription = null, modifier = Modifier.fillMaxSize())
    }
}

@Composable
internal fun rememberEpisodeEmojiPackReady(): Boolean {
    val context = LocalContext.current.applicationContext
    val scope = rememberCoroutineScope()
    var ready by remember { mutableStateOf(DanmakuEmojiPack.store.isReady) }
    DisposableEffect(context) {
        val onUpdate: () -> Unit = { scope.launch { ready = DanmakuEmojiPack.store.isReady } }
        DanmakuEmojiPack.addListener(onUpdate)
        ready = DanmakuEmojiPack.store.isReady
        DanmakuEmojiPack.prepareIfNeeded(context)
        onDispose { DanmakuEmojiPack.removeListener(onUpdate) }
    }
    return ready
}

@Composable
internal fun EpisodeCommentComposer(
    draft: String,
    onDraft: (String) -> Unit,
    length: Int,
    signedIn: Boolean,
    sending: Boolean,
    sendStatus: SendStatus?,
    canSend: Boolean,
    compact: Boolean,
    onLogin: () -> Unit,
    onSend: () -> Unit,
) {
    Column(Modifier.fillMaxWidth().background(EpisodeCommentsFooterColor)) {
        HorizontalDivider(color = DrawerDivider)
        Column(
            Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            if (sendStatus != null) {
                Text(sendStatus.message, color = if (sendStatus.failed) DrawerAccent else DrawerMuted,
                    fontSize = 12.sp, modifier = Modifier.testTag("episodeComments.sendStatus"))
            }
            if (signedIn) {
                Row(
                    verticalAlignment = Alignment.Bottom,
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Column(Modifier.weight(1f), horizontalAlignment = Alignment.End) {
                        BasicTextField(
                            value = draft,
                            onValueChange = onDraft,
                            textStyle = MaterialTheme.typography.bodyMedium.copy(color = DrawerInk),
                            cursorBrush = SolidColor(DrawerAccent),
                            maxLines = if (compact) 1 else 3,
                            modifier = Modifier.fillMaxWidth().testTag("episodeComments.input")
                                .semantics { contentDescription = "写下本集评论" }
                                .background(DrawerControl, RoundedCornerShape(12.dp)),
                            decorationBox = { input ->
                                Box(
                                    Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 12.dp, vertical = 8.dp),
                                    contentAlignment = Alignment.CenterStart,
                                ) {
                                    if (draft.isEmpty()) Text("写下本集评论", color = DrawerMuted, fontSize = 14.sp,
                                        modifier = Modifier.clearAndSetSemantics {})
                                    input()
                                }
                            },
                        )
                        if (draft.isNotEmpty()) {
                            val limit = EpisodeCommentProtocol.MAX_TEXT_LENGTH
                            Text("$length/$limit", color = if (length > limit) DrawerAccent else DrawerMuted,
                                fontSize = 11.sp, modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                    Surface(onClick = onSend, enabled = canSend, shape = CircleShape,
                        color = if (canSend) DrawerAccent else DrawerControl, modifier = Modifier.testTag("episodeComments.send")) {
                        Box(Modifier.size(width = 58.dp, height = 44.dp), contentAlignment = Alignment.Center) {
                            if (sending) {
                                CircularProgressIndicator(Modifier.size(16.dp).clearAndSetSemantics {
                                    contentDescription = "正在发送"
                                }, strokeWidth = 2.dp, color = DrawerAccent)
                            } else {
                                Text("发送", color = if (canSend) EpisodeCommentsFooterColor else DrawerMuted,
                                    fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                            }
                        }
                    }
                }
            } else {
                Surface(onClick = onLogin, shape = RoundedCornerShape(12.dp), color = DrawerControl,
                    modifier = Modifier.fillMaxWidth().testTag("episodeComments.login")) {
                    Row(
                        Modifier.fillMaxWidth().heightIn(min = 44.dp).padding(horizontal = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(AppIcons.Person, contentDescription = null, tint = DrawerAccent, modifier = Modifier.size(17.dp))
                        Text("登录后发表评论", color = DrawerAccent, modifier = Modifier.weight(1f),
                            fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        Icon(AppIcons.ChevronRight, contentDescription = null, tint = DrawerAccent, modifier = Modifier.size(14.dp))
                    }
                }
            }
        }
    }
}
