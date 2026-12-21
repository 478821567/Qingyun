// SPDX-License-Identifier: GPL-3.0-only
// Ported from hongguoTV (HGPlayer) app/src/main/kotlin/com/hongguotv/nativeapp/DanmakuView.kt.
package com.myhongguo.android.danmaku

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.os.SystemClock
import android.util.TypedValue
import android.view.Choreographer
import android.view.View
import androidx.core.graphics.PathParser
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.round

/**
 * Lightweight rolling-comment overlay with a smooth VSync-driven render clock and per-item
 * bitmap caching. The render clock advances monotonically from [System.nanoTime] at the player's
 * playback speed and softly locks onto ExoPlayer's position, eliminating AudioTrack polling
 * jitter and skipped frames on 60/90/120Hz displays.
 */
@SuppressLint("ViewConstructor")
internal class DanmakuView(
    context: Context,
    textSizeSp: Float = 18f,
    crossMs: Long = 9_000L,
    private val emojiPack: DanmakuEmojiPackStore = DanmakuEmojiPack.store,
) : View(context) {
    private data class OutlineSpan(val start: Int, val end: Int, val offsetX: Float)

    private sealed class Run {
        abstract val width: Float
        data class Text(
            val text: String,
            override val width: Float,
            val outlineSpans: List<OutlineSpan>,
        ) : Run()
        data class Icon(val imageName: String, val fallback: String, override val width: Float) : Run()
    }

    /** 一枚徽章的排版尺寸：测量（碰撞宽度）与绘制共用，避免两处各算一遍。 */
    private class BadgeMetrics(val width: Float, val height: Float, val iconSize: Float)

    /**
     * [anchorMs] is when this comment crossed the right edge (Double for sub-millisecond
     * continuity across speed/size changes). [bitmap] holds the pre-rasterized text, outline/shadow,
     * inline emoji icons and optional like badge so [onDraw] blits a single texture per comment.
     */
    private class Active(
        val danmaku: Danmaku,
        val text: String,
        val runs: List<Run>,
        val textWidth: Float,
        val width: Float,
        val badge: String?,
        val badgeLayout: BadgeMetrics?,
        var track: Int,
        var anchorMs: Double,
        var bitmap: Bitmap? = null,
        var padLeft: Float = 0f,
        var padTop: Float = 0f,
        var bitmapAttempted: Boolean = false,
    ) {
        fun recycleBitmap() {
            val bmp = bitmap
            if (bmp != null) {
                bitmap = null
                if (!bmp.isRecycled) bmp.recycle()
            }
            bitmapAttempted = false
        }
    }

    private val active = ArrayList<Active>()
    var loader: DanmakuLoader? = null
        private set
    private var positionProvider: () -> Long = { 0L }
    private var playingProvider: () -> Boolean = { true }
    private var speedProvider: () -> Float = { 1f }
    private var needMore: (Long) -> Unit = {}
    private var lastPumpAt = 0L
    private var nextTrack = 0
    private var lastEmit = -1L
    private var renderPosMs = 0.0
    private var renderPosInitialized = false
    private var lastFrameNanos = 0L
    private var bitmapsBuiltThisFrame = 0
    private var running = false
    private var dirty = false

    /**
     * 实测帧间隔的指数平均（ms）。车机无界云空间、TV、虚拟化显示链路里，UI 层实际拿到的 VSync
     * 常常只有 24/30fps 甚至更低，这时“按真实时间推进”会让单帧横移跨十几个像素，肉眼就是一格
     * 一格地跳。低于 [LOW_FPS_FRAME_MS] 时切到低帧率策略：
     * 1) 单帧推进量限幅（宁可整体略慢，也不让某一帧跨得太远）；
     * 2) 放宽硬同步阈值，避免为了追上播放进度而突然整屏跳一下；
     * 3) 关掉位图双线性滤波，低帧率下滤波只会让字边缘发糊、发颤。
     */
    private var frameDtAvgMs = 16.7
    private var lowFps = false
    /** 上一次采到的播放器位置，只用于判断 seek（渲染时钟可能合法地落后播放器）。 */
    private var lastPlayerSample = -1L

    /**
     * 重绘降采样：滚动弹幕 60fps 已足够顺滑，90/120Hz 屏幕上不需要每个 VSync 都重绘一层画布。
     * 关键是按“VSync 帧数”降采样（120Hz 屏每 2 帧画一次），而不是按 nanoTime 掐 16.7ms：
     * 时间戳掐点会和高刷屏的 VSync 相位错开，出现 16.7ms / 25ms 交替的间隔，看起来就是一抖一抖。
     * 位置推进仍按真实时间计算，限帧只影响“少画几帧”，不会漂移。
     */
    private var paintFrameSkip = 1
    private var frameTicks = 0L
    private var pxPerMs = 0f
    private var tracks = 1
    /** Height of one comment line in px; also the vertical pitch between tracks. */
    private var lineHeight = 0f
    private var laidOutWidth = -1
    private var laidOutHeight = -1
    /**
     * 用户设定的那一块高度（px）。视图本身会多给半行左右的高度用来越界绘制，
     * 但算行数时只认这块带子，所以行距固定、最后一行可以稍微顶出去。
     */
    private var bandHeightPx = 0f
    // Danmaku stay independent of the system font size: 18 here means 18dp, not 18sp, so a phone
    // with a huge reading font does not get two giant comments per screen.
    private val baseTextSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, textSizeSp, resources.displayMetrics)
    private val baseCrossMs = crossMs
    private var currentCrossMs = crossMs
    /** 播放倍速做量化平滑：云桌面/远端解码下 speed 会有千分位抖动，逐帧跟随会让位移忽快忽慢。 */
    private var smoothedRate = 1.0
    /** Comments hitting a blocked word are dropped before track allocation. */
    private var blocked: (String) -> Boolean = { false }
    /** 同轨前后间距，随「密度」档位变化。 */
    private var gapPx = 24 * resources.displayMetrics.density
    /** 行距系数，随「密度」档位变化。 */
    private var linePitch = 1.12f
    private var userAlpha = 255
    private var effect = DanmakuPrefs.EFFECT_DEFAULT

    private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = baseTextSize
    }
    /** Outline pass for 黑边; kept separate so the glyphs stay solid white. */
    private val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = baseTextSize
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    /** 高赞弹幕点赞数：小一号的白字，与描边图标并排。 */
    private val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = baseTextSize * BADGE_TEXT_SCALE
    }
    /** 点赞数外框：白色描边圆角矩形，内部完全透明（不填充）。 */
    private val badgeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density
    }
    /** 黑边/阴影模式下垫在外框和图标后面的深色轮廓：与正文一致的一圈，而不是向下的浮雕。 */
    private val badgeShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density
    }
    /** 黑边模式下数字的描边 pass。 */
    private val badgeOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        textSize = baseTextSize * BADGE_TEXT_SCALE
    }
    /**
     * 徽章的所有尺寸都以正文字号为基准等比缩放：正文 18dp 时 1 个基准单位 = 1dp。
     * 边框 1、圆角 3、横向内边距 4、纵向 1.5、图标间距 2、与文字间隔 6、深色轮廓 0.5。
     */
    private fun badgeDim(units: Float) = paint.textSize * units / BASE_FONT_DP

    private fun badgeMetrics(badge: String): BadgeMetrics {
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
    private val likePath = PathParser.createPathFromPathData(
        "M9,21h9c0.83,0 1.54,-0.5 1.84,-1.22l3.02,-7.05c0.09,-0.23 0.14,-0.47 0.14,-0.73v-2c0,-1.1 " +
            "-0.9,-2 -2,-2h-6.31l0.95,-4.57 0.03,-0.32c0,-0.41 -0.17,-0.79 -0.44,-1.06L14.17,1 7.58,7.59" +
            "C7.22,7.95 7,8.45 7,9v10c0,1.1 0.9,2 2,2zM9,9l4.34,-4.34L12,10h9v2l-3,7H9V9zM1,9h4v12H1z",
    )
    private val likeMatrix = Matrix()
    private val likeScaledPath = Path()
    private var likeScaledSize = -1f
    private val likeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    /** 图标的深色轮廓：与正文黑边同款（描边一半在外，看起来才均匀）。 */
    private val likeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    /** 绘制时复用，避免每帧每个徽章都新建矩形。 */
    private val badgeRect = RectF()
    /** 官方 CDN 表情图画笔：线性过滤，不描边。 */
    private val emojiBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    /** 绘制官方表情图时复用的目标矩形，避免每帧分配。 */
    private val emojiDstRect = RectF()
    /** 预渲染弹幕位图绘制画笔：双线性滤波保证高刷亚像素横移丝滑，不透明度直控无需重绘位图。 */
    private val bitmapDrawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val emojiPackListener: () -> Unit = {
        post {
            if (running && active.isNotEmpty()) {
                reseat(currentRenderPos(), remeasure = true)
                invalidate()
            }
        }
    }

    private fun emojiIconSize(): Float = paint.textSize * EMOJI_ICON_SCALE
    private fun emojiIconPad(): Float = (paint.textSize * EMOJI_ICON_PAD).coerceAtLeast(1f)

    private fun ensureLikePathScale(size: Float) {
        if (likeScaledSize == size) return
        val path = likePath ?: return
        likeMatrix.setScale(size / 24f, size / 24f)
        likeScaledPath.set(path)
        likeScaledPath.transform(likeMatrix)
        likeScaledSize = size
    }

    private fun precomputeOutlineSpans(text: String): List<OutlineSpan> {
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
    private fun buildRuns(rawText: String): Pair<List<Run>, Float> {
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

    init {
        isFocusable = false
        visibility = GONE
    }

    private fun configureStylePaints(alpha: Int) {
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

    private fun buildItemBitmap(item: Active) {
        item.recycleBitmap()
        if (active.size > MAX_CACHED_BITMAPS) return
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
        if (bmpWidth <= 0 || bmpHeight <= 0 || bmpWidth > MAX_BITMAP_WIDTH || bmpHeight > MAX_BITMAP_HEIGHT) return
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

    private fun buildItemBitmapWithinBudget(item: Active) {
        if (item.bitmap != null || item.bitmapAttempted) return
        if (bitmapsBuiltThisFrame >= MAX_BITMAPS_PER_FRAME) return
        if (active.size > MAX_CACHED_BITMAPS) return
        buildItemBitmap(item)
        item.bitmapAttempted = true
        bitmapsBuiltThisFrame++
    }

    private fun rebuildAllBitmaps() {
        bitmapsBuiltThisFrame = 0
        for (i in 0 until active.size) {
            val item = active[i]
            item.recycleBitmap()
            buildItemBitmapWithinBudget(item)
        }
    }

    private fun clearActive() {
        for (i in 0 until active.size) active[i].recycleBitmap()
        active.clear()
    }

    /**
     * Applies the user's rendering preferences. Font, speed, opacity, effect and density updates
     * all keep flying comments smoothly anchored at their exact on-screen position.
     */
    fun applyPrefs(
        opacityPct: Int,
        font: Int,
        speed: Int,
        effect: Int,
        density: Int = DanmakuPrefs.DENSITY_DEFAULT,
    ) {
        val oldTextSize = paint.textSize
        val oldEffect = this.effect
        val oldCrossMs = currentCrossMs

        userAlpha = DanmakuPrefs.opacity(opacityPct) * 255 / 100
        bitmapDrawPaint.alpha = userAlpha
        paint.textSize = baseTextSize * DanmakuPrefs.fontScale(font)
        this.effect = DanmakuPrefs.effect(effect)

        outlinePaint.textSize = paint.textSize
        outlinePaint.strokeWidth = (paint.textSize / 14f).coerceAtLeast(1f)
        badgeTextPaint.textSize = paint.textSize * BADGE_TEXT_SCALE
        badgeOutlinePaint.textSize = badgeTextPaint.textSize
        badgeOutlinePaint.strokeWidth = (badgeTextPaint.textSize / 14f).coerceAtLeast(1f)
        badgeBorderPaint.strokeWidth = badgeDim(BADGE_STROKE)
        badgeShadePaint.strokeWidth = badgeDim(BADGE_STROKE + BADGE_RIM * 2)
        likeStrokePaint.strokeWidth = badgeDim(BADGE_RIM * 2)
        ensureLikePathScale(paint.textSize * BADGE_HEIGHT * BADGE_ICON_RATIO)
        configureStylePaints(255)

        val newCrossMs = (baseCrossMs * DanmakuPrefs.speedScale(speed)).toLong().coerceAtLeast(1)
        val newLinePitch = DanmakuPrefs.densityLinePitch(density)
        val newGapPx = DanmakuPrefs.densityGapDp(density) * resources.displayMetrics.density
        val sizeChanged = paint.textSize != oldTextSize
        val effectChanged = this.effect != oldEffect
        val speedChanged = newCrossMs != oldCrossMs
        val densityChanged = newLinePitch != linePitch || newGapPx != gapPx

        if (speedChanged && active.isNotEmpty() && width > 0 && oldCrossMs > 0) {
            val pos = currentRenderPos()
            val ratio = newCrossMs.toDouble() / oldCrossMs.toDouble()
            for (i in 0 until active.size) {
                val item = active[i]
                item.anchorMs = pos - (pos - item.anchorMs) * ratio
            }
        }
        currentCrossMs = newCrossMs
        linePitch = newLinePitch
        gapPx = newGapPx
        relayout()

        when {
            sizeChanged -> reseat(currentRenderPos(), remeasure = true)
            effectChanged -> rebuildAllBitmaps()
            densityChanged && active.isNotEmpty() -> reseat(currentRenderPos(), remeasure = false)
        }
        invalidate()
    }

    /** 重排屏上弹幕：可选按当前字号重新量宽度，然后按从右到左的顺序重新找轨道。 */
    private fun reseat(position: Double, remeasure: Boolean) {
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
    private fun resolvePaintFrameSkip(): Int {
        val hz = runCatching {
            val wm = context.getSystemService(Context.WINDOW_SERVICE) as android.view.WindowManager
            wm.defaultDisplay.refreshRate
        }.getOrDefault(60f)
        if (!hz.isFinite() || hz <= 0f) return 1
        return round(hz / 60f).toInt().coerceAtLeast(1)
    }

    private fun relayout() {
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
    fun setBandHeight(px: Float) {
        if (bandHeightPx == px) return
        bandHeightPx = px
        relayout()
        invalidate()
    }

    /**
     * [position] reports playback milliseconds; [isPlaying] freezes the smooth clock while paused
     * or buffering; [playbackSpeed] matches variable playback rates; [needMore] is raised on the
     * UI thread about once a second while playback advances.
     */
    fun bind(
        loader: DanmakuLoader,
        position: () -> Long,
        needMore: (Long) -> Unit = {},
        isPlaying: () -> Boolean = { true },
        playbackSpeed: () -> Float = { 1f },
    ) {
        unbind()
        this.loader = loader
        positionProvider = position
        playingProvider = isPlaying
        speedProvider = playbackSpeed
        this.needMore = needMore
        val start = position().coerceAtLeast(0L)
        lastEmit = start
        renderPosMs = start.toDouble()
        renderPosInitialized = true
        lastFrameNanos = 0L
        lastPlayerSample = -1L
        lastPumpAt = 0L
        running = true
        visibility = VISIBLE
        emojiPack.addListener(emojiPackListener)
        if (emojiPack === DanmakuEmojiPack.store) {
            DanmakuEmojiPack.prepareIfNeeded(context)
        } else {
            emojiPack.prepareAsync()
        }
        choreographer.postFrameCallback(frame)
    }

    /**
     * 立即唤醒帧循环，取消当前挂起的慢速 tick。慢速 tick 最长 1 秒才跑一次，播放状态或可见性
     * 一旦变化（点播放、切回前台、息屏亮屏），必须马上回到全速，否则弹幕会晚一秒才动起来。
     */
    fun kick() {
        if (!running) return
        choreographer.removeFrameCallback(frame)
        choreographer.postFrameCallback(frame)
    }

    override fun onWindowVisibilityChanged(visibility: Int) {
        super.onWindowVisibilityChanged(visibility)
        if (visibility == View.VISIBLE) kick()
    }

    fun setBlockedFilter(filter: (String) -> Boolean) {
        blocked = filter
        var removed = false
        for (i in active.size - 1 downTo 0) {
            if (blocked(active[i].text)) {
                active[i].recycleBitmap()
                active.removeAt(i)
                removed = true
            }
        }
        if (removed) {
            dirty = true
            invalidate()
        }
    }

    fun unbind() {
        running = false
        choreographer.removeFrameCallback(frame)
        emojiPack.removeListener(emojiPackListener)
        loader = null
        needMore = {}
        playingProvider = { true }
        speedProvider = { 1f }
        clearActive()
        lastEmit = -1L
        renderPosMs = 0.0
        renderPosInitialized = false
        lastFrameNanos = 0L
        visibility = GONE
    }

    override fun onDetachedFromWindow() {
        running = false
        choreographer.removeFrameCallback(frame)
        emojiPack.removeListener(emojiPackListener)
        clearActive()
        super.onDetachedFromWindow()
    }

    /** Playback jumped; comments on screen belong to the old position. */
    fun seekTo(positionMs: Long) {
        clearActive()
        val pos = positionMs.coerceAtLeast(0L)
        lastEmit = pos
        renderPosMs = pos.toDouble()
        renderPosInitialized = true
        lastFrameNanos = 0L
        dirty = true
        invalidate()
    }

    /**
     * Orientation change (or any resize) keeps the comments already on screen: each one resumes
     * at the same share of its crossing time in the new width, and is re-seated into a free track
     * for the new height. Only comments that would overlap every track are dropped.
     */
    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        val hasCarried = oldw > 0 && oldh > 0 && active.isNotEmpty()
        val position = if (hasCarried) currentRenderPos() else 0.0
        relayout()
        if (hasCarried) {
            reseat(position, remeasure = false)
        } else {
            clearActive()
        }
        invalidate()
    }

    /** Two comments collide on a track when their text boxes (plus a gap) intersect. */
    private fun overlaps(first: Active, second: Active, position: Double): Boolean {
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
    private var frameTimeNanos = 0L
    private val choreographer: Choreographer get() = Choreographer.getInstance()
    private val frame = object : Choreographer.FrameCallback {
        override fun doFrame(frameTimeNanos: Long) {
            this@DanmakuView.frameTimeNanos = frameTimeNanos
            if (!running) return
            step()
            val animated = playingProvider() && isShown && windowVisibility == View.VISIBLE
            if (animated) choreographer.postFrameCallback(this)
            else choreographer.postFrameCallbackDelayed(this, IDLE_TICK_MS)
        }
    }

    private fun currentRenderPos(): Double =
        if (renderPosInitialized) renderPosMs else positionProvider().coerceAtLeast(0L).toDouble()

    private fun x(item: Active, position: Double): Float =
        (width.toDouble() - (position - item.anchorMs) * pxPerMs.toDouble()).toFloat()

    private fun step() {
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
        if (bitmapsBuiltThisFrame < MAX_BITMAPS_PER_FRAME) {
            for (i in 0 until active.size) {
                if (bitmapsBuiltThisFrame >= MAX_BITMAPS_PER_FRAME) break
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

    private fun emit(comment: Danmaku, position: Double) {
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

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        if (active.isEmpty()) return
        val position = currentRenderPos()
        val widthF = width.toFloat()
        val baseline = -paint.fontMetrics.ascent
        var fallbackAlphaApplied = false
        for (i in 0 until active.size) {
            val item = active[i]
            val x = x(item, position)
            if (x > widthF || x + item.width < 0f) continue
            val y = item.track * lineHeight + baseline
            val bmp = item.bitmap
            if (bmp != null && !bmp.isRecycled) {
                canvas.drawBitmap(bmp, x - item.padLeft, y - item.padTop, bitmapDrawPaint)
            } else {
                if (!fallbackAlphaApplied) {
                    configureStylePaints(userAlpha)
                    fallbackAlphaApplied = true
                }
                drawItemDirect(canvas, item, x, y)
            }
        }
        if (fallbackAlphaApplied) {
            configureStylePaints(255)
        }
    }

    private fun drawItemDirect(canvas: Canvas, item: Active, x: Float, y: Float) {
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
    private fun drawBadge(canvas: Canvas, badge: String, layout: BadgeMetrics, x: Float, baseline: Float) {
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

    private fun drawLikePath(canvas: Canvas, left: Float, top: Float, paint: Paint) {
        if (likePath == null) return
        canvas.save()
        canvas.translate(left, top)
        canvas.drawPath(likeScaledPath, paint)
        canvas.restore()
    }

    private fun badgeTotalWidth(layout: BadgeMetrics?): Float =
        if (layout == null) 0f else badgeDim(BADGE_GAP) + layout.width

    private fun drawOutline(canvas: Canvas, run: Run.Text, x: Float, y: Float) {
        val spans = run.outlineSpans
        for (i in 0 until spans.size) {
            val span = spans[i]
            canvas.drawText(run.text, span.start, span.end, x + span.offsetX, y, outlinePaint)
        }
    }

    companion object {
        private const val EMOJI_ICON_SCALE = 1.15f
        private const val EMOJI_ICON_PAD = 0.06f
        private const val BASE_FONT_DP = 18f
        private const val BADGE_TEXT_SCALE = 0.82f
        private const val BADGE_HEIGHT = 0.9f
        private const val BADGE_ICON_RATIO = 0.82f
        private const val BADGE_STROKE = 1f
        private const val BADGE_RIM = 0.5f
        private const val BADGE_CORNER = 3f
        private const val BADGE_H_PAD = 4f
        private const val BADGE_ICON_GAP = 2f
        private const val BADGE_GAP = 6f
        private const val SEEK_TOLERANCE_MS = 250L
        private const val SEEK_FORWARD_MS = 1_000L
        private const val TRACK_ROUND_BIAS = 0.05f
        private const val MAX_FRAME_DT_NANOS = 50_000_000L

        /** 软同步增益：每帧只修正一小部分漂移，速度变化很轻，肉眼看不出来。 */
        private const val SOFT_SYNC_GAIN = 0.06
        /** 倍速变化超过该幅度才认为是用户真的切换倍速，否则沿用上一帧的值。 */
        private const val RATE_SMOOTH_THRESHOLD = 0.02
        /** 低帧率环境下偏差收敛更快，避免长期落后后一次性硬同步瞬移。 */
        private const val SOFT_SYNC_GAIN_LOW_FPS = 0.20
        /** 小于该偏差直接忽略：既不推进也不回拉，屏蔽播放器 position 的阶梯抖动。 */
        private const val SOFT_SYNC_DEADBAND_MS = 40.0
        private const val SOFT_SYNC_DEADBAND_MS_LOW_FPS = 90.0
        /** 单帧时长超过平均帧间隔的这个倍数才算异常帧，只有异常帧才做横移限幅。 */
        private const val ABNORMAL_FRAME_RATIO = 1.6
        private const val HARD_SYNC_DRIFT_MS = 280.0
        /** 平均帧间隔超过这个值（不到约 45fps）就切到低帧率策略；车机云空间/TV 常见 24-30fps。 */
        private const val LOW_FPS_FRAME_MS = 22.0
        /** 低帧率下放宽硬同步阈值，避免为了追回播放进度让整屏弹幕突然跳一下。 */
        private const val HARD_SYNC_DRIFT_MS_LOW_FPS = 2_500.0
        /** 单帧横移上限（占弹幕层宽度的比例）：30fps 以上摸不到，只在掉帧/低刷新率时兜底。 */
        private const val MAX_STEP_RATIO = 0.0045f
        private const val PAUSE_SYNC_THRESHOLD_MS = 60.0
        /**
         * 暂停/缓冲/不可见时只做位置同步的慢速 tick。这些状态下没有任何画面上要动的弹幕，
         * tick 只是用来发现“该恢复了”，1 秒足够，比原来 4Hz 少唤醒主线程 3 次/秒。
         * 恢复播放/重新可见时不会傻等这一拍：[kick] 会立刻把循环拉回全速。
         */
        private const val IDLE_TICK_MS = 1_000L
        private const val MAX_CACHED_BITMAPS = 48
        private const val MAX_BITMAPS_PER_FRAME = 2
        private const val MAX_BITMAP_WIDTH = 2048
        private const val MAX_BITMAP_HEIGHT = 256
    }
}
