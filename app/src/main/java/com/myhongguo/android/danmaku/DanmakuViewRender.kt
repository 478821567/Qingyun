package com.myhongguo.android.danmaku

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.SystemClock
import com.myhongguo.android.danmaku.DanmakuView.Active
import com.myhongguo.android.danmaku.DanmakuView.BadgeMetrics
import com.myhongguo.android.danmaku.DanmakuView.OutlineSpan
import com.myhongguo.android.danmaku.DanmakuView.Run
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.round

internal const val EMOJI_ICON_SCALE = 1.15f
internal const val EMOJI_ICON_PAD = 0.06f
internal const val BASE_FONT_DP = 18f
internal const val BADGE_TEXT_SCALE = 0.82f
internal const val BADGE_HEIGHT = 0.9f
internal const val BADGE_ICON_RATIO = 0.82f
internal const val BADGE_STROKE = 1f
internal const val BADGE_RIM = 0.5f
internal const val BADGE_CORNER = 3f
internal const val BADGE_H_PAD = 4f
internal const val BADGE_ICON_GAP = 2f
internal const val BADGE_GAP = 6f
internal const val SEEK_TOLERANCE_MS = 250L
internal const val SEEK_FORWARD_MS = 1_000L
internal const val TRACK_ROUND_BIAS = 0.05f
internal const val MAX_FRAME_DT_NANOS = 50_000_000L

/** 软同步增益：每帧只修正一小部分漂移，速度变化很轻，肉眼看不出来。 */
internal const val SOFT_SYNC_GAIN = 0.06
/** 倍速变化超过该幅度才认为是用户真的切换倍速，否则沿用上一帧的值。 */
internal const val RATE_SMOOTH_THRESHOLD = 0.02
/** 低帧率环境下偏差收敛更快，避免长期落后后一次性硬同步瞬移。 */
internal const val SOFT_SYNC_GAIN_LOW_FPS = 0.20
/** 小于该偏差直接忽略：既不推进也不回拉，屏蔽播放器 position 的阶梯抖动。 */
internal const val SOFT_SYNC_DEADBAND_MS = 40.0
internal const val SOFT_SYNC_DEADBAND_MS_LOW_FPS = 90.0
/** 单帧时长超过平均帧间隔的这个倍数才算异常帧，只有异常帧才做横移限幅。 */
internal const val ABNORMAL_FRAME_RATIO = 1.6
internal const val HARD_SYNC_DRIFT_MS = 280.0
/** 平均帧间隔超过这个值（不到约 45fps）就切到低帧率策略；车机云空间/TV 常见 24-30fps。 */
internal const val LOW_FPS_FRAME_MS = 22.0
/** 低帧率下放宽硬同步阈值，避免为了追回播放进度让整屏弹幕突然跳一下。 */
internal const val HARD_SYNC_DRIFT_MS_LOW_FPS = 2_500.0
/** 单帧横移上限（占弹幕层宽度的比例）：30fps 以上摸不到，只在掉帧/低刷新率时兜底。 */
internal const val MAX_STEP_RATIO = 0.0045f
internal const val PAUSE_SYNC_THRESHOLD_MS = 60.0
/**
 * 暂停/缓冲/不可见时只做位置同步的慢速 tick。这些状态下没有任何画面上要动的弹幕，
 * tick 只是用来发现“该恢复了”，1 秒足够，比原来 4Hz 少唤醒主线程 3 次/秒。
 * 恢复播放/重新可见时不会傻等这一拍：[kick] 会立刻把循环拉回全速。
 */
internal const val IDLE_TICK_MS = 1_000L

// 位图缓存张数、单帧建图数量、单张位图最大宽度已改由 DanmakuBudget 按同屏密度与设备内存动态给出，
// 这里只保留高度上限（高度由字号决定，与密度无关）。
internal const val MAX_BITMAP_HEIGHT = 256

