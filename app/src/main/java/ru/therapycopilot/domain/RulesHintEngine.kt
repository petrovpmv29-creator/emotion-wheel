package ru.therapycopilot.domain

/**
 * Прозрачные локальные правила. Это не языковая модель.
 */
class RulesHintEngine : HintEngine {
    override val title: String = "Учебные правила"

    override fun suggest(request: HintRequest): Hint {
        if (request.speechInProgress) {
            return Hint(
                kind = HintKind.PAUSE,
                approach = request.selectedApproach,
                phrase = "",
                rationale = "Речь ещё продолжается. Подсказка подождёт паузу.",
                speak = false,
            )
        }

        val joined = request.utterances.joinToString(" ") { it.text }
        if (looksLikeSafetyConcern(joined)) {
            return Hint(
                kind = HintKind.SAFETY,
                approach = request.selectedApproach,
                phrase = SafetyCopy.MESSAGE,
                rationale = "Обычные подсказки приостановлены. Степень риска приложение не оценивает. Отсутствие такого сигнала не означает, что всё безопасно.",
                speak = false,
            )
        }

        val last = request.utterances.lastOrNull()
        if (last == null || last.role == SpeakerRole.UNCLEAR) {
            return Hint(
                kind = HintKind.CLARIFY_ROLE,
                approach = request.selectedApproach,
                phrase = "Уточните, кто сейчас говорил.",
                rationale = "Роль последней реплики не подтверждена, поэтому содержание не разбирается.",
                speak = false,
            )
        }

        val clientText = request.utterances.lastOrNull { it.role == SpeakerRole.CLIENT }?.text.orEmpty()
        if (clientText.isBlank()) {
            return pause(request.selectedApproach, "Пока нет подтверждённой реплики клиента.")
        }

        if (isThin(clientText) && request.goal.isBlank()) {
            return clarify(request, "Контекста мало: лучше уточнить или промолчать.")
        }

        val approach = resolveApproach(request, clientText)
        val candidates = candidatesFor(approach, clientText)
        val chosen = candidates.firstOrNull { candidate ->
            request.previousPhrases.none { it.equals(candidate, ignoreCase = true) }
        }

        if (chosen == null) {
            return pause(approach, "Подходящие фразы уже предлагались. Повтор не нужен.")
        }

        val kind = if (approach == Approach.MI && chosen.contains(" и ")) {
            HintKind.REFLECTION
        } else if (approach == Approach.MI) {
            HintKind.REFLECTION
        } else {
            HintKind.QUESTION
        }

        return Hint(
            kind = kind,
            approach = approach,
            phrase = chosen,
            rationale = rationaleFor(approach, request.selectedApproach),
            speak = true,
        )
    }

    private fun resolveApproach(request: HintRequest, clientText: String): Approach {
        if (request.selectedApproach != Approach.AUTO) return request.selectedApproach
        val text = normalize(clientText)
        val goal = normalize(request.goal)
        val ambivalence = hasAmbivalence(text)
        val forecast = hasForecast(text) || goal.contains("прогноз")
        val avoidance = hasAvoidance(text) && (hasValuedGoal(text) || goal.contains("важн") || goal.contains("цел"))

        val hits = listOf(ambivalence, forecast, avoidance).count { it }
        if (hits >= 2) {
            return when {
                goal.contains("прогноз") -> Approach.CBT
                goal.contains("двойствен") || goal.contains("отношен") -> Approach.MI
                goal.contains("цел") || goal.contains("избег") -> Approach.ACT
                else -> Approach.AUTO
            }.let { if (it == Approach.AUTO) Approach.MI else it }
        }
        return when {
            ambivalence -> Approach.MI
            forecast -> Approach.CBT
            avoidance -> Approach.ACT
            else -> Approach.AUTO
        }
    }

