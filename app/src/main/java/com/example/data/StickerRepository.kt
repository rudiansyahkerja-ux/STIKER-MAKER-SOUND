package com.example.data

import android.content.Context
import android.graphics.Bitmap
import com.example.R
import com.example.data.local.StickerDao
import com.example.data.local.StickerItemEntity
import com.example.data.local.StickerPackEntity
import com.example.data.local.StickerPackWithItems
import com.example.media.AudioProcessor
import com.example.media.CutoutMode
import com.example.media.MemeSoundBank
import com.example.media.StickerImageProcessor
import com.example.media.StickerRenderConfig
import com.example.media.VideoStickerRenderer
import com.example.media.VoiceFilter
import com.example.provider.StickerManifestRegistry
import java.io.File
import java.util.UUID
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.withContext

class StickerRepository(
    private val context: Context,
    private val dao: StickerDao,
    val imageProcessor: StickerImageProcessor,
    val audioProcessor: AudioProcessor,
    val videoRenderer: VideoStickerRenderer,
) {
    val packsWithItems: Flow<List<StickerPackWithItems>> =
        dao.observePacksWithItems().onEach { packs ->
            StickerManifestRegistry.syncFromPacks(context, packs)
        }

    suspend fun ensureStarterPackSeeded() = withContext(Dispatchers.IO) {
        if (dao.getPackCount() > 0) {
            StickerManifestRegistry.syncFromPacks(context, dao.getPacksWithItemsOnce())
            return@withContext
        }

        val packId = "meme_suara_nusantara"
        val packDir = File(context.filesDir, "stickers/$packId").apply { mkdirs() }
        val audioDir = File(context.filesDir, "audio/$packId").apply { mkdirs() }

        val samples = listOf(
            StarterSeedSpec(
                id = "stiker_kaget",
                drawableRes = R.drawable.img_sample_cat,
                caption = "KOK BISA?!",
                emojis = "😱,🔊",
                presetId = "vine_boom",
                filter = VoiceFilter.NORMAL,
            ),
            StarterSeedSpec(
                id = "stiker_ngopi",
                drawableRes = R.drawable.img_sample_coffee,
                caption = "NGOPI DULU",
                emojis = "☕,😴",
                presetId = "bonk",
                filter = VoiceFilter.NORMAL,
            ),
            StarterSeedSpec(
                id = "stiker_siap_rekam",
                drawableRes = R.drawable.img_sample_mic,
                caption = "CEK MIC 123",
                emojis = "🎙️,🔥",
                presetId = "airhorn",
                filter = VoiceFilter.NORMAL,
            ),
        )

        var trayIconFile = File(packDir, "tray.png")
        val items = mutableListOf<StickerItemEntity>()

        samples.forEachIndexed { index, spec ->
            val raw = imageProcessor.loadBitmapFromDrawable(spec.drawableRes)
            val cutout = imageProcessor.removeBackground(raw, CutoutMode.SOLID_CHROMA)
            val rendered = imageProcessor.renderStickerBitmap(
                foreground = cutout,
                config = StickerRenderConfig(
                    outlineThicknessDp = 14f,
                    captionText = spec.caption,
                ),
            )
            if (index == 0) {
                trayIconFile = imageProcessor.exportTrayIconPng(rendered, trayIconFile)
            }
            val webpFile = imageProcessor.exportStickerWebP(
                rendered,
                File(packDir, "${spec.id}.webp"),
            )

            val pcm = MemeSoundBank.synthesizePreset(spec.presetId)
            val audioFile = audioProcessor.exportAudioFile(
                pcm,
                File(audioDir, "${spec.id}.m4a"),
            )
            val peaks = audioProcessor.extractWaveformPeaks(pcm, bars = 40)
            val durationMs = audioProcessor.durationMsForPcm(pcm)

            raw.recycle()
            if (cutout !== raw) cutout.recycle()
            rendered.recycle()

            items.add(
                StickerItemEntity(
                    id = spec.id,
                    packId = packId,
                    webpPath = webpFile.absolutePath,
                    emojis = spec.emojis,
                    overlayText = spec.caption,
                    audioPath = audioFile.absolutePath,
                    voiceFilterName = spec.filter.displayName,
                    audioDurationMs = durationMs,
                    waveformPeaks = peaks.joinToString(",") { "%.2f".format(it) },
                )
            )
        }

        val pack = StickerPackEntity(
            id = packId,
            name = "Meme Suara Nusantara",
            publisher = "SuaraStiker Studio",
            trayIconPath = trayIconFile.absolutePath,
            imageDataVersion = 1,
        )
        dao.insertPack(pack)
        items.forEach { dao.insertSticker(it) }
        StickerManifestRegistry.syncFromPacks(context, dao.getPacksWithItemsOnce())
    }

    suspend fun createPack(name: String, publisher: String): StickerPackEntity =
        withContext(Dispatchers.IO) {
            val cleanId = "pack_${UUID.randomUUID().toString().take(8)}"
            val packDir = File(context.filesDir, "stickers/$cleanId").apply { mkdirs() }
            val fallbackBitmap = imageProcessor.loadBitmapFromDrawable(R.drawable.img_sample_mic, 256)
            val trayFile = imageProcessor.exportTrayIconPng(fallbackBitmap, File(packDir, "tray.png"))
            fallbackBitmap.recycle()

            val pack = StickerPackEntity(
                id = cleanId,
                name = name.trim().ifBlank { "Paket Stiker Baru" },
                publisher = publisher.trim().ifBlank { "Kreator SuaraStiker" },
                trayIconPath = trayFile.absolutePath,
            )
            dao.insertPack(pack)
            StickerManifestRegistry.syncFromPacks(context, dao.getPacksWithItemsOnce())
            pack
        }

    suspend fun updatePackMeta(pack: StickerPackEntity, newName: String, newPublisher: String) {
        withContext(Dispatchers.IO) {
            dao.updatePack(
                pack.copy(
                    name = newName.trim().ifBlank { pack.name },
                    publisher = newPublisher.trim().ifBlank { pack.publisher },
                    imageDataVersion = pack.imageDataVersion + 1,
                )
            )
            StickerManifestRegistry.syncFromPacks(context, dao.getPacksWithItemsOnce())
        }
    }

    suspend fun deletePack(packId: String) {
        withContext(Dispatchers.IO) {
            dao.deletePackById(packId)
            File(context.filesDir, "stickers/$packId").deleteRecursively()
            File(context.filesDir, "audio/$packId").deleteRecursively()
            StickerManifestRegistry.syncFromPacks(context, dao.getPacksWithItemsOnce())
        }
    }

    suspend fun saveStickerToPack(
        packId: String,
        renderedBitmap: Bitmap,
        emojis: String,
        caption: String,
        processedPcm: ShortArray?,
        filter: VoiceFilter,
    ): StickerItemEntity = withContext(Dispatchers.IO) {
        val stickerId = "stk_${UUID.randomUUID().toString().take(10)}"
        val packDir = File(context.filesDir, "stickers/$packId").apply { mkdirs() }
        val audioDir = File(context.filesDir, "audio/$packId").apply { mkdirs() }

        val webpFile = imageProcessor.exportStickerWebP(
            renderedBitmap,
            File(packDir, "$stickerId.webp"),
        )

        // Update tray icon automatically if pack has <= 1 stickers so tray matches pack style
        val existingPack = dao.getPackWithItemsById(packId)
        if (existingPack != null && existingPack.stickers.isEmpty()) {
            imageProcessor.exportTrayIconPng(renderedBitmap, File(existingPack.pack.trayIconPath))
        }

        var audioPath: String? = null
        var durationMs = 0L
        var peaksStr = ""
        if (processedPcm != null && processedPcm.isNotEmpty()) {
            val exportedAudio = audioProcessor.exportAudioFile(
                processedPcm,
                File(audioDir, "$stickerId.m4a"),
            )
            audioPath = exportedAudio.absolutePath
            durationMs = audioProcessor.durationMsForPcm(processedPcm)
            peaksStr = audioProcessor.extractWaveformPeaks(processedPcm, bars = 40)
                .joinToString(",") { "%.2f".format(it) }
        }

        val item = StickerItemEntity(
            id = stickerId,
            packId = packId,
            webpPath = webpFile.absolutePath,
            emojis = emojis.ifBlank { "😂,🔊" },
            overlayText = caption.trim(),
            audioPath = audioPath,
            voiceFilterName = filter.displayName,
            audioDurationMs = durationMs,
            waveformPeaks = peaksStr,
        )
        dao.insertSticker(item)
        dao.bumpPackVersion(packId)
        StickerManifestRegistry.syncFromPacks(context, dao.getPacksWithItemsOnce())
        item
    }

    suspend fun deleteSticker(sticker: StickerItemEntity) {
        withContext(Dispatchers.IO) {
            dao.deleteStickerById(sticker.id)
            File(sticker.webpPath).delete()
            sticker.audioPath?.let { File(it).delete() }
            dao.bumpPackVersion(sticker.packId)
            StickerManifestRegistry.syncFromPacks(context, dao.getPacksWithItemsOnce())
        }
    }

    suspend fun renderVideoForSticker(sticker: StickerItemEntity): File =
        withContext(Dispatchers.IO) {
            val videoDir = File(context.filesDir, "videos").apply { mkdirs() }
            val outMp4 = File(videoDir, "${sticker.id}_reactive.mp4")
            val peaks = sticker.waveformPeaks
                .split(",")
                .mapNotNull { it.trim().toFloatOrNull() }
            val duration = sticker.audioDurationMs.coerceAtLeast(2_000L)
            videoRenderer.renderAudioReactiveVideo(
                stickerFile = File(sticker.webpPath),
                audioFile = sticker.audioPath?.let { File(it) },
                waveformPeaks = peaks,
                durationMs = duration,
                outputMp4 = outMp4,
            )
        }

    private data class StarterSeedSpec(
        val id: String,
        val drawableRes: Int,
        val caption: String,
        val emojis: String,
        val presetId: String,
        val filter: VoiceFilter,
    )
}
