// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.pgw

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The POI page's low-bridge and charging-zone downloads (DESIGN.md §6.5, §6.6), on a made-up page in the site's layout (found 2026-11-01):
 * tree checkboxes named by their labels, a category's label ending `{date : count}`, a subcategory's `(date : count)`.
 * The member number and every label here are invented; no PocketGPSWorld data (hard rule 6).
 */
class PgwPoiPageTest {
    /**
     * The POI page as the site sends it (checked 2026-11-01): the form with the member's `uid` and the country boxes as
     * plain inputs, and the category tree as a script for the page's `Bs_Tree` (no `<input>` for the categories).
     */
    private fun page(withBridges: Boolean = true, uid: String = "12345") = """
        <html><body><a href="modules.php?name=Your_Account&amp;op=logout">Logout</a>
        <form name="fDownload1" method="post" action="modules.php?name=POIs&amp;Download">
          <input name="uid" type="hidden" id="uid" value="$uid">
          <label><input name='C_France' type='checkbox' value='France'>France</label>
          <label><input name='C_United_Kingdom'  type='checkbox' value='United Kingdom' checked>United Kingdom</label>
          <select name="System"><option>TomTom (OV2)</option></select>
          <div id="treeDiv1"></div>
          <input type="radio" name="FileType" value="Separate" checked><input type="radio" name="FileType" value="Combined">
          <input type="checkbox" name="Link" value="Link">
        </form>
        <script>
         var a = new Array;
         a[0] = new Array;
         a[0]['caption'] = "Holiday Park {2019-01-20 : 181}";
         a[0]['children'] = new Array;
         a[0]['children'][0] = new Array;
         a[0]['children'][0]['caption'] = "Caravan & Camping (2019-01-20 : 12) ";
         ${if (withBridges) """
         a[1] = new Array;
         a[1]['caption'] = "Low Bridges {2026-11-01 : 30}";
         a[1]['children'] = new Array;
         a[1]['children'][0] = new Array;
         a[1]['children'][0]['caption'] = "Bridge - 10ft (2025-07-22 : 5)  <font color=red>Premium</font>";
         a[1]['children'][1] = new Array;
         a[1]['children'][1]['caption'] = "Bridge - 13ft 6in (2026-02-07 : 20)  <font color=red>Premium</font>";
         a[1]['children'][2] = new Array;
         a[1]['children'][2]['caption'] = "Unknown Height (2023-11-28 : 5)  <font color=red>Premium</font>";
         """ else ""}
         a[2] = new Array;
         a[2]['caption'] = "Motorcycle Dealership {2023-09-08 : 280}";
         a[2]['children'] = new Array;
         a[2]['children'][0] = new Array;
         a[2]['children'][0]['caption'] = "Ducati (2023-09-08 : 9) ";
         a[3] = new Array;
         a[3]['caption'] = "Transport {2026-11-14 : 900}";
         a[3]['children'] = new Array;
         a[3]['children'][0]['caption'] = "Ashbridge Low Emission Zone (2024-07-12 : 35)  <font color=red>Premium</font>";
         a[3]['children'][1]['caption'] = "Airport (2026-11-14 : 91) ";
         a[3]['children'][2]['caption'] = "Bramwell Clean Air Zone (2022-09-20 : 25)  <font color=red>Premium</font>";
         a[3]['children'][3]['caption'] = "Dunmere Congestion Charge (2026-10-08 : 230) ";
         a[3]['children'][4]['caption'] = "Parking (2026-09-26 : 519) ";
         myTree = new Bs_Tree();
         myTree.initByArray(a);
         myTree.drawInto('treeDiv1');
        </script></body></html>
    """.trimIndent()

    @Test
    fun theLowBridgesBranchIsReadInPageOrder() {
        val sel = PgwPages.pois(page(), PgwPois.LOW_BRIDGES)!!
        assertEquals("12345", sel.uid)
        assertEquals(listOf("C_United_Kingdom" to "United Kingdom"), sel.countries)
        assertEquals("Low Bridges {2026-11-01 : 30}", sel.version)
        assertEquals(
            listOf(
                "Bridge - 10ft (2025-07-22 : 5)  <font color=red>Premium</font>",
                "Bridge - 13ft 6in (2026-02-07 : 20)  <font color=red>Premium</font>",
                "Unknown Height (2023-11-28 : 5)  <font color=red>Premium</font>",
            ),
            sel.labels,
        )
    }

