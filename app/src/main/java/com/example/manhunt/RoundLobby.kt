package com.example.manhunt

import android.Manifest
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.repeatOnLifecycle
import java.io.IOException
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import org.json.JSONObject

@Composable
internal fun RoundLobby(
    session: RoomSession,
    modifier: Modifier,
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
    var editing by rememberSaveable(session.code) { mutableStateOf(false) }
    var inviteOpen by rememberSaveable(session.code) { mutableStateOf(false) }
    var showConsent by rememberSaveable(session.code) { mutableStateOf(false) }
    var confirm by rememberSaveable(session.code) { mutableStateOf<String?>(null) }
    var pendingLocation by rememberSaveable(session.code) { mutableStateOf(false) }
    var visibleReveal by remember(session) { mutableStateOf<String?>(null) }
    val sharing by GameLocationService.sharing.collectAsState()
    val game = state
    val isSharing = sharing.code == session.code && sharing.running

    fun update(next: RoundState) {
        val previous = state
        state = next
        if (next.players.any { it.isMe && it.caught == "outside" } &&
            previous?.players?.none { it.isMe && it.caught == "outside" } == true) {
            GameNotifications.outsideElimination(context, session.code)
        }
        if (next.ended) {
            GameLocationService.stop(context, session.code)
            if (previous != null && !previous.ended) {
                GameNotifications.event(context, R.string.round_finished, R.string.round_finished_message)
            }
        }
        if (!next.waiting) editing = false
    }

    fun act(operation: String, details: JSONObject = JSONObject()) {
        if (busy) return
        busy = true
        revision++
        error = null
        scope.launch {
            try {
                val next = session.state(operation, details)
                if (operation == "leave") {
                    GameLocationService.stop(context, session.code)
                    if (next.ended) {
                        GameNotifications.event(context, R.string.round_finished, R.string.round_finished_message)
                    }
                    onExit()
                } else {
                    update(next)
                    if (operation == "zone") editing = false
                }
            } catch (_: RoomNotFoundException) {
                GameLocationService.stop(context, session.code)
                missing = true
            } catch (failure: RoundActionException) {
                error = when (failure.reason) {
                    "not_ready" -> R.string.start_requirement
                    "teams" -> R.string.teams_start_requirement
                    "gps" -> R.string.gps_start_requirement
                    "zone" -> R.string.zone_invalid
                    else -> R.string.action_unavailable
                }
            } catch (_: IOException) {
                error = R.string.room_network_error
                if (operation == "leave") {
                    GameLocationService.stop(context, session.code)
                    onExit()
                }
            } finally {
                busy = false
            }
        }
    }

    LaunchedEffect(session) {
        (context as ComponentActivity).lifecycle.repeatOnLifecycle(Lifecycle.State.STARTED) {
            while (isActive && !missing) {
                if (!busy) {
                    val requestRevision = revision
                    try {
                        val next = session.state()
                        if (!busy && revision == requestRevision) update(next)
                        networkError = false
                    } catch (_: RoomNotFoundException) {
                        GameLocationService.stop(context, session.code)
                        missing = true
                    } catch (_: IOException) {
                        networkError = true
                    }
                }
                delay(2_500)
            }
        }
    }

    LaunchedEffect(game?.isHunter, game?.reveal) {
        val id = game?.reveal
        val window = game?.revealMillis ?: 0L
        visibleReveal = id?.takeIf { game?.isHunter == true && window > 0 }
        if (visibleReveal != null) {
            delay(window)
            visibleReveal = null
        }
    }

    fun startTracking() {
        pendingLocation = false
        if (state?.ended == true) return
        try {
            GameLocationService.start(context, session)
        } catch (_: IllegalStateException) {
            error = R.string.location_unavailable
        } catch (_: SecurityException) {
            error = R.string.location_unavailable
        }
    }

    val notices = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { allowed ->
        if (pendingLocation && allowed && GameNotifications.canShowSharing(context)) startTracking()
        else {
            pendingLocation = false
            error = R.string.notification_required
        }
    }

    fun withNotice() {
        if (GameNotifications.canShowSharing(context)) startTracking()
        else if (Build.VERSION.SDK_INT >= 33) notices.launch(Manifest.permission.POST_NOTIFICATIONS)
        else {
            pendingLocation = false
            error = R.string.notification_required
        }
    }

    val location = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        if (pendingLocation && context.hasPreciseGameLocation()) withNotice()
        else {
            pendingLocation = false
            error = R.string.precise_gps_required
        }
    }

    BackHandler {
        if (editing && !busy) {
            editing = false
            error = null
        } else if (missing || game?.ended == true) onExit()
        else if (!busy) confirm = "leave"
    }

    if (editing && game?.waiting == true) {
        ZoneEditor(
            startingZone = game.zone,
            busy = busy,
            error = error,
            modifier = modifier,
            onCancel = { editing = false; error = null },
            onSave = { act("zone", JSONObject().put("points", it.toJson())) }
        )
        return
    }

    Column(
        modifier = modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        val heading = when {
            missing -> R.string.room_not_found
            game?.playing == true -> R.string.round_playing
            game?.ended == true -> R.string.round_finished
            else -> R.string.room_heading
        }
        Text(stringResource(heading), style = MaterialTheme.typography.headlineLarge)
        if (networkError) Text(stringResource(R.string.reconnecting), color = MaterialTheme.colorScheme.error)
        error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        sharing.error?.takeIf { sharing.code == session.code && it != error }?.let {
            Text(stringResource(it), color = MaterialTheme.colorScheme.error)
        }
        if (missing) {
            TextButton(onClick = onExit) { Text(stringResource(R.string.back_home)) }
            return@Column
        }
        if (game == null) {
            if (!networkError) Text(stringResource(R.string.loading_lobby))
            TextButton(onClick = { confirm = "leave" }) { Text(stringResource(R.string.back_home)) }
            return@Column
        }

        val me = game.players.firstOrNull { it.isMe }
        if (game.ended) {
            val result = if (game.winner == "hunters") R.string.hunter_wins else R.string.round_cancelled
            Text(stringResource(result), style = MaterialTheme.typography.titleLarge)
        } else if (game.playing) {
            val showSnapshot = game.isHunter && visibleReveal != null && visibleReveal == game.reveal
            if (showSnapshot) {
                Text(stringResource(R.string.pulse_active), color = MaterialTheme.colorScheme.primary)
            }
            if (me?.caught != null) Text(stringResource(
                if (me.caught == "outside") R.string.eliminated_outside else R.string.eliminated
            ))
            game.outsideSeconds?.takeIf { me?.caught == null }?.let { seconds ->
                Text(
                    stringResource(R.string.outside_countdown, (120 - seconds).coerceAtLeast(0)),
                    color = MaterialTheme.colorScheme.error
                )
            }
            RoundMap(
                zone = game.zone,
                players = if (showSnapshot) game.players.filterNot { it.isHunter } else emptyList(),
                onSelect = null, modifier = Modifier.height(420.dp)
            )
        }

        Text(stringResource(R.string.players_count, game.players.size), style = MaterialTheme.typography.titleLarge)
        game.players.forEach { player ->
            val role = stringResource(if (player.isHunter) R.string.hunter else R.string.runner)
            val name = if (player.isMe) stringResource(R.string.self_name, player.nickname) else player.nickname
            val caption = when {
                player.caught == "outside" -> R.string.player_outside_line
                player.caught != null -> R.string.player_caught_line
                game.waiting && !player.ready -> R.string.player_waiting_gps
                else -> R.string.player_line
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    stringResource(caption, name, role),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
                if (game.waiting && game.isHost) {
                    val roleAction = if (player.isHunter) R.string.choose_runner else R.string.choose_hunter
                    TextButton(
                        onClick = {
                            act("role", JSONObject().put("player_id", player.id)
                                .put("role", if (player.isHunter) "runner" else "hunter"))
                        },
                        enabled = !busy && player.id.isNotEmpty()
                    ) { Text(stringResource(roleAction)) }
                }
            }
        }
        if (game.waiting) {
            OutlinedButton(onClick = { inviteOpen = !inviteOpen }, modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(if (inviteOpen) R.string.hide_invitation else R.string.open_invitation))
            }
            if (inviteOpen) invitation()
        }

        if (!game.ended && me?.caught == null) {
            if (isSharing) {
                val label = when {
                    me?.ready != true -> R.string.gps_preparing
                    game.waiting -> R.string.gps_ready
                    else -> R.string.location_notification_title
                }
                Text(stringResource(label), color = MaterialTheme.colorScheme.secondary)
                if (game.waiting) {
                    TextButton(onClick = { GameLocationService.stop(context, session.code) }) {
                        Text(stringResource(R.string.stop_location))
                    }
                }
            } else {
                OutlinedButton(onClick = { showConsent = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.prepare_gps))
                }
            }
        }
        if (error == R.string.notification_required || error == R.string.precise_gps_required) {
            TextButton(onClick = {
                context.startActivity(if (error == R.string.notification_required) notificationSettings(context)
                    else applicationSettings(context))
            }) { Text(stringResource(R.string.open_phone_settings)) }
        }

        if (game.waiting && game.isHost) {
            OutlinedButton(
                onClick = { editing = true; error = null }, enabled = !busy, modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(if (game.zone.isEmpty()) R.string.draw_zone else R.string.change_zone)) }

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(R.string.reveal_frequency, game.intervalMinutes), modifier = Modifier.weight(1f))
                OutlinedButton(
                    onClick = { act("interval", JSONObject().put("minutes", game.intervalMinutes - 1)) },
                    enabled = !busy && game.intervalMinutes > 2
                ) { Text(stringResource(R.string.reduce_interval)) }
                OutlinedButton(
                    onClick = { act("interval", JSONObject().put("minutes", game.intervalMinutes + 1)) },
                    enabled = !busy && game.intervalMinutes < 15
                ) { Text(stringResource(R.string.increase_interval)) }
            }
            val groupReady = game.players.size >= 2 && game.players.all { it.ready }
            val teamsReady = game.players.any { it.isHunter } && game.players.any { !it.isHunter }
            Button(
                onClick = { act("start") }, enabled = !busy && game.zone.size >= 3 && groupReady && teamsReady,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.start_round)) }
            if (game.zone.isEmpty() || game.players.size < 2) Text(stringResource(R.string.start_requirement))
            else if (!teamsReady) Text(stringResource(R.string.teams_start_requirement))
            else if (!groupReady) Text(stringResource(R.string.gps_start_requirement))
        } else if (game.waiting) {
            Text(stringResource(R.string.waiting_for_host))
        }

        if (game.playing && !game.isHunter && me?.caught == null) {
            TextButton(
                onClick = { confirm = "caught" }, enabled = !busy
            ) { Text(stringResource(R.string.confirm_caught)) }
        }
        if (game.playing && game.isHost) {
            TextButton(onClick = { confirm = "finish" }, enabled = !busy) {
                Text(stringResource(R.string.finish_round))
            }
        }
        TextButton(
            onClick = { if (game.ended) onExit() else confirm = "leave" }, enabled = !busy
        ) { Text(stringResource(if (game.ended) R.string.back_home else R.string.leave_lobby)) }
    }

    if (showConsent) {
        AlertDialog(
            onDismissRequest = { showConsent = false },
            title = { Text(stringResource(R.string.prepare_gps)) },
            text = { Text(stringResource(R.string.location_consent)) },
            confirmButton = {
                Button(onClick = {
                    showConsent = false
                    pendingLocation = true
                    if (context.hasPreciseGameLocation()) withNotice()
                    else location.launch(arrayOf(Manifest.permission.ACCESS_FINE_LOCATION, Manifest.permission.ACCESS_COARSE_LOCATION))
                }) { Text(stringResource(R.string.prepare_gps)) }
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
            else -> if (game?.isHost == true && game.playing) R.string.finish_confirmation else R.string.leave_confirmation
        }
        AlertDialog(
            onDismissRequest = { confirm = null },
            title = { Text(stringResource(title)) },
            text = { Text(stringResource(message)) },
            confirmButton = { Button(onClick = { confirm = null; act(action) }) { Text(stringResource(title)) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.cancel_join)) } }
        )
    }
}

