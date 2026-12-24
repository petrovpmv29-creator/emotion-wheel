package ru.therapycopilot.domain

data class SessionSnapshot(
    val mode: SessionMode? = null,
    val approach: Approach = Approach.AUTO,
    val goal: String = "",
    val plannedMinutes: Int = 45,
    val active: Boolean = false,
    val paused: Boolean = false,
    val speechInProgress: Boolean = false,
    val utterances: List<Utterance> = emptyList(),
    val hints: List<Hint> = emptyList(),
    val pendingHint: Boolean = false,
    val sessionEpoch: Long = 0,
    val voiceEnabled: Boolean = false,
    val status: String = "Сессия не начата. Микрофон выключен.",
)

/**
 * Состояние учебной встречи только в памяти.
 * Завершение очищает реплики, цель, подсказки и ожидания.
 */
class SessionController(
    private val engine: HintEngine = RulesHintEngine(),
) {
    private var nextId = 1L
    private var snapshot = SessionSnapshot()
    private val pcmRing = ShortArray(16_000 * 2)
    private var pcmSize = 0

    fun current(): SessionSnapshot = snapshot

    fun ringSampleCount(): Int = pcmSize

    fun start(
        mode: SessionMode,
        approach: Approach,
        goal: String,
        plannedMinutes: Int = 45,
    ) {
        clearSensitive()
        snapshot = SessionSnapshot(
            mode = mode,
            approach = approach,
            goal = goal.trim(),
            plannedMinutes = plannedMinutes.coerceAtLeast(1),
            active = true,
            paused = false,
            sessionEpoch = snapshot.sessionEpoch + 1,
            status = if (mode == SessionMode.DEMO) {
                "Демо. Микрофон выключен."
            } else {
                "Тренировка. Микрофон может слышать обоих участников."
            },
        )
    }

    fun appendPcm(samples: ShortArray, count: Int) {
        if (!snapshot.active || snapshot.paused) return
        var index = 0
        while (index < count) {
            pcmRing[pcmSize % pcmRing.size] = samples[index]
            pcmSize++
            index++
        }
        if (pcmSize > pcmRing.size) pcmSize = pcmRing.size
    }

    fun setSpeechInProgress(inProgress: Boolean) {
        if (!snapshot.active || snapshot.paused) return
        snapshot = snapshot.copy(speechInProgress = inProgress)
        if (inProgress) {
            // Новая речь отменяет ожидание и не копит очередь подсказок.
            snapshot = snapshot.copy(pendingHint = false)
        }
    }

    fun addUtterance(text: String, role: SpeakerRole) {
        if (!snapshot.active || snapshot.paused) return
        val cleaned = text.trim()
        if (cleaned.isEmpty()) return
        val next = (snapshot.utterances + Utterance(nextId++, cleaned, role)).takeLast(12)
        snapshot = snapshot.copy(
            utterances = next,
            speechInProgress = false,
            status = "Реплика сохранена только до конца встречи.",
        )
    }

    fun correctLastRole(role: SpeakerRole) {
        if (!snapshot.active || snapshot.utterances.isEmpty()) return
        val updated = snapshot.utterances.toMutableList()
        val last = updated.last()
        updated[updated.lastIndex] = last.copy(role = role)
        snapshot = snapshot.copy(utterances = updated)
    }

    fun requestHint(alternative: Boolean, elapsedSeconds: Int): Hint? {
        if (!snapshot.active || snapshot.paused) return null
        if (snapshot.speechInProgress) {
            snapshot = snapshot.copy(
                pendingHint = true,
                status = "Человек ещё говорит. Подсказка появится после паузы.",
            )
            return null
        }
        return produceHint(alternative, elapsedSeconds)
    }

    fun onPauseReached(elapsedSeconds: Int): Hint? {
        if (!snapshot.active || snapshot.paused || !snapshot.pendingHint || snapshot.speechInProgress) {
            return null
        }
        snapshot = snapshot.copy(pendingHint = false)
        return produceHint(alternative = false, elapsedSeconds = elapsedSeconds)
    }

    fun pause(reason: String) {
        if (!snapshot.active) return
        pcmRing.fill(0)
        pcmSize = 0
        snapshot = snapshot.copy(
            paused = true,
            pendingHint = false,
            speechInProgress = false,
            voiceEnabled = false,
            status = reason,
        )
    }

    fun resumeAfterExplicitAction() {
        if (!snapshot.active || !snapshot.paused) return
        snapshot = snapshot.copy(
            paused = false,
            voiceEnabled = false,
            status = "Встреча продолжена вручную. Голос снова выключен до проверки.",
        )
    }

    fun finish() {
        clearSensitive()
        snapshot = SessionSnapshot(
            sessionEpoch = snapshot.sessionEpoch + 1,
            status = "Встреча завершена. Реплики, цель и подсказки очищены.",
        )
    }

    fun setVoiceEnabled(enabled: Boolean) {
        if (!snapshot.active || snapshot.paused) return
        snapshot = snapshot.copy(voiceEnabled = enabled)
    }

    fun acceptsEpoch(epoch: Long): Boolean = snapshot.active && snapshot.sessionEpoch == epoch

    private fun produceHint(alternative: Boolean, elapsedSeconds: Int): Hint {
        val previous = if (alternative) snapshot.hints.map { it.phrase } else snapshot.hints.map { it.phrase }
        val hint = engine.suggest(
            HintRequest(
                goal = snapshot.goal,
                selectedApproach = snapshot.approach,
                utterances = snapshot.utterances,
                previousPhrases = previous,
                elapsedSeconds = elapsedSeconds,
                speechInProgress = false,
            ),
        )
        snapshot = snapshot.copy(
            hints = snapshot.hints + hint,
            pendingHint = false,
            status = if (hint.kind == HintKind.SAFETY) hint.phrase else "Подсказка готова.",
        )
        return hint
    }

    private fun clearSensitive() {
        pcmRing.fill(0)
        pcmSize = 0
        nextId = 1L
        snapshot = snapshot.copy(
            goal = "",
            utterances = emptyList(),
            hints = emptyList(),
            pendingHint = false,
            speechInProgress = false,
            active = false,
            paused = false,
            voiceEnabled = false,
        )
    }
}
