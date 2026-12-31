// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.core.pgw

import io.autonav.alerts.core.poi.DirectionType
import org.jsoup.Jsoup

/**
 * Everything about PocketGPSWorld's pages lives here (DESIGN.md §6.1 "PgwConfig"), so a site change
 * is a one-file fix. Values checked against the live site on 2026-10-11.
 *
 * Plain constants and pure functions; the app's `PgwClient` (OkHttp, on IO) sends what these
 * build, and `PgwWorkers` schedules it (§6.2). No credentials, cookies or downloaded data are
 * ever held here or in the repo (§6.4): each user logs in with their own account.
 */
object PgwConfig {
    const val BASE = "https://www.pocketgpsworld.com/"
    const val LOGIN_PATH = "modules.php?name=Your_Account"
    const val CAMERAS_PATH = "modules.php?name=Cameras"
    const val SUBMIT_PATH = "modules.php?name=Cameras&op=SubmitCamera"
    const val RSS_URL = "https://www.pocketgpsworld.com/speed-camera-rss.php"

    /** The one camera download (§5.2a): TomTom OV2, "UK speed zoned complete", with each camera's direction, make and id. */
    const val PACKAGE = 1
    const val PACKAGE_SYSTEM = "TomTom OV2"

    /** The PHP-Nuke login form fields (§6.1 step 2.1): no CSRF token, no captcha; the hidden fields are empty constants. */
    fun loginForm(user: String, password: String) = listOf(
        "username" to user, "user_password" to password, "op" to "login",
        "redirect" to "", "mode" to "", "f" to "", "t" to "",
    )

    /** The "Download Same Format" form fields (§6.1 step 2.2); [pendingMobiles] adds the pMobile file. */
    fun downloadForm(pendingMobiles: Boolean = true) = listOf(
        "op" to "DownloadPackage", "idPackage" to PACKAGE.toString(),
        "getPmob" to if (pendingMobiles) "yes" else "no", "getFrance" to "no", "getSwiss" to "no",
    )

    /** The generated zip's temp URL in the download page; the bracketed part is the version, the part before it random and new every time (§6.1 step 2.3). */
    val ZIP_LINK = Regex("""(?:https?://www\.pocketgpsworld\.com)?/?temp/users/pgpsw-speed-cams-[A-Za-z0-9]+-\(\d+-\d+\)\.zip""")

    /** The file in each download that states the version, the installed-version source of truth (§5.2). */
    const val RELEASE_FILE = "Release.txt"

    /** The POI database page and its download form's target (DESIGN.md §6.5, found 2026-11-01). */
    const val POIS_PATH = "modules.php?name=POIs"
    const val POIS_DOWNLOAD_PATH = "modules.php?name=POIs&Download"

    /**
     * The POI form for [sel] (§6.5 step 2, §6.6): TomTom OV2, one file per subcategory, the member's [PoiSelection.uid] and ticked countries, the category's box as the page's tree would send
     * it ([PgwPois.categoryTick]) and `2`, ticked, for each chosen subcategory, all as read from the page.
     * Never `Link`: with it the zip comes from an address that is the same every time, and the site's cache answers
     * with an older one (§6.5 step 3).
     */
    fun poiDownloadForm(sel: PoiSelection): List<Pair<String, String>> =
        listOf("uid" to sel.uid) + sel.countries +
            listOf("System" to "TomTom (OV2)", "FileType" to "Separate", sel.category to sel.pois.categoryTick) +
            sel.labels.map { it to "2" }
}

/**
 * What the app downloads from the POI database, only ever with a button: the low bridges (DESIGN.md §6.5) and the
 * charging zones (§6.6). [category] is the start of the site's category label, [noun] what the messages call them,
 * and [categoryTick] what the page's tree checkbox sends for the category: `2` when its whole branch is ticked, `1`
 * when only some of it is.
 */
enum class PgwPois(internal val category: String, val noun: String, internal val categoryTick: String) {
    /** The whole Low Bridges branch, one subcategory per signed height. */
    LOW_BRIDGES("Low Bridges {", "low bridges", "2"),
    /** The charging zones among everything else in Transport. */
    CHARGING_ZONES("Transport {", "charging zones", "1");

    /** Whether the subcategory [label] is one of these: every one of the bridges' branch, a zone by its name in Transport. */
    internal fun wants(label: String): Boolean = this == LOW_BRIDGES || ZONE_NAMES.any { label.contains(it, ignoreCase = true) }

