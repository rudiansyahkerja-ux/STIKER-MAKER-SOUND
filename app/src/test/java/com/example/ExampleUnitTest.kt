package com.example

import com.example.media.MemeSoundBank
import com.example.provider.WhatsAppPackManifest
import com.example.provider.WhatsAppStickerManifest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ExampleUnitTest {

    @Test
    fun memeSoundBankSynthesizesAllPresetsWithValidPcm() {
        assertEquals(6, MemeSoundBank.presets.size)
        MemeSoundBank.presets.forEach { preset ->
            val pcm = MemeSoundBank.synthesizePreset(preset.id)
            assertTrue("Preset ${preset.id} should produce audio samples", pcm.size > 10_000)
            assertTrue("Preset ${preset.id} should have non-zero amplitude", pcm.any { it != 0.toShort() })
        }
    }

    @Test
    fun whatsappManifestRejectsFewerThanThreeStickers() {
        val pack = WhatsAppPackManifest(
            identifier = "pack_1",
            name = "Tes",
            publisher = "SuaraStiker",
            trayImageFile = "tray.png",
            trayIconPath = "/tmp/nonexistent.png",
            imageDataVersion = 1,
            stickers = listOf(
                WhatsAppStickerManifest("a.webp", "/tmp/a.webp", listOf("😂")),
                WhatsAppStickerManifest("b.webp", "/tmp/b.webp", listOf("🔊")),
            ),
        )
        val result = com.example.provider.StickerManifestRegistry.validatePackForWhatsApp(pack)
        assertTrue(result.isFailure)
        assertTrue(result.exceptionOrNull()?.message?.contains("minimal 3") == true)
    }
}
