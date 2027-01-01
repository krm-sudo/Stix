package com.app.stix.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.app.stix.BuildConfig
import com.app.stix.data.StickerPack
import com.app.stix.data.StickerRepository
import java.io.FileNotFoundException

/**
 * Official WhatsApp StickerContentProvider (with WhatsApp 2.26.48.10+ native sticker_sound_file_name support).
 */
class StickerContentProvider : ContentProvider() {

    companion object {
        const val STICKER_PACK_IDENTIFIER_IN_QUERY = "sticker_pack_identifier"
        const val STICKER_PACK_NAME_IN_QUERY = "sticker_pack_name"
        const val STICKER_PACK_PUBLISHER_IN_QUERY = "sticker_pack_publisher"
        const val STICKER_PACK_ICON_IN_QUERY = "sticker_pack_icon"
        const val ANDROID_APP_DOWNLOAD_LINK_IN_QUERY = "android_play_store_link"
        const val IOS_APP_DOWNLOAD_LINK_IN_QUERY = "ios_app_download_link"
        const val PUBLISHER_EMAIL = "sticker_pack_publisher_email"
        const val PUBLISHER_WEBSITE = "sticker_pack_publisher_website"
        const val PRIVACY_POLICY_WEBSITE = "sticker_pack_privacy_policy_website"
        const val LICENSE_AGREEMENT_WEBSITE = "sticker_pack_license_agreement_website"
        const val IMAGE_DATA_VERSION = "image_data_version"
        const val AVOID_CACHE = "whatsapp_will_not_cache_stickers"
        const val ANIMATED_STICKER_PACK = "animated_sticker_pack"

        const val STICKER_FILE_NAME_IN_QUERY = "sticker_file_name"
        const val STICKER_FILE_EMOJI_IN_QUERY = "sticker_emoji"
        const val STICKER_FILE_ACCESSIBILITY_TEXT_IN_QUERY = "sticker_accessibility_text"
        const val STICKER_SOUND_FILE_NAME_IN_QUERY = "sticker_sound_file_name"

        private const val METADATA = "metadata"
        private const val STICKERS = "stickers"
        private const val STICKERS_ASSET = "stickers_asset"

        private const val METADATA_CODE = 1
        private const val METADATA_CODE_FOR_SINGLE_PACK = 2
        private const val STICKERS_CODE = 3
        private const val STICKERS_ASSET_CODE = 4
    }

    private lateinit var matcher: UriMatcher
    private lateinit var repository: StickerRepository

    override fun onCreate(): Boolean {
        val ctx = context ?: return false
        repository = StickerRepository(ctx)
        val authority = BuildConfig.CONTENT_PROVIDER_AUTHORITY
        matcher = UriMatcher(UriMatcher.NO_MATCH).apply {
            addURI(authority, METADATA, METADATA_CODE)
            addURI(authority, "$METADATA/*", METADATA_CODE_FOR_SINGLE_PACK)
            addURI(authority, "$STICKERS/*", STICKERS_CODE)
            addURI(authority, "$STICKERS_ASSET/*/*", STICKERS_ASSET_CODE)
        }
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor {
        return when (matcher.match(uri)) {
            METADATA_CODE -> buildPacksCursor(uri, repository.loadPacks())
            METADATA_CODE_FOR_SINGLE_PACK -> {
                val id = uri.lastPathSegment ?: ""
                val found = repository.loadPacks().filter { it.identifier == id }
                buildPacksCursor(uri, found)
            }
            STICKERS_CODE -> {
                val id = uri.lastPathSegment ?: ""
                val pack = repository.loadPacks().find { it.identifier == id }
                buildStickersCursor(uri, pack)
            }
            else -> throw IllegalArgumentException("Unknown URI: $uri")
        }
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor? {
        if (matcher.match(uri) != STICKERS_ASSET_CODE) return null
        val segments = uri.pathSegments
        if (segments.size < 3) throw FileNotFoundException("Invalid sticker asset path: $uri")
        val identifier = segments[segments.size - 2]
        val fileName = segments[segments.size - 1]
        if (fileName.contains("..") || fileName.contains("/")) {
            throw SecurityException("Invalid filename: $fileName")
        }
        val file = repository.getAssetFile(identifier, fileName)
        if (!file.exists()) throw FileNotFoundException("Sticker asset not found: ${file.name}")
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return AssetFileDescriptor(pfd, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    override fun getType(uri: Uri): String {
        val authority = BuildConfig.CONTENT_PROVIDER_AUTHORITY
        return when (matcher.match(uri)) {
            METADATA_CODE -> "vnd.android.cursor.dir/vnd.$authority.$METADATA"
            METADATA_CODE_FOR_SINGLE_PACK -> "vnd.android.cursor.item/vnd.$authority.$METADATA"
            STICKERS_CODE -> "vnd.android.cursor.dir/vnd.$authority.$STICKERS"
            STICKERS_ASSET_CODE -> {
                val name = uri.lastPathSegment?.lowercase().orEmpty()
                when {
                    name.endsWith(".png") -> "image/png"
                    name.endsWith(".opus") -> "audio/ogg"
                    name.endsWith(".m4a") -> "audio/mp4"
                    else -> "image/webp"
                }
            }
            else -> throw IllegalArgumentException("Unknown URI: $uri")
        }
    }

    private fun buildPacksCursor(uri: Uri, packs: List<StickerPack>): Cursor {
        val cursor = MatrixCursor(
            arrayOf(
                STICKER_PACK_IDENTIFIER_IN_QUERY,
                STICKER_PACK_NAME_IN_QUERY,
                STICKER_PACK_PUBLISHER_IN_QUERY,
                STICKER_PACK_ICON_IN_QUERY,
                ANDROID_APP_DOWNLOAD_LINK_IN_QUERY,
                IOS_APP_DOWNLOAD_LINK_IN_QUERY,
                PUBLISHER_EMAIL,
                PUBLISHER_WEBSITE,
                PRIVACY_POLICY_WEBSITE,
                LICENSE_AGREEMENT_WEBSITE,
                IMAGE_DATA_VERSION,
                AVOID_CACHE,
                ANIMATED_STICKER_PACK
            )
        )
        for (pack in packs) {
            cursor.newRow().apply {
                add(pack.identifier)
                add(pack.name)
                add(pack.publisher)
                add(pack.trayImageFile)
                add("")
                add("")
                add("")
                add("")
                add("")
                add("")
                add(pack.imageDataVersion.toString())
                add(1) // avoid cache so updated stickers sync immediately
                add(if (pack.isAnimatedPack) 1 else 0)
            }
        }
        context?.contentResolver?.let { cursor.setNotificationUri(it, uri) }
        return cursor
    }

    private fun buildStickersCursor(uri: Uri, pack: StickerPack?): Cursor {
        val cursor = MatrixCursor(
            arrayOf(
                STICKER_FILE_NAME_IN_QUERY,
                STICKER_FILE_EMOJI_IN_QUERY,
                STICKER_FILE_ACCESSIBILITY_TEXT_IN_QUERY,
                STICKER_SOUND_FILE_NAME_IN_QUERY
            )
        )
        pack?.stickers?.forEach { sticker ->
            cursor.newRow().apply {
                add(sticker.imageFileName)
                add(sticker.emojis.joinToString(","))
                add("")
                add(sticker.soundFileName ?: "")
            }
        }
        context?.contentResolver?.let { cursor.setNotificationUri(it, uri) }
        return cursor
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = throw UnsupportedOperationException()
    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
    override fun update(uri: Uri, values: ContentValues?, selection: String?, selectionArgs: Array<out String>?): Int = throw UnsupportedOperationException()
}
