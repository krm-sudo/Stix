package com.app.stix.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.app.stix.ui.theme.StixMono
import com.app.stix.ui.theme.StixSans

/**
 * 120fps GPU-layer tactile press physics (scale bounce without layout recomposition).
 */
fun Modifier.stixPressable(
    interactionSource: MutableInteractionSource,
    pressedScale: Float = 0.965f
): Modifier = composed {
    val pressed by interactionSource.collectIsPressedAsState()
    val scale by animateFloatAsState(
        targetValue = if (pressed) pressedScale else 1f,
        animationSpec = spring(dampingRatio = 0.65f, stiffness = Spring.StiffnessMedium),
        label = "press_scale"
    )
    this.graphicsLayer {
        scaleX = scale
        scaleY = scale
    }
}

/**
 * Material You themed Stix emblem: peeled sticker with 3 audio waveform bars.
 */
@Composable
fun StixBrandMark(size: Dp = 38.dp, modifier: Modifier = Modifier) {
    val primary = MaterialTheme.colorScheme.primary
    val foldColor = MaterialTheme.colorScheme.primaryContainer
    val barColor = MaterialTheme.colorScheme.onPrimary

    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = w * 0.26f
        val peel = w * 0.28f

        val body = Path().apply {
            moveTo(r, 0f)
            lineTo(w - r, 0f)
            quadraticTo(w, 0f, w, r)
            lineTo(w, h - peel)
            lineTo(w - peel, h)
            lineTo(r, h)
            quadraticTo(0f, h, 0f, h - r)
            lineTo(0f, r)
            quadraticTo(0f, 0f, r, 0f)
            close()
        }
        drawPath(body, primary)

        val fold = Path().apply {
            moveTo(w - peel, h)
            lineTo(w, h - peel)
            lineTo(w - peel + peel * 0.28f, h - peel)
            quadraticTo(w - peel, h - peel, w - peel, h - peel + peel * 0.28f)
            close()
        }
        drawPath(fold, foldColor)

        val barW = w * 0.105f
        val barR = CornerRadius(barW / 2f, barW / 2f)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val gap = w * 0.18f

        drawRoundRect(
            color = barColor,
            topLeft = Offset(cx - gap - barW / 2f, cy - h * 0.15f),
            size = Size(barW, h * 0.30f),
            cornerRadius = barR
        )
        drawRoundRect(
            color = barColor,
            topLeft = Offset(cx - barW / 2f, cy - h * 0.26f),
            size = Size(barW, h * 0.52f),
            cornerRadius = barR
        )
        drawRoundRect(
            color = barColor,
            topLeft = Offset(cx + gap - barW / 2f, cy - h * 0.15f),
            size = Size(barW, h * 0.30f),
            cornerRadius = barR
        )
    }
}

/**
 * Pixel-style 3-bar sound indicator pill for audio stickers.
 */
@Composable
fun SoundWavePill(
    isPlaying: Boolean = false,
    sizeLabel: String? = null,
    modifier: Modifier = Modifier
) {
    val bg by animateColorAsState(
        targetValue = if (isPlaying) {
            MaterialTheme.colorScheme.primary
        } else {
            MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.94f)
        },
        label = "sound_pill_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (isPlaying) {
            MaterialTheme.colorScheme.onPrimary
        } else {
            MaterialTheme.colorScheme.onPrimaryContainer
        },
        label = "sound_pill_fg"
    )
    val sideBarH by animateDpAsState(
        targetValue = if (isPlaying) 10.dp else 6.dp,
        animationSpec = spring(dampingRatio = 0.6f, stiffness = Spring.StiffnessMedium),
        label = "sound_bar_h"
    )

    Row(
        modifier = modifier
            .clip(CircleShape)
            .background(bg)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(width = 2.dp, height = sideBarH)
                .clip(CircleShape)
                .background(fg)
        )
        Box(
            Modifier
                .size(width = 2.dp, height = 11.dp)
                .clip(CircleShape)
                .background(fg)
        )
        Box(
            Modifier
                .size(width = 2.dp, height = sideBarH)
                .clip(CircleShape)
                .background(fg)
        )
        if (!sizeLabel.isNullOrBlank()) {
            Spacer(Modifier.width(3.dp))
            Text(
                text = sizeLabel,
                style = TextStyle(
                    fontFamily = StixMono,
                    fontSize = 9.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = fg,
                    fontFeatureSettings = "tnum"
                )
            )
        }
    }
}

