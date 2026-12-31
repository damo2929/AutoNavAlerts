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
import io.autonav.alerts.core.poi.OsmCameras
import io.autonav.alerts.nav.GuidanceController
import io.autonav.alerts.util.network
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.FormBody
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

/**
 * The Cameras tab's **Update now** for OpenStreetMap's cameras (DESIGN.md §6.8; owner, 2026-12-31: "make it so these camera can be
 * updated in the app"): asks OpenStreetMap's query server for all of the United Kingdom's, reads the answer as it comes
 * (`OsmCameras`) and swaps the sets (`PoiRepository.updateOsmCameras`). A one-off WorkManager job, only ever from the button:
 * the server is shared and free, so nothing is fetched on its own. Refused while guidance runs, and checked again before
 * storing (§6.2). The question is the same for everyone and holds nothing about the user. WorkManager's thread, network and
 * reading on IO. A failure is a line on the tab, and what is on the phone stays.
 */
@HiltWorker
class OsmCameraWorker internal constructor(
    context: Context,
    params: WorkerParameters,
    private val repo: PoiRepository,
    private val guiding: () -> Boolean,
    private val server: String,
) : CoroutineWorker(context, params) {
    @AssistedInject constructor(@Assisted context: Context, @Assisted params: WorkerParameters, repo: PoiRepository, guidance: GuidanceController) :
        this(context, params, repo, { guidance.guiding.value }, OsmCameras.SERVER)

    override suspend fun doWork(): Result {
        if (guiding()) return done(NOT_NOW)
        return try {
            val answer = withContext(Dispatchers.IO) {
                val http = OkHttpClient.Builder().connectTimeout(30, TimeUnit.SECONDS).readTimeout(200, TimeUnit.SECONDS).build()
                val ask = Request.Builder().url(server).header("User-Agent", "AutoNavAlerts").post(FormBody.Builder().add("data", OsmCameras.QUERY).build()).build()
                http.newCall(ask).execute().use { r ->
                    if (r.code == 429 || r.code == 504) return@withContext null
                    check(r.isSuccessful) { "the server answered ${r.code}" }
                    r.body!!.byteStream().buffered().use(OsmCameras::read)
                }
            } ?: return done("OpenStreetMap's server is busy. Try again in a few minutes.")
            if (guiding()) return done(NOT_NOW)
            done(repo.updateOsmCameras(answer))
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            done("Not updated: ${e.message}. The cameras on the phone are unchanged.")
        }
    }

    /** [result] for the tab; a press is never tried again on its own. */
    private fun done(result: String) = Result.success(workDataOf(KEY_RESULT to result))

    companion object {
        const val WORK = "osm-cameras"
        const val KEY_RESULT = "result"
        private const val NOT_NOW = "Not while navigating: update the cameras once the route has ended."

        /** One at a time: a second press while one runs is ignored. */
        fun enqueue(context: Context) {
            WorkManager.getInstance(context).enqueueUniqueWork(WORK, ExistingWorkPolicy.KEEP, OneTimeWorkRequestBuilder<OsmCameraWorker>().setConstraints(network().build()).build())
        }
    }
}