    /** Whether [setName], a file of a download, is one of these: a zip with anything else in it is not what was asked for. */
    fun isOne(setName: String): Boolean = when (this) {
        LOW_BRIDGES -> setName.contains("Bridge", ignoreCase = true) || setName.contains("Height", ignoreCase = true)
        CHARGING_ZONES -> wants(setName)
    }

    /**
     * What tells a new release from the installed one: the bridges' own category label; for the zones one made from
     * their [labels], newest date and total count, since Transport's changes with every car park.
     */
    internal fun version(categoryLabel: String, labels: List<String>): String {
        if (this == LOW_BRIDGES) return categoryLabel
        val stamps = labels.mapNotNull { STAMP.find(it) }
        return "Charging zones {${stamps.maxOfOrNull { it.groupValues[1] } ?: "?"} : ${stamps.sumOf { it.groupValues[2].toInt() }}}"
    }

    companion object {
        /** "Emission Zone" covers low, ultra low and zero, so a new one comes by itself (§6.6). */
        private val ZONE_NAMES = listOf("Clean Air Zone", "Emission Zone", "Congestion Charge")
        /** A subcategory label's "(date : count)". */
        private val STAMP = Regex("""\((\d{4}-\d{2}-\d{2}) : (\d+)\)""")
        /** The one zone that starts switched off: its file still has streets that left the zone in 2011 (§6.6). */
        fun startsOff(setName: String): Boolean = setName.contains("Congestion Charge", ignoreCase = true)
    }
}

/**
 * What the POI page offers for [pois] (DESIGN.md §6.5 step 1): the member's [uid] (sent back, never logged
 * or stored), the ticked country boxes, the category's label [category], the [version] by which the app tells whether
 * there is anything new ("Low Bridges {2026-11-01 : 3927}") and the [labels] of the subcategories to download.
 */
data class PoiSelection(
    val pois: PgwPois, val uid: String, val countries: List<Pair<String, String>>, val category: String, val version: String, val labels: List<String>,
)

/**
 * Reads PocketGPSWorld's HTML pages (DESIGN.md §6.1 "Login", §8.5 "PgwReportSubmitter"). Pure
 * functions over page text, called by the app's `PgwClient` on IO. Nothing is logged from a page.
 */
object PgwPages {
    /** What a page says about the session. */
    enum class LoginState { LOGGED_IN, LOGGED_OUT }

    /** Logged in when the page has no password field and mentions logging out (§6.1 step 2.1). */
    fun loginState(html: String): LoginState {
        val doc = Jsoup.parse(html)
        val hasPasswordField = doc.select("input[name=user_password]").isNotEmpty()
        val mentionsLogout = Regex("""log\s?out""", RegexOption.IGNORE_CASE).containsMatchIn(doc.text())
        return if (!hasPasswordField && mentionsLogout) LoginState.LOGGED_IN else LoginState.LOGGED_OUT
    }

    /** Absolute URL of the generated zip, or null if the page has none (e.g. subscription expired). */
    fun findZipLink(html: String): String? =
        PgwConfig.ZIP_LINK.find(html)?.let { PgwConfig.BASE + it.value.substringAfter("pocketgpsworld.com").trimStart('/') }

    /**
     * The low bridges or the charging zones on the POI page (DESIGN.md §6.5 step 1, §6.6), or null when the page has no
     * download form or none of them (logged out, or the site changed). The member's `uid` and the ticked country boxes are plain
     * inputs of the form `fDownload1`; the category tree is **built by script** (the page's BlueShoes `Bs_Tree`,
     * `myTree.initByArray(a)`): `a[n]['caption'] = "Low Bridges {date : count}";` and each height
     * `a[n]['children'][k]['caption'] = "Bridge - 13ft 6in (date : count)  <font …>Premium</font>";`. The widget names
     * each checkbox after its caption, so those captions are the field names sent back (checked on the live page,
     * 2026-11-01: the raw HTML has no `<input>` for them, which the first parser expected).
     */
    fun pois(html: String, pois: PgwPois): PoiSelection? {
        val form = Jsoup.parse(html).select("form").firstOrNull { it.attr("name") == "fDownload1" } ?: return null
        val uid = form.select("input[name=uid]").firstOrNull()?.attr("value")?.takeIf { it.isNotBlank() } ?: return null
        val countries = form.select("input[type=checkbox]")
            .filter { it.attr("name").startsWith("C_") && it.hasAttr("checked") }
            .map { it.attr("name") to it.attr("value") }
        val category = TREE_CATEGORY.findAll(html).firstOrNull { it.groupValues[2].startsWith(pois.category) } ?: return null
        val index = category.groupValues[1]
        val labels = TREE_CHILD.findAll(html).filter { it.groupValues[1] == index }
            .sortedBy { it.groupValues[2].toInt() }.map { unescapeJs(it.groupValues[3]) }.filter(pois::wants).toList()
        val label = unescapeJs(category.groupValues[2])
        return PoiSelection(pois, uid, countries, label, pois.version(label, labels), labels).takeIf { labels.isNotEmpty() }
    }

