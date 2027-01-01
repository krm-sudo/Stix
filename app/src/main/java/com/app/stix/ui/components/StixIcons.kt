package com.app.stix.ui.components

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/**
 * Custom soft-rounded geometric vector icon set for Stix (24x24 viewport, 1.9dp stroke).
 * Replaces rigid stock Material icons with a cohesive expressive studio identity.
 */
object StixIcons {
    private val ink = SolidColor(Color.Black)

    val GridAll: ImageVector by lazy {
        ImageVector.Builder("StixGridAll", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5.5f, 3.5f); lineTo(8.5f, 3.5f); quadTo(10.5f, 3.5f, 10.5f, 5.5f)
                lineTo(10.5f, 8.5f); quadTo(10.5f, 10.5f, 8.5f, 10.5f)
                lineTo(5.5f, 10.5f); quadTo(3.5f, 10.5f, 3.5f, 8.5f)
                lineTo(3.5f, 5.5f); quadTo(3.5f, 3.5f, 5.5f, 3.5f); close()
                moveTo(15.5f, 3.5f); lineTo(18.5f, 3.5f); quadTo(20.5f, 3.5f, 20.5f, 5.5f)
                lineTo(20.5f, 8.5f); quadTo(20.5f, 10.5f, 18.5f, 10.5f)
                lineTo(15.5f, 10.5f); quadTo(13.5f, 10.5f, 13.5f, 8.5f)
                lineTo(13.5f, 5.5f); quadTo(13.5f, 3.5f, 15.5f, 3.5f); close()
                moveTo(5.5f, 13.5f); lineTo(8.5f, 13.5f); quadTo(10.5f, 13.5f, 10.5f, 15.5f)
                lineTo(10.5f, 18.5f); quadTo(10.5f, 20.5f, 8.5f, 20.5f)
                lineTo(5.5f, 20.5f); quadTo(3.5f, 20.5f, 3.5f, 18.5f)
                lineTo(3.5f, 15.5f); quadTo(3.5f, 13.5f, 5.5f, 13.5f); close()
                moveTo(15.5f, 13.5f); lineTo(18.5f, 13.5f); quadTo(20.5f, 13.5f, 20.5f, 15.5f)
                lineTo(20.5f, 18.5f); quadTo(20.5f, 20.5f, 18.5f, 20.5f)
                lineTo(15.5f, 20.5f); quadTo(13.5f, 20.5f, 13.5f, 18.5f)
                lineTo(13.5f, 15.5f); quadTo(13.5f, 13.5f, 15.5f, 13.5f); close()
            }
        }.build()
    }

    val PhotoFrame: ImageVector by lazy {
        ImageVector.Builder("StixPhotoFrame", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6.5f, 3.5f); lineTo(17.5f, 3.5f); quadTo(20.5f, 3.5f, 20.5f, 6.5f)
                lineTo(20.5f, 17.5f); quadTo(20.5f, 20.5f, 17.5f, 20.5f)
                lineTo(6.5f, 20.5f); quadTo(3.5f, 20.5f, 3.5f, 17.5f)
                lineTo(3.5f, 6.5f); quadTo(3.5f, 3.5f, 6.5f, 3.5f); close()
            }
            path(stroke = ink, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4.2f, 16.8f); lineTo(9.0f, 12.2f); quadTo(10.0f, 11.2f, 11.0f, 12.2f)
                lineTo(14.0f, 15.1f); lineTo(15.8f, 13.5f); quadTo(16.7f, 12.7f, 17.6f, 13.5f)
                lineTo(20.2f, 16.0f)
            }
            path(fill = ink) {
                moveTo(15.5f, 7.2f)
                arcTo(1.5f, 1.5f, 0f, true, true, 15.49f, 7.2f)
                close()
            }
        }.build()
    }

    val MotionPlay: ImageVector by lazy {
        ImageVector.Builder("StixMotionPlay", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6.5f, 3.5f); lineTo(17.5f, 3.5f); quadTo(20.5f, 3.5f, 20.5f, 6.5f)
                lineTo(20.5f, 17.5f); quadTo(20.5f, 20.5f, 17.5f, 20.5f)
                lineTo(6.5f, 20.5f); quadTo(3.5f, 20.5f, 3.5f, 17.5f)
                lineTo(3.5f, 6.5f); quadTo(3.5f, 3.5f, 6.5f, 3.5f); close()
            }
            path(fill = ink, pathFillType = PathFillType.NonZero) {
                moveTo(10.2f, 8.6f)
                lineTo(15.8f, 11.6f)
                quadTo(16.6f, 12.0f, 15.8f, 12.4f)
                lineTo(10.2f, 15.4f)
                quadTo(9.4f, 15.8f, 9.4f, 14.9f)
                lineTo(9.4f, 9.1f)
                quadTo(9.4f, 8.2f, 10.2f, 8.6f)
                close()
            }
        }.build()
    }

    val SoundWave: ImageVector by lazy {
        ImageVector.Builder("StixSoundWave", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round) {
                moveTo(4f, 10.2f); lineTo(4f, 13.8f)
                moveTo(8f, 7.2f); lineTo(8f, 16.8f)
                moveTo(12f, 4.5f); lineTo(12f, 19.5f)
                moveTo(16f, 7.8f); lineTo(16f, 16.2f)
                moveTo(20f, 10.2f); lineTo(20f, 13.8f)
            }
        }.build()
    }

    val PaletteSwatch: ImageVector by lazy {
        ImageVector.Builder("StixPaletteSwatch", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 1.85f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3.2f)
                curveTo(7.1f, 3.2f, 3.2f, 7.1f, 3.2f, 12f)
                curveTo(3.2f, 16.9f, 7.1f, 20.8f, 12f, 20.8f)
                curveTo(13.5f, 20.8f, 14.6f, 19.8f, 14.6f, 18.5f)
                curveTo(14.6f, 17.9f, 14.3f, 17.4f, 14.0f, 17.0f)
                curveTo(13.7f, 16.6f, 13.5f, 16.1f, 13.5f, 15.6f)
                curveTo(13.5f, 14.6f, 14.3f, 13.8f, 15.3f, 13.8f)
                lineTo(17.4f, 13.8f)
                curveTo(19.3f, 13.8f, 20.8f, 12.3f, 20.8f, 10.4f)
                curveTo(20.8f, 6.4f, 16.9f, 3.2f, 12f, 3.2f)
                close()
            }
            path(fill = ink) {
                moveTo(7.6f, 11.2f); arcTo(1.15f, 1.15f, 0f, true, true, 7.59f, 11.2f); close()
                moveTo(9.8f, 7.8f); arcTo(1.15f, 1.15f, 0f, true, true, 9.79f, 7.8f); close()
                moveTo(14.2f, 7.8f); arcTo(1.15f, 1.15f, 0f, true, true, 14.19f, 7.8f); close()
                moveTo(16.6f, 10.4f); arcTo(1.15f, 1.15f, 0f, true, true, 16.59f, 10.4f); close()
            }
        }.build()
    }

    val Plus: ImageVector by lazy {
        ImageVector.Builder("StixPlus", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 2.2f, strokeLineCap = StrokeCap.Round) {
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(5f, 12f); lineTo(19f, 12f)
            }
        }.build()
    }

    val Close: ImageVector by lazy {
        ImageVector.Builder("StixClose", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round) {
                moveTo(6.5f, 6.5f); lineTo(17.5f, 17.5f)
                moveTo(17.5f, 6.5f); lineTo(6.5f, 17.5f)
            }
        }.build()
    }

    val Back: ImageVector by lazy {
        ImageVector.Builder("StixBack", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14.5f, 5.5f); lineTo(8f, 12f); lineTo(14.5f, 18.5f)
            }
        }.build()
    }

    val ChevronRight: ImageVector by lazy {
        ImageVector.Builder("StixChevronRight", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 2.1f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9.5f, 6.5f); lineTo(15f, 12f); lineTo(9.5f, 17.5f)
            }
        }.build()
    }

    val Check: ImageVector by lazy {
        ImageVector.Builder("StixCheck", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 2.3f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5.5f, 12.4f); lineTo(10.0f, 16.8f); lineTo(18.8f, 7.6f)
            }
        }.build()
    }

    val CheckCircle: ImageVector by lazy {
        ImageVector.Builder("StixCheckCircle", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3.2f)
                arcTo(8.8f, 8.8f, 0f, true, true, 11.99f, 3.2f)
                close()
                moveTo(8.4f, 12.2f); lineTo(10.9f, 14.7f); lineTo(15.8f, 9.6f)
            }
        }.build()
    }

    val EditPen: ImageVector by lazy {
        ImageVector.Builder("StixEditPen", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(14.8f, 5.2f); lineTo(18.8f, 9.2f)
                moveTo(5f, 19f); lineTo(6.2f, 14.4f); lineTo(15.7f, 4.9f)
                quadTo(17.0f, 3.6f, 18.3f, 4.9f); lineTo(19.1f, 5.7f)
                quadTo(20.4f, 7.0f, 19.1f, 8.3f); lineTo(9.6f, 17.8f); close()
            }
        }.build()
    }

    val Trash: ImageVector by lazy {
        ImageVector.Builder("StixTrash", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(4.5f, 6.8f); lineTo(19.5f, 6.8f)
                moveTo(9.2f, 6.8f); lineTo(9.8f, 4.5f); quadTo(10.1f, 3.8f, 10.9f, 3.8f)
                lineTo(13.1f, 3.8f); quadTo(13.9f, 3.8f, 14.2f, 4.5f); lineTo(14.8f, 6.8f)
                moveTo(6.5f, 6.8f); lineTo(7.4f, 18.3f); quadTo(7.6f, 20.2f, 9.5f, 20.2f)
                lineTo(14.5f, 20.2f); quadTo(16.4f, 20.2f, 16.6f, 18.3f); lineTo(17.5f, 6.8f)
                moveTo(10.2f, 11.2f); lineTo(10.2f, 16.2f)
                moveTo(13.8f, 11.2f); lineTo(13.8f, 16.2f)
            }
        }.build()
    }

    val CropFrame: ImageVector by lazy {
        ImageVector.Builder("StixCropFrame", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(7f, 3.5f); lineTo(7f, 15.2f); quadTo(7f, 17f, 8.8f, 17f); lineTo(20.5f, 17f)
                moveTo(3.5f, 7f); lineTo(15.2f, 7f); quadTo(17f, 7f, 17f, 8.8f); lineTo(17f, 20.5f)
            }
        }.build()
    }

    val TypeText: ImageVector by lazy {
        ImageVector.Builder("StixTypeText", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 2.0f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(5f, 6.5f); lineTo(5f, 5f); lineTo(19f, 5f); lineTo(19f, 6.5f)
                moveTo(12f, 5f); lineTo(12f, 19f)
                moveTo(9f, 19f); lineTo(15f, 19f)
            }
        }.build()
    }

    val Mic: ImageVector by lazy {
        ImageVector.Builder("StixMic", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(12f, 3.5f)
                quadTo(15f, 3.5f, 15f, 6.5f); lineTo(15f, 11.2f)
                quadTo(15f, 14.2f, 12f, 14.2f)
                quadTo(9f, 14.2f, 9f, 11.2f); lineTo(9f, 6.5f)
                quadTo(9f, 3.5f, 12f, 3.5f); close()
                moveTo(6f, 11.2f)
                curveTo(6f, 14.8f, 8.6f, 17.4f, 12f, 17.4f)
                curveTo(15.4f, 17.4f, 18f, 14.8f, 18f, 11.2f)
                moveTo(12f, 17.4f); lineTo(12f, 20.5f)
                moveTo(9.2f, 20.5f); lineTo(14.8f, 20.5f)
            }
        }.build()
    }

    val MusicFile: ImageVector by lazy {
        ImageVector.Builder("StixMusicFile", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(9.5f, 16.8f); lineTo(9.5f, 6.8f); lineTo(18.5f, 4.8f); lineTo(18.5f, 14.8f)
                moveTo(9.5f, 10.2f); lineTo(18.5f, 8.2f)
                moveTo(7.3f, 14.8f); arcTo(2.2f, 2.2f, 0f, true, true, 7.29f, 14.8f); close()
                moveTo(16.3f, 12.8f); arcTo(2.2f, 2.2f, 0f, true, true, 16.29f, 12.8f); close()
            }
        }.build()
    }

    val Play: ImageVector by lazy {
        ImageVector.Builder("StixPlay", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = ink) {
                moveTo(8.2f, 6.2f)
                lineTo(18.2f, 11.4f)
                quadTo(19.2f, 12f, 18.2f, 12.6f)
                lineTo(8.2f, 17.8f)
                quadTo(7f, 18.4f, 7f, 17.1f)
                lineTo(7f, 6.9f)
                quadTo(7f, 5.6f, 8.2f, 6.2f)
                close()
            }
        }.build()
    }

    val Stop: ImageVector by lazy {
        ImageVector.Builder("StixStop", 24.dp, 24.dp, 24f, 24f).apply {
            path(fill = ink) {
                moveTo(7.8f, 6f); lineTo(16.2f, 6f); quadTo(18f, 6f, 18f, 7.8f)
                lineTo(18f, 16.2f); quadTo(18f, 18f, 16.2f, 18f)
                lineTo(7.8f, 18f); quadTo(6f, 18f, 6f, 16.2f)
                lineTo(6f, 7.8f); quadTo(6f, 6f, 7.8f, 6f); close()
            }
        }.build()
    }

    val FontImport: ImageVector by lazy {
        ImageVector.Builder("StixFontImport", 24.dp, 24.dp, 24f, 24f).apply {
            path(stroke = ink, strokeLineWidth = 1.9f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round) {
                moveTo(6.5f, 18.5f); lineTo(11.3f, 5.8f); quadTo(12f, 4.2f, 12.7f, 5.8f); lineTo(17.5f, 18.5f)
                moveTo(8.6f, 14f); lineTo(15.4f, 14f)
            }
        }.build()
    }
}
