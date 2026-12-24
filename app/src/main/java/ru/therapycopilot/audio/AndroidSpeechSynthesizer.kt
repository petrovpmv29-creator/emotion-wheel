package ru.therapycopilot.audio

import android.content.Context
import android.os.Bundle
import android.os.ParcelFileDescriptor
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.ByteArrayOutputStream
import java.util.Locale
import java.util.UUID
import kotlin.coroutines.resume

/**
 * Локальный синтез: PCM читается из канала в память.
 * Системный speak напрямую не вызывается.
 */
class AndroidSpeechSynthesizer(context: Context) : SpeechSynthesizer {
    private val appContext = context.applicationContext
    private var tts: TextToSpeech? = null
    private var ready = false

    init {
        tts = TextToSpeech(appContext) { status ->
            ready = status == TextToSpeech.SUCCESS
            if (ready) {
                offlineRussianVoice()?.let { tts?.voice = it }
            }
        }
    }

    override fun availableOfflineRussian(): Boolean = ready && offlineRussianVoice() != null

    override suspend fun synthesizeRussian(text: String): PcmAudio? {
        val engine = tts ?: return null
        val voice = offlineRussianVoice() ?: return null
        engine.voice = voice
        engine.language = Locale("ru", "RU")
        val pipe = ParcelFileDescriptor.createPipe()
        val readSide = pipe[0]
        val writeSide = pipe[1]
        val id = UUID.randomUUID().toString()
        val bytes = ByteArrayOutputStream()
        val reader = Thread {
            ParcelFileDescriptor.AutoCloseInputStream(readSide).use { input ->
                input.copyTo(bytes)
            }
        }
        reader.start()
        val ok = suspendCancellableCoroutine { continuation ->
            engine.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) {
                    runCatching { writeSide.close() }
                    if (continuation.isActive) continuation.resume(true)
                }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    runCatching { writeSide.close() }
                    if (continuation.isActive) continuation.resume(false)
                }
            })
            continuation.invokeOnCancellation {
                engine.stop()
                runCatching { writeSide.close() }
            }
            val params = Bundle()
            val result = engine.synthesizeToFile(text, params, writeSide, id)
            if (result != TextToSpeech.SUCCESS) {
                runCatching { writeSide.close() }
                if (continuation.isActive) continuation.resume(false)
            }
        }
        reader.join(4_000)
        if (!ok) return null
        return wavToPcm(bytes.toByteArray())
    }

    override fun cancel() {
        tts?.stop()
    }

    fun shutdown() {
        tts?.stop()
        tts?.shutdown()
        tts = null
    }

    private fun offlineRussianVoice(): Voice? {
        val voices = tts?.voices ?: return null
        return voices.firstOrNull { voice ->
            voice.locale.language == "ru" &&
                !voice.isNetworkConnectionRequired &&
                !voice.features.orEmpty().contains(TextToSpeech.Engine.KEY_FEATURE_NETWORK_SYNTHESIS)
        }
    }

    private fun wavToPcm(wav: ByteArray): PcmAudio? {
        if (wav.size < 44) return null
        val sampleRate = leInt(wav, 24)
        val bits = leShort(wav, 34)
        if (bits != 16 || sampleRate <= 0) return null
        var offset = 12
        var dataOffset = -1
        var dataSize = 0
        while (offset + 8 <= wav.size) {
            val chunk = String(wav, offset, 4, Charsets.US_ASCII)
            val size = leInt(wav, offset + 4)
            if (chunk == "data") {
                dataOffset = offset + 8
                dataSize = size
                break
            }
            offset += 8 + size
        }
        if (dataOffset < 0) return null
        val end = (dataOffset + dataSize).coerceAtMost(wav.size)
        val sampleCount = (end - dataOffset) / 2
        val samples = ShortArray(sampleCount)
        var i = 0
        var p = dataOffset
        while (i < sampleCount) {
            val lo = wav[p].toInt() and 0xff
            val hi = wav[p + 1].toInt()
            samples[i] = ((hi shl 8) or lo).toShort()
            i++
            p += 2
        }
        return PcmAudio(samples, sampleRate)
    }

    private fun leInt(data: ByteArray, offset: Int): Int {
        return (data[offset].toInt() and 0xff) or
            ((data[offset + 1].toInt() and 0xff) shl 8) or
            ((data[offset + 2].toInt() and 0xff) shl 16) or
            ((data[offset + 3].toInt() and 0xff) shl 24)
    }

    private fun leShort(data: ByteArray, offset: Int): Int {
        return (data[offset].toInt() and 0xff) or ((data[offset + 1].toInt() and 0xff) shl 8)
    }
}
