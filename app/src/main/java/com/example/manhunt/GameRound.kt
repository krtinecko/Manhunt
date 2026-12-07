package com.example.manhunt

import java.io.IOException
import org.json.JSONObject

internal class RoundActionException(val reason: String) : IOException(reason)

internal data class MapPoint(val latitude: Double, val longitude: Double) {
    fun toJson(): JSONObject = JSONObject().put("lat", latitude).put("lon", longitude)
}

internal data class GameZone(val center: MapPoint, val radius: Int)

internal data class RoundPlayer(
    val nickname: String,
    val isMe: Boolean,
    val isHost: Boolean,
    val caught: Boolean,
    val point: MapPoint?
)

internal data class RoundState(
    val isHost: Boolean,
    val status: String,
    val winner: String,
    val remainingSeconds: Int,
    val pulse: Boolean,
    val zone: GameZone?,
    val players: List<RoundPlayer>
) {
    val playing get() = status == "playing"
    val waiting get() = status == "waiting"

    companion object {
        fun parse(json: JSONObject): RoundState {
            val players = json.optJSONArray("players") ?: throw IOException("Missing players")
            return RoundState(
                isHost = json.optBoolean("host"),
                status = json.optString("status"),
                winner = json.optString("winner"),
                remainingSeconds = json.optInt("remaining"),
                pulse = json.optBoolean("pulse"),
                zone = json.optJSONObject("zone")?.let {
                    it.point()?.let { center -> GameZone(center, it.optInt("radius")) }
                },
                players = List(players.length()) { index ->
                    val player = players.optJSONObject(index) ?: throw IOException("Invalid player")
                    RoundPlayer(
                        nickname = player.optString("name").takeUnless { player.isNull("name") }.orEmpty(),
                        isMe = player.optBoolean("me"),
                        isHost = player.optBoolean("host"),
                        caught = player.optBoolean("caught"),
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
        GameRooms.round(this, name, details)

    suspend fun state(name: String = "state", details: JSONObject = JSONObject()): RoundState =
        RoundState.parse(action(name, details))
}
