package com.app.stix.provider

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.app.stix.BuildConfig

object WhatsAppBridge {
    private const val CONSUMER_WA = "com.whatsapp"
    private const val BUSINESS_WA = "com.whatsapp.w4b"
    private const val AUTHORITY_QUERY_PARAM = "authority"
    private const val IDENTIFIER_QUERY_PARAM = "identifier"
    private const val CONTENT_PROVIDER_SUFFIX = ".provider.sticker_whitelist_check"
    private const val QUERY_PATH = "is_whitelisted"
    private const val QUERY_RESULT_COLUMN_NAME = "result"

    private const val ACTION_ENABLE_STICKER_PACK = "com.whatsapp.intent.action.ENABLE_STICKER_PACK"
    private const val EXTRA_STICKER_PACK_ID = "sticker_pack_id"
    private const val EXTRA_STICKER_PACK_AUTHORITY = "sticker_pack_authority"
    private const val EXTRA_STICKER_PACK_NAME = "sticker_pack_name"

    fun isWhatsAppInstalled(context: Context): Boolean =
        isPackageInstalled(context, CONSUMER_WA) || isPackageInstalled(context, BUSINESS_WA)

    fun isPackWhitelisted(context: Context, identifier: String): Boolean {
        return isWhitelistedInPackage(context, identifier, CONSUMER_WA) ||
            isWhitelistedInPackage(context, identifier, BUSINESS_WA)
    }

    private fun isWhitelistedInPackage(context: Context, identifier: String, waPackage: String): Boolean {
        if (!isPackageInstalled(context, waPackage)) return false
        val authority = "$waPackage$CONTENT_PROVIDER_SUFFIX"
        val queryUri = Uri.Builder()
            .scheme(ContentResolver.SCHEME_CONTENT)
            .authority(authority)
            .appendPath(QUERY_PATH)
            .appendQueryParameter(AUTHORITY_QUERY_PARAM, BuildConfig.CONTENT_PROVIDER_AUTHORITY)
            .appendQueryParameter(IDENTIFIER_QUERY_PARAM, identifier)
            .build()
        return try {
            context.contentResolver.query(queryUri, null, null, null, null)?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(QUERY_RESULT_COLUMN_NAME)
                    idx >= 0 && cursor.getInt(idx) == 1
                } else false
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    fun createAddPackIntent(identifier: String, packName: String): Intent {
        return Intent(ACTION_ENABLE_STICKER_PACK).apply {
            putExtra(EXTRA_STICKER_PACK_ID, identifier)
            putExtra(EXTRA_STICKER_PACK_AUTHORITY, BuildConfig.CONTENT_PROVIDER_AUTHORITY)
            putExtra(EXTRA_STICKER_PACK_NAME, packName)
        }
    }

    fun notifyPackChanged(context: Context, identifier: String) {
        val uri = Uri.Builder()
            .scheme(ContentResolver.SCHEME_CONTENT)
            .authority(BuildConfig.CONTENT_PROVIDER_AUTHORITY)
            .appendPath("metadata")
            .appendPath(identifier)
            .build()
        context.contentResolver.notifyChange(uri, null)
    }

    private fun isPackageInstalled(context: Context, pkg: String): Boolean {
        return try {
            context.packageManager.getPackageInfo(pkg, 0)
            true
        } catch (_: PackageManager.NameNotFoundException) {
            false
        }
    }
}
