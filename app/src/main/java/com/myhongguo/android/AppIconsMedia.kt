// SPDX-License-Identifier: GPL-3.0-only
package com.myhongguo.android

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathBuilder
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** 播放器/媒体/系统类图标，从 AppIcons 拆出以控制单文件体积。 */
internal object AppIconsMedia {

    val FormatListBulleted: ImageVector by lazy {
        icon("FormatListBulleted", autoMirror = true) {
            fillPath {
                circle(5.0f, 6.8f, 1.25f)
                circle(5.0f, 12f, 1.25f)
                circle(5.0f, 17.2f, 1.25f)
            }
            strokePath(width = 1.85f) {
                moveTo(9.0f, 6.8f); lineTo(19.4f, 6.8f)
                moveTo(9.0f, 12f); lineTo(19.4f, 12f)
                moveTo(9.0f, 17.2f); lineTo(19.4f, 17.2f)
            }
        }
    }

    val Bedtime: ImageVector by lazy {
        icon("Bedtime") {
            strokePath {
                moveTo(14.6f, 4.1f)
                arcTo(8.1f, 8.1f, 0f, true, false, 19.9f, 14.6f)
                arcTo(6.3f, 6.3f, 0f, false, true, 14.6f, 4.1f)
                close()
            }
        }
    }

    val Headphones: ImageVector by lazy {
        icon("Headphones") {
            strokePath {
                moveTo(4.2f, 13.8f)
                lineTo(4.2f, 12.0f)
                arcTo(7.8f, 7.8f, 0f, false, true, 19.8f, 12.0f)
                lineTo(19.8f, 13.8f)
                roundRect(3.6f, 12.8f, 7.8f, 19.4f, 2.0f)
                roundRect(16.2f, 12.8f, 20.4f, 19.4f, 2.0f)
            }
        }
    }

    val CalendarMonth: ImageVector by lazy {
        icon("CalendarMonth") {
            strokePath {
                roundRect(3.6f, 5.2f, 20.4f, 20.2f, 3.0f)
                moveTo(8.2f, 3.2f); lineTo(8.2f, 6.6f)
                moveTo(15.8f, 3.2f); lineTo(15.8f, 6.6f)
                moveTo(3.8f, 9.8f); lineTo(20.2f, 9.8f)
            }
            fillPath {
                circle(8.0f, 13.4f, 1.05f)
                circle(12.0f, 13.4f, 1.05f)
                circle(16.0f, 13.4f, 1.05f)
                circle(8.0f, 16.8f, 1.05f)
                circle(12.0f, 16.8f, 1.05f)
                circle(16.0f, 16.8f, 1.05f)
            }
        }
    }

    val Subtitles: ImageVector by lazy {
        icon("Subtitles") {
            strokePath {
                roundRect(3.0f, 5.0f, 21.0f, 19.0f, 3.0f)
                moveTo(6.4f, 12.0f); lineTo(11.4f, 12.0f)
                moveTo(14.2f, 12.0f); lineTo(17.6f, 12.0f)
                moveTo(6.4f, 15.2f); lineTo(9.8f, 15.2f)
                moveTo(12.6f, 15.2f); lineTo(17.6f, 15.2f)
            }
        }
    }

    val OpenInFull: ImageVector by lazy {
        icon("OpenInFull") {
            strokePath(width = 1.85f) {
                moveTo(13.8f, 4.6f); lineTo(19.4f, 4.6f); lineTo(19.4f, 10.2f)
                moveTo(19.2f, 4.8f); lineTo(13.8f, 10.2f)
                moveTo(10.2f, 19.4f); lineTo(4.6f, 19.4f); lineTo(4.6f, 13.8f)
                moveTo(4.8f, 19.2f); lineTo(10.2f, 13.8f)
            }
        }
    }

