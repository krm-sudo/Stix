package com.app.stix.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.app.stix.ui.theme.StixColors

/**
 * Signature Stix emblem: peeled emerald sticker with 3 audio waveform bars.
 */
@Composable
fun StixBrandMark(size: Dp = 28.dp, modifier: Modifier = Modifier) {
    Canvas(modifier = modifier.size(size)) {
        val w = this.size.width
        val h = this.size.height
        val r = w * 0.22f
        val peel = w * 0.28f

        // Main sticker shape with cut bottom-right corner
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
        drawPath(body, StixColors.Accent)

        // Peeled corner fold
        val fold = Path().apply {
            moveTo(w - peel, h)
            lineTo(w, h - peel)
            lineTo(w - peel + peel * 0.28f, h - peel)
            quadraticTo(w - peel, h - peel, w - peel, h - peel + peel * 0.28f)
            close()
        }
        drawPath(fold, StixColors.AccentSoft)

        // 3 centered dark audio waveform bars
        val barW = w * 0.105f
        val barR = CornerRadius(barW / 2f, barW / 2f)
        val cx = w * 0.5f
        val cy = h * 0.5f
        val gap = w * 0.18f

        drawRoundRect(
            color = StixColors.OnAccent,
            topLeft = Offset(cx - gap - barW / 2f, cy - h * 0.15f),
            size = Size(barW, h * 0.30f),
            cornerRadius = barR
        )
        drawRoundRect(
            color = StixColors.OnAccent,
            topLeft = Offset(cx - barW / 2f, cy - h * 0.26f),
            size = Size(barW, h * 0.52f),
            cornerRadius = barR
        )
        drawRoundRect(
            color = StixColors.OnAccent,
            topLeft = Offset(cx + gap - barW / 2f, cy - h * 0.15f),
            size = Size(barW, h * 0.30f),
            cornerRadius = barR
        )
    }
}

/**
 * Quiet 3-bar sound indicator badge for audio stickers.
 */
@Composable
fun SoundWavePill(modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .clip(RoundedCornerShape(6.dp))
            .background(StixColors.Background.copy(alpha = 0.86f))
            .border(1.dp, StixColors.HairlineStrong, RoundedCornerShape(6.dp))
            .padding(horizontal = 6.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            Modifier
                .size(width = 2.dp, height = 6.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(StixColors.Accent)
        )
        Box(
            Modifier
                .size(width = 2.dp, height = 10.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(StixColors.Accent)
        )
        Box(
            Modifier
                .size(width = 2.dp, height = 6.dp)
                .clip(RoundedCornerShape(1.dp))
                .background(StixColors.Accent)
        )
    }
}

@Composable
fun QuietTag(
    text: String,
    accent: Boolean = false,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier
            .height(24.dp)
            .clip(RoundedCornerShape(6.dp))
            .background(if (accent) StixColors.AccentTint else StixColors.SurfaceRaised)
            .border(
                1.dp,
                if (accent) StixColors.Accent.copy(alpha = 0.32f) else StixColors.Hairline,
                RoundedCornerShape(6.dp)
            )
            .padding(horizontal = 8.dp),
        contentAlignment = Alignment.Center
    ) {
        Text(
            text = text,
            fontSize = 11.sp,
            fontWeight = FontWeight.Medium,
            color = if (accent) StixColors.Accent else StixColors.TextSecondary
        )
    }
}
