package com.example.provider

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.ContentValues
import android.net.Uri
import android.provider.MediaStore
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.content.FileProvider
import java.io.File

object WhatsAppShareHelper {

    private const val ACTION_ENABLE_STICKER_PACK = "com.whatsapp.intent.action.ENABLE_STICKER_PACK"
    private const val EXTRA_STICKER_PACK_ID = "sticker_pack_id"
    private const val EXTRA_STICKER_PACK_AUTHORITY = "sticker_pack_authority"
    private const val EXTRA_STICKER_PACK_NAME = "sticker_pack_name"

    private const val WHATSAPP_PACKAGE = "com.whatsapp"
    private const val WHATSAPP_BUSINESS_PACKAGE = "com.whatsapp.w4b"

    fun isWhatsAppInstalled(context: Context): Boolean {
        return isPackageInstalled(context, WHATSAPP_PACKAGE) ||
            isPackageInstalled(context, WHATSAPP_BUSINESS_PACKAGE)
    }

    private fun isPackageInstalled(context: Context, packageName: String): Boolean {
        return try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                context.packageManager.getPackageInfo(
                    packageName,
                    PackageManager.PackageInfoFlags.of(0),
                )
            } else {
                @Suppress("DEPRECATION")
                context.packageManager.getPackageInfo(packageName, 0)
            }
            true
        } catch (_: Exception) {
            false
        }
    }

    fun addStickerPackToWhatsApp(
        context: Context,
        packId: String,
        packName: String,
    ): Result<Intent> {
        val registry = StickerManifestRegistry.readRegistry(context)
        val manifest = registry.packs.firstOrNull { it.identifier == packId }
            ?: return Result.failure(IllegalStateException("Paket stiker tidak ditemukan di registry."))

        val validation = StickerManifestRegistry.validatePackForWhatsApp(manifest)
        if (validation.isFailure) {
            return Result.failure(validation.exceptionOrNull()!!)
        }

        val authority = "${context.packageName}.stickercontentprovider"
        val intent = Intent(ACTION_ENABLE_STICKER_PACK).apply {
            putExtra(EXTRA_STICKER_PACK_ID, packId)
            putExtra(EXTRA_STICKER_PACK_AUTHORITY, authority)
            putExtra(EXTRA_STICKER_PACK_NAME, packName)
        }

        return if (intent.resolveActivity(context.packageManager) != null) {
            Result.success(intent)
        } else {
            Result.failure(
                ActivityNotFoundException(
                    "WhatsApp atau WhatsApp Business tidak terpasang di perangkat ini."
                )
            )
        }
    }

    fun shareAudioToWhatsApp(context: Context, audioPath: String): Result<Unit> {
        val file = File(audioPath)
        if (!file.exists()) {
            return Result.failure(IllegalStateException("File audio tidak ditemukan."))
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val mime = when (file.extension.lowercase()) {
            "ogg", "opus" -> "audio/ogg"
            "m4a", "aac" -> "audio/mp4"
            "mp3" -> "audio/mpeg"
            else -> "audio/wav"
        }
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = mime
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (isPackageInstalled(context, WHATSAPP_PACKAGE)) {
                setPackage(WHATSAPP_PACKAGE)
            } else if (isPackageInstalled(context, WHATSAPP_BUSINESS_PACKAGE)) {
                setPackage(WHATSAPP_BUSINESS_PACKAGE)
            }
        }
        return runCatching {
            context.startActivity(
                Intent.createChooser(shareIntent, "Kirim Suara Stiker ke WhatsApp")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }


    /**
     * Saves the rendered MP4 to the public Movies/HIHUUU folder.
     * WhatsApp can then pick it from Gallery when the user chooses Create sticker.
     */
    fun saveVideoToGallery(context: Context, videoPath: String): Result<Uri> {
        val source = File(videoPath)
        if (!source.exists() || source.length() == 0L) {
            return Result.failure(IllegalStateException("File video HIHUUU tidak ditemukan atau kosong."))
        }

        return runCatching {
            val resolver = context.contentResolver
            val values = ContentValues().apply {
                put(MediaStore.Video.Media.DISPLAY_NAME, "HIHUUU_${System.currentTimeMillis()}.mp4")
                put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    put(MediaStore.Video.Media.RELATIVE_PATH, "Movies/HIHUUU")
                    put(MediaStore.Video.Media.IS_PENDING, 1)
                }
            }
            val uri = resolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, values)
                ?: throw IllegalStateException("Tidak dapat membuat file di Galeri.")

            try {
                resolver.openOutputStream(uri, "w")?.use { output ->
                    source.inputStream().use { input -> input.copyTo(output) }
                } ?: throw IllegalStateException("Tidak dapat menulis file video ke Galeri.")

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    val completed = ContentValues().apply {
                        put(MediaStore.Video.Media.IS_PENDING, 0)
                    }
                    resolver.update(uri, completed, null, null)
                }
                uri
            } catch (error: Exception) {
                resolver.delete(uri, null, null)
                throw error
            }
        }
    }

    fun shareVideoToWhatsApp(context: Context, videoPath: String): Result<Unit> {
        val file = File(videoPath)
        if (!file.exists()) {
            return Result.failure(IllegalStateException("File video MP4 tidak ditemukan."))
        }
        val uri = FileProvider.getUriForFile(
            context,
            "${context.packageName}.fileprovider",
            file,
        )
        val shareIntent = Intent(Intent.ACTION_SEND).apply {
            type = "video/mp4"
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            if (isPackageInstalled(context, WHATSAPP_PACKAGE)) {
                setPackage(WHATSAPP_PACKAGE)
            } else if (isPackageInstalled(context, WHATSAPP_BUSINESS_PACKAGE)) {
                setPackage(WHATSAPP_BUSINESS_PACKAGE)
            }
        }
        return runCatching {
            context.startActivity(
                Intent.createChooser(shareIntent, "Bagikan Video Stiker Audio-Reactive")
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            )
        }
    }
}
