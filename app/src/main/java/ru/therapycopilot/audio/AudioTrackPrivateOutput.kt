package ru.therapycopilot.audio

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioDeviceCallback
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.os.Handler
import android.os.Looper
import ru.therapycopilot.domain.AudioRoutePolicy
import ru.therapycopilot.domain.OutputDevice

class AudioTrackPrivateOutput(
    context: Context,
    private val onRouteLost: () -> Unit,
) : PrivateAudioOutput {
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    private val main = Handler(Looper.getMainLooper())
    private var track: AudioTrack? = null
    private var lastRoute: String = "выход не выбран"

    private val callback = object : AudioDeviceCallback() {
        override fun onAudioDevicesRemoved(removedDevices: Array<out AudioDeviceInfo>) {
            stopAndClear()
            main.post { onRouteLost() }
        }

        override fun onAudioDevicesAdded(addedDevices: Array<out AudioDeviceInfo>) {
            stopAndClear()
            main.post { onRouteLost() }
        }
    }

    init {
        audioManager.registerAudioDeviceCallback(callback, main)
    }

    override fun listOutputs(): List<OutputDevice> =
        audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS)
            .filter { it.isSink }
            .map { DeviceMapping.toOutput(it) }

    override fun playProbe(device: OutputDevice, audio: PcmAudio): RouteCheck =
        play(device, audio, requireConfirmedRoute = true)

    override fun playHint(device: OutputDevice, audio: PcmAudio): RouteCheck =
        play(device, audio, requireConfirmedRoute = true)

    override fun stopAndClear() {
        track?.pause()
        track?.flush()
        track?.stop()
        track?.release()
        track = null
    }

    override fun currentRouteLabel(): String = lastRoute

    fun release() {
        stopAndClear()
        audioManager.unregisterAudioDeviceCallback(callback)
    }

    private fun play(device: OutputDevice, audio: PcmAudio, requireConfirmedRoute: Boolean): RouteCheck {
        stopAndClear()
        if (!AudioRoutePolicy.canOfferAsCandidate(device.kind)) {
            return RouteCheck(false, null, DeviceMapping.kindLabel(device.kind), "Этот выход не считается наушником.")
        }
        val info = audioManager.getDevices(AudioManager.GET_DEVICES_OUTPUTS).firstOrNull { it.id == device.id }
            ?: return RouteCheck(false, null, "устройство пропало", "Устройство больше не подключено.")

        val min = AudioTrack.getMinBufferSize(
            audio.sampleRate,
            AudioFormat.CHANNEL_OUT_MONO,
            AudioFormat.ENCODING_PCM_16BIT,
        )
        val created = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_MEDIA)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build(),
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(audio.sampleRate)
                    .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                    .build(),
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(min * 2)
            .build()
        track = created
        created.preferredDevice = info
        created.play()

        val silence = ShortArray(audio.sampleRate / 5)
        created.write(silence, 0, silence.size)
        val routed = created.routedDevice
        lastRoute = DeviceMapping.labelOf(routed)
        val actualId = routed?.id
        val actualKind = routed?.let { DeviceMapping.kindOf(it.type) }
        val routeOk = actualId == device.id && actualKind != null && !AudioRoutePolicy.isAlwaysBlocked(actualKind)
        if (!routeOk || !requireConfirmedRoute) {
            stopAndClear()
            return RouteCheck(
                accepted = false,
                actualRouteId = actualId,
                actualRouteLabel = lastRoute,
                reason = "Фактический маршрут не совпал с выбранным наушником. Звук не передан.",
            )
        }
        created.write(audio.samples, 0, audio.samples.size)
        // Дождаться окончания короткой фразы, не меняя системную громкость.
        val millis = (audio.samples.size * 1000L / audio.sampleRate).coerceAtMost(8_000L)
        Thread.sleep(millis)
        val after = created.routedDevice
        lastRoute = DeviceMapping.labelOf(after)
        if (after?.id != device.id) {
            stopAndClear()
            return RouteCheck(false, after?.id, lastRoute, "Маршрут изменился во время фразы.")
        }
        stopAndClear()
        return RouteCheck(true, after.id, lastRoute, "Маршрут совпал с выбранным устройством.")
    }
}
