package com.myhongguo.android

import android.util.Log
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.unit.toSize
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.hongguo.account.AccountSessionStatus
import com.hongguo.account.AccountViewModel
import kotlinx.coroutines.CancellationException

@Composable
internal fun ImmersiveEpisodeComments(
    card: DramaCard,
    previewDetail: DramaDetail?,
    previewEpisodeId: String?,
    model: HongguoViewModel,
    accountModel: AccountViewModel,
    onLogin: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier,
) {
    val currentDetail = previewDetail?.takeIf { it.id == card.id && it.episodes.isNotEmpty() }
    var fallbackDetail by remember(card.id) { mutableStateOf<DramaDetail?>(null) }
    var failed by remember(card.id) { mutableStateOf(false) }
    var attempt by remember(card.id) { mutableIntStateOf(0) }
    LaunchedEffect(card.id, currentDetail?.id, attempt) {
        if (currentDetail != null) return@LaunchedEffect
        failed = false
        try {
            val detail = model.previewCommentsDetail(card)
            fallbackDetail = detail.takeIf { it.id == card.id && it.episodes.isNotEmpty() }
            failed = fallbackDetail == null
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            failed = true
        }
    }
    val detail = currentDetail ?: fallbackDetail
    val episode = detail?.episodes?.let { episodes ->
        episodes.firstOrNull { it.id == previewEpisodeId } ?: episodes.firstOrNull()
    }
    if (detail == null || episode == null) {
        EpisodeCommentsDrawerPlaceholder(
            message = if (failed) "未能读取试播分集" else "正在读取试播分集…",
            loading = !failed,
            onRetry = { failed = false; attempt++ },
            onDismiss = onDismiss,
            modifier = modifier,
        )
        return
    }
    val accountState by accountModel.state.collectAsStateWithLifecycle()
    val owner = model.episodeCommentOwner.takeIf { accountState.sessionStatus == AccountSessionStatus.LOGGED_IN }
    EpisodeCommentsDrawer(
        seriesId = detail.id,
        episodeId = episode.id,
        episodeNumber = episode.index.coerceAtLeast(1),
        accountKey = owner,
        onLogin = onLogin,
        onDismiss = onDismiss,
        modifier = modifier,
        loadPage = { cursor -> model.loadEpisodeComments(detail.id, episode.id, cursor, expectedOwner = owner) },
        sendComment = { text -> model.sendEpisodeComment(detail.id, episode.id, text, expectedOwner = owner) },
    )
}

