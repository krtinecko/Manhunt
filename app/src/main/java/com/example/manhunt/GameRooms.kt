package com.example.manhunt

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
    private const val apiUrl = "https://splncbwnkspdnlxwlokd.supabase.co/rest/v1/rpc"

    val isConfigured: Boolean
        get() = BuildConfig.SUPABASE_PUBLISHABLE_KEY.isNotEmpty()

    suspend fun create(playerToken: String): String = roomCode(call(
        "create_game_room",
        JSONObject().put("player_token", playerToken)
    )) ?: throw IOException("Missing room code")

    suspend fun join(code: String, playerToken: String): String = roomCode(call(
        "join_game_room",
        JSONObject().put("invite_code", code).put("player_token", playerToken)
    )) ?: throw RoomNotFoundException()

    private fun roomCode(result: JSONObject): String? {
        if (result.isNull("code")) return null
        val code = result.optString("code")
        if (!isRoomCode(code)) throw IOException("Invalid room code in response")
        return code
    }

    suspend fun round(session: RoomSession, action: String, details: JSONObject): JSONObject {
        val response = call("game_round", JSONObject()
            .put("invite_code", session.code)
            .put("player_token", session.playerToken)
            .put("action", action)
            .put("details", details))
        when (val error = response.optString("error")) {
            "room" -> throw RoomNotFoundException()
            "" -> return response
            else -> throw RoundActionException(error)
        }
    }

    private suspend fun call(endpoint: String, body: JSONObject): JSONObject = withContext(Dispatchers.IO) {
        val connection = URI("$apiUrl/$endpoint").toURL().openConnection() as HttpsURLConnection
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

            val response = connection.inputStream.bufferedReader(Charsets.UTF_8).use { it.readText() }
            JSONObject(response)
        } catch (error: JSONException) {
            throw IOException("Invalid room response", error)
        } finally {
            connection.disconnect()
        }
    }
}
