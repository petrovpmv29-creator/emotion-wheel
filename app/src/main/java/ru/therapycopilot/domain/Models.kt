package ru.therapycopilot.domain

enum class SessionMode { DEMO, TRAINING }

enum class Approach(val label: String) {
    AUTO("Авто"),
    ACT("ACT"),
    CBT("КПТ"),
    MI("МИ"),
}

enum class SpeakerRole(val label: String) {
    CLIENT("Клиент"),
    SPECIALIST("Специалист"),
    UNCLEAR("Неясно"),
}

enum class HintKind {
    QUESTION,
    REFLECTION,
    PAUSE,
    CLARIFY_ROLE,
    SAFETY,
}

data class Utterance(
    val id: Long,
    val text: String,
    val role: SpeakerRole,
)

data class Hint(
    val kind: HintKind,
    val approach: Approach,
    val phrase: String,
    val rationale: String,
    val speak: Boolean,
)

data class HintRequest(
    val goal: String,
    val selectedApproach: Approach,
    val utterances: List<Utterance>,
    val previousPhrases: List<String>,
    val elapsedSeconds: Int,
    val speechInProgress: Boolean,
)

interface HintEngine {
    val title: String
    fun suggest(request: HintRequest): Hint
}

object SafetyCopy {
    const val MESSAGE =
        "Оцените безопасность напрямую. Действуйте по своему кризисному протоколу"
}

fun wordCount(text: String): Int =
    text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.size
