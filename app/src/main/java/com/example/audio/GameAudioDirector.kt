package com.example.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.speech.tts.TextToSpeech
import android.util.Log
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import java.util.Locale
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.sin

enum class VoiceLang { EN, ID }

enum class SoundFx {
    GUNFIRE,
    LASER,
    PLASMA,
    MISSILE_LAUNCH,
    EXPLOSION,
    SHIELD_UP,
    ITEM_PICKUP,
    DIVINE_POWER,
    EVIL_BOSS,
    MBG_MAGNET_CHIME,
    MBG_BOSS_ALERT
}

data class AudioSettings(
    val voiceVolume: Float = 0.85f,
    val sfxVolume: Float = 0.75f,
    val musicVolume: Float = 0.40f
)

object VoiceLocaleResolver {
    private val idKeywords = listOf(
        "saya", "ayo", "musuh", "semua", "mesin", "kekuatan", "nampan", "berubah", "serang", "terdeteksi"
    )

    fun resolveLocaleForPhrase(phrase: String): Locale {
        val lower = phrase.lowercase(Locale.ROOT)
        return if (idKeywords.any { lower.contains(it) }) {
            Locale.forLanguageTag("id-ID")
        } else {
            Locale.US
        }
    }
}

class GameAudioDirector(context: Context) {
    private val appContext = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    private var enTts: TextToSpeech? = null
    private var idTts: TextToSpeech? = null
    @Volatile private var enReady = false
    @Volatile private var idReady = false

    @Volatile var settings: AudioSettings = AudioSettings()
    private var lastVoiceSpokenAtMs = 0L
    private var lastVoicePhrase = ""
    private var musicJob: Job? = null

