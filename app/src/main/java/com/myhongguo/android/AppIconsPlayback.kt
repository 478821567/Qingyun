package com.myhongguo.android

import androidx.compose.ui.graphics.vector.ImageVector
import kotlin.math.cos
import kotlin.math.sin

/**
 * 播放器控制相关图标：播放/暂停/跳转/画中画/锁屏/亮度/音量等。
 */
internal object AppIconsPlayback {
    val Play: ImageVector by lazy {
        icon("Play") {
            strokePath {
                roundedPolygon(
                    listOf(7.2f to 5.2f, 18.8f to 12f, 7.2f to 18.8f),
                    cornerRadius = { 1.85f },
                )
            }
        }
    }

    val PlayFilled: ImageVector by lazy {
        icon("PlayFilled") {
            fillPath {
                roundedPolygon(
                    listOf(6.8f to 4.8f, 19.2f to 12f, 6.8f to 19.2f),
                    cornerRadius = { 2.0f },
                )
            }
        }
    }

    val PlayCircle: ImageVector by lazy {
        icon("PlayCircle") {
            strokePath { circle(12f, 12f, 8.9f) }
            fillPath {
                roundedPolygon(
                    listOf(10.0f to 8.6f, 16.0f to 12f, 10.0f to 15.4f),
                    cornerRadius = { 0.95f },
                )
            }
        }
    }

    val Pause: ImageVector by lazy {
        icon("Pause") {
            fillPath {
                roundRect(6.4f, 5.2f, 10.2f, 18.8f, 1.9f)
                roundRect(13.8f, 5.2f, 17.6f, 18.8f, 1.9f)
            }
        }
    }

    val SkipNext: ImageVector by lazy {
        icon("SkipNext") {
            fillPath {
                roundedPolygon(
                    listOf(5.6f to 6.0f, 14.8f to 12f, 5.6f to 18.0f),
                    cornerRadius = { 1.45f },
                )
                roundRect(16.1f, 6.0f, 18.5f, 18.0f, 1.2f)
            }
        }
    }

    val FastForward: ImageVector by lazy {
        icon("FastForward") {
            fillPath {
                roundedPolygon(
                    listOf(3.8f to 6.9f, 11.4f to 12f, 3.8f to 17.1f),
                    cornerRadius = { 1.15f },
                )
                roundedPolygon(
                    listOf(12.6f to 6.9f, 20.2f to 12f, 12.6f to 17.1f),
                    cornerRadius = { 1.15f },
                )
            }
        }
    }

    val PictureInPicture: ImageVector by lazy {
        icon("PictureInPicture") {
            strokePath { roundRect(2.8f, 4.7f, 21.2f, 19.3f, 3.1f) }
            fillPath { roundRect(11.6f, 11.5f, 18.6f, 16.7f, 1.55f) }
        }
    }

    val FullscreenExit: ImageVector by lazy {
        icon("FullscreenExit") {
            strokePath(width = 1.9f) {
                moveTo(4.2f, 9.2f); lineTo(7.4f, 9.2f); quadTo(9.2f, 9.2f, 9.2f, 7.4f); lineTo(9.2f, 4.2f)
                moveTo(19.8f, 9.2f); lineTo(16.6f, 9.2f); quadTo(14.8f, 9.2f, 14.8f, 7.4f); lineTo(14.8f, 4.2f)
                moveTo(4.2f, 14.8f); lineTo(7.4f, 14.8f); quadTo(9.2f, 14.8f, 9.2f, 16.6f); lineTo(9.2f, 19.8f)
                moveTo(19.8f, 14.8f); lineTo(16.6f, 14.8f); quadTo(14.8f, 14.8f, 14.8f, 16.6f); lineTo(14.8f, 19.8f)
            }
        }
    }

    val ScreenRotation: ImageVector by lazy {
        icon("ScreenRotation") {
            strokePath {
                roundedPolygon(
                    listOf(10.5f to 5.6f, 18.4f to 13.5f, 13.5f to 18.4f, 5.6f to 10.5f),
                    cornerRadius = { 1.6f },
                )
                moveTo(15.2f, 3.8f)
                arcTo(8.8f, 8.8f, 0f, false, true, 20.4f, 10.0f)
                moveTo(20.7f, 7.3f); lineTo(20.5f, 10.2f); lineTo(17.7f, 9.4f)
                moveTo(8.8f, 20.2f)
                arcTo(8.8f, 8.8f, 0f, false, true, 3.6f, 14.0f)
                moveTo(3.3f, 16.7f); lineTo(3.5f, 13.8f); lineTo(6.3f, 14.6f)
            }
        }
    }