/**
 * Material You tonal pill badge with custom font & optional mono numerals.
 */
@Composable
fun ExpressiveBadge(
    text: String,
    containerColor: Color = MaterialTheme.colorScheme.surfaceContainerHigh,
    contentColor: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    icon: ImageVector? = null,
    isMono: Boolean = false,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(28.dp)
            .clip(CircleShape)
            .background(containerColor)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(5.dp)
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = contentColor,
                modifier = Modifier.size(14.dp)
            )
        }
        Text(
            text = text,
            style = TextStyle(
                fontFamily = if (isMono) StixMono else StixSans,
                fontSize = 11.sp,
                fontWeight = FontWeight.SemiBold,
                color = contentColor,
                fontFeatureSettings = "tnum"
            )
        )
    }
}

/**
 * Google Pixel Material 3 Expressive shape-morphing chip (squircle unselected -> full pill selected)
 * with tactile press scale and crisp custom icons.
 */
@Composable
fun ExpressiveMorphChip(
    label: String,
    selected: Boolean,
    onClick: () -> Unit,
    selectedIcon: ImageVector? = null,
    unselectedIcon: ImageVector? = selectedIcon,
    modifier: Modifier = Modifier
) {
    val interaction = remember { MutableInteractionSource() }
    val corner by animateDpAsState(
        targetValue = if (selected) 24.dp else 14.dp,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = Spring.StiffnessMediumLow),
        label = "chip_corner"
    )
    val bg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerLow
        },
        label = "chip_bg"
    )
    val fg by animateColorAsState(
        targetValue = if (selected) {
            MaterialTheme.colorScheme.onPrimaryContainer
        } else {
            MaterialTheme.colorScheme.onSurfaceVariant
        },
        label = "chip_fg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) {
            Color.Transparent
        } else {
            MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.45f)
        },
        label = "chip_border"
    )
    val activeIcon = if (selected) selectedIcon else unselectedIcon
    val shape = RoundedCornerShape(corner)

    Row(
        modifier = modifier
            .stixPressable(interaction, pressedScale = 0.95f)
            .height(40.dp)
            .clip(shape)
            .background(bg)
            .border(1.dp, borderColor, shape)
            .clickable(interactionSource = interaction, indication = null, onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        if (activeIcon != null) {
            Icon(
                imageVector = activeIcon,
                contentDescription = null,
                tint = fg,
                modifier = Modifier.size(17.dp)
            )
            Spacer(Modifier.width(6.dp))
        }
        Text(
            text = label,
            style = TextStyle(
                fontFamily = StixSans,
                fontSize = 13.sp,
                fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                color = fg
            ),
            maxLines = 1
        )
    }
}

/**
 * Pixel-style live progress card while encoding stickers/audio.
 */
@Composable
fun SaveProgressCard(
    progress: Float,
    stageLabel: String,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(0.84f),
        shape = RoundedCornerShape(28.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        tonalElevation = 6.dp
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 22.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Menyimpan stiker",
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "${(progress.coerceIn(0f, 1f) * 100).toInt()}%",
                    style = TextStyle(
                        fontFamily = StixMono,
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Bold,
                        color = MaterialTheme.colorScheme.primary,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
            LinearProgressIndicator(
                progress = { progress.coerceIn(0.05f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(8.dp)
                    .clip(CircleShape),
                color = MaterialTheme.colorScheme.primary,
                trackColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                strokeCap = StrokeCap.Round
            )
            Text(
                text = stageLabel,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}
