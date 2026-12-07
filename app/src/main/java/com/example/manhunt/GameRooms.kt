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
    private val endpoint = URI("https://splncbwnkspdnlxwlokd.supabase.co/rest/v1/rpc/manhunt_round").toURL()

    val isConfigured: Boolean
        get() = BuildConfig.SUPABASE_PUBLISHABLE_KEY.isNotEmpty()

    suspend fun create(playerToken: String, name: String): String =
        roomCode(request(null, playerToken, "create", JSONObject().put("name", name)))

    suspend fun join(code: String, playerToken: String, name: String): String =
        roomCode(request(code, playerToken, "join", JSONObject().put("name", name)))

    private fun roomCode(result: JSONObject): String {
        val code = result.optString("code")
        if (!isRoomCode(code)) throw IOException("Invalid room code in response")
        return code
    }

    suspend fun request(code: String?, token: String, action: String, details: JSONObject): JSONObject =
        withContext(Dispatchers.IO) {
            val body = JSONObject().put("invite_code", code ?: JSONObject.NULL)
                .put("player_token", token).put("action", action).put("details", details)
            val sentAt = SystemClock.elapsedRealtime()
            val connection = endpoint.openConnection() as HttpsURLConnection
            try {
                connection.instanceFollowRedirects = false
                connection.connectTimeout = 5_000
                connection.readTimeout = 5_000
                connection.requestMethod = "POST"
                connection.doOutput = true
                connection.setRequestProperty("apikey", BuildConfig.SUPABASE_PUBLISHABLE_KEY)
                connection.setRequestProperty("Content-Type", "application/json")
                connection.outputStream.use { it.write(body.toString().toByteArray(Charsets.UTF_8)) }
                if (connection.responseCode != HttpsURLConnection.HTTP_OK) {
                    throw IOException("Supabase returned HTTP ${connection.responseCode}")
                }
                val result = connection.inputStream.bufferedReader(Charsets.UTF_8).use { JSONObject(it.readText()) }
                when (val error = result.optString("error")) {
                    "room" -> throw RoomNotFoundException()
                    "" -> {
                        if (!result.isNull("reveal")) {
                            val elapsed = SystemClock.elapsedRealtime() - sentAt
                            result.put("reveal_ms", (result.optLong("reveal_ms") - elapsed).coerceIn(0L, 60_000L))
                        }
                        result
                    }
                    else -> throw RoundActionException(error)
                }
            } catch (error: JSONException) {
                throw IOException("Invalid room response", error)
            } finally {
                connection.disconnect()
            }
        }
}