    val Lock: ImageVector by lazy {
        icon("Lock") {
            strokePath {
                roundRect(5.2f, 10.6f, 18.8f, 20.2f, 3.0f)
                moveTo(8.2f, 10.6f)
                lineTo(8.2f, 7.8f)
                arcTo(3.8f, 3.8f, 0f, false, true, 15.8f, 7.8f)
                lineTo(15.8f, 10.6f)
            }
            fillPath { circle(12f, 15.4f, 1.35f) }
        }
    }

    val LockOpen: ImageVector by lazy {
        icon("LockOpen") {
            strokePath {
                roundRect(5.2f, 10.6f, 18.8f, 20.2f, 3.0f)
                moveTo(8.2f, 10.6f)
                lineTo(8.2f, 7.6f)
                arcTo(3.8f, 3.8f, 0f, false, true, 15.5f, 6.2f)
            }
            fillPath { circle(12f, 15.4f, 1.35f) }
        }
    }

    val Brightness: ImageVector by lazy {
        icon("Brightness") {
            strokePath {
                circle(12f, 12f, 4.1f)
                for (i in 0 until 8) {
                    val rad = Math.toRadians(i * 45.0)
                    val dx = cos(rad).toFloat()
                    val dy = sin(rad).toFloat()
                    moveTo(12f + dx * 6.9f, 12f + dy * 6.9f)
                    lineTo(12f + dx * 9.0f, 12f + dy * 9.0f)
                }
            }
        }
    }

    val VolumeUp: ImageVector by lazy {
        icon("VolumeUp") {
            strokePath {
                roundedPolygon(
                    listOf(
                        4.0f to 9.3f,
                        7.6f to 9.3f,
                        12.4f to 5.4f,
                        12.4f to 18.6f,
                        7.6f to 14.7f,
                        4.0f to 14.7f,
                    ),
                    cornerRadius = { 0.85f },
                )
                moveTo(15.6f, 9.2f)
                arcTo(4.0f, 4.0f, 0f, false, true, 15.6f, 14.8f)
                moveTo(18.2f, 6.7f)
                arcTo(7.3f, 7.3f, 0f, false, true, 18.2f, 17.3f)
            }
        }
    }

    val VolumeDown: ImageVector by lazy {
        icon("VolumeDown") {
            strokePath {
                roundedPolygon(
                    listOf(
                        4.0f to 9.3f,
                        7.6f to 9.3f,
                        12.4f to 5.4f,
                        12.4f to 18.6f,
                        7.6f to 14.7f,
                        4.0f to 14.7f,
                    ),
                    cornerRadius = { 0.85f },
                )
                moveTo(15.8f, 9.2f)
                arcTo(4.0f, 4.0f, 0f, false, true, 15.8f, 14.8f)
            }
        }
    }

    val VolumeOff: ImageVector by lazy {
        icon("VolumeOff") {
            strokePath {
                roundedPolygon(
                    listOf(
                        4.0f to 9.3f,
                        7.6f to 9.3f,
                        12.4f to 5.4f,
                        12.4f to 18.6f,
                        7.6f to 14.7f,
                        4.0f to 14.7f,
                    ),
                    cornerRadius = { 0.85f },
                )
                moveTo(15.7f, 9.4f); lineTo(20.1f, 14.6f)
                moveTo(20.1f, 9.4f); lineTo(15.7f, 14.6f)
            }
        }
    }

    val Bolt: ImageVector by lazy {
        icon("Bolt") {
            fillPath {
                roundedPolygon(
                    listOf(
                        13.6f to 2.6f,
                        5.8f to 13.0f,
                        11.3f to 13.0f,
                        10.2f to 21.4f,
                        18.2f to 10.9f,
                        12.7f to 10.9f,
                    ),
                    cornerRadius = { 0.7f },
                )
            }
        }
    }

    val Movie: ImageVector by lazy {
        icon("Movie") {
            strokePath {
                roundRect(3.2f, 4.8f, 20.8f, 19.2f, 3.1f)
                moveTo(3.4f, 9.5f); lineTo(20.6f, 9.5f)
                moveTo(8.4f, 5.0f); lineTo(6.8f, 9.4f)
                moveTo(13.2f, 5.0f); lineTo(11.6f, 9.4f)
                moveTo(18.0f, 5.0f); lineTo(16.4f, 9.4f)
            }
        }
    }

    // ==================== 方向与基础操作 ====================
}