/**
 * 弹幕的测量、排版与绘制实现：与视图生命周期分离，便于单独调优。
 */

    internal fun DanmakuView.badgeDim(units: Float) = paint.textSize * units / BASE_FONT_DP

    internal fun DanmakuView.badgeMetrics(badge: String): BadgeMetrics {
        val height = paint.textSize * BADGE_HEIGHT
        val iconSize = height * BADGE_ICON_RATIO
        return BadgeMetrics(
            width = badgeDim(BADGE_H_PAD) * 2 + iconSize + badgeDim(BADGE_ICON_GAP) +
                badgeTextPaint.measureText(badge),
            height = height,
            iconSize = iconSize,
        )
    }

    /** Material Icons thumb_up 空心描边版（Apache-2.0）：白线勾出拇指，内部透明。 */

    internal fun DanmakuView.emojiIconSize(): Float = paint.textSize * EMOJI_ICON_SCALE
    internal fun DanmakuView.emojiIconPad(): Float = (paint.textSize * EMOJI_ICON_PAD).coerceAtLeast(1f)

    internal fun DanmakuView.ensureLikePathScale(size: Float) {
        if (likeScaledSize == size) return
        val path = likePath ?: return
        likeMatrix.setScale(size / 24f, size / 24f)
        likeScaledPath.set(path)
        likeScaledPath.transform(likeMatrix)
        likeScaledSize = size
    }

    internal fun DanmakuView.precomputeOutlineSpans(text: String): List<OutlineSpan> {
        val ranges = DanmakuEmoji.emojiRanges(text)
        if (ranges.isEmpty()) return listOf(OutlineSpan(0, text.length, 0f))
        val spans = ArrayList<OutlineSpan>(ranges.size + 1)
        var from = 0
        for (range in ranges) {
            if (from < range.first) {
                spans.add(OutlineSpan(from, range.first, paint.measureText(text, 0, from)))
            }
            from = range.last + 1
        }
        if (from < text.length) {
            spans.add(OutlineSpan(from, text.length, paint.measureText(text, 0, from)))
        }
        return spans
    }

    /** 将弹幕拆成文本段与官方 CDN 表情图段，并按当前字号一次性量好每段宽度与描边分段。 */
    internal fun DanmakuView.buildRuns(rawText: String): Pair<List<Run>, Float> {
        val segments = DanmakuEmoji.tokenize(rawText) { emojiPack.imageName(it) }
        if (segments.isEmpty()) return emptyList<Run>() to 0f
        val iconSlot = emojiIconSize() + emojiIconPad() * 2f
        val runs = ArrayList<Run>(segments.size)
        var total = 0f
        for (segment in segments) {
            when (segment) {
                is DanmakuEmoji.Segment.Text -> {
                    val w = paint.measureText(segment.text)
                    runs.add(Run.Text(segment.text, w, precomputeOutlineSpans(segment.text)))
                    total += w
                }
                is DanmakuEmoji.Segment.Icon -> {
                    if (emojiPack.bitmap(segment.imageName) != null) {
                        runs.add(Run.Icon(segment.imageName, DanmakuEmoji.display("[${segment.code}]"), iconSlot))
                        total += iconSlot
                    } else {
                        val fallback = DanmakuEmoji.display("[${segment.code}]")
                        val w = paint.measureText(fallback)
                        runs.add(Run.Text(fallback, w, precomputeOutlineSpans(fallback)))
                        total += w
                    }
                }
            }
        }
        return runs to total
    }

    internal fun DanmakuView.configureStylePaints(alpha: Int) {
        paint.alpha = alpha
        if (effect == DanmakuPrefs.EFFECT_SHADOW) {
            paint.setShadowLayer(paint.textSize / 6f, 0f, 0f, Color.argb(alpha, 0, 0, 0))
        } else {
            paint.clearShadowLayer()
        }
        outlinePaint.alpha = alpha
        badgeTextPaint.alpha = alpha
        badgeBorderPaint.alpha = alpha
        badgeOutlinePaint.alpha = alpha
        badgeShadePaint.alpha = if (effect == DanmakuPrefs.EFFECT_STROKE) {
            alpha
        } else {
            (alpha * 0.45f).toInt().coerceIn(0, 255)
        }
        likeStrokePaint.alpha = when (effect) {
            DanmakuPrefs.EFFECT_STROKE -> alpha
            DanmakuPrefs.EFFECT_SHADOW -> (alpha * 0.45f).toInt().coerceIn(0, 255)
            else -> 0
        }
        likeFillPaint.alpha = alpha
        emojiBitmapPaint.alpha = alpha
        if (effect == DanmakuPrefs.EFFECT_SHADOW) {
            badgeTextPaint.setShadowLayer(
                badgeTextPaint.textSize / 6f, 0f, 0f,
                Color.argb(alpha, 0, 0, 0),
            )
        } else {
            badgeTextPaint.clearShadowLayer()
        }
    }

    internal fun DanmakuView.buildItemBitmap(item: Active) {
        item.recycleBitmap()
        if (active.size > DanmakuBudget.maxCachedBitmaps(active.size)) return
        val metrics = paint.fontMetrics
        val centerOffset = (metrics.ascent + metrics.descent) / 2f
        val iconSize = emojiIconSize()
        val badgeHalfH = (item.badgeLayout?.height ?: 0f) / 2f
        val strokePad = maxOf(outlinePaint.strokeWidth, badgeShadePaint.strokeWidth) + 2f
        val shadowPad = if (effect == DanmakuPrefs.EFFECT_SHADOW) paint.textSize / 3f + 4f else 0f
        val pad = ceil(maxOf(strokePad, shadowPad))
        val minY = minOf(metrics.top, centerOffset - iconSize / 2f, centerOffset - badgeHalfH)
        val maxY = maxOf(metrics.bottom, centerOffset + iconSize / 2f, centerOffset + badgeHalfH)
        val bmpWidth = ceil(item.width + pad * 2f).toInt()
        val bmpHeight = ceil(maxY - minY + pad * 2f).toInt()
        // 超宽/超高就不建位图，退回逐帧文本绘制：视觉差别很小，但不会因为单条超长弹幕撑爆内存。
        val fitsBudget = bmpWidth in 1..DanmakuBudget.maxBitmapWidth(active.size) &&
            bmpHeight in 1..MAX_BITMAP_HEIGHT
        if (!fitsBudget) return
        val bmp = try {
            Bitmap.createBitmap(bmpWidth, bmpHeight, Bitmap.Config.ARGB_8888)
        } catch (_: Throwable) {
            return
        }
        val padLeft = pad
        val padTop = ceil(-minY + pad)
        configureStylePaints(255)
        val offscreen = Canvas(bmp)
        drawItemDirect(offscreen, item, padLeft, padTop)
        item.bitmap = bmp
        item.padLeft = padLeft
        item.padTop = padTop
    }

    internal fun DanmakuView.buildItemBitmapWithinBudget(item: Active) {
        if (item.bitmap != null || item.bitmapAttempted) return
        if (bitmapsBuiltThisFrame >= DanmakuBudget.bitmapsPerFrame(active.size)) return
        if (active.size > DanmakuBudget.maxCachedBitmaps(active.size)) return
        buildItemBitmap(item)
        item.bitmapAttempted = true
        bitmapsBuiltThisFrame++
    }

    internal fun DanmakuView.rebuildAllBitmaps() {
        bitmapsBuiltThisFrame = 0
        for (i in 0 until active.size) {
            val item = active[i]
            item.recycleBitmap()
            buildItemBitmapWithinBudget(item)
        }
    }

    internal fun DanmakuView.reseat(position: Double, remeasure: Boolean) {
        val carried = ArrayList(active)
        active.clear()
        val kept = ArrayList<Active>(carried.size)
        for (i in 0 until carried.size) {
            val item = carried[i]
            val progress = (position - item.anchorMs) / currentCrossMs.toDouble()
            if (progress < 0.0 || progress >= 1.0) {
                item.recycleBitmap()
                continue
            }
            val next = if (remeasure) {
                item.recycleBitmap()
                val (runs, textWidth) = buildRuns(item.danmaku.text)
                val badgeLayout = item.badge?.let(::badgeMetrics)
                Active(
                    danmaku = item.danmaku,
                    text = item.text,
                    runs = runs,
                    textWidth = textWidth,
                    width = textWidth + badgeTotalWidth(badgeLayout),
                    badge = item.badge,
                    badgeLayout = badgeLayout,
                    track = item.track,
                    anchorMs = position - progress * currentCrossMs.toDouble(),
                )
            } else {
                item.anchorMs = position - progress * currentCrossMs.toDouble()
                item
            }
            kept.add(next)
        }
        kept.sortByDescending { x(it, position) }
        bitmapsBuiltThisFrame = 0
        for (i in 0 until kept.size) {
            val item = kept[i]
            val track = (0 until tracks).firstOrNull { candidate ->
                active.none { it.track == candidate && overlaps(it, item, position) }
            }
            if (track != null) {
                item.track = track
                active.add(item)
                if (item.bitmap == null) buildItemBitmapWithinBudget(item)
            } else {
                item.recycleBitmap()
            }
        }
        lastEmit = position.toLong()
        dirty = true
    }

    /**
     * 按刷新率把绘制上限压在约 60fps：60Hz 每帧画，90Hz 隔帧画（45fps），120Hz 及以上按
     * round(hz / 60) 隔帧。弹幕文字横向移动，45fps 视觉上已足够顺滑，省下的主线程与 GPU
     * 唤醒是实打实的耗电差异。
     */
    @Suppress("DEPRECATION")
    internal fun DanmakuView.resolvePaintFrameSkip(): Int {
        val hz = runCatching {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
            wm.defaultDisplay.refreshRate
        }.getOrDefault(60f)
        if (!hz.isFinite() || hz <= 0f) return 1
        return round(hz / 60f).toInt().coerceAtLeast(1)
    }

    internal fun DanmakuView.relayout() {
        paintFrameSkip = resolvePaintFrameSkip()
        laidOutWidth = width
        laidOutHeight = height
        if (width <= 0 || height <= 0 || currentCrossMs <= 0) return
        pxPerMs = width.toFloat() / currentCrossMs
        val metrics = paint.fontMetrics
        val ink = (metrics.descent - metrics.ascent).coerceAtLeast(1f)
        lineHeight = ink * linePitch
        val band = if (bandHeightPx > 0f) minOf(bandHeightPx, height.toFloat()) else height.toFloat()
        tracks = round(band / lineHeight + TRACK_ROUND_BIAS).toInt().coerceAtLeast(1)
    }

    /** 告知视图“用户选的那块带子有多高”，视图自身高度可以比它多一点用于越界绘制。 */

    internal fun DanmakuView.overlaps(first: Active, second: Active, position: Double): Boolean {
        val firstLeft = x(first, position)
        val secondLeft = x(second, position)
        return firstLeft < secondLeft + second.width + gapPx && secondLeft < firstLeft + first.width + gapPx
    }

    /**
     * VSync 帧循环只在“弹幕真在飞、且视图真的可见”时全速跑。暂停、缓冲、切后台、息屏时
     * 退到 4Hz 慢速 tick，只做位置同步和恢复检测，不再每帧唤醒主线程做一次无效运算。
     */
    /**
     * VSync timestamps come from Choreographer instead of System.nanoTime(): the Runnable would be
     * sampled a few milliseconds after the frame, and that jitter is exactly what turns into uneven
     * danmaku steps on low-fps display chains (car head units, TV, cloud desktops).
     */

    internal fun DanmakuView.currentRenderPos(): Double =
        if (renderPosInitialized) renderPosMs else positionProvider().coerceAtLeast(0L).toDouble()

    internal fun DanmakuView.x(item: Active, position: Double): Float =
        (width.toDouble() - (position - item.anchorMs) * pxPerMs.toDouble()).toFloat()

    internal fun DanmakuView.step() {
        val loader = loader ?: return
        if (width == 0) return
        if (width != laidOutWidth || height != laidOutHeight) relayout()
        bitmapsBuiltThisFrame = 0

        val playerPos = positionProvider().coerceAtLeast(0L)
        val playing = playingProvider()
        val nowNanos = if (frameTimeNanos > 0L) frameTimeNanos else System.nanoTime()

        if (!renderPosInitialized) {
            renderPosMs = playerPos.toDouble()
            renderPosInitialized = true
            lastEmit = playerPos
            lastFrameNanos = if (playing) nowNanos else 0L
        }

        // Detect seeks against the player clock itself. 之前拿渲染时钟（lastEmit）比对，一旦渲染为了
        // 平滑而稍微落后播放器，就会被误判成 seek → 清屏重排，表现就是弹幕整屏闪一下。
        val hardSyncDrift = if (lowFps) HARD_SYNC_DRIFT_MS_LOW_FPS else HARD_SYNC_DRIFT_MS
        val jump = if (lastPlayerSample >= 0L) playerPos - lastPlayerSample else 0L
        lastPlayerSample = playerPos
        val isSeek = jump < -SEEK_TOLERANCE_MS || jump > SEEK_FORWARD_MS
        if (isSeek || abs(playerPos.toDouble() - renderPosMs) > hardSyncDrift) {
            if (isSeek) {
                clearActive()
                lastEmit = playerPos
            }
            renderPosMs = playerPos.toDouble()
            lastFrameNanos = if (playing) nowNanos else 0L
            dirty = true
        } else if (playing) {
            if (lastFrameNanos > 0L) {
                val dtMs = ((nowNanos - lastFrameNanos).coerceIn(0L, MAX_FRAME_DT_NANOS)) / 1_000_000.0
                val rawRate = speedProvider().coerceIn(0.25f, 4.0f).toDouble()
                if (abs(rawRate - smoothedRate) >= RATE_SMOOTH_THRESHOLD) smoothedRate = rawRate
                val rate = smoothedRate
                // 先估计当前环境真实帧间隔：车机无界云空间 / TV 的 UI 合成经常只有 24/30fps，
                // 这时按真实时间推进会让单帧横移跨十几个像素，看起来就是一格一格地跳。
                frameDtAvgMs = frameDtAvgMs * 0.9 + dtMs * 0.1
                val lowFpsNow = frameDtAvgMs > LOW_FPS_FRAME_MS
                if (lowFpsNow != lowFps) {
                    lowFps = lowFpsNow
                    // 低帧率下每帧位移都是好几个像素，双线性滤波只会让字边缘发糊、发颤。
                    bitmapDrawPaint.isFilterBitmap = true
                    dirty = true
                }
                val driftMs = playerPos.toDouble() - renderPosMs
                // 软同步带死区：播放器 position 本身是阶梯式刷新的（尤其车机云桌面 / 远端解码链路），
                // 逐帧全量跟随会把 position 的抖动原样搬进位移，看起来就是一抖一抖。
                // 所以只有明显偏差才修正，且只修正超出死区的那一部分。
                val deadband = if (lowFps) SOFT_SYNC_DEADBAND_MS_LOW_FPS else SOFT_SYNC_DEADBAND_MS
                val gain = if (lowFps) SOFT_SYNC_GAIN_LOW_FPS else SOFT_SYNC_GAIN
                val advance = dtMs * rate + (
                    if (abs(driftMs) > deadband) (driftMs - deadband * if (driftMs > 0) 1 else -1) * gain else 0.0
                )
                // 只有异常长帧（系统卡顿、丢帧）才限幅。正常帧一律按真实时间推进：
                // 若对正常帧限幅，弹幕会持续落后播放时间，累积到硬同步时整屏一起跳一下。
                if (pxPerMs > 0f && dtMs > frameDtAvgMs * ABNORMAL_FRAME_RATIO) {
                    val maxAdvanceMs = (width.toFloat() * MAX_STEP_RATIO / pxPerMs).toDouble()
                    if (advance > maxAdvanceMs) renderPosMs += maxAdvanceMs.coerceAtLeast(0.0)
                    else renderPosMs += advance.coerceAtLeast(0.0)
                } else {
                    renderPosMs += advance.coerceAtLeast(0.0)
                }
            }
            lastFrameNanos = nowNanos
        } else {
            lastFrameNanos = 0L
            if (abs(playerPos.toDouble() - renderPosMs) > PAUSE_SYNC_THRESHOLD_MS) {
                renderPosMs = playerPos.toDouble()
                dirty = true
            }
        }

        val emitPos = renderPosMs.toLong().coerceAtLeast(0L)
        if (lastEmit < 0L) lastEmit = emitPos
        if (emitPos > lastEmit) {
            val incoming = loader.between(lastEmit, emitPos)
            for (i in 0 until incoming.size) emit(incoming[i], renderPosMs)
            lastEmit = emitPos
            if (incoming.isNotEmpty()) dirty = true
        }

        val nowElapsed = SystemClock.elapsedRealtime()
        if (playerPos > 0L && nowElapsed - lastPumpAt > 1_000L) {
            lastPumpAt = nowElapsed
            needMore(playerPos)
        }

        for (i in active.size - 1 downTo 0) {
            val item = active[i]
            if (x(item, renderPosMs) + item.width < 0f) {
                item.recycleBitmap()
                active.removeAt(i)
                dirty = true
            }
        }

        // Spread bitmap rasterization across frames so a burst of entering comments never blows a 120Hz frame budget.
        val perFrameBudget = DanmakuBudget.bitmapsPerFrame(active.size)
        if (bitmapsBuiltThisFrame < perFrameBudget) {
            for (i in 0 until active.size) {
                if (bitmapsBuiltThisFrame >= perFrameBudget) break
                val item = active[i]
                if (item.bitmap == null && !item.bitmapAttempted) {
                    buildItemBitmapWithinBudget(item)
                }
            }
        }

        // 绘制降采样要跟着实测帧间隔走，不能只信 relayout 时读到的刷新率：起播后系统可能按内容
        // 帧率把面板从 120Hz 切到 60Hz（也可能被系统自动切），而 relayout 不会因此重跑。若仍用
        // 旧的 skip=2，60Hz 下就变成每两帧画一次，弹幕掉到 30fps 绘制，看着一顿一顿。
        // 每帧按 frameDtAvgMs 反推出“约 60fps 绘制”的 skip，刷新率怎么变都不会掉帧感。
        if (playing && frameDtAvgMs > 0.0) {
            paintFrameSkip = round(16.6667 / frameDtAvgMs).toInt().coerceAtLeast(1)
        }

        // 弹幕在飞就置脏；真正画不画由下面的 VSync 帧数降采样决定。
        if (playing && active.isNotEmpty()) dirty = true

        // step 本身就跑在 Choreographer 回调里，天然一帧一次；
        // 高刷屏隔帧绘制（帧数取模，间隔恒定），既省电又不抖。
        frameTicks++
        // 低帧率环境下不能再降采样绘制，否则「本来就只有 24/30 帧 + 每两帧才画一次」会让弹幕像幻灯片。
        val drawThisFrame = lowFps || paintFrameSkip <= 1 || frameTicks % paintFrameSkip == 0L
        if (dirty && drawThisFrame) {
            dirty = false
            invalidate()
        }
    }

    internal fun DanmakuView.emit(comment: Danmaku, position: Double) {
        if (pxPerMs <= 0f) return
        if (blocked(comment.text)) return
        val text = DanmakuEmoji.display(comment.text)
        val (runs, textWidth) = buildRuns(comment.text)
        val badge = DanmakuBadge.label(comment.diggCount)
        val badgeLayout = badge?.let(::badgeMetrics)
        val totalWidth = textWidth + badgeTotalWidth(badgeLayout)
        val widthF = width.toFloat()
        for (offset in 0 until tracks) {
            val track = (nextTrack + offset) % tracks
            var rightmost: Active? = null
            var rightmostX = Float.NEGATIVE_INFINITY
            for (i in 0 until active.size) {
                val candidate = active[i]
                if (candidate.track == track) {
                    val cx = x(candidate, position)
                    if (cx > rightmostX) {
                        rightmostX = cx
                        rightmost = candidate
                    }
                }
            }
            if (rightmost == null || rightmostX + rightmost.width < widthF - gapPx) {
                // Anchor entering comments smoothly at the current render clock (clamped close to offset)
                // so a slight polling delay never makes a comment pop in mid-screen.
                val anchor = if (abs(position - comment.offsetMs.toDouble()) <= 120.0) {
                    comment.offsetMs.toDouble()
                } else {
                    position
                }
                val item = Active(
                    danmaku = comment,
                    text = text,
                    runs = runs,
                    textWidth = textWidth,
                    width = totalWidth,
                    badge = badge,
                    badgeLayout = badgeLayout,
                    track = track,
                    anchorMs = anchor,
                )
                active.add(item)
                buildItemBitmapWithinBudget(item)
                nextTrack = (track + 1) % tracks
                return
            }
        }
    }

    internal fun DanmakuView.drawItemDirect(canvas: Canvas, item: Active, x: Float, y: Float) {
        val metrics = paint.fontMetrics
        val centerOffset = (metrics.ascent + metrics.descent) / 2f
        val iconSize = emojiIconSize()
        val iconPad = emojiIconPad()
        val stroked = effect == DanmakuPrefs.EFFECT_STROKE
        if (item.runs.size == 1 && item.runs[0] is Run.Text) {
            val run = item.runs[0] as Run.Text
            if (stroked) drawOutline(canvas, run, x, y)
            canvas.drawText(run.text, x, y, paint)
        } else {
            var cursorX = x
            val iconTop = y + centerOffset - iconSize / 2f
            for (j in 0 until item.runs.size) {
                val run = item.runs[j]
                when (run) {
                    is Run.Text -> {
                        if (stroked) drawOutline(canvas, run, cursorX, y)
                        canvas.drawText(run.text, cursorX, y, paint)
                    }
                    is Run.Icon -> {
                        val bmp = emojiPack.bitmap(run.imageName)
                        if (bmp != null) {
                            emojiDstRect.set(
                                cursorX + iconPad,
                                iconTop,
                                cursorX + iconPad + iconSize,
                                iconTop + iconSize,
                            )
                            canvas.drawBitmap(bmp, null, emojiDstRect, emojiBitmapPaint)
                        } else {
                            canvas.drawText(run.fallback, cursorX, y, paint)
                        }
                    }
                }
                cursorX += run.width
            }
        }
        val badge = item.badge
        val badgeLayout = item.badgeLayout
        if (badge != null && badgeLayout != null) {
            drawBadge(canvas, badge, badgeLayout, x + item.textWidth + badgeDim(BADGE_GAP), y)
        }
    }

    /** 高赞弹幕的点赞数：白色描边圆角框内放大拇指与小一号数字，框内透明。 */
    internal fun DanmakuView.drawBadge(canvas: Canvas, badge: String, layout: BadgeMetrics, x: Float, baseline: Float) {
        val lineMetrics = paint.fontMetrics
        val centerY = baseline + (lineMetrics.ascent + lineMetrics.descent) / 2f
        val rect = badgeRect
        rect.set(x, centerY - layout.height / 2f, x + layout.width, centerY + layout.height / 2f)
        val corner = minOf(badgeDim(BADGE_CORNER), layout.height / 2f)
        val stroked = effect == DanmakuPrefs.EFFECT_STROKE
        val shadowed = effect == DanmakuPrefs.EFFECT_SHADOW

        if (stroked || shadowed) canvas.drawRoundRect(rect, corner, corner, badgeShadePaint)
        canvas.drawRoundRect(rect, corner, corner, badgeBorderPaint)

        val iconLeft = x + badgeDim(BADGE_H_PAD)
        val iconTop = centerY - layout.iconSize / 2f
        ensureLikePathScale(layout.iconSize)
        if (stroked || shadowed) drawLikePath(canvas, iconLeft, iconTop, likeStrokePaint)
        drawLikePath(canvas, iconLeft, iconTop, likeFillPaint)

        val textMetrics = badgeTextPaint.fontMetrics
        val textBaseline = centerY - (textMetrics.ascent + textMetrics.descent) / 2f
        val textLeft = iconLeft + layout.iconSize + badgeDim(BADGE_ICON_GAP)
        if (stroked) canvas.drawText(badge, textLeft, textBaseline, badgeOutlinePaint)
        canvas.drawText(badge, textLeft, textBaseline, badgeTextPaint)
    }

    internal fun DanmakuView.drawLikePath(canvas: Canvas, left: Float, top: Float, paint: Paint) {
        if (likePath == null) return
        canvas.save()
        canvas.translate(left, top)
        canvas.drawPath(likeScaledPath, paint)
        canvas.restore()
    }

    internal fun DanmakuView.badgeTotalWidth(layout: BadgeMetrics?): Float =
        if (layout == null) 0f else badgeDim(BADGE_GAP) + layout.width

    internal fun DanmakuView.drawOutline(canvas: Canvas, run: Run.Text, x: Float, y: Float) {
        val spans = run.outlineSpans
        for (i in 0 until spans.size) {
            val span = spans[i]
            canvas.drawText(run.text, span.start, span.end, x + span.offsetX, y, outlinePaint)
        }
    }
