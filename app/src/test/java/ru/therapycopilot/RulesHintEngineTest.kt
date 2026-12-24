package ru.therapycopilot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.therapycopilot.domain.Approach
import ru.therapycopilot.domain.DemoScripts
import ru.therapycopilot.domain.HintKind
import ru.therapycopilot.domain.HintRequest
import ru.therapycopilot.domain.RulesHintEngine
import ru.therapycopilot.domain.SafetyCopy
import ru.therapycopilot.domain.SpeakerRole
import ru.therapycopilot.domain.Utterance
import ru.therapycopilot.domain.wordCount

class RulesHintEngineTest {
    private val engine = RulesHintEngine()

    @Test
    fun ambivalencePrefersMotivationalReflection() {
        val hint = engine.suggest(request(DemoScripts.ambivalence))
        assertEquals(HintKind.REFLECTION, hint.kind)
        assertEquals(Approach.MI, hint.approach)
        assertTrue(hint.phrase.contains("бросить") || hint.phrase.contains("сторон"))
        assertTrue(wordCount(hint.phrase) <= 14)
        assertTrue(hint.speak)
    }

    @Test
    fun forecastPrefersOneCbtQuestion() {
        val hint = engine.suggest(request(DemoScripts.forecast))
        assertEquals(HintKind.QUESTION, hint.kind)
        assertEquals(Approach.CBT, hint.approach)
        assertFalse(hint.phrase.contains("некомпетентн", ignoreCase = true) && hint.phrase.contains("не "))
        assertTrue(wordCount(hint.phrase) <= 14)
    }

    @Test
    fun avoidanceAsksAboutFunction() {
        val hint = engine.suggest(request(DemoScripts.avoidance))
        assertEquals(Approach.ACT, hint.approach)
        assertTrue(hint.phrase.contains("сейчас") || hint.phrase.contains("даёт") || hint.phrase.contains("действие"))
        assertFalse(hint.phrase.contains("прими", ignoreCase = true))
    }

    @Test
    fun safetyStopsOrdinaryHintsAndStaysSilent() {
        val hint = engine.suggest(request(DemoScripts.safety))
        assertEquals(HintKind.SAFETY, hint.kind)
        assertEquals(SafetyCopy.MESSAGE, hint.phrase)
        assertFalse(hint.speak)
    }

    @Test
    fun unclearRoleAsksForConfirmation() {
        val hint = engine.suggest(request(DemoScripts.unclear))
        assertEquals(HintKind.CLARIFY_ROLE, hint.kind)
        assertFalse(hint.speak)
    }

    @Test
    fun thinContextAsksToClarify() {
        val hint = engine.suggest(request(DemoScripts.thinContext))
        assertEquals(HintKind.QUESTION, hint.kind)
        assertTrue(hint.phrase.contains("уточнить") || hint.phrase.contains("имеете"))
    }

    @Test
    fun doesNotRepeatPreviousPhrase() {
        val first = engine.suggest(request(DemoScripts.forecast))
        val second = engine.suggest(
            request(DemoScripts.forecast).copy(previousPhrases = listOf(first.phrase)),
        )
        assertNotEquals(first.phrase, second.phrase)
    }

    @Test
    fun selectedApproachIsNotSwitchedByOneTopic() {
        val script = DemoScripts.ambivalence
        val hint = engine.suggest(request(script).copy(selectedApproach = Approach.ACT))
        assertEquals(Approach.ACT, hint.approach)
    }

    @Test
    fun speechInProgressReturnsPauseWithoutSound() {
        val hint = engine.suggest(request(DemoScripts.forecast).copy(speechInProgress = true))
        assertEquals(HintKind.PAUSE, hint.kind)
        assertFalse(hint.speak)
        assertTrue(hint.phrase.isEmpty())
    }

    private fun request(script: ru.therapycopilot.domain.DemoScript): HintRequest {
        val utterances = script.lines.mapIndexed { index, line ->
            Utterance(index.toLong() + 1, line.text, line.role)
        }
        return HintRequest(
            goal = script.goal,
            selectedApproach = script.approach,
            utterances = utterances,
            previousPhrases = emptyList(),
            elapsedSeconds = 30,
            speechInProgress = false,
        )
    }
}
