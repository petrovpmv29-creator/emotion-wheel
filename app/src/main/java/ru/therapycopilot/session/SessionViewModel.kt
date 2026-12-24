package ru.therapycopilot.session

import android.app.Application
import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import ru.therapycopilot.audio.AndroidSpeechSynthesizer
import ru.therapycopilot.audio.AudioTrackPrivateOutput
import ru.therapycopilot.audio.DeviceMapping
import ru.therapycopilot.audio.ModelStore
import ru.therapycopilot.audio.PcmAudio
import ru.therapycopilot.audio.TranscriptEvent
import ru.therapycopilot.audio.VoskTranscriptSource
import ru.therapycopilot.domain.Approach
import ru.therapycopilot.domain.AudioRoutePolicy
import ru.therapycopilot.domain.DemoScript
import ru.therapycopilot.domain.DemoScripts
import ru.therapycopilot.domain.Hint
import ru.therapycopilot.domain.HintKind
import ru.therapycopilot.domain.OutputDevice
import ru.therapycopilot.domain.RulesHintEngine
import ru.therapycopilot.domain.SessionController
import ru.therapycopilot.domain.SessionMode
import ru.therapycopilot.domain.SpeakerRole

data class CopilotUiState(
    val screen: Screen = Screen.START,
    val mode: SessionMode = SessionMode.DEMO,
    val approach: Approach = Approach.AUTO,
    val goal: String = "",
    val plannedMinutes: Int = 45,
    val consent: Boolean = false,
    val scriptId: String = DemoScripts.all.first().id,
    val demoIndex: Int = 0,
    val elapsedSeconds: Int = 0,
    val micLabel: String = "Микрофон выключен",
    val inputRoute: String = "нет",
    val outputRoute: String = "нет",
    val lastLine: String = "",
    val lastRole: SpeakerRole = SpeakerRole.UNCLEAR,
    val partial: String = "",
    val hint: Hint? = null,
    val status: String = "При открытии ничего не записывается.",
    val modelReady: Boolean = false,
    val modelMessage: String = "",
    val outputs: List<OutputDevice> = emptyList(),
    val selectedOutputId: Int? = null,
    val awaitingHeadphoneConfirm: Boolean = false,
    val probePassed: Boolean = false,
    val voiceEnabled: Boolean = false,
    val synthesizerReady: Boolean = false,
    val engineTitle: String = RulesHintEngine().title,
    val busy: Boolean = false,
    val paused: Boolean = false,
)

enum class Screen { START, CONSENT, SESSION }

class SessionViewModel(application: Application) : AndroidViewModel(application) {
    private val controller = SessionController()
    private val modelStore = ModelStore(application)
    private val synthesizer = AndroidSpeechSynthesizer(application)
    private val audioManager = application.getSystemService(AudioManager::class.java)
    private val output = AudioTrackPrivateOutput(application) { onPrivateRouteLost() }
    private var transcript: VoskTranscriptSource? = null
    private var timerJob: Job? = null
    private var partialJob: Job? = null
    private var hintToken = 0
    private var confirmedHeadphone = false
    private var probeDeviceId: Int? = null

