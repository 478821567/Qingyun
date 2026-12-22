package com.myhongguo.android

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 全应用统一的圆润矢量图标库（24×24 视框，圆头圆角描边 + 饱满圆角实心变体）。
 * 视觉语言对齐沉浸暗场右侧栏与 iOS SF Symbols 风格，供手机端与 TV 端共享。
 */
internal object AppIcons {
    internal const val VIEWPORT = 24f
    internal const val STROKE = 1.72f
    internal val InkBrush = SolidColor(Color.Black)

    // ==================== 导航与核心主图标 ====================

    val Home: ImageVector by lazy {
        icon("Home") {
            strokePath {
                roundedPolygon(
                    listOf(
                        12f to 3.3f,
                        20.2f to 9.8f,
                        20.2f to 19.8f,
                        3.8f to 19.8f,
                        3.8f to 9.8f,
                    ),
                    cornerRadius = { i -> if (i == 0) 2.2f else if (i == 1 || i == 4) 1.8f else 2.5f },
                )
            }
            strokePath {
                moveTo(9.4f, 19.8f)
                lineTo(9.4f, 15.2f)
                arcTo(2.6f, 2.6f, 0f, false, true, 14.6f, 15.2f)
                lineTo(14.6f, 19.8f)
            }
        }
    }

    val HomeFilled: ImageVector by lazy {
        icon("HomeFilled") {
            fillPath(evenOdd = true) {
                roundedPolygon(
                    listOf(
                        12f to 2.8f,
                        20.8f to 9.7f,
                        20.8f to 20.4f,
                        3.2f to 20.4f,
                        3.2f to 9.7f,
                    ),
                    cornerRadius = { i -> if (i == 0) 2.6f else if (i == 1 || i == 4) 2.0f else 3.0f },
                )
                roundRect(9.5f, 14.4f, 14.5f, 20.5f, 2.2f)
            }
        }
    }

    val LiveTv: ImageVector by lazy {
        icon("LiveTv") {
            strokePath {
                roundRect(3.2f, 7.2f, 20.8f, 19.8f, 3.3f)
                moveTo(8.5f, 3.6f)
                lineTo(12f, 7.1f)
                lineTo(15.5f, 3.6f)
            }
            fillPath {
                roundedPolygon(
                    listOf(10.2f to 10.8f, 15.3f to 13.5f, 10.2f to 16.2f),
                    cornerRadius = { 0.85f },
                )
            }
        }
    }

    val LiveTvFilled: ImageVector by lazy {
        icon("LiveTvFilled") {
            strokePath(width = 1.85f) {
                moveTo(8.5f, 3.6f)
                lineTo(12f, 7.0f)
                lineTo(15.5f, 3.6f)
            }
            fillPath(evenOdd = true) {
                roundRect(2.6f, 6.8f, 21.4f, 20.3f, 3.7f)
                roundedPolygon(
                    listOf(10.0f to 10.4f, 15.8f to 13.55f, 10.0f to 16.7f),
                    cornerRadius = { 0.9f },
                )
            }
        }
    }

    val Explore: ImageVector by lazy {
        icon("Explore") {
            strokePath { circle(12f, 12f, 8.9f) }
            strokePath {
                roundedPolygon(
                    listOf(15.6f to 8.4f, 13.7f to 13.7f, 8.4f to 15.6f, 10.3f to 10.3f),
                    cornerRadius = { 0.75f },
                )
            }
        }
    }

    val ExploreFilled: ImageVector by lazy {
        icon("ExploreFilled") {
            fillPath(evenOdd = true) {
                circle(12f, 12f, 9.5f)
                roundedPolygon(
                    listOf(16.0f to 8.0f, 13.9f to 13.9f, 8.0f to 16.0f, 10.1f to 10.1f),
                    cornerRadius = { 0.85f },
                )
            }
        }
    }

    val VideoLibrary: ImageVector by lazy {
        icon("VideoLibrary") {
            strokePath {
                roundRect(6.2f, 3.5f, 20.5f, 17.8f, 3.1f)
                moveTo(3.5f, 8.2f)
                lineTo(3.5f, 17.6f)
                arcTo(3.1f, 3.1f, 0f, false, false, 6.6f, 20.7f)
                lineTo(16.0f, 20.7f)
            }
            fillPath {
                roundedPolygon(
                    listOf(11.3f to 8.1f, 16.2f to 10.65f, 11.3f to 13.2f),
                    cornerRadius = { 0.8f },
                )
            }
        }
    }

    val VideoLibraryFilled: ImageVector by lazy {
        icon("VideoLibraryFilled") {
            strokePath(width = 1.85f) {
                moveTo(3.5f, 8.2f)
                lineTo(3.5f, 17.6f)
                arcTo(3.1f, 3.1f, 0f, false, false, 6.6f, 20.7f)
                lineTo(16.0f, 20.7f)
            }
            fillPath(evenOdd = true) {
                roundRect(5.8f, 3.1f, 20.9f, 18.2f, 3.4f)
                roundedPolygon(
                    listOf(11.1f to 7.8f, 16.6f to 10.65f, 11.1f to 13.5f),
                    cornerRadius = { 0.85f },
                )
            }
        }
    }