    val Repeat: ImageVector by lazy {
        icon("Repeat") {
            strokePath(width = 1.85f) {
                moveTo(5.0f, 10.6f)
                lineTo(5.0f, 9.2f)
                arcTo(2.6f, 2.6f, 0f, false, true, 7.6f, 6.6f)
                lineTo(18.6f, 6.6f)
                moveTo(15.8f, 4.0f); lineTo(18.8f, 6.6f); lineTo(15.8f, 9.2f)

                moveTo(19.0f, 13.4f)
                lineTo(19.0f, 14.8f)
                arcTo(2.6f, 2.6f, 0f, false, true, 16.4f, 17.4f)
                lineTo(5.4f, 17.4f)
                moveTo(8.2f, 14.8f); lineTo(5.2f, 17.4f); lineTo(8.2f, 20.0f)
            }
        }
    }

    val Delete: ImageVector by lazy {
        icon("Delete") {
            strokePath {
                moveTo(4.6f, 6.8f); lineTo(19.4f, 6.8f)
                moveTo(9.0f, 6.8f)
                lineTo(9.0f, 5.2f)
                arcTo(1.8f, 1.8f, 0f, false, true, 10.8f, 3.4f)
                lineTo(13.2f, 3.4f)
                arcTo(1.8f, 1.8f, 0f, false, true, 15.0f, 5.2f)
                lineTo(15.0f, 6.8f)

                moveTo(6.6f, 7.0f)
                lineTo(7.5f, 18.0f)
                arcTo(2.4f, 2.4f, 0f, false, false, 9.9f, 20.2f)
                lineTo(14.1f, 20.2f)
                arcTo(2.4f, 2.4f, 0f, false, false, 16.5f, 18.0f)
                lineTo(17.4f, 7.0f)

                moveTo(10.2f, 10.6f); lineTo(10.4f, 16.4f)
                moveTo(13.8f, 10.6f); lineTo(13.6f, 16.4f)
            }
        }
    }

    // ==================== 榜单、片单、云同步、账号与设置 ====================

    val Leaderboard: ImageVector by lazy {
        icon("Leaderboard") {
            strokePath {
                roundRect(3.2f, 10.8f, 8.2f, 19.6f, 1.8f)
                roundRect(9.5f, 4.6f, 14.5f, 19.6f, 1.8f)
                roundRect(15.8f, 13.2f, 20.8f, 19.6f, 1.8f)
            }
        }
    }

    val Bookmark: ImageVector by lazy {
        icon("Bookmark") {
            strokePath {
                moveTo(6.2f, 6.4f)
                arcTo(2.8f, 2.8f, 0f, false, true, 9.0f, 3.6f)
                lineTo(15.0f, 3.6f)
                arcTo(2.8f, 2.8f, 0f, false, true, 17.8f, 6.4f)
                lineTo(17.8f, 19.4f)
                quadTo(17.8f, 20.5f, 16.8f, 19.9f)
                lineTo(12.6f, 17.1f)
                quadTo(12.0f, 16.7f, 11.4f, 17.1f)
                lineTo(7.2f, 19.9f)
                quadTo(6.2f, 20.5f, 6.2f, 19.4f)
                close()
            }
        }
    }

    val Bookmarks: ImageVector by lazy {
        icon("Bookmarks") {
            strokePath {
                moveTo(5.2f, 8.2f)
                arcTo(2.5f, 2.5f, 0f, false, true, 7.7f, 5.7f)
                lineTo(13.3f, 5.7f)
                arcTo(2.5f, 2.5f, 0f, false, true, 15.8f, 8.2f)
                lineTo(15.8f, 19.6f)
                quadTo(15.8f, 20.5f, 15.0f, 20.0f)
                lineTo(11.0f, 17.4f)
                quadTo(10.5f, 17.1f, 10.0f, 17.4f)
                lineTo(6.0f, 20.0f)
                quadTo(5.2f, 20.5f, 5.2f, 19.6f)
                close()

                moveTo(8.8f, 3.4f)
                lineTo(16.2f, 3.4f)
                arcTo(2.5f, 2.5f, 0f, false, true, 18.7f, 5.9f)
                lineTo(18.7f, 16.8f)
            }
        }
    }

    val History: ImageVector by lazy {
        icon("History") {
            strokePath {
                moveTo(4.2f, 11.4f)
                arcTo(8.0f, 8.0f, 0f, true, true, 6.4f, 17.6f)
                moveTo(4.1f, 7.6f); lineTo(4.1f, 11.5f); lineTo(8.0f, 11.5f)
                moveTo(12.2f, 7.8f); lineTo(12.2f, 12.1f); lineTo(15.3f, 14.0f)
            }
        }
    }