    private val focusRequest = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT)
        .setAudioAttributes(
            AudioAttributes.Builder()
                .setUsage(AudioAttributes.USAGE_MEDIA)
                .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                .build(),
        )
        .setOnAudioFocusChangeListener { change ->
            if (change <= AudioManager.AUDIOFOCUS_LOSS_TRANSIENT) {
                pauseInternal("Потерян аудиофокус. Нажмите продолжение сами, автозапуска нет.")
            }
        }
        .build()

    private val _state = MutableStateFlow(
        CopilotUiState(
            modelReady = modelStore.isReady(),
            modelMessage = modelHint(),
            synthesizerReady = false,
        ),
    )
    val state: StateFlow<CopilotUiState> = _state

    init {
        viewModelScope.launch {
            delay(400)
            _state.update { it.copy(synthesizerReady = synthesizer.availableOfflineRussian()) }
        }
    }

    fun setMode(mode: SessionMode) = _state.update { it.copy(mode = mode, consent = false) }
    fun setApproach(approach: Approach) = _state.update { it.copy(approach = approach) }
    fun setGoal(goal: String) = _state.update { it.copy(goal = goal) }
    fun setScript(id: String) {
        val script = DemoScripts.all.first { it.id == id }
        _state.update {
            it.copy(
                scriptId = id,
                goal = script.goal,
                approach = script.approach,
            )
        }
    }

    fun setConsent(value: Boolean) = _state.update { it.copy(consent = value) }

    fun refreshOutputs() {
        _state.update { it.copy(outputs = output.listOutputs(), outputRoute = output.currentRouteLabel()) }
    }

    fun selectOutput(device: OutputDevice) {
        output.stopAndClear()
        synthesizer.cancel()
        confirmedHeadphone = false
        probeDeviceId = null
        val blocked = AudioRoutePolicy.isAlwaysBlocked(device.kind)
        _state.update {
            it.copy(
                selectedOutputId = device.id,
                awaitingHeadphoneConfirm = !blocked && AudioRoutePolicy.needsHeadphoneConfirmation(device.kind),
                probePassed = false,
                voiceEnabled = false,
                status = if (blocked) {
                    "Динамик, автомобиль и похожие выходы для голоса не используются."
                } else if (AudioRoutePolicy.needsHeadphoneConfirmation(device.kind)) {
                    "Подтвердите, что это наушник, а не колонка или автомобиль."
                } else {
                    "Наушник выбран. Сначала выполните проверку звука."
                },
            )
        }
    }

    fun confirmSelectedIsHeadphone(isHeadphone: Boolean) {
        confirmedHeadphone = isHeadphone
        _state.update {
            it.copy(
                awaitingHeadphoneConfirm = false,
                status = if (isHeadphone) {
                    "Тип подтверждён. Выполните проверку звука."
                } else {
                    "Устройство не отмечено как наушник. Останется только текст."
                },
            )
        }
    }

    fun requestStart(permissionGranted: Boolean) {
        val current = _state.value
        if (current.mode == SessionMode.TRAINING) {
            _state.update { it.copy(screen = Screen.CONSENT) }
            return
        }
        beginSession(permissionGranted = false)
    }

    fun confirmTraining(permissionGranted: Boolean) {
        if (!_state.value.consent) {
            _state.update { it.copy(status = "Нужно подтверждение согласия всех участников учебной беседы.") }
            return
        }
        if (!permissionGranted) {
            _state.update { it.copy(status = "Для тренировки с микрофоном нужно разрешение. Можно остаться в демо.") }
            return
        }
        beginSession(permissionGranted = true)
    }

    fun nextDemoLine() {
        val script = currentScript() ?: return
        val index = _state.value.demoIndex
        if (index >= script.lines.size) {
            _state.update { it.copy(status = "Демо-реплики закончились.") }
            return
        }
        val line = script.lines[index]
        onRecognized(line.text, line.role, fromDemo = true)
        _state.update { it.copy(demoIndex = index + 1) }
    }

    fun submitManual(text: String, role: SpeakerRole) {
        if (text.isBlank()) return
        onRecognized(text.trim(), role, fromDemo = false)
    }

    fun correctRole(role: SpeakerRole) {
        controller.correctLastRole(role)
        publishSession()
    }

    fun requestHint(alternative: Boolean) {
        if (_state.value.busy) return
        val epoch = controller.current().sessionEpoch
        val token = ++hintToken
        val hint = controller.requestHint(alternative, _state.value.elapsedSeconds)
        publishSession()
        if (hint == null) return
        deliverHint(hint, epoch, token)
    }

    fun pause() = pauseInternal("Пауза. Микрофон освобождён, звук остановлен.")

    fun resumeAfterPause(permissionGranted: Boolean) {
        val snap = controller.current()
        if (!snap.active || !snap.paused) return
        controller.resumeAfterExplicitAction()
        audioManager.requestAudioFocus(focusRequest)
        _state.update {
            it.copy(
                status = controller.current().status,
                voiceEnabled = false,
                probePassed = false,
                paused = false,
            )
        }
        if (snap.mode == SessionMode.TRAINING && permissionGranted && modelStore.isReady()) {
            startListening()
        }
    }

    fun finish() {
        hintToken++
        stopListening()
        output.stopAndClear()
        synthesizer.cancel()
        audioManager.abandonAudioFocusRequest(focusRequest)
        timerJob?.cancel()
        controller.finish()
        confirmedHeadphone = false
        probeDeviceId = null
        _state.update {
            CopilotUiState(
                modelReady = modelStore.isReady(),
                modelMessage = modelHint(),
                synthesizerReady = synthesizer.availableOfflineRussian(),
                status = "Встреча завершена. Данные сессии очищены.",
            )
        }
    }

    fun onBackground() {
        if (controller.current().active) {
            pauseInternal("Приложение свернуто или экран заблокирован. Автоматического продолжения нет.")
        }
    }

    fun importModel(uri: Uri) {
        viewModelScope.launch(Dispatchers.IO) {
            val message = runCatching { modelStore.importFrom(uri) }
                .getOrElse { it.message ?: "Модель не принята." }
            _state.update {
                it.copy(
                    modelReady = modelStore.isReady(),
                    modelMessage = message,
                )
            }
        }
    }

    fun runSoundProbe() {
        val device = selectedDevice() ?: run {
            _state.update { it.copy(status = "Сначала выберите выход.") }
            return
        }
        if (AudioRoutePolicy.isAlwaysBlocked(device.kind)) {
            _state.update { it.copy(status = "Этот выход нельзя использовать для голоса.", probePassed = false) }
            return
        }
        if (AudioRoutePolicy.needsHeadphoneConfirmation(device.kind) && !confirmedHeadphone) {
            _state.update { it.copy(status = "Сначала подтвердите, что устройство — наушник.") }
            return
        }
        if (!AudioRoutePolicy.needsHeadphoneConfirmation(device.kind)) {
            confirmedHeadphone = true
        }
        viewModelScope.launch {
            _state.update { it.copy(busy = true, status = "Идёт проверка звука.") }
            val pcm = withContext(Dispatchers.Default) { synthesizer.synthesizeRussian("Проверка звука") }
            if (pcm == null) {
                _state.update {
                    it.copy(
                        busy = false,
                        probePassed = false,
                        voiceEnabled = false,
                        status = "Локальный русский синтез недоступен. Подсказка останется текстом.",
                    )
                }
                return@launch
            }
            val check = withContext(Dispatchers.IO) { output.playProbe(device, pcm) }
            val passed = check.accepted && check.actualRouteId == device.id
            probeDeviceId = if (passed) device.id else null
            _state.update {
                it.copy(
                    busy = false,
                    probePassed = passed,
                    voiceEnabled = passed,
                    outputRoute = check.actualRouteLabel,
                    status = if (passed) {
                        "Проверка пройдена. Голос можно включить только для этого наушника."
                    } else {
                        check.reason
                    },
                )
            }
            if (passed) controller.setVoiceEnabled(true)
        }
    }

    override fun onCleared() {
        finish()
        output.release()
        synthesizer.shutdown()
    }

    private fun beginSession(permissionGranted: Boolean) {
        val ui = _state.value
        controller.start(ui.mode, ui.approach, ui.goal, ui.plannedMinutes)
        audioManager.requestAudioFocus(focusRequest)
        _state.update {
            it.copy(
                screen = Screen.SESSION,
                demoIndex = 0,
                elapsedSeconds = 0,
                hint = null,
                lastLine = "",
                partial = "",
                status = controller.current().status,
            )
        }
        startTimer()
        if (ui.mode == SessionMode.TRAINING && permissionGranted && modelStore.isReady()) {
            startListening()
        } else if (ui.mode == SessionMode.TRAINING) {
            _state.update {
                it.copy(
                    micLabel = "Распознавание недоступно, можно ввести реплику вручную",
                    status = modelHint(),
                )
            }
        } else {
            _state.update { it.copy(micLabel = "Микрофон выключен") }
        }
    }

    private fun startListening() {
        val source = VoskTranscriptSource(modelStore.modelDir, controller) { builtInMic() }
        transcript = source
        _state.update { it.copy(micLabel = "Микрофон слушает") }
        source.start(
            onEvent = { event -> viewModelScope.launch { onTranscript(event) } },
            onRoute = { route -> _state.update { it.copy(inputRoute = route) } },
        )
    }

    private fun stopListening() {
        transcript?.stop()
        transcript = null
        _state.update { it.copy(micLabel = "Микрофон выключен", partial = "") }
    }

    private fun onTranscript(event: TranscriptEvent) {
        if (!controller.current().active || controller.current().paused) return
        if (event.text.isBlank()) return
        if (!event.isFinal) {
            controller.setSpeechInProgress(true)
            _state.update { it.copy(partial = event.text, lastLine = event.text) }
            partialJob?.cancel()
            partialJob = viewModelScope.launch {
                delay(900)
                controller.setSpeechInProgress(false)
                val pending = controller.onPauseReached(_state.value.elapsedSeconds)
                publishSession()
                if (pending != null) deliverHint(pending, controller.current().sessionEpoch, ++hintToken)
            }
        } else {
            partialJob?.cancel()
            controller.setSpeechInProgress(false)
            onRecognized(event.text, SpeakerRole.UNCLEAR, fromDemo = false)
            val pending = controller.onPauseReached(_state.value.elapsedSeconds)
            if (pending != null) deliverHint(pending, controller.current().sessionEpoch, ++hintToken)
        }
    }

    private fun onRecognized(text: String, role: SpeakerRole, fromDemo: Boolean) {
        controller.setSpeechInProgress(false)
        controller.addUtterance(text, if (fromDemo) role else role)
        publishSession()
    }

    private fun deliverHint(hint: Hint, epoch: Long, token: Int) {
        _state.update { it.copy(hint = hint, busy = hint.speak) }
        if (!hint.speak || hint.kind == HintKind.SAFETY || hint.kind == HintKind.PAUSE) {
            _state.update { it.copy(busy = false) }
            return
        }
        viewModelScope.launch {
            val canSpeak = canSpeakNow()
            if (!canSpeak) {
                _state.update { it.copy(busy = false, status = "Подсказка показана текстом. Голос сейчас недоступен.") }
                return@launch
            }
            val pcm = withContext(Dispatchers.Default) { synthesizer.synthesizeRussian(hint.phrase) }
            if (token != hintToken || !controller.acceptsEpoch(epoch) || controller.current().paused) {
                _state.update { it.copy(busy = false) }
                return@launch
            }
            if (controller.current().speechInProgress) {
                output.stopAndClear()
                synthesizer.cancel()
                _state.update { it.copy(busy = false, status = "Речь возобновилась, озвучка отменена.") }
                return@launch
            }
            val device = selectedDevice()
            if (pcm == null || device == null) {
                _state.update { it.copy(busy = false) }
                return@launch
            }
            val check = withContext(Dispatchers.IO) { output.playHint(device, pcm) }
            if (token != hintToken || !controller.acceptsEpoch(epoch)) {
                output.stopAndClear()
            }
            _state.update {
                it.copy(
                    busy = false,
                    outputRoute = check.actualRouteLabel,
                    status = if (check.accepted) "Подсказка передана в выбранный наушник." else check.reason,
                    voiceEnabled = check.accepted && it.voiceEnabled,
                    probePassed = if (check.accepted) it.probePassed else false,
                )
            }
            if (!check.accepted) {
                probeDeviceId = null
                controller.setVoiceEnabled(false)
            }
        }
    }

    private fun canSpeakNow(): Boolean {
        val ui = _state.value
        val device = selectedDevice() ?: return false
        return AudioRoutePolicy.canPlayVoice(
            voiceEnabled = ui.voiceEnabled && ui.probePassed && synthesizer.availableOfflineRussian(),
            confirmedDeviceId = ui.selectedOutputId,
            confirmedAsHeadphone = confirmedHeadphone || !AudioRoutePolicy.needsHeadphoneConfirmation(device.kind),
            probePassedForDeviceId = probeDeviceId,
            actualRouteId = probeDeviceId,
            actualRouteKind = device.kind,
        )
    }

    private fun pauseInternal(reason: String) {
        hintToken++
        partialJob?.cancel()
        stopListening()
        output.stopAndClear()
        synthesizer.cancel()
        controller.pause(reason)
        _state.update {
            it.copy(
                voiceEnabled = false,
                probePassed = false,
                busy = false,
                status = reason,
                micLabel = "Микрофон выключен",
                paused = true,
            )
        }
        probeDeviceId = null
    }

    private fun onPrivateRouteLost() {
        if (!controller.current().active) return
        pauseInternal("Маршрут звука изменился. Нужна новая проверка, пропущенная фраза не повторяется.")
    }

    private fun publishSession() {
        val snap = controller.current()
        val last = snap.utterances.lastOrNull()
        _state.update {
            it.copy(
                lastLine = last?.text.orEmpty(),
                lastRole = last?.role ?: SpeakerRole.UNCLEAR,
                partial = "",
                status = snap.status,
                hint = snap.hints.lastOrNull() ?: it.hint,
            )
        }
    }

    private fun startTimer() {
        timerJob?.cancel()
        timerJob = viewModelScope.launch {
            while (controller.current().active) {
                delay(1_000)
                if (!controller.current().paused) {
                    _state.update { it.copy(elapsedSeconds = it.elapsedSeconds + 1) }
                }
            }
        }
    }

    private fun currentScript(): DemoScript? =
        DemoScripts.all.firstOrNull { it.id == _state.value.scriptId }

    private fun selectedDevice(): OutputDevice? =
        _state.value.outputs.firstOrNull { it.id == _state.value.selectedOutputId }

    private fun builtInMic(): AudioDeviceInfo? =
        audioManager.getDevices(AudioManager.GET_DEVICES_INPUTS)
            .firstOrNull { it.type == AudioDeviceInfo.TYPE_BUILTIN_MIC }

    private fun modelHint(): String =
        if (modelStore.isReady()) {
            "Локальная модель найдена."
        } else {
            "Модели нет. Демо и ручной ввод доступны. Скачайте vosk-model-small-ru-0.22 с https://alphacephei.com/vosk/models и импортируйте zip. Нужны файлы am/final.mdl, conf/mfcc.conf и graph."
        }
}
