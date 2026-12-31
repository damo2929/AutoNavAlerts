// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.data

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import io.autonav.alerts.core.poi.LufopCameras
import io.autonav.alerts.core.poi.OsmCameras
import io.autonav.alerts.core.poi.SuppliedPoints
import io.autonav.alerts.nav.GuidanceController
import io.autonav.alerts.util.network
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.io.InputStream
import java.util.concurrent.TimeUnit

/**
 * The Cameras tab's button for a camera list anyone can have: OpenStreetMap's **Update now** (DESIGN.md §6.8; owner, 2026-12-31:
 * "make it so these camera can be updated in the app") asks its query server for all of the United Kingdom's; Lufop's **Get
 * cameras** (§6.8a) fetches the zip at `LufopCameras.SOURCE`. Either is read from the stream or disk (`OsmCameras`, `LufopCameras`)
 * and swapped in (`PoiRepository.updateCameras`). A one-off WorkManager job, only ever from the button: the servers are shared and
 * free, so nothing is fetched on its own. Refused while guidance runs, and checked again before storing (§6.2). The question is the
 * same for everyone and holds nothing about the user. WorkManager's thread, network and reading on IO. A failure is a line on the
 * tab, and what is on the phone stays.
 */
@HiltWorker
class CameraListWorker internal constructor(
    context: Context,
    params: WorkerParameters,
    private val repo: PoiRepository,
    private val guiding: () -> Boolean,
    private val server: (SuppliedPoints) -> String,
) : CoroutineWorker(context, params) {
    @AssistedInject constructor(@Assisted context: Context, @Assisted params: WorkerParameters, repo: PoiRepository, guidance: GuidanceController) :
        this(context, params, repo, { guidance.guiding.value }, { if (it == SuppliedPoints.LUFOP_CAMERAS) LufopCameras.SOURCE else OsmCameras.SERVER })

    override suspend fun doWork(): Result {
        val list = SuppliedPoints.valueOf(inputData.getString(KEY_LIST) ?: SuppliedPoints.OSM_CAMERAS.name)
        val lufop = list == SuppliedPoints.LUFOP_CAMERAS
        if (guiding()) return done(NOT_NOW)
        return try {
            val answer = withContext(Dispatchers.IO) {
                val http = OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS).readTimeout(200, TimeUnit.SECONDS).build()
                val ask = Request.Builder().url(server(list)).header("User-Agent", "AutoNavAlerts")
                if (!lufop) ask.post(FormBody.Builder().add("data", OsmCameras.QUERY).build())
                http.newCall(ask.build()).execute().use { r ->
                    if (r.code == 429 || r.code == 504) return@withContext null
                    check(r.isSuccessful) { "the server answered ${r.code}" }
                    if (lufop) zip(r.body!!.byteStream()) else r.body!!.byteStream().buffered().use(OsmCameras::read)
                }
            } ?: return done("${if (lufop) "The site" else "OpenStreetMap's server"} is busy. Try again in a few minutes.")
            if (guiding()) return done(NOT_NOW)
            done(repo.updateCameras(list, answer))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            done("Not updated: ${e.message}. The cameras on the phone are unchanged.")
        }
    }

    /** Lufop's cameras from the zip in [body], by way of a file that is gone afterwards: a zip is read from its end. */
    private fun zip(body: InputStream): OsmCameras.Answer {
        val file = File.createTempFile("cameras", ".zip", applicationContext.cacheDir)
        try {
            file.outputStream().use { out ->
                val buffer = ByteArray(64 * 1024)
                var total = 0L
                while (true) {
                    val n = body.read(buffer)
                    if (n < 0) break
                    total += n
                    check(total < LufopCameras.MAX_BYTES) { "the file is too big" }
                    out.write(buffer, 0, n)
                }
            }
            return LufopCameras.read(file)
        } finally {
            file.delete()
        }
    }

    /** [result] for the tab; a press is never tried again on its own. */
    private fun done(result: String) = Result.success(workDataOf(KEY_RESULT to result))

    companion object {
        const val KEY_RESULT = "result"
        const val KEY_LIST = "list"

        /** The job's name for [list], for the tab to follow. */
        fun work(list: SuppliedPoints) = "cameras-${list.name}"

        private const val NOT_NOW = "Not while navigating: update the cameras once the route has ended."

        /** One at a time: a second press while one runs is ignored. */
        fun enqueue(context: Context, list: SuppliedPoints) {
            val job = OneTimeWorkRequestBuilder<CameraListWorker>().setConstraints(network().build()).setInputData(workDataOf(KEY_LIST to list.name)).build()
            WorkManager.getInstance(context).enqueueUniqueWork(work(list), ExistingWorkPolicy.KEEP, job)
        }
    }
}
