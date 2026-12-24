package ru.therapycopilot.audio

import ru.therapycopilot.domain.OutputDevice
import ru.therapycopilot.domain.SpeakerRole

data class TranscriptEvent(
    val text: String,
    val isFinal: Boolean,
)

interface TranscriptSource {
    val label: String
    fun start(onEvent: (TranscriptEvent) -> Unit, onRoute: (String) -> Unit)
    fun stop()
}

data class PcmAudio(
    val samples: ShortArray,
    val sampleRate: Int,
)

interface SpeechSynthesizer {
    fun availableOfflineRussian(): Boolean
    suspend fun synthesizeRussian(text: String): PcmAudio?
    fun cancel()
}

interface PrivateAudioOutput {
    fun listOutputs(): List<OutputDevice>
    fun playProbe(device: OutputDevice, audio: PcmAudio): RouteCheck
    fun playHint(device: OutputDevice, audio: PcmAudio): RouteCheck
    fun stopAndClear()
    fun currentRouteLabel(): String
}

data class RouteCheck(
    val accepted: Boolean,
    val actualRouteId: Int?,
    val actualRouteLabel: String,
    val reason: String,
)

interface RoleAwareManualInput {
    fun submit(text: String, role: SpeakerRole)
}
