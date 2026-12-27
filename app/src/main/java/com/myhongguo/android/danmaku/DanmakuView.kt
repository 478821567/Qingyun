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
import android.util.TypedValue
import android.view.Choreographer
import android.view.View
import androidx.core.graphics.PathParser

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
    val emojiPack: DanmakuEmojiPackStore = DanmakuEmojiPack.store,
) : View(context) {
    internal data class OutlineSpan(val start: Int, val end: Int, val offsetX: Float)

    internal sealed class Run {
        abstract val width: Float
        data class Text(
            val text: String,
            override val width: Float,
            val outlineSpans: List<OutlineSpan>,
        ) : Run()
        data class Icon(val imageName: String, val fallback: String, override val width: Float) : Run()
    }

    /** 一枚徽章的排版尺寸：测量（碰撞宽度）与绘制共用，避免两处各算一遍。 */
    internal class BadgeMetrics(val width: Float, val height: Float, val iconSize: Float)

    /**
     * [anchorMs] is when this comment crossed the right edge (Double for sub-millisecond
     * continuity across speed/size changes). [bitmap] holds the pre-rasterized text, outline/shadow,
     * inline emoji icons and optional like badge so [onDraw] blits a single texture per comment.
     */
    internal class Active(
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

    val active = ArrayList<Active>()
    var loader: DanmakuLoader? = null
        private set
    var positionProvider: () -> Long = { 0L }
    var playingProvider: () -> Boolean = { true }
    var speedProvider: () -> Float = { 1f }
    var needMore: (Long) -> Unit = {}
    var lastPumpAt = 0L
    var nextTrack = 0
    var lastEmit = -1L
    var renderPosMs = 0.0
    var renderPosInitialized = false
    var lastFrameNanos = 0L
    var bitmapsBuiltThisFrame = 0
    private var running = false
    var dirty = false

    /**
     * 实测帧间隔的指数平均（ms）。车机无界云空间、TV、虚拟化显示链路里，UI 层实际拿到的 VSync
     * 常常只有 24/30fps 甚至更低，这时“按真实时间推进”会让单帧横移跨十几个像素，肉眼就是一格
     * 一格地跳。低于 [LOW_FPS_FRAME_MS] 时切到低帧率策略：
     * 1) 单帧推进量限幅（宁可整体略慢，也不让某一帧跨得太远）；
     * 2) 放宽硬同步阈值，避免为了追上播放进度而突然整屏跳一下；
     * 3) 关掉位图双线性滤波，低帧率下滤波只会让字边缘发糊、发颤。
     */
    var frameDtAvgMs = 16.7
    var lowFps = false
    /** 上一次采到的播放器位置，只用于判断 seek（渲染时钟可能合法地落后播放器）。 */
    var lastPlayerSample = -1L

    /**
     * 重绘降采样：滚动弹幕 60fps 已足够顺滑，90/120Hz 屏幕上不需要每个 VSync 都重绘一层画布。
     * 关键是按“VSync 帧数”降采样（120Hz 屏每 2 帧画一次），而不是按 nanoTime 掐 16.7ms：
     * 时间戳掐点会和高刷屏的 VSync 相位错开，出现 16.7ms / 25ms 交替的间隔，看起来就是一抖一抖。
     * 位置推进仍按真实时间计算，限帧只影响“少画几帧”，不会漂移。
     */
    var paintFrameSkip = 1
    var frameTicks = 0L
    var pxPerMs = 0f
    var tracks = 1
    /** Height of one comment line in px; also the vertical pitch between tracks. */
    var lineHeight = 0f
    var laidOutWidth = -1
    var laidOutHeight = -1
    /**
     * 用户设定的那一块高度（px）。视图本身会多给半行左右的高度用来越界绘制，
     * 但算行数时只认这块带子，所以行距固定、最后一行可以稍微顶出去。
     */
    var bandHeightPx = 0f
    // Danmaku stay independent of the system font size: 18 here means 18dp, not 18sp, so a phone
    // with a huge reading font does not get two giant comments per screen.
    private val baseTextSize = TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, textSizeSp, resources.displayMetrics)
    private val baseCrossMs = crossMs
    var currentCrossMs = crossMs
    /** 播放倍速做量化平滑：云桌面/远端解码下 speed 会有千分位抖动，逐帧跟随会让位移忽快忽慢。 */
    var smoothedRate = 1.0
    /** Comments hitting a blocked word are dropped before track allocation. */
    var blocked: (String) -> Boolean = { false }
    /** 同轨前后间距，随「密度」档位变化。 */
    var gapPx = 24 * resources.displayMetrics.density
    /** 行距系数，随「密度」档位变化。 */
    var linePitch = 1.12f
    private var userAlpha = 255
    var effect = DanmakuPrefs.EFFECT_DEFAULT

    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = baseTextSize
    }
    /** Outline pass for 黑边; kept separate so the glyphs stay solid white. */
    val outlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        textSize = baseTextSize
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    /** 高赞弹幕点赞数：小一号的白字，与描边图标并排。 */
    val badgeTextPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        textSize = baseTextSize * BADGE_TEXT_SCALE
    }
    /** 点赞数外框：白色描边圆角矩形，内部完全透明（不填充）。 */
    val badgeBorderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.WHITE
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density
    }
    /** 黑边/阴影模式下垫在外框和图标后面的深色轮廓：与正文一致的一圈，而不是向下的浮雕。 */
    val badgeShadePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeWidth = resources.displayMetrics.density
    }
    /** 黑边模式下数字的描边 pass。 */
    val badgeOutlinePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
        textSize = baseTextSize * BADGE_TEXT_SCALE
    }
    /**
     * 徽章的所有尺寸都以正文字号为基准等比缩放：正文 18dp 时 1 个基准单位 = 1dp。
     * 边框 1、圆角 3、横向内边距 4、纵向 1.5、图标间距 2、与文字间隔 6、深色轮廓 0.5。
     */
    val likePath = PathParser.createPathFromPathData(
        "M9,21h9c0.83,0 1.54,-0.5 1.84,-1.22l3.02,-7.05c0.09,-0.23 0.14,-0.47 0.14,-0.73v-2c0,-1.1 " +
            "-0.9,-2 -2,-2h-6.31l0.95,-4.57 0.03,-0.32c0,-0.41 -0.17,-0.79 -0.44,-1.06L14.17,1 7.58,7.59" +
            "C7.22,7.95 7,8.45 7,9v10c0,1.1 0.9,2 2,2zM9,9l4.34,-4.34L12,10h9v2l-3,7H9V9zM1,9h4v12H1z",
    )
    val likeMatrix = Matrix()
    val likeScaledPath = Path()
    var likeScaledSize = -1f
    val likeFillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = Color.WHITE }
    /** 图标的深色轮廓：与正文黑边同款（描边一半在外，看起来才均匀）。 */
    val likeStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = Color.BLACK
        style = Paint.Style.STROKE
        strokeJoin = Paint.Join.ROUND
    }
    /** 绘制时复用，避免每帧每个徽章都新建矩形。 */
    val badgeRect = RectF()
    /** 官方 CDN 表情图画笔：线性过滤，不描边。 */
    val emojiBitmapPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    /** 绘制官方表情图时复用的目标矩形，避免每帧分配。 */
    val emojiDstRect = RectF()
    /** 预渲染弹幕位图绘制画笔：双线性滤波保证高刷亚像素横移丝滑，不透明度直控无需重绘位图。 */
    val bitmapDrawPaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)

    private val emojiPackListener: () -> Unit = {
        post {
            if (running && active.isNotEmpty()) {
                reseat(currentRenderPos(), remeasure = true)
                invalidate()
            }
        }
    }

    init {
        isFocusable = false
        visibility = GONE
        // 弹幕位图预算跟着设备内存走：低内存机直接减半，避免密集弹幕时反复 GC。
        DanmakuBudget.attach(context)
    }

    fun clearActive() {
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
    var frameTimeNanos = 0L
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
}
