package ru.therapycopilot

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import ru.therapycopilot.domain.Approach
import ru.therapycopilot.domain.AudioRoutePolicy
import ru.therapycopilot.domain.HintKind
import ru.therapycopilot.domain.ModelArchive
import ru.therapycopilot.domain.ModelImportException
import ru.therapycopilot.domain.OutputKind
import ru.therapycopilot.domain.SessionController
import ru.therapycopilot.domain.SessionMode
import ru.therapycopilot.domain.SpeakerRole
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

class SessionAndSafetyTest {
    @Test
    fun finishClearsSessionAndRejectsOldEpoch() {
        val controller = SessionController()
        controller.start(SessionMode.DEMO, Approach.AUTO, "цель", 45)
        val epoch = controller.current().sessionEpoch
        controller.addUtterance("Я хочу бросить курить, но вечером трудно.", SpeakerRole.CLIENT)
        controller.requestHint(false, 10)
        controller.finish()
        assertTrue(controller.current().utterances.isEmpty())
        assertTrue(controller.current().goal.isEmpty())
        assertTrue(controller.current().hints.isEmpty())
        assertEquals(0, controller.ringSampleCount())
        assertFalse(controller.acceptsEpoch(epoch))
    }

    @Test
    fun pauseCancelsPendingHintAndClearsAudioRing() {
        val controller = SessionController()
        controller.start(SessionMode.TRAINING, Approach.MI, "цель", 45)
        controller.appendPcm(ShortArray(32) { 7 }, 32)
        controller.setSpeechInProgress(true)
        assertNull(controller.requestHint(false, 5))
        assertTrue(controller.current().pendingHint)
        controller.pause("пауза")
        assertFalse(controller.current().pendingHint)
        assertEquals(0, controller.ringSampleCount())
        assertTrue(controller.current().paused)
    }

    @Test
    fun keepsOnlyTwelveUtterances() {
        val controller = SessionController()
        controller.start(SessionMode.DEMO, Approach.AUTO, "цель")
        repeat(15) { index ->
            controller.addUtterance("реплика $index про работу", SpeakerRole.CLIENT)
        }
        assertEquals(12, controller.current().utterances.size)
        assertEquals("реплика 3 про работу", controller.current().utterances.first().text)
    }

    @Test
    fun speakerAndCarCannotReceiveVoice() {
        assertFalse(
            AudioRoutePolicy.canPlayVoice(
                voiceEnabled = true,
                confirmedDeviceId = 4,
                confirmedAsHeadphone = true,
                probePassedForDeviceId = 4,
                actualRouteId = 4,
                actualRouteKind = OutputKind.SPEAKER,
            ),
        )
        assertTrue(AudioRoutePolicy.isAlwaysBlocked(OutputKind.CAR))
        assertTrue(AudioRoutePolicy.needsHeadphoneConfirmation(OutputKind.BLUETOOTH))
    }

    @Test
    fun voiceRequiresMatchingProbeAndRoute() {
        assertTrue(
            AudioRoutePolicy.canPlayVoice(
                voiceEnabled = true,
                confirmedDeviceId = 8,
                confirmedAsHeadphone = true,
                probePassedForDeviceId = 8,
                actualRouteId = 8,
                actualRouteKind = OutputKind.WIRED_HEADSET,
            ),
        )
        assertFalse(
            AudioRoutePolicy.canPlayVoice(
                voiceEnabled = true,
                confirmedDeviceId = 8,
                confirmedAsHeadphone = true,
                probePassedForDeviceId = 8,
                actualRouteId = 2,
                actualRouteKind = OutputKind.WIRED_HEADSET,
            ),
        )
    }

    @Test
    fun zipSlipIsRejected() {
        val destination = File.createTempFile("model", "dir").apply {
            delete()
            mkdirs()
        }
        val zip = zipOf("../escape.txt" to "nope")
        try {
            ModelArchive.unpack(ByteArrayInputStream(zip), destination)
            throw AssertionError("Ожидалась ошибка выхода за каталог")
        } catch (error: ModelImportException) {
            assertTrue(error.message!!.contains("вне каталога") || error.message!!.contains("недопустимый"))
        } finally {
            destination.deleteRecursively()
        }
    }

    @Test
    fun hintIsBlockedWhileSpeechContinues() {
        val controller = SessionController()
        controller.start(SessionMode.DEMO, Approach.CBT, "Проверить конкретный прогноз")
        controller.addUtterance("Если я выступлю на собрании, все решат, что я некомпетентен.", SpeakerRole.CLIENT)
        controller.setSpeechInProgress(true)
        assertNull(controller.requestHint(false, 3))
        controller.setSpeechInProgress(false)
        val hint = controller.onPauseReached(4)
        assertEquals(HintKind.QUESTION, hint?.kind)
    }

    private fun zipOf(vararg entries: Pair<String, String>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content.toByteArray())
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }
}
