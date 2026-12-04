package com.example.provider

import android.content.ContentProvider
import android.content.ContentValues
import android.content.UriMatcher
import android.content.res.AssetFileDescriptor
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import java.io.File
import java.io.FileNotFoundException

/**
 * Official WhatsApp Sticker API ContentProvider.
 * Exposes metadata, sticker list, and 512x512 WebP + 96x96 tray assets via
 * content://<applicationId>.stickercontentprovider/...
 */
class StickerContentProvider : ContentProvider() {

    private val uriMatcher = UriMatcher(UriMatcher.NO_MATCH)
    private lateinit var authority: String

    override fun onCreate(): Boolean {
        val ctx = context ?: return false
        authority = "${ctx.packageName}.stickercontentprovider"

        uriMatcher.addURI(authority, METADATA, METADATA_CODE)
        uriMatcher.addURI(authority, "$METADATA/*", METADATA_CODE_FOR_SINGLE_PACK)
        uriMatcher.addURI(authority, "$STICKERS/*", STICKERS_CODE)
        uriMatcher.addURI(authority, "$STICKERS_ASSET/*/*", STICKER_PACK_TRAY_OR_STICKER_CODE)
        return true
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?,
    ): Cursor {
        val ctx = context ?: return MatrixCursor(METADATA_COLUMNS)
        val registry = StickerManifestRegistry.readRegistry(ctx)

        return when (uriMatcher.match(uri)) {
            METADATA_CODE -> {
                buildPacksCursor(registry.packs)
            }
            METADATA_CODE_FOR_SINGLE_PACK -> {
                val identifier = uri.lastPathSegment.orEmpty()
                val matching = registry.packs.filter { it.identifier == identifier }
                buildPacksCursor(matching)
            }
            STICKERS_CODE -> {
                val identifier = uri.lastPathSegment.orEmpty()
                val pack = registry.packs.firstOrNull { it.identifier == identifier }
                buildStickersCursor(pack)
            }
            else -> throw IllegalArgumentException("Unknown URI: $uri")
        }
    }

    private fun buildPacksCursor(packs: List<WhatsAppPackManifest>): Cursor {
        val cursor = MatrixCursor(METADATA_COLUMNS)
        packs.forEach { pack ->
            cursor.addRow(
                arrayOf<Any?>(
                    pack.identifier,
                    pack.name,
                    pack.publisher,
                    pack.trayImageFile,
                    "",
                    "",
                    "",
                    "",
                    "",
                    "",
                    pack.imageDataVersion.toString(),
                    0, // avoid_cache = false (0)
                    0, // animated_sticker_pack = false (0)
                )
            )
        }
        return cursor
    }

    private fun buildStickersCursor(pack: WhatsAppPackManifest?): Cursor {
        val cursor = MatrixCursor(STICKER_COLUMNS)
        pack?.stickers?.forEach { sticker ->
            cursor.addRow(
                arrayOf<Any?>(
                    sticker.fileName,
                    sticker.emojis.joinToString(","),
                )
            )
        }
        return cursor
    }

    override fun openAssetFile(uri: Uri, mode: String): AssetFileDescriptor? {
        val ctx = context ?: return null
        if (uriMatcher.match(uri) != STICKER_PACK_TRAY_OR_STICKER_CODE) {
            throw FileNotFoundException("Unsupported asset URI: $uri")
        }
        val segments = uri.pathSegments
        if (segments.size != 3) {
            throw FileNotFoundException("Invalid asset path segments: $uri")
        }
        val packId = segments[1]
        val fileName = segments[2]

        val registry = StickerManifestRegistry.readRegistry(ctx)
        val pack = registry.packs.firstOrNull { it.identifier == packId }
            ?: throw FileNotFoundException("Pack not found: $packId")

        val targetPath = when {
            pack.trayImageFile == fileName -> pack.trayIconPath
            else -> pack.stickers.firstOrNull { it.fileName == fileName }?.filePath
        } ?: throw FileNotFoundException("Asset $fileName not found in pack $packId")

        val file = File(targetPath)
        if (!file.exists()) {
            throw FileNotFoundException("Backing file missing on disk: $targetPath")
        }
        val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
        return AssetFileDescriptor(pfd, 0, AssetFileDescriptor.UNKNOWN_LENGTH)
    }

    override fun getType(uri: Uri): String {
        return when (uriMatcher.match(uri)) {
            METADATA_CODE -> "vnd.android.cursor.dir/vnd.$authority.$METADATA"
            METADATA_CODE_FOR_SINGLE_PACK -> "vnd.android.cursor.item/vnd.$authority.$METADATA"
            STICKERS_CODE -> "vnd.android.cursor.dir/vnd.$authority.$STICKERS"
            STICKER_PACK_TRAY_OR_STICKER_CODE -> {
                if (uri.lastPathSegment?.endsWith(".png", ignoreCase = true) == true) {
                    "image/png"
                } else {
                    "image/webp"
                }
            }
            else -> throw IllegalArgumentException("Unknown URI: $uri")
        }
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? = null

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int = 0

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?,
    ): Int = 0

    companion object {
        const val METADATA = "metadata"
        const val STICKERS = "stickers"
        const val STICKERS_ASSET = "stickers_asset"

        private const val METADATA_CODE = 1
        private const val METADATA_CODE_FOR_SINGLE_PACK = 2
        private const val STICKERS_CODE = 3
        private const val STICKER_PACK_TRAY_OR_STICKER_CODE = 4

        val METADATA_COLUMNS = arrayOf(
            "sticker_pack_identifier",
            "sticker_pack_name",
            "sticker_pack_publisher",
            "sticker_pack_icon",
            "android_play_store_link",
            "ios_app_download_link",
            "sticker_pack_publisher_email",
            "sticker_pack_publisher_website",
            "sticker_pack_privacy_policy_website",
            "sticker_pack_license_agreement_website",
            "image_data_version",
            "avoid_cache",
            "animated_sticker_pack",
        )

        val STICKER_COLUMNS = arrayOf(
            "sticker_file_name",
            "sticker_emoji",
        )
    }
}
