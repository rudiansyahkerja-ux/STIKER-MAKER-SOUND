package com.example

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.StickerItemEntity
import com.example.data.local.StickerPackEntity
import com.example.data.local.StickerPackWithItems
import com.example.media.AudioProcessor
import com.example.media.MemeSoundBank
import com.example.media.VoiceFilter
import com.example.provider.StickerContentProvider
import com.example.provider.StickerManifestRegistry
import java.io.File
import java.io.FileOutputStream
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class ExampleRobolectricTest {

    @Test
    fun `app name matches SuaraStiker`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val appName = context.getString(R.string.app_name)
        assertEquals("SuaraStiker", appName)
    }

    @Test
    fun `audio processor trim and voice filters work accurately`() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val processor = AudioProcessor(context)
        val raw = MemeSoundBank.synthesizePreset("vine_boom")
        assertTrue(raw.isNotEmpty())

        val trimmed = processor.trimPcm(raw, 0.1f, 0.6f)
        assertTrue(trimmed.size < raw.size)

        val chipmunk = processor.applyVoiceFilter(trimmed, VoiceFilter.CHIPMUNK)
        val monster = processor.applyVoiceFilter(trimmed, VoiceFilter.MONSTER)
        val robot = processor.applyVoiceFilter(trimmed, VoiceFilter.ROBOT)
        val echo = processor.applyVoiceFilter(trimmed, VoiceFilter.ECHO)

        assertTrue(chipmunk.size < trimmed.size)
        assertTrue(monster.size > trimmed.size)
        assertEquals(trimmed.size, robot.size)
        assertTrue(echo.size >= trimmed.size)

        val peaks = processor.extractWaveformPeaks(trimmed, bars = 24)
        assertEquals(24, peaks.size)
        assertTrue(peaks.all { it in 0f..1f })
    }

    @Test
    fun `sticker content provider serves metadata and validates pack rules`() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val packDir = File(context.filesDir, "stickers/test_pack").apply { mkdirs() }
        val trayFile = File(packDir, "tray.png")
        val trayBmp = Bitmap.createBitmap(96, 96, Bitmap.Config.ARGB_8888)
        trayBmp.eraseColor(Color.GREEN)
        FileOutputStream(trayFile).use { trayBmp.compress(Bitmap.CompressFormat.PNG, 100, it) }

        val items = (1..3).map { idx ->
            val stickerFile = File(packDir, "s$idx.webp")
            val bmp = Bitmap.createBitmap(512, 512, Bitmap.Config.ARGB_8888)
            bmp.eraseColor(Color.RED)
            FileOutputStream(stickerFile).use {
                @Suppress("DEPRECATION")
                bmp.compress(Bitmap.CompressFormat.WEBP, 85, it)
            }
            StickerItemEntity(
                id = "s$idx",
                packId = "test_pack",
                webpPath = stickerFile.absolutePath,
                emojis = "😂,🔊",
            )
        }

        val pack = StickerPackEntity(
            id = "test_pack",
            name = "Test Suara",
            publisher = "SuaraStiker",
            trayIconPath = trayFile.absolutePath,
        )
        StickerManifestRegistry.syncFromPacks(context, listOf(StickerPackWithItems(pack, items)))

        val registry = StickerManifestRegistry.readRegistry(context)
        assertEquals(1, registry.packs.size)
        assertTrue(StickerManifestRegistry.validatePackForWhatsApp(registry.packs.first()).isSuccess)

        val provider = Robolectric.setupContentProvider(
            StickerContentProvider::class.java,
            "${context.packageName}.stickercontentprovider",
        )
        val metadataUri = Uri.parse("content://${context.packageName}.stickercontentprovider/metadata")
        provider.query(metadataUri, null, null, null, null).use { cursor ->
            assertEquals(1, cursor.count)
            cursor.moveToFirst()
            assertEquals("test_pack", cursor.getString(0))
            assertEquals("Test Suara", cursor.getString(1))
        }
    }
}
