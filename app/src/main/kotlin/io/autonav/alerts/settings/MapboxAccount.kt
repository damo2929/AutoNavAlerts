// Copyright 2026 Damien Dye
// SPDX-License-Identifier: Apache-2.0

package io.autonav.alerts.settings

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The user's own Mapbox account (DESIGN.md §19.7a): checks the token they made after logging in to Mapbox in
 * the browser, and saves it with the account's name. Every user's map, search and route use is billed to
 * the account that made the token, so there is no built-in, shared or fallback one (AGENTS.md §3.1 rule 5).
 *
 * The app never sees a Mapbox password. A secret token (`sk.`) is refused before anything is sent or stored,
 * and no token is ever logged. A Hilt singleton; [logIn] does its network call on `Dispatchers.IO` and never throws.
 */
@Singleton
class MapboxAccount internal constructor(private val settings: SettingsStore, private val base: String) {
    @Inject constructor(settings: SettingsStore) : this(settings, "https://api.mapbox.com")

    /** What came of [logIn]: the account that will be billed, or why the token wasn't saved, in words for the screen. */
    sealed class Result {
        data class LoggedIn(val account: String) : Result()
        data class Refused(val reason: String) : Result()
    }

    private val http = OkHttpClient.Builder().callTimeout(20, TimeUnit.SECONDS).build()

    /** Checks [pasted] with Mapbox and saves it only if it is a valid public token; anything else leaves the saved one as it was. */
    suspend fun logIn(pasted: String): Result {
        val token = pasted.trim()
        localProblem(token)?.let { return Result.Refused(it) }
        val reply = withContext(Dispatchers.IO) { runCatching { ask(token) }.getOrNull() } ?: return Result.Refused(OFFLINE)
        val result = read(reply)
        if (result is Result.LoggedIn) settings.setMapbox(token, result.account)
        return result
    }

    /** Forgets the token and the account name on this phone; the token itself is deleted on Mapbox's site. */
    suspend fun logOut() = settings.setMapbox(null, null)

    /** Mapbox's answer about [token]. A reply that isn't its JSON (a hotel Wi-Fi page) is an exception, read as no connection. */
    private fun ask(token: String): JSONObject {
        val url = "$base/tokens/v2".toHttpUrl().newBuilder().addQueryParameter("access_token", token).build()
        return http.newCall(Request.Builder().url(url).build()).execute().use { JSONObject(it.body.string()) }
    }

    companion object {
        /** Mapbox's own page for tokens; it asks for the login first. */
        const val LOGIN_URL = "https://console.mapbox.com/account/access-tokens/"
        const val SIGN_UP_URL = "https://account.mapbox.com/auth/signup/"
        internal const val OFFLINE = "Couldn't reach Mapbox. Try again when you're online."

        /** Why [token] can't be used, judged without sending it anywhere; null when it looks like a public token. */
        internal fun localProblem(token: String): String? = when {
            token.startsWith("sk.") -> "That's a secret token. Copy the public one, which starts with pk."
            token.startsWith("tk.") -> "That's a temporary token. Copy the public one, which starts with pk."
            !token.startsWith("pk.") || token.any { it.isWhitespace() } -> "That isn't a Mapbox token. Copy the public one, which starts with pk."
            else -> null
        }

        /** Mapbox's reply to `GET /tokens/v2` as a [Result]. */
        internal fun read(reply: JSONObject): Result {
            val t = reply.optJSONObject("token")
            return when (reply.optString("code")) {
                "TokenValid" -> t?.optString("user")?.takeIf { it.isNotBlank() && t.optString("usage") == "pk" }?.let(Result::LoggedIn)
                    ?: Result.Refused("Mapbox didn't say whose token this is. Copy a public one, which starts with pk.")
                "TokenMalformed", "TokenInvalid" -> Result.Refused("Mapbox doesn't recognise that token. Copy it again.")
                "TokenExpired" -> Result.Refused("That token has expired. Make a new one.")
                "TokenRevoked" -> Result.Refused("That token was deleted on Mapbox. Make a new one.")
                else -> Result.Refused("Mapbox couldn't check that token. Try again later.")
            }
        }
    }
}
