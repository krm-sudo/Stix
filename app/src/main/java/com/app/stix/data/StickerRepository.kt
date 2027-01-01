package com.app.stix.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.net.Uri
import android.provider.OpenableColumns
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.util.UUID

class StickerRepository(private val context: Context) {

    private val packsRoot: File
        get() = File(context.filesDir, "packs").apply { if (!exists()) mkdirs() }

    private val fontsRoot: File
        get() = File(context.filesDir, "fonts").apply { if (!exists()) mkdirs() }

    private val indexFile: File
        get() = File(packsRoot, "packs.json")

    fun getPackDir(identifier: String): File =
        File(packsRoot, identifier).apply { if (!exists()) mkdirs() }

    fun getAssetFile(identifier: String, fileName: String): File =
        File(getPackDir(identifier), fileName)

    fun getFontFile(fileName: String): File = File(fontsRoot, fileName)

    @Synchronized
    fun loadPacks(): List<StickerPack> {
        if (!indexFile.exists()) return emptyList()
        return try {
            val raw = indexFile.readText(Charsets.UTF_8)
            val arr = JSONArray(raw)
            val result = ArrayList<StickerPack>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                val stickersArr = obj.optJSONArray("stickers") ?: JSONArray()
                val stickers = ArrayList<StickerItem>(stickersArr.length())
                for (j in 0 until stickersArr.length()) {
                    val s = stickersArr.getJSONObject(j)
                    val eArr = s.optJSONArray("emojis")
                    val emojis = if (eArr != null && eArr.length() > 0) {
                        List(eArr.length()) { idx -> eArr.optString(idx, "\u2728") }
                    } else {
                        listOf("\u2728")
                    }
                    val sound = s.optString("soundFileName", "").ifBlank { null }
                    stickers.add(
                        StickerItem(
                            id = s.optString("id", UUID.randomUUID().toString()),
                            imageFileName = s.getString("imageFileName"),
                            soundFileName = sound,
                            emojis = emojis,
                            isAnimated = s.optBoolean("isAnimated", false),
                            createdAt = s.optLong("createdAt", System.currentTimeMillis())
                        )
                    )
                }
                val isAnim = obj.optBoolean("isAnimatedPack", false)
                val mode = PackMode.fromStored(obj.optString("packMode", ""), isAnim)
                result.add(
                    StickerPack(
                        identifier = obj.getString("identifier"),
                        name = obj.getString("name"),
                        publisher = obj.getString("publisher"),
                        trayImageFile = obj.optString("trayImageFile", "tray.png"),
                        imageDataVersion = obj.optInt("imageDataVersion", 1),
                        isAnimatedPack = isAnim,
                        packMode = mode,
                        stickers = stickers,
                        createdAt = obj.optLong("createdAt", System.currentTimeMillis())
                    )
                )
            }
            result.sortedByDescending { it.createdAt }
        } catch (_: Exception) {
            emptyList()
        }
    }

    @Synchronized
    private fun savePacks(packs: List<StickerPack>) {
        val arr = JSONArray()
        for (p in packs) {
            val sArr = JSONArray()
            for (s in p.stickers) {
                val eArr = JSONArray()
                s.emojis.forEach { eArr.put(it) }
                sArr.put(
                    JSONObject().apply {
                        put("id", s.id)
                        put("imageFileName", s.imageFileName)
                        put("soundFileName", s.soundFileName ?: "")
                        put("emojis", eArr)
                        put("isAnimated", s.isAnimated)
                        put("createdAt", s.createdAt)
                    }
                )
            }
            arr.put(
                JSONObject().apply {
                    put("identifier", p.identifier)
                    put("name", p.name)
                    put("publisher", p.publisher)
                    put("trayImageFile", p.trayImageFile)
                    put("imageDataVersion", p.imageDataVersion)
                    put("isAnimatedPack", p.isAnimatedPack)
                    put("packMode", p.packMode.name)
                    put("stickers", sArr)
                    put("createdAt", p.createdAt)
                }
            )
        }
        val payload = arr.toString(2)
        val tmp = File(packsRoot, "packs.json.tmp")
        tmp.writeText(payload, Charsets.UTF_8)
        if (!tmp.renameTo(indexFile)) {
            indexFile.writeText(payload, Charsets.UTF_8)
            tmp.delete()
        }
    }

    @Synchronized
    fun createPack(
        name: String,
        publisher: String,
        packMode: PackMode,
        isAnimatedPack: Boolean
    ): StickerPack {
        val id = "stix_" + UUID.randomUUID().toString().replace("-", "").take(12)
        val dir = getPackDir(id)
        val trayFile = File(dir, "tray.png")
        generateDefaultTrayIcon(trayFile)

        val pack = StickerPack(
            identifier = id,
            name = name.trim(),
            publisher = publisher.trim(),
            trayImageFile = "tray.png",
            imageDataVersion = 1,
            isAnimatedPack = isAnimatedPack,
            packMode = packMode,
            stickers = emptyList(),
            createdAt = System.currentTimeMillis()
        )
        val updated = listOf(pack) + loadPacks()
        savePacks(updated)
        return pack
    }

    @Synchronized
    fun updatePackMeta(identifier: String, name: String, publisher: String): List<StickerPack> {
        val updated = loadPacks().map { p ->
            if (p.identifier == identifier) {
                p.copy(
                    name = name.trim(),
                    publisher = publisher.trim(),
                    imageDataVersion = p.imageDataVersion + 1
                )
            } else p
        }
        savePacks(updated)
        return updated
    }

    @Synchronized
    fun addStickerToPack(
        packId: String,
        webpFileName: String,
        soundFileName: String?,
        isAnimated: Boolean,
        traySourceBitmap: Bitmap?
    ): List<StickerPack> {
        val current = loadPacks()
        val updated = current.map { p ->
            if (p.identifier == packId) {
                if (p.stickers.isEmpty() && traySourceBitmap != null) {
                    writeTrayIconFromBitmap(File(getPackDir(packId), p.trayImageFile), traySourceBitmap)
                }
                val item = StickerItem(
                    id = UUID.randomUUID().toString().replace("-", "").take(10),
                    imageFileName = webpFileName,
                    soundFileName = soundFileName,
                    emojis = if (soundFileName != null) listOf("\uD83D\uDD0A") else listOf("\u2728"),
                    isAnimated = isAnimated
                )
                p.copy(
                    stickers = p.stickers + item,
                    imageDataVersion = p.imageDataVersion + 1
                )
            } else p
        }
        savePacks(updated)
        return updated
    }

    @Synchronized
    fun removeStickerFromPack(packId: String, stickerId: String): List<StickerPack> {
        val updated = loadPacks().map { p ->
            if (p.identifier == packId) {
                val targetIndex = p.stickers.indexOfFirst { it.id == stickerId }
                val target = if (targetIndex >= 0) p.stickers[targetIndex] else null
                if (target != null) {
                    getAssetFile(packId, target.imageFileName).delete()
                    target.soundFileName?.let { getAssetFile(packId, it).delete() }
                }
                val remaining = p.stickers.filterNot { it.id == stickerId }
                // Refresh tray icon if first sticker was deleted
                if (targetIndex == 0) {
                    val trayFile = File(getPackDir(packId), p.trayImageFile)
                    val nextFirst = remaining.firstOrNull()
                    val nextBmp = nextFirst?.let { loadBitmapForFile(packId, it.imageFileName) }
                    if (nextBmp != null) {
                        writeTrayIconFromBitmap(trayFile, nextBmp)
                        nextBmp.recycle()
                    } else {
                        generateDefaultTrayIcon(trayFile)
                    }
                }
                p.copy(
                    stickers = remaining,
                    imageDataVersion = p.imageDataVersion + 1
                )
            } else p
        }
        savePacks(updated)
        return updated
    }

    @Synchronized
    fun deletePack(packId: String): List<StickerPack> {
        getPackDir(packId).deleteRecursively()
        val updated = loadPacks().filterNot { it.identifier == packId }
        savePacks(updated)
        return updated
    }

    fun loadCustomFonts(): List<CustomFontItem> {
        val builtIns = listOf(
            CustomFontItem("meme_anton", "Impact Meme", null),
            CustomFontItem("meme_bangers", "Bangers", null),
            CustomFontItem("meme_titan", "Titan", null),
            CustomFontItem("meme_luckiest", "Luckiest", null),
            CustomFontItem("meme_marker", "Marker", null),
            CustomFontItem("meme_comic", "Comic", null)
        )
        val imported = fontsRoot.listFiles()
            ?.filter { it.isFile && (it.name.endsWith(".ttf", true) || it.name.endsWith(".otf", true)) }
            ?.sortedBy { it.name.lowercase() }
            ?.map { f ->
                val clean = f.nameWithoutExtension.replace('_', ' ').replace('-', ' ').trim()
                CustomFontItem(
                    id = "file:${f.name}",
                    displayName = clean.ifBlank { f.name },
                    fileName = f.name
                )
            }
            .orEmpty()
        return builtIns + imported
    }

    fun importFont(uri: Uri): CustomFontItem? {
        return try {
            var rawName = "custom_font.ttf"
            context.contentResolver.query(uri, null, null, null, null)?.use { c ->
                val idx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                if (idx >= 0 && c.moveToFirst()) {
                    rawName = c.getString(idx) ?: rawName
                }
            }
            val safeName = rawName.replace(Regex("[^A-Za-z0-9._-]"), "_")
            val finalName = if (safeName.endsWith(".ttf", true) || safeName.endsWith(".otf", true)) {
                safeName
            } else {
                "$safeName.ttf"
            }
            val dest = File(fontsRoot, finalName)
            context.contentResolver.openInputStream(uri)?.use { input ->
                FileOutputStream(dest).use { output -> input.copyTo(output) }
            } ?: return null
            // Verify Android Typeface can load it
            android.graphics.Typeface.createFromFile(dest)
            val clean = dest.nameWithoutExtension.replace('_', ' ').replace('-', ' ').trim()
            CustomFontItem(id = "file:${dest.name}", displayName = clean.ifBlank { dest.name }, fileName = dest.name)
        } catch (_: Exception) {
            null
        }
    }

    private fun writeTrayIconFromBitmap(dest: File, source: Bitmap) {
        val scaled = Bitmap.createScaledBitmap(source, 96, 96, true)
        FileOutputStream(dest).use { out ->
            scaled.compress(Bitmap.CompressFormat.PNG, 95, out)
        }
        if (scaled != source) scaled.recycle()
    }

    private fun generateDefaultTrayIcon(dest: File) {
        val bmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        val c = Canvas(bmp)
        val bgPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF2EE68A.toInt() }
        val foldPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF9DF7C8.toInt() }
        val barPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = 0xFF121316.toInt() }

        val path = Path().apply {
            addRoundRect(RectF(8f, 8f, 88f, 88f), 20f, 20f, Path.Direction.CW)
        }
        c.drawPath(path, bgPaint)
        val fold = Path().apply {
            moveTo(62f, 88f)
            lineTo(88f, 62f)
            lineTo(68f, 62f)
            quadTo(62f, 62f, 62f, 68f)
            close()
        }
        c.drawPath(fold, foldPaint)
        c.drawRoundRect(RectF(29f, 36f, 37f, 60f), 4f, 4f, barPaint)
        c.drawRoundRect(RectF(44f, 26f, 52f, 70f), 4f, 4f, barPaint)
        c.drawRoundRect(RectF(59f, 36f, 67f, 60f), 4f, 4f, barPaint)

        FileOutputStream(dest).use { out ->
            bmp.compress(Bitmap.CompressFormat.PNG, 100, out)
        }
        bmp.recycle()
    }

    fun loadBitmapForFile(packId: String, fileName: String): Bitmap? {
        val f = getAssetFile(packId, fileName)
        if (!f.exists()) return null
        return BitmapFactory.decodeFile(f.absolutePath)
    }
}
