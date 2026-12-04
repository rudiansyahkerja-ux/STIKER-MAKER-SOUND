package com.example.media

import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.min
import kotlin.math.sin

data class MemeSoundPreset(
    val id: String,
    val title: String,
    val emoji: String,
    val tag: String,
    val durationSec: Float,
)

object MemeSoundBank {
    val presets = listOf(
        MemeSoundPreset("vine_boom", "Vine Boom", "💥", "Bass", 1.3f),
        MemeSoundPreset("bonk", "Bonk! Kena", "🔨", "Komedi", 0.9f),
        MemeSoundPreset("airhorn", "Airhorn Viral", "📢", "Hype", 1.6f),
        MemeSoundPreset("waduh", "Waduh Siren", "🚨", "Panik", 1.4f),
        MemeSoundPreset("tada", "Tada Sukses", "🎉", "Menang", 1.5f),
        MemeSoundPreset("krik", "Krik.. Krik..", "🦗", "Garing", 1.8f),
    )

    fun synthesizePreset(presetId: String): ShortArray {
        val sr = AudioProcessor.SAMPLE_RATE
        return when (presetId) {
            "vine_boom" -> synthVineBoom(sr)
            "bonk" -> synthBonk(sr)
            "airhorn" -> synthAirhorn(sr)
            "waduh" -> synthWaduh(sr)
            "tada" -> synthTada(sr)
            else -> synthCricket(sr)
        }
    }

    private fun synthVineBoom(sr: Int): ShortArray {
        val len = (sr * 1.3f).toInt()
        return ShortArray(len) { i ->
            val t = i.toDouble() / sr
            val freq = 95.0 * exp(-t * 3.8) + 38.0
            val env = exp(-t * 2.6)
            val sub = sin(2.0 * PI * freq * t)
            val punch = sin(2.0 * PI * (freq * 2.2) * t) * exp(-t * 14.0)
            ((sub * 0.85 + punch * 0.45) * env * 29_000).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun synthBonk(sr: Int): ShortArray {
        val len = (sr * 0.9f).toInt()
        return ShortArray(len) { i ->
            val t = i.toDouble() / sr
            val freq = if (t < 0.08) 540.0 - t * 2800.0 else 320.0 + sin(t * 25.0) * 60.0
            val env = exp(-t * 7.5)
            val wood = sin(2.0 * PI * freq * t) + 0.4 * sin(2.0 * PI * freq * 2.4 * t)
            (wood * env * 24_000).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun synthAirhorn(sr: Int): ShortArray {
        val len = (sr * 1.6f).toInt()
        return ShortArray(len) { i ->
            val t = i.toDouble() / sr
            val burst = when {
                t < 0.14 -> 1.0
                t < 0.20 -> 0.05
                t < 0.34 -> 1.0
                t < 0.40 -> 0.05
                else -> exp(-(t - 0.40) * 1.4)
            }
            val wave = sin(2.0 * PI * 440.0 * t) +
                0.7 * sin(2.0 * PI * 554.37 * t) +
                0.6 * sin(2.0 * PI * 659.25 * t) +
                0.35 * sin(2.0 * PI * 880.0 * t)
            (wave * 0.38 * burst * 25_000).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun synthWaduh(sr: Int): ShortArray {
        val len = (sr * 1.4f).toInt()
        return ShortArray(len) { i ->
            val t = i.toDouble() / sr
            val siren = 620.0 + 260.0 * sin(2.0 * PI * 4.5 * t)
            val env = min(1.0, t * 25.0) * exp(-maxOf(0.0, t - 1.0) * 6.0)
            (sin(2.0 * PI * siren * t) * env * 22_000).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun synthTada(sr: Int): ShortArray {
        val len = (sr * 1.5f).toInt()
        val notes = doubleArrayOf(523.25, 659.25, 783.99, 1046.50)
        return ShortArray(len) { i ->
            val t = i.toDouble() / sr
            val idx = (t / 0.14).toInt().coerceAtMost(notes.lastIndex)
            val localT = t - idx * 0.14
            val freq = notes[idx]
            val env = exp(-localT * if (idx == notes.lastIndex) 2.2 else 8.0)
            val wave = sin(2.0 * PI * freq * t) + 0.3 * sin(2.0 * PI * freq * 2.0 * t)
            (wave * env * 22_000).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }

    private fun synthCricket(sr: Int): ShortArray {
        val len = (sr * 1.8f).toInt()
        return ShortArray(len) { i ->
            val t = i.toDouble() / sr
            val cycle = t % 0.6
            val pulse = if (cycle < 0.25 && ((cycle * 24).toInt() % 2 == 0)) 1.0 else 0.0
            val chirp = sin(2.0 * PI * 4100.0 * t)
            (chirp * pulse * 14_000).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt()).toShort()
        }
    }
}