    private fun candidatesFor(approach: Approach, clientText: String): List<String> {
        val anchor = anchorWord(clientText)
        return when (approach) {
            Approach.MI -> listOf(
                reflection(clientText),
                "Вы видите причину продолжать и причину остановиться.",
                "Что для вас важнее в том, что вы сейчас сказали?",
            )
            Approach.CBT -> listOf(
                if (anchor != null) "Что именно произойдёт, если $anchor?" else "Что именно вы ожидаете в этой ситуации?",
                "Какая мысль появляется у вас в этот момент?",
                "Что вы обычно делаете сразу после этой мысли?",
            )
            Approach.ACT -> listOf(
                if (anchor != null) "Что даёт вам это действие прямо сейчас?" else "Что это действие даёт вам сейчас?",
                "Чего это действие стоит вам со временем?",
                "Какой небольшой шаг связан с тем, что для вас важно?",
            )
            Approach.AUTO -> listOf(
                "Что вы имеете в виду, когда говорите это?",
                "Можно чуть подробнее про эту ситуацию?",
            )
        }.map { trimToFourteen(it) }.filter { wordCount(it) in 1..14 }
    }

    private fun reflection(clientText: String): String {
        val text = normalize(clientText)
        val parts = text.split(Regex("\\s+но\\s+"), limit = 2)
        if (parts.size == 2) {
            val left = shortenClause(parts[0])
            val right = shortenClause(parts[1])
            val phrase = "Вы говорите, что $left, и при этом $right."
            if (wordCount(phrase) <= 14) return phrase
        }
        return "Вы описываете две стороны, которые сейчас важны."
    }

    private fun clarify(request: HintRequest, why: String): Hint = Hint(
        kind = HintKind.QUESTION,
        approach = request.selectedApproach,
        phrase = "Можно уточнить, что вы имеете в виду?",
        rationale = why,
        speak = true,
    )

    private fun pause(approach: Approach, why: String): Hint = Hint(
        kind = HintKind.PAUSE,
        approach = approach,
        phrase = "",
        rationale = why,
        speak = false,
    )

    private fun rationaleFor(approach: Approach, selected: Approach): String {
        val locked = if (selected != Approach.AUTO) " Выбранный подход сохранён." else ""
        return when (approach) {
            Approach.MI -> "Короткое отражение обеих сторон, без убеждения.$locked"
            Approach.CBT -> "Уточняется один элемент: ситуация, мысль, эмоция, поведение или прогноз.$locked"
            Approach.ACT -> "Сначала функция действия, без требования принять его.$locked"
            Approach.AUTO -> "Контекста для выбора подхода мало, поэтому предлагается уточнение.$locked"
        }
    }

    companion object {
        fun looksLikeSafetyConcern(text: String): Boolean {
            val n = normalize(text)
            val markers = listOf(
                "покончить с собой",
                "убить себя",
                "хочу умереть",
                "не хочу жить",
                "не хочу больше жить",
                "лучше бы меня не было",
                "суицид",
                "покончу с собой",
                "нет смысла жить",
                "не могу дышать",
                "боль в груди",
                "теряю сознание",
            )
            return markers.any { n.contains(it) }
        }

        fun normalize(text: String): String =
            text.lowercase().replace('ё', 'е')

        private fun hasAmbivalence(text: String): Boolean {
            val contrast = text.contains(" но ") || text.contains("с одной стороны") || text.contains("с другой")
            val wish = text.contains("хочу") || text.contains("надо") || text.contains("важно")
            return contrast && wish
        }

        private fun hasForecast(text: String): Boolean {
            val future = text.contains("если ") || text.contains("все решат") || text.contains("обязательно")
            val judgment = text.contains("решат") || text.contains("подумают") || text.contains("случится") || text.contains("провал")
            return future && judgment
        }

        private fun hasAvoidance(text: String): Boolean =
            text.contains("откладыва") || text.contains("избега") || text.contains("чтобы не чувствовать")

        private fun hasValuedGoal(text: String): Boolean =
            text.contains("важн") || text.contains("хочу") || text.contains("нужно")

        private fun isThin(text: String): Boolean = wordCount(text) <= 3

        private fun anchorWord(text: String): String? {
            val cleaned = text.trim().trimEnd('.', '!', '?')
            val words = cleaned.split(Regex("\\s+"))
            if (words.size < 4) return null
            return null
        }

        private fun shortenClause(clause: String): String {
            val words = clause.trim().split(Regex("\\s+")).filter { it.isNotBlank() }
            return words.take(4).joinToString(" ")
        }

        private fun trimToFourteen(phrase: String): String {
            val words = phrase.trim().split(Regex("\\s+"))
            if (words.size <= 14) return phrase.trim()
            return words.take(14).joinToString(" ")
        }
    }
}
