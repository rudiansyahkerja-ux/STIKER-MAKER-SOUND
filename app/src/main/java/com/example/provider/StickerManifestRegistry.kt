package com.example.provider

import android.content.Context
import android.graphics.BitmapFactory
import com.example.data.local.StickerPackWithItems
import java.io.File
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json

@Serializable
data class WhatsAppRegistry(
    val packs: List<WhatsAppPackManifest> = emptyList(),
)

@Serializable
data class WhatsAppPackManifest(
    val identifier: String,
    val name: String,
    val publisher: String,
    val trayImageFile: String,
    val trayIconPath: String,
    val imageDataVersion: Int,
    val stickers: List<WhatsAppStickerManifest>,
)

@Serializable
data class WhatsAppStickerManifest(
    val fileName: String,
    val filePath: String,
    val emojis: List<String>,
)

object StickerManifestRegistry {
    private val json = Json {
        prettyPrint = true
        ignoreUnknownKeys = true
    }

    private fun registryFile(context: Context): File {
        val dir = File(context.filesDir, "stickers").apply { mkdirs() }
        return File(dir, "contents.json")
    }

    @Synchronized
    fun syncFromPacks(context: Context, packsWithItems: List<StickerPackWithItems>) {
        val manifests = packsWithItems.map { item ->
            val trayFileName = File(item.pack.trayIconPath).name.ifBlank { "tray.png" }
            WhatsAppPackManifest(
                identifier = item.pack.id,
                name = item.pack.name,
                publisher = item.pack.publisher,
                trayImageFile = trayFileName,
                trayIconPath = item.pack.trayIconPath,
                imageDataVersion = item.pack.imageDataVersion,
                stickers = item.stickers.take(30).map { sticker ->
                    WhatsAppStickerManifest(
                        fileName = File(sticker.webpPath).name,
                        filePath = sticker.webpPath,
                        emojis = sticker.emojis
                            .split(",")
                            .map { it.trim() }
                            .filter { it.isNotEmpty() }
                            .ifEmpty { listOf("🔊", "😂") },
                    )
                },
            )
        }
        val payload = json.encodeToString(WhatsAppRegistry.serializer(), WhatsAppRegistry(manifests))
        registryFile(context).writeText(payload)
    }

    @Synchronized
    fun readRegistry(context: Context): WhatsAppRegistry {
        val file = registryFile(context)
        if (!file.exists()) return WhatsAppRegistry()
        return runCatching {
            json.decodeFromString(WhatsAppRegistry.serializer(), file.readText())
        }.getOrDefault(WhatsAppRegistry())
    }

    fun validatePackForWhatsApp(pack: WhatsAppPackManifest): Result<Unit> {
        if (pack.stickers.size < 3) {
            return Result.failure(
                IllegalStateException("WhatsApp mewajibkan minimal 3 stiker dalam 1 paket (saat ini ${pack.stickers.size}).")
            )
        }
        val trayFile = File(pack.trayIconPath)
        if (!trayFile.exists() || trayFile.length() > 50 * 1024L) {
            return Result.failure(
                IllegalStateException("Ikon tray paket harus ada dan berukuran di bawah 50 KB.")
            )
        }
        val trayOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeFile(trayFile.absolutePath, trayOpts)
        if (trayOpts.outWidth != 96 || trayOpts.outHeight != 96) {
            return Result.failure(
                IllegalStateException("Ikon tray harus tepat 96x96 px (terdeteksi ${trayOpts.outWidth}x${trayOpts.outHeight}).")
            )
        }

        pack.stickers.forEach { sticker ->
            val stickerFile = File(sticker.filePath)
            if (!stickerFile.exists()) {
                return Result.failure(IllegalStateException("File stiker tidak ditemukan: ${sticker.fileName}"))
            }
            if (stickerFile.length() > 100 * 1024L) {
                return Result.failure(
                    IllegalStateException("Ukuran stiker ${sticker.fileName} melebihi batas 100 KB WhatsApp.")
                )
            }
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(stickerFile.absolutePath, opts)
            if (opts.outWidth != 512 || opts.outHeight != 512) {
                return Result.failure(
                    IllegalStateException("Resolusi stiker ${sticker.fileName} harus 512x512 px.")
                )
            }
        }
        return Result.success(Unit)
    }
}