    /** `a[24]['caption'] = "…";` in the page's tree script: the category index and its caption. */
    private val TREE_CATEGORY = Regex("""\ba\[(\d+)\]\['caption'\]\s*=\s*"((?:[^"\\]|\\.)*)"""")
    /** `a[24]['children'][3]['caption'] = "…";`: the category index, the child's position and its caption. */
    private val TREE_CHILD = Regex("""\ba\[(\d+)\]\['children'\]\[(\d+)\]\['caption'\]\s*=\s*"((?:[^"\\]|\\.)*)"""")

    /** A JavaScript string literal's content as the browser sees it: `\"` and `\\` (none seen on 2026-11-01, kept safe). */
    private fun unescapeJs(s: String): String = s.replace("\\\"", "\"").replace("\\\\", "\\")

    /** Per-user hidden fields of the submission form (never logged or stored). */
    fun submitHiddenFields(html: String): Map<String, String> {
        val form = Jsoup.parse(html).select("form").firstOrNull { it.select("[name=idCam]").isNotEmpty() } ?: return emptyMap()
        return form.select("input[type=hidden]").associate { it.attr("name") to it.attr("value") }
            .filterKeys { it.isNotBlank() }
    }

    /** PGW submission-form speed codes: the value sent is a code, not the mph number (§8.5). */
    private val SPEED_CODES = mapOf(
        20 to "1", 25 to "14", 30 to "2", 35 to "15", 40 to "3", 45 to "16", 50 to "4", 55 to "17",
        60 to "5", 65 to "18", 70 to "6", 80 to "8", 90 to "9", 100 to "10", 110 to "11", 120 to "12",
        130 to "13", 140 to "19", 160 to "20",
    )

    /** The form's code for a limit in mph; "0" (unknown) for null or a value the form has no code for. */
    fun speedCode(speed: Int?): String = speed?.let { SPEED_CODES[it] } ?: "0"

    /** The form's `Direction`: 2 reversible (both ways), else 0 single direction (§8.5). */
    fun directionCode(dir: DirectionType): String = if (dir == DirectionType.BOTH) "2" else "0"
}

/** A camera report as sent to PGW's "Send Entry" (DESIGN.md §8.5). */
// Built by the app's `CameraReportRepository` from a reviewed report, sent by `PgwClient`: only
// from the phone, after the driver has reviewed it, never from the car (§8.5, hard rule).
data class PgwSubmission(
    /** 1 add, 2 change, 3 remove, 4 mobile seen again. */
    val action: Int,
    val idCam: String?,
    /** Position saved when Report was tapped, degrees; sent to 5 decimal places. */
    val lat: Double,
    val lon: Double,
    /** PGW form type code (0 not sure, 2 mobile, 4 specs, 5 red light, 10 RedSpeed...). */
    val type: Int,
    /** Limit in mph (the form takes a code, see [PgwPages.speedCode]); null for unknown. */
    val speed: Int?,
    /** Direction of travel, whole degrees true. */
    val heading: Int?,
    val directionType: DirectionType,
    val comments: String,
    /** 0 United Kingdom, 1 Ireland. */
    val countryCode: Int = 0,
) {
    /** The multipart fields of the "Send Entry" POST, in the table order of §8.5; the per-user hidden fields are added by the caller. */
    fun formFields(): List<Pair<String, String>> = listOf(
        "Action" to action.toString(),
        "idCam" to (idCam ?: ""),
        "Latitude" to "%.5f".format(java.util.Locale.ROOT, lat),
        "Longitude" to "%.5f".format(java.util.Locale.ROOT, lon),
        "Type" to type.toString(),
        "Speed" to PgwPages.speedCode(speed),
        "Heading" to (heading?.toString() ?: ""),
        "Direction" to PgwPages.directionCode(directionType),
        "UsrComments" to comments,
        "mapCountry2" to countryCode.toString(),
        "SendEntry" to "Send Entry",
    )
}
