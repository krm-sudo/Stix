package com.app.stix.data

import androidx.compose.runtime.Immutable

enum class PackMode(val label: String, val shortLabel: String) {
    PHOTO("Stiker Statis", "Statis"),
    VIDEO("Stiker Animasi", "Animasi"),
    AUDIO("Stiker Audio", "Audio");

    companion object {
        fun fromStored(raw: String?, isAnimatedFallback: Boolean): PackMode {
            return entries.firstOrNull { it.name.equals(raw, ignoreCase = true) }
                ?: if (isAnimatedFallback) VIDEO else PHOTO
        }
    }
}

@Immutable
data class StickerItem(
    val id: String,
    val imageFileName: String,
    val soundFileName: String? = null,
    val emojis: List<String> = listOf("\u2728"),
    val isAnimated: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
) {
    val hasSound: Boolean get() = !soundFileName.isNullOrBlank()
}

@Immutable
data class StickerPack(
    val identifier: String,
    val name: String,
    val publisher: String,
    val trayImageFile: String = "tray.png",
    val imageDataVersion: Int = 1,
    val isAnimatedPack: Boolean = false,
    val packMode: PackMode = if (isAnimatedPack) PackMode.VIDEO else PackMode.PHOTO,
    val stickers: List<StickerItem> = emptyList(),
    val createdAt: Long = System.currentTimeMillis()
) {
    val soundCount: Int get() = stickers.count { it.hasSound }
}

@Immutable
data class CustomFontItem(
    val id: String,
    val displayName: String,
    val fileName: String? // null = built-in system font
)

enum class CropRatio(val label: String) {
    SQUARE("1:1"),
    ORIGINAL("Asli")
}

enum class CropShape(val label: String) {
    RECT("Kotak"),
    ROUNDED("Rounded"),
    CIRCLE("Bulat"),
    FREEHAND("Bebas")
}

@Immutable
data class TextOverlay(
    val id: String,
    val text: String,
    val fontId: String = "meme_anton",
    val textColor: Int = 0xFFFFFFFF.toInt(),
    val strokeColor: Int = 0xFF0E1012.toInt(),
    val normX: Float = 0.5f,
    val normY: Float = 0.82f,
    val scale: Float = 1.0f,
    val rotation: Float = 0f
)
