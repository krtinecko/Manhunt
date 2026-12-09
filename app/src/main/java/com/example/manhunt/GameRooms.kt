package com.example.manhunt

import android.os.SystemClock
import java.io.IOException
import java.net.URI
import java.util.Locale
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject

private val roomCodePattern = Regex("[0-9A-F]{16}")

internal fun normalizeRoomCode(input: String): String =
    input.filterNot { it.isWhitespace() || it == '-' }.uppercase(Locale.ROOT)

internal fun isRoomCode(code: String): Boolean = roomCodePattern.matches(code)

internal class RoomNotFoundException : IOException()

internal object GameRooms {
    private const val dataApi = "https://splncbwnkspdnlxwlokd.supabase.co/rest/v1/"

    val isConfigured: Boolean
        get() = BuildConfig.SUPABASE_PUBLISHABLE_KEY.isNotEmpty()

    suspend fun create(playerToken: String, name: String): String =
        roomCode(request(null, playerToken, "create", JSONObject().put("name", name)))

    suspend fun join(code: String, playerToken: String, name: String): String =
        roomCode(request(code, playerToken, "join", JSONObject().put("name", name)))

    suspend fun sendFeedback(id: String, message: String) {
        val body = JSONObject().put("id", id).put("message", message)
            .put("app_version", BuildConfig.VERSION_NAME)
        post("player_feedback", body, prefer = "return=minimal") { connection ->
            when (val status = connection.responseCode) {
                HttpsURLConnection.HTTP_CREATED -> Unit
                // The same submission ID may be retried if the first response was lost.
                HttpsURLConnection.HTTP_CONFLICT -> {
                    val error = connection.errorStream?.bufferedReader(Charsets.UTF_8)?.use {
                        JSONObject(it.readText())
                    }
                    if (error?.optString("code") != "23505") throw IOException("Feedback conflict")
                }
                else -> throw IOException("Supabase returned HTTP $status")
            }
        }
    }

    private fun roomCode(result: JSONObject): String {
        val code = result.optString("code")
        if (!isRoomCode(code)) throw IOException("Invalid room code in response")
        return code
    }

    suspend fun request(code: String?, token: String, action: String, details: JSONObject): JSONObject {
        val body = JSONObject().put("invite_code", code ?: JSONObject.NULL)
            .put("player_token", token).put("action", action).put("details", details)
        val sentAt = SystemClock.elapsedRealtime()
        return post("rpc/manhunt_round", body) { connection ->
            if (connection.responseCode != HttpsURLConnection.HTTP_OK) {
                throw IOException("Supabase returned HTTP ${connection.responseCode}")
            }
            val result = connection.inputStream.bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
            when (val error = result.optString("error")) {
                "room" -> throw RoomNotFoundException()
                "" -> {
                    val elapsed = SystemClock.elapsedRealtime() - sentAt
                    if (!result.isNull("reveal")) {
                        result.put("reveal_ms", (result.optLong("reveal_ms") - elapsed).coerceIn(0L, 60_000L))
                    }
                    for (field in listOf("hunt_start_ms", "next_reveal_ms", "reveal_countdown_ms")) {
                        if (!result.isNull(field)) {
                            val delay = if (field == "hunt_start_ms") 0 else elapsed
                            result.put(field, (result.optLong(field) - delay).coerceAtLeast(0))
                        }
                    }
                    result
                }
                else -> throw RoundActionException(error)
            }
        }
    }

    private suspend fun <T> post(
        path: String, body: JSONObject, prefer: String? = null, read: (HttpsURLConnection) -> T
    ): T = withContext(Dispatchers.IO) {
        val connection = URI(dataApi + path).toURL().openConnection() as HttpsURLConnection
        try {
            connection.instanceFollowRedirects = false
            connection.connectTimeout = 5_000
            connection.readTimeout = 5_000
            connection.requestMethod = "POST"
            connection.doOutput = true
            connection.setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
            connection.setRequestProperty("Content-Type", "application/json")
            prefer?.let { connection.setRequestProperty("Prefer", it) }
            connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
            read(connection)
        } catch (error: JSONException) {
            throw IOException("Invalid Supabase response", error)
        } finally {
            connection.disconnect()
        }
    }
}