    val Cloud: ImageVector by lazy {
        icon("Cloud") {
            strokePath { cloudOutline() }
        }
    }

    val CloudDone: ImageVector by lazy {
        icon("CloudDone") {
            strokePath {
                cloudOutline()
                moveTo(9.2f, 13.8f)
                lineTo(11.1f, 15.6f)
                lineTo(15.1f, 11.4f)
            }
        }
    }

    val CloudSync: ImageVector by lazy {
        icon("CloudSync") {
            strokePath {
                cloudOutline(yOffset = -1.2f)
                moveTo(9.3f, 18.6f)
                arcTo(3.0f, 3.0f, 0f, false, true, 14.4f, 17.4f)
                moveTo(14.7f, 19.2f)
                arcTo(3.0f, 3.0f, 0f, false, true, 9.6f, 20.4f)
            }
        }
    }

    val Settings: ImageVector by lazy {
        icon("Settings") {
            strokePath {
                circle(12f, 12f, 2.8f)
                val outer = 8.9f
                val inner = 6.7f
                val pts = ArrayList<Pair<Float, Float>>(24)
                for (i in 0 until 6) {
                    val base = i * 60.0 - 90.0
                    val angles = doubleArrayOf(base - 15.0, base - 9.0, base + 9.0, base + 15.0)
                    val radii = floatArrayOf(inner, outer, outer, inner)
                    for (k in 0..3) {
                        val rad = Math.toRadians(angles[k])
                        pts.add((12f + radii[k] * cos(rad).toFloat()) to (12f + radii[k] * sin(rad).toFloat()))
                    }
                }
                roundedPolygon(pts, cornerRadius = { 0.85f })
            }
        }
    }

    val Palette: ImageVector by lazy {
        icon("Palette") {
            strokePath {
                moveTo(12f, 3.4f)
                arcTo(8.6f, 8.6f, 0f, false, false, 3.4f, 12f)
                arcTo(8.6f, 8.6f, 0f, false, false, 12f, 20.6f)
                arcTo(2.0f, 2.0f, 0f, false, false, 14.0f, 18.6f)
                curveTo(14.0f, 18.0f, 13.7f, 17.5f, 13.5f, 17.1f)
                curveTo(13.2f, 16.5f, 13.6f, 15.6f, 14.4f, 15.6f)
                lineTo(16.4f, 15.6f)
                arcTo(4.2f, 4.2f, 0f, false, false, 20.6f, 11.4f)
                curveTo(20.6f, 6.8f, 16.8f, 3.4f, 12f, 3.4f)
                close()
            }
            fillPath {
                circle(8.1f, 11.5f, 1.25f)
                circle(10.6f, 7.8f, 1.25f)
                circle(15.2f, 8.4f, 1.25f)
                circle(16.7f, 12.1f, 1.15f)
            }
        }
    }

    val ManageAccounts: ImageVector by lazy {
        icon("ManageAccounts") {
            strokePath {
                circle(9.8f, 7.8f, 3.3f)
                moveTo(3.8f, 19.2f)
                curveTo(3.8f, 15.8f, 6.5f, 13.9f, 9.8f, 13.9f)
                curveTo(10.8f, 13.9f, 11.7f, 14.1f, 12.5f, 14.5f)
                circle(17.1f, 16.7f, 2.5f)
                moveTo(17.1f, 13.1f); lineTo(17.1f, 14.1f)
                moveTo(17.1f, 19.3f); lineTo(17.1f, 20.3f)
                moveTo(13.5f, 16.7f); lineTo(14.5f, 16.7f)
                moveTo(19.7f, 16.7f); lineTo(20.7f, 16.7f)
            }
        }
    }

    val Storage: ImageVector by lazy {
        icon("Storage") {
            strokePath {
                roundRect(3.4f, 4.6f, 20.6f, 10.6f, 2.8f)
                roundRect(3.4f, 13.4f, 20.6f, 19.4f, 2.8f)
            }
            fillPath {
                circle(7.2f, 7.6f, 1.15f)
                circle(7.2f, 16.4f, 1.15f)
            }
        }
    }

