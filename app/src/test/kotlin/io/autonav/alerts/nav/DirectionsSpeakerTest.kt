// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.nav

import android.app.Application
import android.speech.tts.TextToSpeech
import io.autonav.alerts.alerts.NavTts
import io.autonav.alerts.core.alerts.Units
import io.autonav.alerts.diag.DriveRecorder
import io.autonav.alerts.diag.EventLog
import io.autonav.alerts.settings.AppSettings
import io.autonav.alerts.settings.SettingsStore
import io.autonav.alerts.testing.installSpeechEngine
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech
import java.time.Duration

/** The spoken directions from the turn feed to the voice (DESIGN.md §12.3): once each, in the user's units, and never muted by the alerts' switch. */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36], application = Application::class)
class DirectionsSpeakerTest {
    private val app = androidx.test.core.app.ApplicationProvider.getApplicationContext<Application>()
    private val looper = shadowOf(android.os.Looper.getMainLooper())
    private val log = EventLog(app)
    private val store = SettingsStore(app)
    private val recorder = DriveRecorder(app, log, store)
    private val tts = NavTts(app, log)
    private val location = AdaptiveLocationSource(app, CarDataSource(log, recorder), log, recorder)
    private val speaker = DirectionsSpeaker(tts, location, store, log)

    init {
        installSpeechEngine(app)
        runBlocking { store.update { AppSettings() } }
        NavFeed.navInfo.value = null
    }

    @After fun end() { speaker.stop("test"); NavFeed.navInfo.value = null }

    private fun settle(ms: Long = 1_000) { repeat(20) { looper.idle(); Thread.sleep(2) }; looper.idleFor(Duration.ofMillis(ms)) }
    private fun start() {
        speaker.start(); looper.idle()
        shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).onInitListener.onInit(TextToSpeech.SUCCESS)
        settle()
    }
    private fun said(): List<String> = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance()).spokenTextList
    private fun turn(step: Int, distance: Int?, text: String = "Turn left onto Main Road", kind: Int = TurnType.TURN_LEFT, state: Int = NavState.ENROUTE) {
        NavFeed.navInfo.value = NavInfo(navState = state, currentStep = StepInfo(maneuver = kind, stepNumber = step, fullInstructionText = text), distanceToCurrentStepMeters = distance)
        settle()
    }

    @Test fun aTurnIsSaidInGoodTimeAndAgainAtTheTurnAndNoMore() {
        start()
        for (d in 1_500 downTo 0 step 25) turn(1, d)
        val turns = said().filter { "Main Road" in it || "main road" in it.lowercase() }
        assertTrue("${said()}", turns.size in 2..3)
        assertTrue("the last is the instruction alone", turns.last().startsWith("Turn left"))
        assertTrue("in yards for the UK", said().any { "yard" in it })
    }

    @Test fun metresWhereTheAppIsMetric() {
        runBlocking { store.update { it.copy(units = Units.METRIC, unitsAuto = false) } }
        start()
        for (d in 1_500 downTo 0 step 25) turn(1, d)
        assertTrue("${said()}", said().any { "metre" in it } && said().none { "yard" in it })
    }

    @Test fun theVoiceSwitchAndMuteAreTheAlertsOnly() {
        runBlocking { store.update { it.copy(voiceOn = false, mutedUntilMs = System.currentTimeMillis() + 600_000) } }
        start()
        for (d in 600 downTo 0 step 25) turn(1, d)
        assertTrue(said().isNotEmpty())
    }

    @Test fun eachStepIsItsOwnAndADestinationSaysSo() {
        start()
        for (d in 500 downTo 0 step 25) turn(1, d)
        val first = said().size
        for (d in 500 downTo 0 step 25) turn(2, d, "Turn right onto High Street", TurnType.TURN_RIGHT)
        assertTrue(said().drop(first).any { "High Street" in it })
        for ((i, kind) in listOf(TurnType.DESTINATION, TurnType.DESTINATION_LEFT, TurnType.DESTINATION_RIGHT).withIndex()) {
            val before = said().size
            for (d in 500 downTo 0 step 25) turn(3 + i, d, "Your destination", kind)
            assertTrue("$kind: ${said().drop(before)}", said().drop(before).any { "destination" in it.lowercase() })
        }
    }

    @Test fun nothingIsSaidWithoutAStepOrADistanceOrWhileStopped() {
        start()
        NavFeed.navInfo.value = NavInfo(navState = NavState.ENROUTE); settle()
        turn(1, null)
        assertTrue(said().isEmpty())
        speaker.stop("test")
        assertFalse(speaker.running)
        turn(1, 50)
        assertTrue(said().isEmpty())
        speaker.arrived(); settle()
        assertTrue("arriving is said only while guiding", said().isEmpty())
    }

    @Test fun arrivalIsSaidOnceAndStartingTwiceIsOnce() {
        start()
        speaker.start()
        assertTrue(speaker.running)
        speaker.arrived(); settle()
        assertEquals(listOf("You have arrived"), said())
        log.flush("test")
        assertEquals(1, log.tail(EventLog.Channel.NAV, 200).count { "Directions start" in it })
    }
}
