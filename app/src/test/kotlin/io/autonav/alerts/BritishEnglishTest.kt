// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.mapbox.navigation.base.formatter.DistanceFormatterOptions
import com.mapbox.navigation.base.formatter.UnitType
import com.mapbox.navigation.core.formatter.MapboxDistanceFormatter
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

/** British English in all the app shows and says, and yards for its distances (DESIGN.md §1.3; hard rule 15). */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class, qualifiers = "en-rUS")
class BritishEnglishTest {
    private val american = Regex(
        "(?i)\\b(colou?rize\\w*|colors?|colored|center(ed|s|ing)?|gray|favorites?|neighbor\\w*|behaviors?|canceled|canceling|" +
            "traveled|traveling|labeled|dialog|catalog|meters?|kilometers?|freeways?|highways?|sidewalks?|gotten|" +
            "(organ|recogn|author|initial|optim|custom|minim|maxim|synchron|summar|final|normal|prior|real|util|visual)(ize[ds]?|izing|ization)|analyz\\w*)\\b",
    )

    /** Words between quotes with a space or a capital: what is read or heard, not keys, paths, patterns or log lines. */
    private fun wording(f: File): List<String> = f.readLines()
        .filterNot { l -> l.trim().let { it.startsWith("*") || it.startsWith("//") || it.startsWith("/*") } || Regex("\\b(log|record|Regex)\\(").containsMatchIn(l) }
        .flatMap { l -> Regex("\"((?:[^\"\\\\]|\\\\.)*)\"").findAll(l).map { it.groupValues[1] } }
        .map { it.replace(Regex("\\$\\{[^}]*\\}|\\$\\w+"), "") }
        .filter { (' ' in it.trim() || it.firstOrNull()?.isUpperCase() == true) && "://" !in it }

    @Test fun noAmericanWordIsShownOrSpoken() {
        val sources = listOf(File("src/main/kotlin"), File("../core/src/main/kotlin")).flatMap { d -> d.walk().filter { it.extension == "kt" } }
        assertTrue("run from the app module", sources.size > 50)
        val found = sources.flatMap { f -> wording(f).filter(american::containsMatchIn).map { "${f.name}: $it" } } +
            File("src/main/res").walk().filter { it.name == "strings.xml" }.flatMap { f -> f.readLines().filter { american.containsMatchIn(it.replace(Regex("name=\"[^\"]*\""), "")) } }
        assertEquals(emptyList<String>(), found)
    }

    @Test fun theCheckItselfFindsThem() {
        for (w in listOf("Center the map", "Gray road", "500 meters", "Recognized")) assertTrue(w, american.containsMatchIn(w))
        for (w in listOf("Centre the map", "Grey road", "500 metres", "size", "energy-efficient")) assertTrue(w, !american.containsMatchIn(w))
    }

    /** On a phone set to American English too. */
    @Test fun aTurnIsInYardsNotFeet() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val text = MapboxDistanceFormatter(DistanceFormatterOptions.Builder(app).unitType(UnitType.IMPERIAL).locale(Locale.UK).build()).formatDistance(100.0).toString()
        assertTrue(text, text.endsWith("yd"))
    }
}