    val SystemUpdate: ImageVector by lazy {
        icon("SystemUpdate") {
            strokePath {
                roundRect(5.8f, 2.8f, 18.2f, 21.2f, 3.0f)
                moveTo(12f, 8.0f); lineTo(12f, 15.6f)
                moveTo(9.0f, 12.8f); lineTo(12f, 15.8f); lineTo(15.0f, 12.8f)
            }
        }
    }

    val Download: ImageVector by lazy {
        icon("Download") {
            strokePath {
                moveTo(12f, 4.2f); lineTo(12f, 14.6f)
                moveTo(8.3f, 11.1f); lineTo(12f, 14.8f); lineTo(15.7f, 11.1f)
                moveTo(4.8f, 16.4f); lineTo(4.8f, 18.0f)
                arcTo(2.0f, 2.0f, 0f, false, false, 6.8f, 20.0f)
                lineTo(17.2f, 20.0f)
                arcTo(2.0f, 2.0f, 0f, false, false, 19.2f, 18.0f)
                lineTo(19.2f, 16.4f)
            }
        }
    }

    val DownloadDone: ImageVector by lazy {
        icon("DownloadDone") {
            strokePath {
                moveTo(5.6f, 11.4f); lineTo(9.8f, 15.4f); lineTo(18.4f, 6.8f)
                moveTo(5.0f, 19.2f); lineTo(19.0f, 19.2f)
            }
        }
    }

    val Folder: ImageVector by lazy {
        icon("Folder") {
            strokePath {
                moveTo(3.4f, 7.8f)
                arcTo(2.0f, 2.0f, 0f, false, true, 5.4f, 5.8f)
                lineTo(9.4f, 5.8f)
                lineTo(11.3f, 8.0f)
                lineTo(18.6f, 8.0f)
                arcTo(2.0f, 2.0f, 0f, false, true, 20.6f, 10.0f)
                lineTo(20.6f, 17.2f)
                arcTo(2.0f, 2.0f, 0f, false, true, 18.6f, 19.2f)
                lineTo(5.4f, 19.2f)
                arcTo(2.0f, 2.0f, 0f, false, true, 3.4f, 17.2f)
                close()
            }
        }
    }

    val Wifi: ImageVector by lazy {
        icon("Wifi") {
            strokePath {
                moveTo(3.4f, 9.6f)
                arcTo(12.2f, 12.2f, 0f, false, true, 20.6f, 9.6f)
                moveTo(6.6f, 13.0f)
                arcTo(7.8f, 7.8f, 0f, false, true, 17.4f, 13.0f)
                moveTo(9.8f, 16.3f)
                arcTo(3.2f, 3.2f, 0f, false, true, 14.2f, 16.3f)
            }
            fillPath { circle(12f, 19.1f, 1.35f) }
        }
    }

    val VerifiedUser: ImageVector by lazy {
        icon("VerifiedUser") {
            strokePath {
                moveTo(12f, 3.1f)
                curveTo(14.7f, 4.5f, 17.2f, 5.1f, 19.3f, 5.5f)
                quadTo(20.1f, 5.7f, 20.1f, 6.6f)
                lineTo(20.1f, 11.4f)
                curveTo(20.1f, 16.1f, 16.6f, 19.2f, 12.5f, 20.7f)
                quadTo(12f, 20.9f, 11.5f, 20.7f)
                curveTo(7.4f, 19.2f, 3.9f, 16.1f, 3.9f, 11.4f)
                lineTo(3.9f, 6.6f)
                quadTo(3.9f, 5.7f, 4.7f, 5.5f)
                curveTo(6.8f, 5.1f, 9.3f, 4.5f, 12f, 3.1f)
                close()

                moveTo(8.8f, 12.1f)
                lineTo(10.9f, 14.3f)
                quadTo(11.3f, 14.7f, 11.7f, 14.3f)
                lineTo(15.5f, 10.0f)
            }
        }
    }

    val ErrorOutline: ImageVector by lazy {
        icon("ErrorOutline") {
            strokePath {
                circle(12f, 12f, 8.9f)
                moveTo(12f, 7.8f); lineTo(12f, 13.0f)
            }
            fillPath { circle(12f, 16.1f, 1.15f) }
        }
    }

