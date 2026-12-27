// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android.danmaku

import android.util.Log
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.exoplayer.ExoPlayer
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val TAG = "Danmaku"

/**
 * 加载弹幕窗口，失败只记录日志。
 *
 * 这里必须显式重抛 CancellationException：runCatching 会把协程取消一并吞掉，
 * 已离开的页面会继续拉取数据，且结构化并发无法正常结束。
 */
@Suppress("TooGenericExceptionCaught") // loadUpTo 内部已收敛业务失败，这里兜底只为不让渲染协程因个别异常中断
private suspend fun loadUpToOrLog(loader: DanmakuLoader, positionMs: Long) {
    try {
        loader.loadUpTo(positionMs)
    } catch (cancel: CancellationException) {
        throw cancel
    } catch (error: Exception) {
        Log.w(TAG, "loadUpTo failed: ${error.javaClass.simpleName} ${error.message}")
    }
}

private data class DanmakuRenderPrefs(
    val opacity: Int,
    val font: Int,
    val speed: Int,
    val effect: Int,
    val density: Int,
)

/**
 * Hosts one [DanmakuView] over the picture. The playback position is read straight from the
 * player inside the view's own VSync frame loop, so no Compose state ticks per frame; loading the
 * next windows happens on IO and never touches the UI thread.
 */
@Composable
internal fun DanmakuOverlay(
    seriesId: String,
    episodeId: String,
    durationMs: Long,
    player: ExoPlayer?,
    settings: DanmakuSettings,
    modifier: Modifier = Modifier,
    /** 用户设定的弹幕带高度（px）；视图本身会多留半行高度用于越界绘制。 */
    bandHeightPx: Float = 0f,
) {
    val scope = rememberCoroutineScope()
    val loader = remember(seriesId, episodeId) {
        DanmakuLoader(DanmakuApi.repository, seriesId, episodeId, durationMs,
            onFailure = { Log.w(TAG, "window failed: ${it.javaClass.simpleName} ${it.message}") })
    }
    // Duration arrives with the first video format; the first window can only be requested after
    // that, so this also kicks off the load that the bind-time attempt had to skip.
    LaunchedEffect(loader, durationMs, player) {
        if (durationMs > 0) {
            loader.durationMs = durationMs
            val active = player
            if (active != null) {
                val start = active.currentPosition.coerceAtLeast(0)
                withContext(Dispatchers.IO) { loadUpToOrLog(loader, start) }
                Log.d(TAG, "loaded up to ${start}ms, buffered=${loader.buffered}")
            }
        }
    }
    // Plain holders, not Compose state: re-binding and preference checks must not trigger recomposition.
    val boundPlayer = remember { arrayOfNulls<ExoPlayer>(1) }
    val boundLoader = remember { arrayOfNulls<DanmakuLoader>(1) }
    val boundBlocked = remember { arrayOfNulls<List<String>>(1) }
    val boundPrefs = remember { arrayOfNulls<DanmakuRenderPrefs>(1) }
    val renderPrefs = DanmakuRenderPrefs(
        opacity = settings.opacity,
        font = settings.font,
        speed = settings.speed,
        effect = settings.effect,
        density = settings.density,
    )
    AndroidView(
        factory = { context ->
            DanmakuView(context).also {
                it.setBandHeight(bandHeightPx)
                boundPrefs[0] = renderPrefs
                it.applyPrefs(renderPrefs.opacity, renderPrefs.font, renderPrefs.speed,
                    renderPrefs.effect, renderPrefs.density)
                val words = settings.blockedWords
                boundBlocked[0] = words
                it.setBlockedFilter { text -> DanmakuPrefs.isBlocked(text, words) }
            }
        },
        update = { view ->
            view.setBandHeight(bandHeightPx)
            // 每次重组都可能对应暂停/播放、进出全屏这类操作：顺手唤醒慢速 tick 的帧循环，
            // 免得点了播放还要等最多一秒弹幕才重新动起来。
            view.kick()
            if (boundPrefs[0] != renderPrefs) {
                boundPrefs[0] = renderPrefs
                view.applyPrefs(renderPrefs.opacity, renderPrefs.font, renderPrefs.speed,
                    renderPrefs.effect, renderPrefs.density)
            }
            if (boundBlocked[0] != settings.blockedWords) {
                val words = settings.blockedWords
                boundBlocked[0] = words
                view.setBlockedFilter { text -> DanmakuPrefs.isBlocked(text, words) }
            }
            val active = player
            if (active == null) {
                if (boundPlayer[0] != null || boundLoader[0] != null) {
                    view.unbind()
                    boundPlayer[0] = null
                    boundLoader[0] = null
                }
            } else if (boundPlayer[0] !== active || boundLoader[0] !== loader) {
                boundPlayer[0] = active
                boundLoader[0] = loader
                view.bind(
                    loader = loader,
                    position = { active.currentPosition.coerceAtLeast(0) },
                    needMore = { position ->
                        scope.launch(Dispatchers.IO) { loadUpToOrLog(loader, position) }
                    },
                    isPlaying = { active.isPlaying },
                    playbackSpeed = { active.playbackParameters.speed.coerceAtLeast(0.25f) },
                )
                val start = active.currentPosition.coerceAtLeast(0)
                scope.launch(Dispatchers.IO) {
                    loadUpToOrLog(loader, start)
                    Log.d(TAG, "bind load at ${start}ms, buffered=${loader.buffered}")
                }
            }
        },
        onRelease = { view ->
            view.unbind()
            boundPlayer[0] = null
            boundLoader[0] = null
            boundPrefs[0] = null
        },
        modifier = modifier,
    )
}
