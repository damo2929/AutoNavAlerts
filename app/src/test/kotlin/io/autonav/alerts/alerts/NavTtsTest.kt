// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.alerts

import android.app.Application
import android.media.AudioAttributes
import android.media.AudioManager
import android.os.Looper
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import io.autonav.alerts.core.alerts.AlertKind
import io.autonav.alerts.core.alerts.SpeechScheduler.Outcome
import io.autonav.alerts.diag.EventLog
import io.autonav.alerts.testing.installSpeechEngine
import io.autonav.alerts.testing.removeSpeechEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech
import org.robolectric.shadows.ShadowToast
import java.time.Duration

/**
 * `NavTts`, the Android side of the speech policy (DESIGN.md §12.3), on Robolectric's TextToSpeech and
 * AudioManager shadows: focus is AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK with no pause when ducked, on the
 * navigation-guidance usage, taken before speaking and given back once nothing waits; mute stops alert
 * speech only and leaves a direction alone; the chime delays the words by 250 ms; engine errors retry once,
 * then fall back to the chime with one toast; a failed or dead engine is dropped and made again; every
 * outcome is recorded and reported to the coordinator. The engine's callbacks are driven by hand; everything
 * runs on the paused main looper. Upholds AGENTS.md §3.2 "media is ducked, never paused" and "mute
 * silences speech only".
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class NavTtsTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val looper = shadowOf(Looper.getMainLooper())
    private val audio = shadowOf(app.getSystemService(AudioManager::class.java))
    private val tts = NavTts(app, EventLog(app))
    private val outcomes = ArrayList<String>()

    init {
        installSpeechEngine(app)
        tts.spokenCallback = { poiId, kind, spoken, _, outcome -> outcomes += "$kind:$poiId:$spoken:$outcome" }
    }

    private fun engine(): TextToSpeech = ShadowTextToSpeech.getLastTextToSpeechInstance()!!
    private fun shadowEngine() = shadowOf(engine())

    /** NavTts's own progress listener; the shadow engine gets a silent one so the test decides when speech ends. */
    private lateinit var progress: UtteranceProgressListener

    /** Reports the current engine ready, as the platform does once its service is bound, and takes over its callbacks. */
    private fun initEngine() {
        shadowEngine().onInitListener.onInit(TextToSpeech.SUCCESS)
        looper.idle()
        progress = shadowEngine().utteranceProgressListener
        engine().setOnUtteranceProgressListener(object : UtteranceProgressListener() {
            override fun onStart(id: String?) = Unit
            override fun onDone(id: String?) = Unit
            @Deprecated("Deprecated in Java")
            override fun onError(id: String?) = Unit
        })
    }

    private fun ready() {
        tts.warmUp()
        initEngine()
    }

    private fun say(text: String, kind: AlertKind = AlertKind.FIRST, poiId: Long = 1, priority: Int = kind.priority, chime: Boolean = false) {
        tts.speak(text, priority, poiId, chime, kind, 300.0, null)
        looper.idle()
    }

    private fun done(id: Long) { progress.onDone("autonav-$id"); looper.idle() }
    private fun started(id: Long) { progress.onStart("autonav-$id"); looper.idle() }
    private fun failed(id: Long, code: Int = TextToSpeech.ERROR_SYNTHESIS) { progress.onError("autonav-$id", code); looper.idle() }
    private fun outcomesOf() = tts.records.value.map { "${it.utterance.kind}:${it.utterance.poiId}:${it.outcome}" }

    @Test fun focusIsTransientMayDuckOnTheGuidanceChannelAndNeverPausesMedia() {
        ready()
        say("Speed camera in 300 yards")
        val req = audio.lastAudioFocusRequest.audioFocusRequest
        assertEquals(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK, req.focusGain)
        assertFalse("media is ducked, never paused", req.willPauseWhenDucked())
        assertEquals(AudioAttributes.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE, req.audioAttributes.usage)
        assertEquals(AudioAttributes.CONTENT_TYPE_SPEECH, req.audioAttributes.contentType)
        assertEquals("Speed camera in 300 yards", shadowEngine().lastSpokenText)
        assertEquals("the scheduler is the only queue", TextToSpeech.QUEUE_FLUSH, shadowEngine().queueMode)
    }

    @Test fun focusIsGivenBackAfterTheLastUtteranceOnly() {
        ready()
        say("First camera", poiId = 1)
        say("Second camera", poiId = 2)
        val req = audio.lastAudioFocusRequest.audioFocusRequest
        started(1)
        done(1)
        assertNull("the second still waits: focus kept, no flapping", audio.lastAbandonedAudioFocusRequest)
        assertEquals("not yet: the 400 ms quiet gap", "First camera", shadowEngine().lastSpokenText)
        looper.idleFor(Duration.ofMillis(400))
        assertNull(audio.lastAbandonedAudioFocusRequest)
        assertEquals("Second camera", shadowEngine().lastSpokenText)
        assertSame("the held focus is reused, not asked again", req, audio.lastAudioFocusRequest.audioFocusRequest)
        started(2)
        done(2)
        assertSame(req, audio.lastAbandonedAudioFocusRequest)
        assertEquals(listOf("FIRST:1:SPOKEN", "FIRST:2:SPOKEN"), outcomesOf())
        assertEquals(listOf("FIRST:1:true:SPOKEN", "FIRST:2:true:SPOKEN"), outcomes)
    }

    @Test fun aRefusedFocusIsRecordedAndAskedAgainNextTime() {
        ready()
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        say("Camera")
        assertEquals("it still speaks", "Camera", shadowEngine().lastSpokenText)
        assertEquals(listOf("FIRST:1:FOCUS_DENIED"), outcomesOf())
        started(1)
        done(1)
        assertNull("nothing was held, nothing to give back", audio.lastAbandonedAudioFocusRequest)
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        say("Next", poiId = 2)
        looper.idleFor(Duration.ofMillis(400))
        assertEquals("Next", shadowEngine().lastSpokenText)
        done(2)
        assertNotNull(audio.lastAbandonedAudioFocusRequest)
    }

    @Test fun speechQueuedBeforeTheEngineIsReadyIsSpokenOnceItIs() {
        say("Early camera")
        assertTrue(shadowEngine().spokenTextList.isEmpty())
        shadowEngine().onInitListener.onInit(TextToSpeech.SUCCESS)
        looper.idle()
        assertEquals(listOf("Early camera"), shadowEngine().spokenTextList)
        assertTrue(tts.healthy.value)
    }

    @Test fun warmUpIsIdempotent() {
        tts.warmUp()
        val first = engine()
        tts.warmUp()
        say("x")
        assertSame(first, engine())
    }

    @Test fun theChimeComesFirstAndTheWords250MsLater() {
        ready()
        say("Passing camera", AlertKind.PASSING, chime = true)
        assertTrue("words wait for the chime", shadowEngine().spokenTextList.isEmpty())
        looper.idleFor(Duration.ofMillis(250))
        assertEquals(listOf("Passing camera"), shadowEngine().spokenTextList)
    }

    @Test fun muteStopsAlertSpeechAndDropsWhatWaitsPassingIncluded() {
        ready()
        say("First camera", poiId = 1)
        started(1)
        say("Passing", AlertKind.PASSING, poiId = 2)
        tts.muteNow()
        looper.idle()
        assertTrue(shadowEngine().isStopped)
        // The passing alert had cut in on the first (§12.3, owner 2026-12-24); mute silences it and the repeat.
        assertEquals(setOf("FIRST:1:CUT_IN", "PASSING:2:MUTED", "FIRST:1:MUTED"), outcomesOf().toSet())
        assertEquals("nothing left to say", listOf("First camera", "Passing"), shadowEngine().spokenTextList)
        assertNotNull("focus given back", audio.lastAbandonedAudioFocusRequest)
    }

    @Test fun muteLeavesADirectionSpeaking() {
        ready()
        say("In 300 yards, turn left", AlertKind.GUIDANCE, poiId = -2)
        started(1)
        tts.muteNow()
        looper.idle()
        assertFalse("a direction is not an alert: not stopped", shadowEngine().isStopped)
        assertTrue(outcomesOf().isEmpty())
        done(1)
        assertEquals(listOf("GUIDANCE:-2:SPOKEN"), outcomesOf())
    }

    @Test fun aMutedAlertIsRecordedNotSpoken() {
        ready()
        tts.recordMuted(5, AlertKind.PASSING, "Passing camera", 20.0)
        looper.idle()
        assertTrue(shadowEngine().spokenTextList.isEmpty())
        assertEquals(listOf("PASSING:5:MUTED"), outcomesOf())
        assertEquals(listOf("PASSING:5:false:MUTED"), outcomes)
        assertEquals("Passing camera", tts.records.value.single().utterance.text)
    }

    @Test fun anEngineErrorIsRetriedOnceThenChimedWithOneToast() {
        ready()
        say("Camera")
        failed(1)
        assertEquals("retried", listOf("Camera", "Camera"), shadowEngine().spokenTextList)
        assertTrue(tts.healthy.value)
        failed(1)
        assertEquals(listOf("FIRST:1:TTS_ERROR"), outcomesOf())
        assertFalse("directions go back to the SDK's voice", tts.healthy.value)
        assertEquals("Speech failed: alerts are shown and chimed", ShadowToast.getTextOfLatestToast())
        // A second failure doesn't toast again.
        say("Another", poiId = 2)
        repeat(2) { failed(2) }
        assertEquals(1, ShadowToast.shownToastCount())
    }

    @Test fun aCallbackForAnEarlierUtteranceIsIgnored() {
        ready()
        say("Camera")
        done(99)
        assertTrue(outcomesOf().isEmpty())
    }

    @Test fun twoErrorsInARowDropTheEngineAndMakeANewOne() {
        ready()
        val old = engine()
        say("Camera")
        // A dead TTS service: two errors before anything else runs.
        progress.onError("autonav-1", TextToSpeech.ERROR_SERVICE)
        progress.onError("autonav-1", TextToSpeech.ERROR_SERVICE)
        looper.idle()
        assertTrue("the broken engine is shut down", shadowOf(old).isShutdown)
        assertNotSame("and a new one is made", old, engine())
        assertEquals(listOf("FIRST:1:TTS_ERROR"), outcomesOf())
        initEngine()
        assertTrue("healthy again once the new engine is up", tts.healthy.value)
        say("Next", poiId = 2)
        assertEquals("Next", shadowEngine().lastSpokenText)
    }

    @Test fun aFailedStartChimesWhatWaitsAndRetriesTheEngine() {
        tts.warmUp()
        val first = engine()
        say("Camera")
        shadowOf(first).onInitListener.onInit(TextToSpeech.ERROR)
        looper.idle()
        assertFalse(tts.healthy.value)
        assertTrue(shadowOf(first).isShutdown)
        assertEquals("never left queued and silent", listOf("FIRST:1:TTS_ERROR"), outcomesOf())
        assertTrue(tts.records.value.single().detail!!.contains("-100"))
        looper.idleFor(Duration.ofSeconds(5))
        assertNotSame("tried again after 5 s", first, engine())
        shadowEngine().onInitListener.onInit(TextToSpeech.SUCCESS)
        looper.idle()
        assertTrue(tts.healthy.value)
    }

    @Test fun theSnapshotNamesWhatIsSpeakingAndWaiting() {
        ready()
        say("First camera", poiId = 1)
        say("Second camera", AlertKind.SECOND, poiId = 2)
        val s = tts.snapshot()
        assertTrue(s, s.startsWith("tts ready=true speaking=FIRST poi=1 \"First camera\" waiting=1"))
        assertTrue(s, s.contains("SECOND poi=2"))
    }

    // --- A PASSING cuts in (DESIGN.md §12.3; owner, 2026-12-24) ---

    @Test fun aPassingStopsWhatIsBeingSaidAndItIsSaidAgainAfterwards() {
        ready()
        val cards = ArrayList<String>()
        tts.cardListener = object : NavTts.CardListener {
            override fun onSpeechStart(cardId: Long) { cards += "start $cardId" }
            override fun onSpeechEnd(cardId: Long, outcome: Outcome) { cards += "end $cardId $outcome" }
        }
        tts.speak("Second camera", 10, 2, false, AlertKind.FIRST, 300.0, null, cardId = 20)
        looper.idle()
        started(1)
        val focus = audio.lastAudioFocusRequest.audioFocusRequest
        tts.speak("Camera now", 100, 1, false, AlertKind.PASSING, 40.0, null, cardId = 10)
        looper.idle()
        assertEquals("at once, no gap", listOf("Second camera", "Camera now"), shadowEngine().spokenTextList)
        // The engine reports the stop late: nothing changes.
        progress.onStop("autonav-1", true)
        looper.idle()
        val passing = tts.records.value.single()
        assertEquals(Outcome.CUT_IN, passing.outcome)
        assertTrue("not over yet for the STAGE line", outcomes.isEmpty())
        started(2)
        done(2)
        assertNull("focus kept throughout", audio.lastAbandonedAudioFocusRequest)
        looper.idleFor(Duration.ofMillis(400))
        assertEquals("Second camera", shadowEngine().lastSpokenText)
        assertSame(focus, audio.lastAudioFocusRequest.audioFocusRequest)
        started(3)
        done(3)
        assertEquals(listOf("PASSING:1:true:SPOKEN", "FIRST:2:true:SPOKEN"), outcomes)
        assertEquals(listOf("start 20", "start 10", "end 10 SPOKEN", "start 20", "end 20 SPOKEN"), cards)
        assertNotNull("given back at the end", audio.lastAbandonedAudioFocusRequest)
    }

    @Test fun aPassingCutsInDuringTheChimeAndTheFirstWordsAreNotSaidOverIt() {
        ready()
        say("Zone", AlertKind.ZONE_ENTER, poiId = 2, chime = true)
        say("Camera now", AlertKind.PASSING, poiId = 1)
        looper.idleFor(Duration.ofMillis(300))
        assertEquals(listOf("Camera now"), shadowEngine().spokenTextList)
    }

    @Test fun muteAfterACutInSilencesTheRepeatToo() {
        ready()
        say("Second camera", poiId = 2)
        say("Camera now", AlertKind.PASSING, poiId = 1)
        tts.muteNow()
        looper.idleFor(Duration.ofSeconds(1))
        assertEquals(listOf("Second camera", "Camera now"), shadowEngine().spokenTextList)
        assertEquals(setOf("PASSING:1:false:MUTED", "FIRST:2:false:MUTED"), outcomes.toSet())
    }

    /** A phone with no speech engine (owner, 2026-12-30): no engine is made, the alert chimes, and it is said plainly. */
    @Test fun withNoSpeechEngineNothingIsStartedAndItIsSaid() {
        removeSpeechEngine(app)
        tts.warmUp()
        assertEquals(SpeechProblem.NO_ENGINE, tts.problem.value)
        assertFalse(tts.healthy.value)
        assertNull("none is made", ShadowTextToSpeech.getLastTextToSpeechInstance())
        say("Speed camera now", AlertKind.PASSING)
        looper.idleFor(Duration.ofSeconds(2))
        assertEquals(SpeechProblem.NO_ENGINE.text, ShadowToast.getTextOfLatestToast())
        assertEquals(listOf("PASSING:1:false:TTS_ERROR"), outcomes)
        assertNull(ShadowTextToSpeech.getLastTextToSpeechInstance())
    }

    /** One installed later is used without a restart. */
    @Test fun aSpeechEngineInstalledLaterIsUsed() {
        removeSpeechEngine(app)
        tts.warmUp()
        installSpeechEngine(app)
        looper.idleFor(Duration.ofSeconds(5))
        initEngine()
        assertNull(tts.problem.value)
        assertTrue(tts.healthy.value)
        say("Speed camera now", AlertKind.PASSING)
        assertEquals("Speed camera now", shadowEngine().lastSpokenText)
    }

    /** /e/OS's eSpeak before its voices are unpacked (2026-12-30): it took the words and stayed silent. Now it chimes and says why. */
    @Test fun anEngineWithoutAVoiceIsNotUsedUntilItHasOne() {
        ShadowTextToSpeech.reset()
        tts.warmUp()
        shadowEngine().onInitListener.onInit(TextToSpeech.SUCCESS)
        looper.idle()
        assertEquals(SpeechProblem.NO_VOICE, tts.problem.value)
        assertFalse(tts.healthy.value)
        installSpeechEngine(app)
        tts.recheck()
        looper.idle()
        initEngine()
        assertNull(tts.problem.value)
        assertTrue(tts.healthy.value)
        say("Speed camera now", AlertKind.PASSING)
        assertEquals("Speed camera now", shadowEngine().lastSpokenText)
    }
}