@Composable
private fun ZoneEditor(
    startingZone: List<MapPoint>,
    busy: Boolean,
    error: Int?,
    modifier: Modifier,
    onCancel: () -> Unit,
    onSave: (List<MapPoint>) -> Unit
) {
    var flattened by rememberSaveable {
        mutableStateOf(startingZone.flatMap { listOf(it.latitude, it.longitude) }.toDoubleArray())
    }
    val points = flattened.asList().chunked(2).map { MapPoint(it[0], it[1]) }
    Column(
        modifier = modifier.fillMaxSize().padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Text(stringResource(R.string.draw_zone), style = MaterialTheme.typography.headlineLarge)
        Text(stringResource(R.string.polygon_hint, points.size))
        error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
        RoundMap(
            zone = points, players = emptyList(),
            onSelect = if (!busy && points.size < 40) { point ->
                flattened += doubleArrayOf(point.latitude, point.longitude)
            } else null,
            modifier = Modifier.weight(1f),
            centerInitially = true
        )
        Row(
            modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween
        ) {
            TextButton(onClick = onCancel, enabled = !busy) { Text(stringResource(R.string.cancel_join)) }
            TextButton(
                onClick = { flattened = flattened.copyOf(flattened.size - 2) },
                enabled = !busy && points.isNotEmpty()
            ) { Text(stringResource(R.string.undo_vertex)) }
        }
        Button(
            onClick = { onSave(points) }, enabled = !busy && points.size >= 3, modifier = Modifier.fillMaxWidth()
        ) { Text(stringResource(R.string.save_zone)) }
    }
}
