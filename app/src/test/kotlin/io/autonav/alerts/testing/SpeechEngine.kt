// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.testing

import android.app.Application
import android.content.ComponentName
import android.content.IntentFilter
import android.speech.tts.TextToSpeech
import org.robolectric.Shadows.shadowOf
import org.robolectric.shadows.ShadowTextToSpeech
import java.util.Locale

private val ENGINE = ComponentName("test.speech", "test.speech.Engine")

/** Gives the test phone a speech engine with a voice, which `NavTts` looks for before it speaks (DESIGN.md §12.3). */
fun installSpeechEngine(app: Application) {
    val pm = shadowOf(app.packageManager)
    pm.addServiceIfNotPresent(ENGINE)
    pm.addIntentFilterForService(ENGINE, IntentFilter(TextToSpeech.Engine.INTENT_ACTION_TTS_SERVICE))
    ShadowTextToSpeech.addLanguageAvailability(Locale.getDefault())
}

/** Takes it away again. */
fun removeSpeechEngine(app: Application) { shadowOf(app.packageManager).removeService(ENGINE) }