    val Fire: ImageVector by lazy {
        icon("Fire") {
            strokePath {
                moveTo(12.4f, 3.0f)
                curveTo(12.9f, 6.3f, 10.3f, 8.4f, 10.3f, 11.4f)
                curveTo(10.3f, 12.8f, 11.2f, 13.8f, 12.4f, 13.8f)
                curveTo(13.7f, 13.8f, 14.5f, 12.7f, 14.5f, 11.3f)
                curveTo(14.5f, 10.5f, 14.3f, 9.8f, 13.9f, 9.1f)
                curveTo(16.3f, 10.4f, 18.2f, 12.9f, 18.2f, 15.8f)
                arcTo(6.2f, 6.2f, 0f, false, true, 5.8f, 15.8f)
                curveTo(5.8f, 12.0f, 8.4f, 9.0f, 10.6f, 6.7f)
                curveTo(11.4f, 5.8f, 12.0f, 4.6f, 12.4f, 3.0f)
                close()
            }
        }
    }

    val Comment: ImageVector by lazy {
        icon("Comment") {
            strokePath {
                moveTo(6.5f, 4.4f)
                lineTo(17.5f, 4.4f)
                arcTo(2.9f, 2.9f, 0f, false, true, 20.4f, 7.3f)
                lineTo(20.4f, 13.5f)
                arcTo(2.9f, 2.9f, 0f, false, true, 17.5f, 16.4f)
                lineTo(11.6f, 16.4f)
                lineTo(7.4f, 19.6f)
                quadTo(6.6f, 20.2f, 6.6f, 19.2f)
                lineTo(6.6f, 16.4f)
                lineTo(6.5f, 16.4f)
                arcTo(2.9f, 2.9f, 0f, false, true, 3.6f, 13.5f)
                lineTo(3.6f, 7.3f)
                arcTo(2.9f, 2.9f, 0f, false, true, 6.5f, 4.4f)
                close()

                moveTo(8.3f, 9.3f); lineTo(15.7f, 9.3f)
                moveTo(8.3f, 12.4f); lineTo(13.1f, 12.4f)
            }
        }
    }

    val Logout: ImageVector by lazy {
        icon("Logout", autoMirror = true) {
            strokePath {
                moveTo(10.8f, 4.2f)
                lineTo(6.8f, 4.2f)
                arcTo(2.8f, 2.8f, 0f, false, false, 4.0f, 7.0f)
                lineTo(4.0f, 17.0f)
                arcTo(2.8f, 2.8f, 0f, false, false, 6.8f, 19.8f)
                lineTo(10.8f, 19.8f)

                moveTo(10.4f, 12f); lineTo(19.6f, 12f)
                moveTo(16.2f, 8.4f); lineTo(19.8f, 12f); lineTo(16.2f, 15.6f)
            }
        }
    }

    val PhoneAndroid: ImageVector by lazy {
        icon("PhoneAndroid") {
            strokePath {
                roundRect(6.2f, 2.8f, 17.8f, 21.2f, 3.0f)
                moveTo(10.2f, 18.0f); lineTo(13.8f, 18.0f)
            }
        }
    }

    val QrCode: ImageVector by lazy {
        icon("QrCode") {
            strokePath {
                roundRect(3.6f, 3.6f, 10.2f, 10.2f, 1.8f)
                roundRect(13.8f, 3.6f, 20.4f, 10.2f, 1.8f)
                roundRect(3.6f, 13.8f, 10.2f, 20.4f, 1.8f)
            }
            fillPath {
                circle(6.9f, 6.9f, 1.15f)
                circle(17.1f, 6.9f, 1.15f)
                circle(6.9f, 17.1f, 1.15f)
                roundRect(13.5f, 13.5f, 16.3f, 16.3f, 0.85f)
                roundRect(17.7f, 13.5f, 20.5f, 16.3f, 0.85f)
                roundRect(13.5f, 17.7f, 16.3f, 20.5f, 0.85f)
                roundRect(17.7f, 17.7f, 20.5f, 20.5f, 0.85f)
            }
        }
    }

    // ==================== 矢量构造辅助 ====================
}
