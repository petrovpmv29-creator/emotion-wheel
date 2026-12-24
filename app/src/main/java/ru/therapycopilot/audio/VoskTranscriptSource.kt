package ru.therapycopilot.audio

import android.annotation.SuppressLint
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import ru.therapycopilot.domain.SessionController
import java.io.File
import kotlin.concurrent.thread

class VoskTranscriptSource(
    private val modelDir: File,
    private val session: SessionController,
    private val builtInMic: () -> AudioDeviceInfo?,
) : TranscriptSource {
    override val label: String = "Локальное распознавание Vosk"

    @Volatile private var running = false
    private var worker: Thread? = null
    private var recorder: AudioRecord? = null

    @SuppressLint("MissingPermission")
    override fun start(onEvent: (TranscriptEvent) -> Unit, onRoute: (String) -> Unit) {
        stop()
        running = true
        worker = thread(name = "vosk-capture", isDaemon = true) {
            var model: Model? = null
            var recognizer: Recognizer? = null
            try {
                model = Model(modelDir.absolutePath)
                recognizer = Recognizer(model, 16_000f)
                val min = AudioRecord.getMinBufferSize(
                    16_000,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                )
                val record = AudioRecord(
                    MediaRecorder.AudioSource.VOICE_RECOGNITION,
                    16_000,
                    AudioFormat.CHANNEL_IN_MONO,
                    AudioFormat.ENCODING_PCM_16BIT,
                    min * 2,
                )
                recorder = record
                builtInMic()?.let { record.setPreferredDevice(it) }
                record.startRecording()
                onRoute(DeviceMapping.labelOf(record.routedDevice))
                val buffer = ShortArray(min.coerceAtLeast(2048))
                while (running) {
                    val read = record.read(buffer, 0, buffer.size)
                    if (read <= 0) continue
                    session.appendPcm(buffer, read)
                    val accepted = recognizer.acceptWaveForm(buffer, read)
                    if (accepted) {
                        val text = extract(recognizer.result, "text")
                        if (text.isNotBlank()) onEvent(TranscriptEvent(text, isFinal = true))
                    } else {
                        val partial = extract(recognizer.partialResult, "partial")
                        if (partial.isNotBlank()) onEvent(TranscriptEvent(partial, isFinal = false))
                    }
                    onRoute(DeviceMapping.labelOf(record.routedDevice))
                }
                val tail = extract(recognizer.finalResult, "text")
                if (tail.isNotBlank()) onEvent(TranscriptEvent(tail, isFinal = true))
            } catch (_: Exception) {
                onEvent(TranscriptEvent("", isFinal = false))
                onRoute("микрофон недоступен")
            } finally {
                runCatching { recorder?.stop() }
                recorder?.release()
                recorder = null
                recognizer?.close()
                model?.close()
            }
        }
    }

    override fun stop() {
        running = false
        runCatching { recorder?.stop() }
        worker?.join(500)
        worker = null
    }

    private fun extract(json: String, key: String): String =
        runCatching { JSONObject(json).optString(key) }.getOrDefault("").trim()
}