    @Test
    fun theFormTicksTheCategoryAndEveryHeightAsTheSiteDoes() {
        val form = PgwConfig.poiDownloadForm(PgwPages.pois(page(), PgwPois.LOW_BRIDGES)!!)
        assertEquals("12345", form.toMap()["uid"])
        assertEquals("TomTom (OV2)", form.toMap()["System"])
        assertEquals("Separate", form.toMap()["FileType"])
        assertNull("the site's cache keeps the linked file", form.toMap()["Link"])
        assertEquals("2", form.toMap()["Low Bridges {2026-11-01 : 30}"])
        assertEquals(3, form.count { (k, v) -> v == "2" && k != "Low Bridges {2026-11-01 : 30}" })
        // Only the branch: the neighbouring categories are never sent.
        assertNull(form.toMap()["Motorcycle Dealership {2023-09-08 : 280}"])
        assertNull(form.toMap()["Caravan & Camping (2019-01-20 : 12) "])
        assertNull(form.toMap()["Ducati (2023-09-08 : 9) "])
    }

    /** §6.6: the zones by name among everything else in Transport, whose own label changes with every car park. */
    @Test
    fun onlyTheChargingZonesAreTickedInTransport() {
        val sel = PgwPages.pois(page(), PgwPois.CHARGING_ZONES)!!
        assertEquals("Charging zones {2026-10-08 : 290}", sel.version)
        assertEquals(listOf("Ashbridge Low", "Bramwell Clean", "Dunmere Congestion"), sel.labels.map { it.split(' ').take(2).joinToString(" ") })
        val form = PgwConfig.poiDownloadForm(sel).toMap()
        assertEquals("part-ticked, as the page sends it", "1", form["Transport {2026-11-14 : 900}"])
        assertEquals("2", form["Dunmere Congestion Charge (2026-10-08 : 230) "])
        assertEquals(3, form.values.count { it == "2" })
        assertNull(form["Airport (2026-11-14 : 91) "])
        assertNull(form["Low Bridges {2026-11-01 : 30}"])
        // None of them there: nothing to download, never the whole of Transport.
        assertNull(PgwPages.pois(page().replace("Zone", "Area").replace("Congestion Charge", "Car Park"), PgwPois.CHARGING_ZONES))
    }

    @Test
    fun aFileOfTheOtherKindIsKnown() {
        for (n in listOf("Bridge - 13ft 6in", "Unknown Height")) { assertEquals(n, true, PgwPois.LOW_BRIDGES.isOne(n)); assertEquals(n, false, PgwPois.CHARGING_ZONES.isOne(n)) }
        for (n in listOf("Ashbridge Clean Air Zone", "Dunmere Congestion Charge")) assertEquals(n, true, PgwPois.CHARGING_ZONES.isOne(n))
        assertEquals(false, PgwPois.LOW_BRIDGES.isOne("Dunmere Congestion Charge"))
    }

    @Test
    fun noBridgesNoFormOrNoMemberMeansNothingToDownload() {
        assertNull(PgwPages.pois(page(withBridges = false), PgwPois.LOW_BRIDGES))
        assertNull(PgwPages.pois(page(uid = ""), PgwPois.LOW_BRIDGES))
        assertNull(PgwPages.pois("<html><body>Log in</body></html>", PgwPois.LOW_BRIDGES))
    }

    @Test
    fun noBareClosingBraceInThePagePatternsForAndroidsRegexEngine() {
        // ICU (Android) rejects an unescaped "}" outside a quantifier; the JVM doesn't, so a JVM test alone missed it
        // and the camera sync failed on the phone with NoClassDefFoundError: PgwPages (2026-11-01).
        val src = java.io.File("src/main/kotlin/io/autonav/alerts/core/pgw/PgwPages.kt").readText()
        val patterns = Regex("Regex\\(\"\"\"(.*?)\"\"\"").findAll(src).map { it.groupValues[1] }.toList()
        assert(patterns.isNotEmpty())
        for (p in patterns) {
            // Drop escaped braces and {n} / {n,m} quantifiers; any "}" left is bare.
            val rest = p.replace("\\}", "").replace("\\{", "").replace(Regex("\\{\\d+(,\\d*)?\\}"), "")
            assertEquals("bare } in $p", -1, rest.indexOf('}'))
        }
    }
}
