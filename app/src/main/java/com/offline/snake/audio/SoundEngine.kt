package com.offline.snake.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import java.io.File
import java.io.FileOutputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.PI
import kotlin.math.sin

enum class SoundEffect(val volume: Float) {
    EAT(0.75f),
    BONUS(0.85f),
    TURN(0.22f),
    GAME_OVER(0.8f),
    VICTORY(0.9f)
}

class SoundEngine(context: Context) {

    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val soundIds = ConcurrentHashMap<SoundEffect, Int>()
    private val loadedIds = ConcurrentHashMap.newKeySet<Int>()

    @Volatile
    private var released = false

    private val soundPool: SoundPool? = runCatching {
        SoundPool.Builder()
            .setMaxStreams(4)
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_GAME)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                    .build()
            )
            .build()
            .apply {
                setOnLoadCompleteListener { _, sampleId, status ->
                    if (status == 0) {
                        loadedIds.add(sampleId)
                    }
                }
            }
    }.getOrNull()

    init {
        if (soundPool != null) {
            scope.launch {
                runCatching {
                    val dir = File(appContext.cacheDir, "snake_sfx").apply { mkdirs() }
                    SoundEffect.entries.forEach { effect ->
                        if (released) return@launch
                        val file = File(dir, "${effect.name.lowercase()}.wav")
                        if (!file.exists() || file.length() < 44L) {
                            writeWav(file, synthesize(effect))
                        }
                        val id = soundPool.load(file.absolutePath, 1)
                        if (id != 0) {
                            soundIds[effect] = id
                        }
                    }
                }
            }
        }
    }

    fun play(effect: SoundEffect, enabled: Boolean) {
        if (!enabled || released) return
        val pool = soundPool ?: return
        val id = soundIds[effect] ?: return
        if (id !in loadedIds) return
        runCatching {
            pool.play(id, effect.volume, effect.volume, 1, 0, 1.0f)
        }
    }

    fun release() {
        released = true
        scope.cancel()
        runCatching { soundPool?.release() }
        soundIds.clear()
        loadedIds.clear()
    }

    private fun synthesize(effect: SoundEffect): ShortArray = when (effect) {
        SoundEffect.EAT -> concat(
            tone(523.25, 42, 0.45),
            tone(783.99, 43, 0.50)
        )
        SoundEffect.BONUS -> concat(
            tone(659.25, 55, 0.48),
            tone(880.00, 55, 0.52),
            tone(1318.51, 70, 0.56)
        )
        SoundEffect.TURN -> tone(320.0, 18, 0.25)
        SoundEffect.GAME_OVER -> concat(
            tone(392.00, 95, 0.46),
            tone(311.13, 100, 0.44),
            tone(233.08, 125, 0.42)
        )
        SoundEffect.VICTORY -> concat(
            tone(523.25, 80, 0.46),
            tone(659.25, 80, 0.48),
            tone(783.99, 80, 0.52),
            tone(1046.50, 140, 0.56)
        )
    }

    private fun tone(freqHz: Double, durationMs: Int, amplitude: Double): ShortArray {
        val count = (SAMPLE_RATE * durationMs / 1000.0).toInt().coerceAtLeast(1)
        val samples = ShortArray(count)
        val attackSamples = (count * 0.14).toInt().coerceAtLeast(1)
        val releaseSamples = (count * 0.28).toInt().coerceAtLeast(1)
        for (i in 0 until count) {
            val env = when {
                i < attackSamples -> i.toDouble() / attackSamples
                i > count - releaseSamples -> (count - i).toDouble() / releaseSamples
                else -> 1.0
            }.coerceIn(0.0, 1.0)
            val t = i.toDouble() / SAMPLE_RATE
            val fundamental = sin(2.0 * PI * freqHz * t)
            val harmonic = 0.22 * sin(4.0 * PI * freqHz * t)
            val value = (fundamental + harmonic) * amplitude * env
            samples[i] = (value * Short.MAX_VALUE).toInt()
                .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                .toShort()
        }
        return samples
    }

    private fun concat(vararg arrays: ShortArray): ShortArray {
        val total = arrays.sumOf { it.size }
        val result = ShortArray(total)
        var offset = 0
        for (arr in arrays) {
            arr.copyInto(result, offset)
            offset += arr.size
        }
        return result
    }

    private fun writeWav(file: File, samples: ShortArray) {
        val dataSize = samples.size * 2
        val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray(Charsets.US_ASCII))
            putInt(36 + dataSize)
            put("WAVE".toByteArray(Charsets.US_ASCII))
            put("fmt ".toByteArray(Charsets.US_ASCII))
            putInt(16) // PCM chunk size
            putShort(1) // AudioFormat = PCM
            putShort(1) // Channels = Mono
            putInt(SAMPLE_RATE)
            putInt(SAMPLE_RATE * 2) // ByteRate
            putShort(2) // BlockAlign
            putShort(16) // BitsPerSample
            put("data".toByteArray(Charsets.US_ASCII))
            putInt(dataSize)
        }
        val pcm = ByteBuffer.allocate(dataSize).order(ByteOrder.LITTLE_ENDIAN)
        for (s in samples) {
            pcm.putShort(s)
        }
        FileOutputStream(file).use { out ->
            out.write(header.array())
            out.write(pcm.array())
        }
    }

    companion object {
        private const val SAMPLE_RATE = 22050
    }
}