    init {
        try {
            enTts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val res = enTts?.setLanguage(Locale.US) ?: TextToSpeech.LANG_MISSING_DATA
                    enReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
                    enTts?.setPitch(1.02f)
                    enTts?.setSpeechRate(1.06f)
                }
            }
            idTts = TextToSpeech(appContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    val res = idTts?.setLanguage(Locale.forLanguageTag("id-ID")) ?: TextToSpeech.LANG_MISSING_DATA
                    idReady = res != TextToSpeech.LANG_MISSING_DATA && res != TextToSpeech.LANG_NOT_SUPPORTED
                    idTts?.setPitch(1.0f)
                    idTts?.setSpeechRate(1.04f)
                }
            }
        } catch (t: Throwable) {
            Log.w("GameAudioDirector", "TTS initialization skipped: ${t.message}")
        }
    }

    fun speak(phrase: String, lang: VoiceLang, urgent: Boolean = false, nowMs: Long = System.currentTimeMillis()) {
        if (settings.voiceVolume <= 0.02f) return
        val minCooldown = if (urgent) 900L else 2200L
        if (nowMs - lastVoiceSpokenAtMs < minCooldown) return
        if (phrase == lastVoicePhrase && nowMs - lastVoiceSpokenAtMs < 4500L) return

        lastVoiceSpokenAtMs = nowMs
        lastVoicePhrase = phrase

        try {
            val engine = if (lang == VoiceLang.EN) enTts else idTts
            val ready = if (lang == VoiceLang.EN) enReady else idReady
            if (engine != null && ready) {
                val queueMode = if (urgent) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD
                val params = android.os.Bundle().apply {
                    putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, settings.voiceVolume.coerceIn(0f, 1f))
                }
                engine.speak(phrase, queueMode, params, "voice_${nowMs}")
            }
        } catch (t: Throwable) {
            Log.w("GameAudioDirector", "TTS speak error: ${t.message}")
        }
    }

    fun resolveLocaleForPhrase(phrase: String): Locale = VoiceLocaleResolver.resolveLocaleForPhrase(phrase)

    fun playFx(fx: SoundFx) {
        val vol = settings.sfxVolume
        if (vol <= 0.02f) return
        scope.launch {
            playSynthesizedTone(fx, vol)
        }
    }

    fun startAmbientMusic() {
        if (musicJob?.isActive == true) return
        musicJob = scope.launch {
            val bassNotes = floatArrayOf(110f, 110f, 130.81f, 98f, 110f, 146.83f, 130.81f, 98f)
            var step = 0
            while (isActive) {
                val vol = settings.musicVolume
                if (vol > 0.02f) {
                    val freq = bassNotes[step % bassNotes.size]
                    playPcmBuffer(generatePulseWave(freq, 260, vol * 0.22f))
                }
                step++
                delay(420L)
            }
        }
    }

    fun stopAmbientMusic() {
        musicJob?.cancel()
        musicJob = null
    }

    private fun playSynthesizedTone(fx: SoundFx, vol: Float) {
        val pcm = when (fx) {
            SoundFx.GUNFIRE -> generateSweep(440f, 160f, 48, vol * 0.35f)
            SoundFx.LASER -> generateSweep(1350f, 380f, 75, vol * 0.42f)
            SoundFx.PLASMA -> generateSweep(620f, 210f, 95, vol * 0.45f)
            SoundFx.MISSILE_LAUNCH -> generateSweep(240f, 780f, 180, vol * 0.55f)
            SoundFx.EXPLOSION -> generateNoiseBurst(210, vol * 0.65f)
            SoundFx.SHIELD_UP -> generateSweep(360f, 880f, 160, vol * 0.45f)
            SoundFx.ITEM_PICKUP -> generateArpeggio(floatArrayOf(523.25f, 659.25f, 783.99f), 55, vol * 0.45f)
            SoundFx.DIVINE_POWER -> generateArpeggio(floatArrayOf(523.25f, 659.25f, 783.99f, 1046.5f), 75, vol * 0.55f)
            SoundFx.EVIL_BOSS -> generateSweep(150f, 55f, 260, vol * 0.65f)
            SoundFx.MBG_MAGNET_CHIME -> generateArpeggio(floatArrayOf(880f, 698.46f, 987.77f), 50, vol * 0.45f)
            SoundFx.MBG_BOSS_ALERT -> generateArpeggio(floatArrayOf(440f, 554.37f, 659.25f, 440f), 70, vol * 0.60f)
        }
        playPcmBuffer(pcm)
    }

    private fun playPcmBuffer(samples: ShortArray) {
        try {
            val sampleRate = 22050
            val minBuf = AudioTrack.getMinBufferSize(
                sampleRate,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT
            )
            if (minBuf <= 0) return
            val track = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_GAME)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
                        .build()
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(sampleRate)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build()
                )
                .setBufferSizeInBytes(maxOf(minBuf, samples.size * 2))
                .setTransferMode(AudioTrack.MODE_STATIC)
                .build()
            track.write(samples, 0, samples.size)
            track.play()
            Thread.sleep((samples.size * 1000L / sampleRate) + 15L)
            track.release()
        } catch (_: Throwable) {
            // Safe no-op in headless/JVM test environments
        }
    }

    private fun generateSweep(startHz: Float, endHz: Float, durationMs: Int, gain: Float): ShortArray {
        val sampleRate = 22050
        val count = (sampleRate * durationMs) / 1000
        val out = ShortArray(count)
        var phase = 0.0
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val freq = startHz + (endHz - startHz) * t
            phase += 2.0 * PI * freq / sampleRate
            val env = (1f - t) * gain
            out[i] = (sin(phase) * env * 28000f).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun generatePulseWave(freq: Float, durationMs: Int, gain: Float): ShortArray {
        val sampleRate = 22050
        val count = (sampleRate * durationMs) / 1000
        val out = ShortArray(count)
        for (i in 0 until count) {
            val t = i.toFloat() / count
            val env = exp(-t * 3.0f) * gain
            val s = sin(2.0 * PI * freq * i / sampleRate)
            out[i] = (s * env * 24000f).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun generateNoiseBurst(durationMs: Int, gain: Float): ShortArray {
        val sampleRate = 22050
        val count = (sampleRate * durationMs) / 1000
        val out = ShortArray(count)
        var seed = 1337
        for (i in 0 until count) {
            seed = seed * 1664525 + 1013904223
            val n = ((seed ushr 16) and 0xFFFF) / 32768f - 1f
            val t = i.toFloat() / count
            val env = (1f - t) * (1f - t) * gain
            out[i] = (n * env * 30000f).toInt().coerceIn(-32767, 32767).toShort()
        }
        return out
    }

    private fun generateArpeggio(freqs: FloatArray, stepMs: Int, gain: Float): ShortArray {
        val sampleRate = 22050
        val stepCount = (sampleRate * stepMs) / 1000
        val out = ShortArray(stepCount * freqs.size)
        for (nIdx in freqs.indices) {
            val f = freqs[nIdx]
            for (i in 0 until stepCount) {
                val t = i.toFloat() / stepCount
                val env = (1f - t * 0.4f) * gain
                val v = sin(2.0 * PI * f * i / sampleRate) * env * 26000f
                out[nIdx * stepCount + i] = v.toInt().coerceIn(-32767, 32767).toShort()
            }
        }
        return out
    }

    fun release() {
        stopAmbientMusic()
        try {
            enTts?.stop()
            enTts?.shutdown()
            idTts?.stop()
            idTts?.shutdown()
        } catch (_: Throwable) {
        }
    }
}
