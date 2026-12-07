package com.example.manhunt

import android.Manifest
import android.content.Context
import android.content.Intent
import android.os.Build
import android.provider.Settings
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.io.IOException
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

@Composable
internal fun RoundLobby(
    session: RoomSession,
    nickname: String,
    darkMap: Boolean,
    onExit: () -> Unit,
    invitation: @Composable () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var state by remember(session) { mutableStateOf<RoundState?>(null) }
    var networkError by remember(session) { mutableStateOf(false) }
    var error by remember(session) { mutableStateOf<Int?>(null) }
    var busy by remember(session) { mutableStateOf(false) }
    var revision by remember(session) { mutableStateOf(0) }
    var missing by remember(session) { mutableStateOf(false) }
    var draftCenter by remember(session) { mutableStateOf<MapPoint?>(null) }
    var draftRadius by remember(session) { mutableStateOf<Int?>(null) }
    var mapFocus by remember(session) { mutableStateOf<MapPoint?>(null) }
    var locating by remember { mutableStateOf(false) }
    var showConsent by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf<String?>(null) }
    val sharing by GameLocationService.sharing.collectAsState()
    val game = state
    val isSharing = sharing.code == session.code && sharing.error == null

    fun update(next: RoundState) {
        val previous = state
        state = next
        if (!next.playing || next.players.any { it.isMe && it.caught }) {
            GameLocationService.stop(context, session.code)
        }
        if (previous?.waiting == true && next.playing) {
            GameNotifications.event(context, R.string.round_started, R.string.round_started_message)
        } else if (previous?.playing == true && !next.playing) {
            GameNotifications.event(context, R.string.round_finished, R.string.round_finished_message)
        }
    }

    fun act(operation: String, details: JSONObject = JSONObject()) {
        if (busy) return
        busy = true
        revision++
        error = null
        scope.launch {
            try {
                if (operation == "leave") {
                    GameLocationService.stop(context, session.code)
                    session.action(operation)
                    onExit()
                } else {
                    update(session.state(operation, details))
                    if (operation == "zone") {
                        draftCenter = null
                        draftRadius = null
                    }
                }
            } catch (_: RoomNotFoundException) {
                GameLocationService.stop(context, session.code)
                missing = true
            } catch (failure: RoundActionException) {
                error = if (failure.reason == "not_ready") R.string.start_requirement else R.string.action_unavailable
            } catch (_: IOException) {
                error = R.string.room_network_error
                if (operation == "leave") onExit()
            } finally {
                busy = false
            }
        }
    }

    // Poll while the screen is visible. The sharing service has its own lifecycle.
    LaunchedEffect(session, nickname) {
        val activity = context as ComponentActivity
        activity.lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            var nameSaved = nickname.isBlank()
            while (isActive && !missing) {
                if (!busy) {
                    val requestedRevision = revision
                    try {
                        val next = if (nameSaved) session.state() else {
                            session.state("name", JSONObject().put("name", nickname))
                        }
                        nameSaved = true
                        if (!busy && revision == requestedRevision) update(next)
                        networkError = false
                    } catch (_: RoomNotFoundException) {
                        GameLocationService.stop(context, session.code)
                        missing = true
                    } catch (_: RoundActionException) {
                        if (!nameSaved) nameSaved = true
                        else networkError = true
                    } catch (_: IOException) {
                        networkError = true
                    }
                }
                delay(3_000)
            }
        }
    }

    fun focusMap() {
        scope.launch {
            locating = true
            val point = withTimeoutOrNull(7_000) { currentMapPoint(context) }
            locating = false
            if (point == null) error = R.string.location_unavailable
            else mapFocus = point
        }
    }

    fun beginSharing() {
        if (state?.playing != true) return
        error = null
        try {
            GameLocationService.start(context, session)
        } catch (_: IllegalStateException) {
            error = R.string.location_unavailable
        } catch (_: SecurityException) {
            error = R.string.location_unavailable
        }
    }

    var notificationPurpose by remember { mutableStateOf(false) }
    val notifications = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (notificationPurpose) {
            notificationPurpose = false
            if (allowed && GameNotifications.canShowSharing(context)) beginSharing()
            else error = R.string.notification_required
        } else {
            error = if (allowed) null else R.string.notifications_disabled
        }
    }

    fun allowSharingWithNotification() {
        if (GameNotifications.canShowSharing(context)) {
            beginSharing()
        } else if (Build.VERSION.SDK_INT >= 33) {
            notificationPurpose = true
            notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            error = R.string.notification_required
        }
    }

    var locationPurpose by remember { mutableStateOf(false) }
    val locations = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (!context.hasGameLocationPermission()) {
            error = R.string.location_unavailable
        } else if (locationPurpose) {
            allowSharingWithNotification()
        } else {
            focusMap()
        }
    }

    fun requestLocation(sharingRequested: Boolean) {
        locationPurpose = sharingRequested
        if (context.hasGameLocationPermission()) {
            if (sharingRequested) allowSharingWithNotification() else focusMap()
        } else {
            locations.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
        }
    }

    BackHandler { if (!busy) confirm = "leave" }

    val heading = when {
        missing -> R.string.room_not_found
        game?.playing == true -> R.string.round_playing
        game?.waiting == false -> R.string.round_finished
        else -> R.string.room_heading
    }
    Text(stringResource(heading), style = MaterialTheme.typography.headlineLarge)
    if (missing) {
        TextButton(onClick = onExit) { Text(stringResource(R.string.back_home)) }
        return
    }

    if (networkError) Text(stringResource(R.string.reconnecting), color = MaterialTheme.colorScheme.error)
    error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
    if (sharing.code == session.code && sharing.error != null && sharing.error != error) {
        Text(stringResource(requireNotNull(sharing.error)), color = MaterialTheme.colorScheme.error)
    }
    if (game == null) {
        if (!networkError) Text(stringResource(R.string.loading_lobby))
        TextButton(onClick = onExit) { Text(stringResource(R.string.back_home)) }
        return
    }

    if (game.waiting) invitation()
    if (game.playing) {
        Text(stringResource(
            R.string.round_remaining, game.remainingSeconds / 60, game.remainingSeconds % 60
        ), style = MaterialTheme.typography.titleLarge)
        if (game.pulse) Text(stringResource(R.string.pulse_active), color = MaterialTheme.colorScheme.primary)
    } else if (!game.waiting) {
        val result = when (game.winner) {
            "hunters" -> R.string.hunter_wins
            "runners" -> R.string.runners_win
            else -> R.string.round_cancelled
        }
        Text(stringResource(result), style = MaterialTheme.typography.titleLarge)
    }

    Text(stringResource(R.string.players_count, game.players.size), style = MaterialTheme.typography.titleLarge)
    Column(verticalArrangement = Arrangement.spacedBy(7.dp)) {
        game.players.forEach { player ->
            val role = stringResource(if (player.isHost) R.string.hunter else R.string.runner)
            val playerName = player.nickname.ifBlank { stringResource(R.string.default_player) }
            val description = when {
                player.caught -> R.string.player_caught_line
                player.isMe -> R.string.player_me_line
                else -> R.string.player_line
            }
            Text(stringResource(description, playerName, role), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }

    val canChoose = game.waiting && game.isHost
    val radius = draftRadius ?: game.zone?.radius ?: 250
    val center = draftCenter ?: game.zone?.center
    if (canChoose || game.zone != null) {
        if (canChoose) {
            Text(stringResource(R.string.zone_edit), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.zone_hint))
        }
        RoundMap(
            zone = center?.let { GameZone(it, radius) },
            players = game.players,
            focus = mapFocus,
            darkTiles = darkMap,
            onSelect = if (canChoose && !busy) { point ->
                draftCenter = point
                mapFocus = point
            } else null
        )
        if (canChoose) {
            Text(stringResource(R.string.zone_radius, radius))
            Slider(
                value = radius.toFloat(), onValueChange = { draftRadius = it.roundToInt() },
                valueRange = 100f..1000f, steps = 17, enabled = !busy
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(
                    onClick = { requestLocation(false) }, enabled = !locating,
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(if (locating) R.string.locating else R.string.focus_map)) }
                Button(
                    onClick = { center?.let { act("zone", it.toJson().put("radius", radius)) } },
                    enabled = center != null && !busy,
                    modifier = Modifier.weight(1f)
                ) { Text(stringResource(R.string.save_zone)) }
            }
        }
    }

    if (game.waiting) {
        if (game.isHost) {
            Button(
                onClick = { act("start") },
                enabled = !busy && game.zone != null && game.players.size >= 2 &&
                    draftCenter == null && draftRadius == null,
                modifier = Modifier.fillMaxWidth().heightIn(min = 52.dp)
            ) { Text(stringResource(R.string.start_round)) }
            if (game.zone == null || game.players.size < 2) Text(stringResource(R.string.start_requirement))
        } else {
            Text(stringResource(R.string.waiting_for_host))
        }
        val allowed = androidx.core.app.NotificationManagerCompat.from(context).areNotificationsEnabled()
        if (!allowed) {
            TextButton(onClick = {
                if (Build.VERSION.SDK_INT >= 33) notifications.launch(Manifest.permission.POST_NOTIFICATIONS)
                else openNotificationSettings(context)
            }) { Text(stringResource(R.string.allow_notifications)) }
        }
    }
    if (game.playing) {
        Text(stringResource(R.string.location_explanation_short))
        if (isSharing) {
            OutlinedButton(
                onClick = { GameLocationService.stop(context, session.code) },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.stop_location)) }
        } else if (game.players.none { it.isMe && it.caught }) {
            OutlinedButton(
                onClick = { showConsent = true }, modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.share_location)) }
        }
        if (error == R.string.notification_required) {
            TextButton(onClick = { openNotificationSettings(context) }) {
                Text(stringResource(R.string.open_notifications_settings))
            }
        }
        if (game.isHost || game.players.none { it.isMe && it.caught }) {
            TextButton(
                onClick = { confirm = if (game.isHost) "finish" else "caught" }, enabled = !busy
            ) { Text(stringResource(if (game.isHost) R.string.finish_round else R.string.confirm_caught)) }
        }
    }
    TextButton(onClick = { confirm = "leave" }, enabled = !busy) {
        Text(stringResource(R.string.leave_lobby))
    }

    if (showConsent) {
        AlertDialog(
            onDismissRequest = { showConsent = false },
            title = { Text(stringResource(R.string.share_location)) },
            text = { Text(stringResource(R.string.location_consent)) },
            confirmButton = {
                Button(onClick = {
                    showConsent = false
                    requestLocation(true)
                }) { Text(stringResource(R.string.share_location)) }
            },
            dismissButton = { TextButton(onClick = { showConsent = false }) { Text(stringResource(R.string.cancel_join)) } }
        )
    }

    confirm?.let { action ->
        val title = when (action) {
            "finish" -> R.string.finish_round
            "caught" -> R.string.confirm_caught
            else -> R.string.leave_lobby
        }
        val message = when (action) {
            "finish" -> R.string.finish_confirmation
            "caught" -> R.string.caught_confirmation
            else -> if (game.isHost && game.playing) R.string.finish_confirmation else R.string.leave_confirmation
        }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(title)) },
            text = { Text(stringResource(message)) },
            confirmButton = {
                Button(onClick = { confirm = null; act(action) }) { Text(stringResource(title)) }
            },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel_join)) } }
        )
    }
}

private fun openNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= 26) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, android.net.Uri.fromParts("package", context.packageName, null))
    }
    context.startActivity(intent)
}
