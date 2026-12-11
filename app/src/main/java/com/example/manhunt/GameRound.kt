package com.example.manhunt

import android.os.SystemClock
import java.io.IOException
import org.json.JSONArray
import org.json.JSONObject

internal class RoundActionException(val reason: String) : IOException(reason)

internal data class MapPoint(val latitude: Double, val longitude: Double) {
    fun toJson(): JSONObject = JSONObject().put("lat", latitude).put("lon", longitude)
}

internal fun List<MapPoint>.toJson(): JSONArray = JSONArray(map(MapPoint::toJson))

internal data class RoundPlayer(
    val id: String,
    val nickname: String,
    val isMe: Boolean,
    val isHunter: Boolean,
    val caught: String?,
    val caughtBy: String?,
    val capturePending: Boolean,
    val ready: Boolean,
    val point: MapPoint?
)

internal data class CaptureRequest(val id: String, val hunter: String, val remainingMillis: Long)

internal data class RoundState(
    val number: Int,
    val isHost: Boolean,
    val isHunter: Boolean,
    val status: String,
    val winner: String,
    val durationSeconds: Long?,
    val huntJustStarted: Boolean,
    val captureRequest: CaptureRequest?,
    val intervalMinutes: Int,
    val runnersSeeCountdown: Boolean,
    val huntStartsAt: Long?,
    val nextRevealAt: Long?,
    val revealEndsAt: Long?,
    val reveal: String?,
    val revealMillis: Long,
    val outsideSeconds: Int?,
    val zone: List<MapPoint>,
    val players: List<RoundPlayer>
) {
    val playing get() = status == "playing"
    val waiting get() = status == "waiting"
    val ended get() = status == "ended"

    companion object {
        fun parse(json: JSONObject): RoundState {
            val players = json.optJSONArray("players") ?: throw IOException("Missing players")
            val vertices = json.optJSONArray("zone")
            val now = SystemClock.elapsedRealtime()
            fun deadline(field: String): Long? =
                if (json.isNull(field)) null else now + json.optLong(field)
            return RoundState(
                number = json.optInt("round", 1),
                isHost = json.optBoolean("host"),
                isHunter = json.optBoolean("hunter"),
                status = json.optString("status"),
                winner = json.optString("winner"),
                durationSeconds = if (json.isNull("duration_seconds")) null else json.optLong("duration_seconds"),
                huntJustStarted = json.optBoolean("hunt_just_started"),
                captureRequest = json.optJSONObject("capture_request")?.let {
                    CaptureRequest(it.getString("id"), it.getString("hunter"), it.getLong("remaining_ms"))
                },
                intervalMinutes = json.optInt("interval", 5),
                runnersSeeCountdown = json.optBoolean("runners_see_countdown"),
                huntStartsAt = deadline("hunt_start_ms"),
                nextRevealAt = deadline("next_reveal_ms"),
                revealEndsAt = deadline("reveal_countdown_ms"),
                reveal = if (json.isNull("reveal")) null else json.optString("reveal"),
                revealMillis = json.optLong("reveal_ms"),
                outsideSeconds = if (json.isNull("outside")) null else json.optInt("outside"),
                zone = List(vertices?.length() ?: 0) { vertices?.optJSONObject(it)?.point() }.filterNotNull(),
                players = List(players.length()) { index ->
                    val player = players.optJSONObject(index) ?: throw IOException("Invalid player")
                    RoundPlayer(
                        id = player.optString("id"),
                        nickname = player.optString("name"),
                        isMe = player.optBoolean("me"),
                        isHunter = player.optBoolean("hunter"),
                        caught = if (player.isNull("caught")) null else player.optString("caught"),
                        caughtBy = if (player.isNull("caught_by")) null else player.optString("caught_by"),
                        capturePending = player.optBoolean("capture_pending"),
                        ready = player.optBoolean("ready"),
                        point = player.point()
                    )
                }
            )
        }
    }
}

private fun JSONObject.point(): MapPoint? {
    val lat = optDouble("lat")
    val lon = optDouble("lon")
    return if (lat.isFinite() && lon.isFinite()) MapPoint(lat, lon) else null
}

internal data class RoomSession(val code: String, val playerToken: String) {
    suspend fun action(name: String, details: JSONObject = JSONObject()): JSONObject =
        GameRooms.request(code, playerToken, name, details)

    suspend fun state(name: String = "state", details: JSONObject = JSONObject()): RoundState =
        RoundState.parse(action(name, details))
}