@Composable
@Suppress("LongParameterList", "CyclomaticComplexMethod") // TODO(P0): bundle feed page params
internal fun ImmersiveFeedPage(card: DramaCard, page: Int, favorite: Boolean, watched: LibraryEntry?,
                              model: HongguoViewModel, preview: FeedPreviewUi?, railClearance: Dp,
                              commentsVisible: Boolean, frame: RecentFeedFrames.Frame?, pagerOriginInWindow: Offset, visible: Boolean,
                              openingPlayer: Boolean, modifier: Modifier,
                              onDismissComments: () -> Unit, onOpenComments: () -> Unit) {
    val playing = preview?.player
    val surfaceHosted = LocalImmersiveSurfaceHosted.current
    val sharedSurface = surfaceHosted && model.immersivePlayback.hasSurfaceFor(card.id)
    val sharedPicture = sharedSurface && model.immersivePlayback.surfaceHasFrame
    val viewport = if (sharedSurface && playing != null && commentsVisible) {
        Modifier.onGloballyPositioned {
            model.immersivePlayback.updateSurfaceViewport(playing, Rect(it.positionInRoot(), it.size.toSize()))
        }
    } else Modifier
    val wide = isWideLayout()
    val chromeAlpha by animateFloatAsState(if (preview?.holding == true) 0.14f else 1f, tween(200), label = "immersive_chrome_alpha")
    BoxWithConstraints(modifier.then(viewport).clipToBounds()
        .background(if (sharedPicture) Color.Transparent else Color.Black).testTag("immersive_page_$page")) {
        val roomy = maxHeight >= 520.dp
        val topScrim = if (wide) minOf(108.dp, maxHeight * .28f) else 108.dp
        val bottomScrim = if (wide) minOf(220.dp, maxHeight * .46f) else if (roomy) 236.dp else 196.dp
        // A prepared player may still have no visible frame. Reveal the shared surface only for this card.
        val showPoster = if (surfaceHosted) !sharedPicture
            else preview?.rendered != true && preview?.waitingForReturnedFrame != true
        if (!openingPlayer && showPoster) {
            if (frame != null && preview?.failed != true) {
                ReturnFeedFrame(frame, model.immersivePlayback.hostBoundsInWindow, pagerOriginInWindow, commentsVisible,
                    Modifier.fillMaxSize().testTag("immersive_return_frame_$page"))
                if (BuildConfig.DEBUG && visible) LaunchedEffect(card.id, frame.episodeId) {
                    Log.d("FeedPreload", "return_frame card=${card.id} episode=${frame.episodeId} page=$page")
                }
            } else {
                PosterImage(card.cover, Modifier.fillMaxSize().testTag("immersive_poster_$page"))
                if (BuildConfig.DEBUG && visible) LaunchedEffect(card.id) {
                    Log.d("FeedPreload", "poster_visible card=${card.id} page=$page")
                }
            }
        }
        if (!surfaceHosted && playing != null) VideoSurface(VideoPlaybackUi(player = playing, isPlaying = !preview.paused),
            Modifier.fillMaxSize().alpha(if (preview.rendered) 1f else 0f))
        if (commentsVisible) {
            Box(Modifier.fillMaxSize().testTag("immersive_comment_video")
                .clickable(interactionSource = null, indication = null, role = Role.Button, onClick = onDismissComments)
                .semantics { contentDescription = "关闭评论" })
            return@BoxWithConstraints
        }
        // Tap pauses / resumes and holding either side plays at 3×, as in the full player; the buttons drawn above
        // keep their own clicks and a vertical drag still belongs to the pager.
        if (playing != null) PlayerInteractionLayer(Modifier.fillMaxSize().testTag("immersive_preview_$page"),
            onTap = { preview.toggle() }, onHoldSpeedChange = preview.hold)
        AnimatedVisibility(preview?.holding == true, Modifier.align(Alignment.TopCenter).statusBarsPadding().padding(top = 64.dp),
            enter = fadeIn(), exit = fadeOut()) {
            Row(Modifier.clip(RoundedCornerShape(50)).background(Color.Black.copy(alpha = .58f))
                .border(0.75.dp, Color.White.copy(alpha = .18f), RoundedCornerShape(50))
                .padding(horizontal = 13.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(AppIcons.FastForward, null, Modifier.size(16.dp), tint = CoralGlow)
                Text(" 3× 临时加速中", color = Color.White, fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
        }
        if (playing != null && preview.paused && !preview.ended) {
            Box(
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(68.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.42f))
                    .border(0.75.dp, Color.White.copy(alpha = 0.24f), CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                Icon(AppIcons.Play, "已暂停", Modifier.size(36.dp), tint = Color.White.copy(alpha = .94f))
            }
        }
        Box(Modifier.fillMaxWidth().height(topScrim).background(Brush.verticalGradient(
            listOf(Color.Black.copy(alpha = .52f), Color.Transparent))))
        Box(Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(bottomScrim).background(Brush.verticalGradient(
            0f to Color.Transparent, 0.44f to Color.Black.copy(alpha = .18f), 1f to Color.Black.copy(alpha = .88f))))

        // Left column: status/heat badge + title + collapsible summary + play button with full-button progress sweep.
        // The action rail sits flush with the play button.
        Box(
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .alpha(chromeAlpha)
                .padding(start = 16.dp + railClearance, end = 10.dp, bottom = 16.dp + LocalNavClearance.current),
            contentAlignment = Alignment.BottomCenter,
        ) {
            Row(
                modifier = Modifier.fillMaxWidth().widthIn(max = if (wide) 560.dp else Dp.Unspecified),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(7.dp)) {
                    FeedStatusPill(card, preview, watched)
                    FeedTitle(card, page, roomy) { model.openDrama(card) }
                    FeedPlayButton(card, page, preview, watched, roomy, model, Modifier.fillMaxWidth().padding(top = 2.dp))
                }
                FeedActionRail(card, page, favorite, preview, model, spacing = if (roomy) 14.dp else 8.dp, onOpenComments = onOpenComments)
            }
        }
    }
}
