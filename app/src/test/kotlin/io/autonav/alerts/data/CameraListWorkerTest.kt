// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.work.ListenableWorker
import androidx.work.WorkerFactory
import androidx.work.WorkerParameters
import androidx.work.testing.TestListenableWorkerBuilder
import io.autonav.alerts.core.poi.SuppliedPoints
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * **Update now** for OpenStreetMap's cameras (DESIGN.md §6.8) against a made-up server: the swap and what it keeps, the refusals, and
 * that a new version of the app doesn't put older ones back. Every camera is made up.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [36], application = Application::class)
class CameraListWorkerTest {
    private val server = MockWebServer()
    private lateinit var db: AppDatabase
    private lateinit var repo: PoiRepository
    private var guiding = false

    @Before fun setUp() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        db = io.autonav.alerts.testing.DataFixtures.memoryDb(context)
        repo = PoiRepository(context, db, IconRepository(context))
        server.start()
    }
    @After fun tearDown() { db.close(); server.shutdown() }

    private fun cameras(n: Int, date: String = "2027-02-01", end: String = "") = MockResponse().setBody(
        """<osm><meta osm_base="${date}T00:00:00Z"/>""" + (1..n).joinToString("") {
            """<node id="$it" lat="${51.0 + it * 0.01}" lon="-1.00003"><tag k="highway" v="speed_camera"/><tag k="maxspeed" v="30 mph"/></node>"""
        } + (1..n).joinToString("") {
            """<way id="$it"><nd ref="1" lat="${51.0 + it * 0.01 - 0.001}" lon="-1.0"/><nd ref="2" lat="${51.0 + it * 0.01 + 0.001}" lon="-1.0"/><tag k="highway" v="primary"/><tag k="oneway" v="yes"/></way>"""
        } + "$end</osm>",
    )
    private fun update(list: SuppliedPoints = SuppliedPoints.OSM_CAMERAS): String = runBlocking {
        val factory = object : WorkerFactory() {
            override fun createWorker(appContext: Context, workerClassName: String, workerParameters: WorkerParameters): ListenableWorker =
                CameraListWorker(appContext, workerParameters, repo, { guiding }, { server.url("/api").toString() })
        }
        val r = TestListenableWorkerBuilder<CameraListWorker>(ApplicationProvider.getApplicationContext()).setWorkerFactory(factory).setInputData(androidx.work.workDataOf(CameraListWorker.KEY_LIST to list.name)).build().doWork()
        (r as ListenableWorker.Result.Success).outputData.getString(CameraListWorker.KEY_RESULT)!!
    }
    private fun sets() = runBlocking { db.poiSets().allBySource(PoiSourceType.OSM_CAMERA) }
    private fun fixed() = sets().single { it.name == "OSM Fixed camera · 30 mph" }

    @Test fun anUpdateSwapsTheCamerasAndKeepsTheSwitches() {
        server.enqueue(cameras(10)); server.enqueue(cameras(12, "2027-03-01"))
        assertEquals("Updated: 10 cameras, was 0.", update())
        assertTrue("on from the start", fixed().enabled)
        runBlocking { repo.updateSet(fixed().copy(enabled = false)) }
        assertEquals("Updated: 12 cameras, was 10.", update())
        assertFalse("the switch is kept", fixed().enabled)
        assertEquals(12, fixed().poiCount)
        assertEquals("said by its type alone", "OSM Fixed camera", runBlocking { db.categories().forSet(fixed().id) }.single().name)
        assertTrue(fixed().version!!.startsWith("2027-03-01, fetched "))
        val asked = server.takeRequest()
        assertEquals("nothing about the user, not even the phone", "AutoNavAlerts", asked.getHeader("User-Agent"))
    }

    @Test fun nothingChangesWhileNavigatingOrWithAFaultyAnswer() {
        server.enqueue(cameras(10)); update()
        guiding = true
        assertTrue(update().startsWith("Not while navigating"))
        assertEquals("nothing asked", 1, server.requestCount)
        guiding = false
        server.enqueue(MockResponse().setResponseCode(429)); assertTrue(update().contains("busy"))
        server.enqueue(cameras(3)); assertTrue(update().startsWith("Not updated: only 3 cameras came"))
        server.enqueue(cameras(10, end = "<remark>runtime error: Query timed out</remark>")); assertTrue(update().startsWith("Not updated: OpenStreetMap's server stopped early"))
        server.enqueue(MockResponse().setResponseCode(500)); assertTrue(update().contains("500"))
        assertEquals(10, fixed().poiCount)
    }

    @Test fun aNewVersionOfTheAppDoesNotPutOlderCamerasBack() {
        server.enqueue(cameras(10)); update()
        fun start(date: String) = runBlocking { repo.addSuppliedPoints { if (it == SuppliedPoints.OSM_CAMERAS) date else null } }
        start("2027-01-15, fetched 2027-01-15 · 1a2b3c4d")
        assertEquals("the phone's are newer", 10, fixed().poiCount)
        start("2027-02-20, fetched 2027-02-20 · 1a2b3c4d")
        assertTrue("the app's are newer", sets().sumOf { it.poiCount } > 3_000)
    }

    @Test fun aNewLimitFollowsItsCardsSwitch() {
        server.enqueue(cameras(10)); update()
        runBlocking { repo.updateSet(fixed().copy(enabled = false)) }
        runBlocking { repo.addSuppliedPoints { if (it == SuppliedPoints.OSM_CAMERAS) "2027-02-20, fetched 2027-02-20 · 1a2b3c4d" else null } }
        val (unknown, known) = sets().partition { repo.isUnknownWay(it) }
        assertTrue("its card was switched off", known.size > 1 && known.none { it.enabled })
        assertTrue("a card not seen before starts on", unknown.isNotEmpty() && unknown.all { it.enabled })
    }

    /** Lufop's (§6.8a): a made-up zip of the same layout. Never part of the app, so starting it leaves them alone. */
    @Test fun lufopsCamerasComeOnlyFromTheButtonAndStayAtStartUp() {
        fun zip(n: Int) = MockResponse().setBody(okio.Buffer().also { b ->
            java.util.zip.ZipOutputStream(b.outputStream()).use { z ->
                z.putNextEntry(java.util.zip.ZipEntry("GBFixeGB30.csv")); z.write((1..n).joinToString("\n") { "-1.5, ${52 + it * 0.01}, \"GB Radar Fixe GB 30\"" }.toByteArray())
            }
        })
        fun lufop() = runBlocking { db.poiSets().allBySource(PoiSourceType.LUFOP_CAMERA) }
        server.enqueue(zip(10)); server.enqueue(zip(3))
        assertEquals("Updated: 10 cameras, was 0.", update(SuppliedPoints.LUFOP_CAMERAS))
        assertEquals("GET", server.takeRequest().method)
        lufop().single().run { assertEquals("Lufop Fixed camera · 30 mph", name); assertTrue(enabled); assertEquals("user:pgw_gatso_30", defaultIconId) }
        runBlocking { repo.addSuppliedPoints { null } }
        assertEquals(10, lufop().single().poiCount)
        assertTrue(update(SuppliedPoints.LUFOP_CAMERAS).startsWith("Not updated: only 3 cameras came"))
        guiding = true
        assertTrue(update(SuppliedPoints.LUFOP_CAMERAS).startsWith("Not while navigating"))
        assertEquals("no zip left behind", 0, ApplicationProvider.getApplicationContext<Context>().cacheDir.listFiles().orEmpty().count { it.name.endsWith(".zip") })
    }
}