    val Star: ImageVector by lazy {
        icon("Star") {
            strokePath { roundedStar(cx = 12f, cy = 12.45f, outerR = 9.35f, innerR = 4.68f) }
        }
    }

    val StarFilled: ImageVector by lazy {
        icon("StarFilled") {
            fillPath { roundedStar(cx = 12f, cy = 12.45f, outerR = 9.85f, innerR = 4.95f) }
        }
    }

    val Person: ImageVector by lazy {
        icon("Person") {
            strokePath {
                circle(12f, 7.8f, 3.7f)
                moveTo(4.7f, 19.6f)
                curveTo(4.7f, 15.8f, 7.9f, 13.8f, 12f, 13.8f)
                curveTo(16.1f, 13.8f, 19.3f, 15.8f, 19.3f, 19.6f)
            }
        }
    }

    val PersonFilled: ImageVector by lazy {
        icon("PersonFilled") {
            fillPath {
                circle(12f, 7.6f, 4.1f)
                moveTo(4.4f, 19.1f)
                curveTo(4.4f, 15.4f, 7.8f, 13.5f, 12f, 13.5f)
                curveTo(16.2f, 13.5f, 19.6f, 15.4f, 19.6f, 19.1f)
                curveTo(19.6f, 20.1f, 18.8f, 20.8f, 17.7f, 20.8f)
                lineTo(6.3f, 20.8f)
                curveTo(5.2f, 20.8f, 4.4f, 20.1f, 4.4f, 19.1f)
                close()
            }
        }
    }

    val Grid: ImageVector by lazy {
        icon("Grid") {
            val pad = 3.5f
            val gap = 2.6f
            val cell = (VIEWPORT - pad * 2f - gap) / 2f
            val r = cell * 0.32f
            strokePath {
                for (row in 0..1) {
                    for (col in 0..1) {
                        val left = pad + col * (cell + gap)
                        val top = pad + row * (cell + gap)
                        roundRect(left, top, left + cell, top + cell, r)
                    }
                }
            }
        }
    }

    val Info: ImageVector by lazy {
        icon("Info") {
            strokePath {
                circle(12f, 12f, 8.85f)
                moveTo(12f, 11.65f)
                lineTo(12f, 16.1f)
            }
            fillPath { circle(12f, 8.45f, 1.12f) }
        }
    }

    // ==================== 播放与媒体控制 ====================

    // ==================== 播放控制图标（实现在 AppIconsPlayback） ====================

    val Play: ImageVector get() = AppIconsPlayback.Play
    val PlayFilled: ImageVector get() = AppIconsPlayback.PlayFilled
    val PlayCircle: ImageVector get() = AppIconsPlayback.PlayCircle
    val Pause: ImageVector get() = AppIconsPlayback.Pause
    val SkipNext: ImageVector get() = AppIconsPlayback.SkipNext
    val FastForward: ImageVector get() = AppIconsPlayback.FastForward
    val PictureInPicture: ImageVector get() = AppIconsPlayback.PictureInPicture
    val FullscreenExit: ImageVector get() = AppIconsPlayback.FullscreenExit
    val ScreenRotation: ImageVector get() = AppIconsPlayback.ScreenRotation
    val Lock: ImageVector get() = AppIconsPlayback.Lock
    val LockOpen: ImageVector get() = AppIconsPlayback.LockOpen
    val Brightness: ImageVector get() = AppIconsPlayback.Brightness
    val VolumeUp: ImageVector get() = AppIconsPlayback.VolumeUp
    val VolumeDown: ImageVector get() = AppIconsPlayback.VolumeDown
    val VolumeOff: ImageVector get() = AppIconsPlayback.VolumeOff
    val Bolt: ImageVector get() = AppIconsPlayback.Bolt
    val Movie: ImageVector get() = AppIconsPlayback.Movie

    // ==================== 操作与方向图标（实现在 AppIconsAction） ====================

    val ChevronRight: ImageVector get() = AppIconsAction.ChevronRight
    val ChevronLeft: ImageVector get() = AppIconsAction.ChevronLeft
    val ExpandMore: ImageVector get() = AppIconsAction.ExpandMore
    val ExpandLess: ImageVector get() = AppIconsAction.ExpandLess
    val ArrowBack: ImageVector get() = AppIconsAction.ArrowBack
    val Close: ImageVector get() = AppIconsAction.Close
    val Check: ImageVector get() = AppIconsAction.Check
    val CheckCircle: ImageVector get() = AppIconsAction.CheckCircle
    val Refresh: ImageVector get() = AppIconsAction.Refresh
    val Search: ImageVector get() = AppIconsAction.Search
    val Tune: ImageVector get() = AppIconsAction.Tune
    val SwapVert: ImageVector get() = AppIconsAction.SwapVert
    val SwapHoriz: ImageVector get() = AppIconsAction.SwapHoriz
    val MoreVert: ImageVector get() = AppIconsAction.MoreVert
    val MoreHoriz: ImageVector get() = AppIconsAction.MoreHoriz
    val Add: ImageVector get() = AppIconsAction.Add
    val Remove: ImageVector get() = AppIconsAction.Remove
}
