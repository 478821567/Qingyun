package com.myhongguo.android

import androidx.compose.ui.graphics.vector.ImageVector

/**
 * 通用操作与方向类图标：箭头、展开收起、增删、更多等。
 */
internal object AppIconsAction {
    val ChevronRight: ImageVector by lazy {
        icon("ChevronRight", autoMirror = true) {
            strokePath(width = 1.9f) {
                moveTo(9.4f, 6.4f)
                lineTo(14.3f, 11.3f)
                quadTo(15.0f, 12f, 14.3f, 12.7f)
                lineTo(9.4f, 17.6f)
            }
        }
    }

    val ChevronLeft: ImageVector by lazy {
        icon("ChevronLeft", autoMirror = true) {
            strokePath(width = 1.9f) {
                moveTo(14.6f, 6.4f)
                lineTo(9.7f, 11.3f)
                quadTo(9.0f, 12f, 9.7f, 12.7f)
                lineTo(14.6f, 17.6f)
            }
        }
    }

    val ExpandMore: ImageVector by lazy {
        icon("ExpandMore") {
            strokePath(width = 1.9f) {
                moveTo(6.4f, 9.4f)
                lineTo(11.3f, 14.3f)
                quadTo(12f, 15.0f, 12.7f, 14.3f)
                lineTo(17.6f, 9.4f)
            }
        }
    }

    val ExpandLess: ImageVector by lazy {
        icon("ExpandLess") {
            strokePath(width = 1.9f) {
                moveTo(6.4f, 14.6f)
                lineTo(11.3f, 9.7f)
                quadTo(12f, 9.0f, 12.7f, 9.7f)
                lineTo(17.6f, 14.6f)
            }
        }
    }

    val ArrowBack: ImageVector by lazy {
        icon("ArrowBack", autoMirror = true) {
            strokePath(width = 1.9f) {
                moveTo(19.0f, 12f)
                lineTo(5.6f, 12f)
                moveTo(11.0f, 6.5f)
                lineTo(6.1f, 11.4f)
                quadTo(5.4f, 12f, 6.1f, 12.6f)
                lineTo(11.0f, 17.5f)
            }
        }
    }

    val Close: ImageVector by lazy {
        icon("Close") {
            strokePath(width = 1.9f) {
                moveTo(6.6f, 6.6f); lineTo(17.4f, 17.4f)
                moveTo(17.4f, 6.6f); lineTo(6.6f, 17.4f)
            }
        }
    }

    val Check: ImageVector by lazy {
        icon("Check") {
            strokePath(width = 2.05f) {
                moveTo(5.2f, 12.5f)
                lineTo(9.4f, 16.7f)
                quadTo(10.0f, 17.3f, 10.6f, 16.7f)
                lineTo(18.8f, 7.6f)
            }
        }
    }

    val CheckCircle: ImageVector by lazy {
        icon("CheckCircle") {
            strokePath {
                circle(12f, 12f, 8.9f)
                moveTo(8.3f, 12.2f)
                lineTo(10.7f, 14.6f)
                quadTo(11.1f, 15.0f, 11.5f, 14.6f)
                lineTo(15.9f, 9.6f)
            }
        }
    }

    val Refresh: ImageVector by lazy {
        icon("Refresh") {
            strokePath(width = 1.85f) {
                moveTo(19.6f, 12.4f)
                arcTo(7.7f, 7.7f, 0f, true, true, 17.5f, 6.6f)
                lineTo(19.5f, 8.4f)
                moveTo(19.7f, 4.4f)
                lineTo(19.7f, 8.5f)
                lineTo(15.6f, 8.5f)
            }
        }
    }

    val Search: ImageVector by lazy {
        icon("Search") {
            strokePath(width = 1.85f) {
                circle(10.8f, 10.8f, 6.6f)
                moveTo(15.7f, 15.7f)
                lineTo(20.0f, 20.0f)
            }
        }
    }

    val Tune: ImageVector by lazy {
        icon("Tune") {
            strokePath {
                moveTo(3.8f, 6.6f); lineTo(7.0f, 6.6f)
                moveTo(11.6f, 6.6f); lineTo(20.2f, 6.6f)
                circle(9.3f, 6.6f, 2.2f)

                moveTo(3.8f, 12f); lineTo(12.6f, 12f)
                moveTo(17.2f, 12f); lineTo(20.2f, 12f)
                circle(14.9f, 12f, 2.2f)

                moveTo(3.8f, 17.4f); lineTo(8.2f, 17.4f)
                moveTo(12.8f, 17.4f); lineTo(20.2f, 17.4f)
                circle(10.5f, 17.4f, 2.2f)
            }
        }
    }

    val SwapVert: ImageVector by lazy {
        icon("SwapVert") {
            strokePath(width = 1.85f) {
                moveTo(8.4f, 18.6f); lineTo(8.4f, 5.6f)
                moveTo(5.2f, 8.8f); lineTo(8.4f, 5.6f); lineTo(11.6f, 8.8f)
                moveTo(15.6f, 5.4f); lineTo(15.6f, 18.4f)
                moveTo(12.4f, 15.2f); lineTo(15.6f, 18.4f); lineTo(18.8f, 15.2f)
            }
        }
    }

    val SwapHoriz: ImageVector by lazy {
        icon("SwapHoriz") {
            strokePath(width = 1.85f) {
                moveTo(5.4f, 8.4f); lineTo(18.4f, 8.4f)
                moveTo(15.2f, 5.2f); lineTo(18.4f, 8.4f); lineTo(15.2f, 11.6f)
                moveTo(18.6f, 15.6f); lineTo(5.6f, 15.6f)
                moveTo(8.8f, 12.4f); lineTo(5.6f, 15.6f); lineTo(8.8f, 18.8f)
            }
        }
    }

    val MoreVert: ImageVector by lazy {
        icon("MoreVert") {
            fillPath {
                circle(12f, 6.2f, 1.65f)
                circle(12f, 12f, 1.65f)
                circle(12f, 17.8f, 1.65f)
            }
        }
    }

    val MoreHoriz: ImageVector by lazy {
        icon("MoreHoriz") {
            fillPath {
                circle(6.2f, 12f, 1.65f)
                circle(12f, 12f, 1.65f)
                circle(17.8f, 12f, 1.65f)
            }
        }
    }

    val Add: ImageVector by lazy {
        icon("Add") {
            strokePath(width = 1.9f) {
                moveTo(12f, 5.8f); lineTo(12f, 18.2f)
                moveTo(5.8f, 12f); lineTo(18.2f, 12f)
            }
        }
    }

    val Remove: ImageVector by lazy {
        icon("Remove") {
            strokePath(width = 1.9f) {
                moveTo(5.8f, 12f); lineTo(18.2f, 12f)
            }
        }
    }
}
