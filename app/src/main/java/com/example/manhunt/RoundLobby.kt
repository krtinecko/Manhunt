package com.example.manhunt

import android.Manifest
import android.os.Build
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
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
    var settingsOpen by rememberSaveable(session.code) { mutableStateOf(false) }
    var showConsent by rememberSaveable(session.code) { mutableStateOf(false) }
    var confirm by rememberSaveable(session.code) { mutableStateOf<String?>(null) }
    var pendingLocation by rememberSaveable(session.code) { mutableStateOf(false) }
    val sharing by GameLocationService.sharing.collectAsState()
    val game = state
    var captureTargetId by remember(session, game?.number) { mutableStateOf<String?>(null) }
    val isSharing = sharing.code == session.code && sharing.running
    val countdown = roundCountdown(game)

    fun update(next: RoundState) {
        val previous = state
        state = next
        if (previous != null && previous.number != next.number) {
            GameLocationService.stop(context, session.code)
            editing = false
            inviteOpen = false
            settingsOpen = false
            showConsent = false
            pendingLocation = false
            confirm = null
            error = null
        }
        if (next.players.any { it.isMe && it.caught == "outside" } &&
            previous?.players?.none { it.isMe && it.caught == "outside" } == true) {
            GameNotifications.outsideElimination(context, session.code, next.number)
        }
        if (next.ended) {
            GameLocationService.stop(context, session.code)
            if (previous?.playing == true && previous.number == next.number) {
                GameNotifications.finished(context, session.code, next.number)
            }
        }
        if (!next.waiting) {
            editing = false
            settingsOpen = false
        }
    }

    fun act(operation: String, details: JSONObject = JSONObject()) {
        if (busy) return
        busy = true
        revision++
        error = null
        val round = state?.number
        round?.let { details.put("round", it) }
        scope.launch {
            try {
                val next = session.state(operation, details)
                if (operation == "leave") {
                    GameLocationService.stop(context, session.code)
                    if (state?.playing == true && next.ended) {
                        GameNotifications.finished(context, session.code, next.number)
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
                    "capture_unavailable" -> R.string.capture_unavailable
                    "round_changed" -> R.string.round_changed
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

    fun startTracking() {
        pendingLocation = false
        val current = state ?: return
        if (current.ended) return
        try {
            GameLocationService.start(context, session, current.number)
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
        if (inviteOpen) {
            inviteOpen = false
        } else if (editing && !busy) {
            editing = false
            error = null
        } else if (missing) onExit()
        else if (game?.ended == true) act("leave")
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

    val waitingHost = !missing && game?.waiting == true && game.isHost
    val startHint = when {
        !waitingHost -> null
        game.zone.size < 3 -> R.string.lobby_start_zone
        game.players.size < 2 -> R.string.lobby_start_players
        game.players.none { it.isHunter } || game.players.all { it.isHunter } -> R.string.teams_start_requirement
        game.players.any { !it.ready } -> R.string.gps_start_requirement
        else -> null
    }

    Column(modifier.fillMaxSize()) {
        if (!missing && game?.playing == true) {
            RoundHeader(game.isHunter, countdown)
        }
        Column(
            modifier = Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) body@{
            val heading = when {
                missing -> R.string.room_not_found
                game?.ended == true -> R.string.round_finished
                else -> R.string.room_heading
            }
            if (game?.playing != true || missing) Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    stringResource(heading), style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.semantics { heading() }
                )
                if (game?.waiting == true && !missing && !game.isHost) {
                    Text(
                        stringResource(R.string.waiting_for_host),
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            }
            if (networkError) Text(stringResource(R.string.reconnecting), color = MaterialTheme.colorScheme.error)
            error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
            sharing.error?.takeIf { sharing.code == session.code && it != error }?.let {
                Text(stringResource(it), color = MaterialTheme.colorScheme.error)
            }
            if (missing) {
                TextButton(onClick = onExit) { Text(stringResource(R.string.back_home)) }
                return@body
            }
            if (game == null) {
                if (!networkError) Text(stringResource(R.string.loading_lobby))
                TextButton(onClick = { confirm = "leave" }) { Text(stringResource(R.string.back_home)) }
                return@body
            }

            val me = game.players.firstOrNull { it.isMe }
            val huntActive = game.playing && game.huntStartsAt == null
            val roster: @Composable () -> Unit = {
                RoundPlayers(
                    game = game,
                    busy = busy,
                    canCapture = huntActive && game.isHunter && me?.caught == null,
                    onCapture = { captureTargetId = it.id },
                    onChangeRole = { player ->
                        act("role", JSONObject().put("player_id", player.id)
                            .put("role", if (player.isHunter) "runner" else "hunter"))
                    }
                )
            }
            if (game.ended) {
                LobbySection(stringResource(R.string.round_results)) {
                    val result = when (game.winner) {
                        "hunters" -> R.string.hunter_wins
                        "runners" -> R.string.runners_win
                        else -> R.string.round_cancelled
                    }
                    Text(stringResource(result), style = MaterialTheme.typography.titleLarge)
                    game.durationSeconds?.let {
                        Text(stringResource(R.string.round_duration, formatRoundTime(it)))
                    }
                }
                if (game.isHost && game.durationSeconds != null) {
                    Button(
                        onClick = { act("rematch") }, enabled = !busy, modifier = Modifier.fillMaxWidth()
                    ) { Text(stringResource(R.string.play_again)) }
                } else if (game.durationSeconds != null) {
                    Text(stringResource(R.string.waiting_for_rematch))
                }
            } else if (game.playing) {
                val showSnapshot = game.isHunter && game.reveal != null &&
                    countdown?.label == R.string.countdown_hiding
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

            if (game.waiting) {
                LobbyInvitation(session.code, onInvite = { inviteOpen = true })
                LobbyZone(
                    zone = game.zone,
                    isHost = waitingHost,
                    busy = busy,
                    onEdit = { editing = true; error = null }
                )
                roster()
            }

            if (!game.ended && me?.caught == null) {
                LobbySection(stringResource(R.string.lobby_location)) {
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
            }
            if (error == R.string.notification_required || error == R.string.precise_gps_required) {
                TextButton(onClick = {
                    context.startActivity(if (error == R.string.notification_required) notificationSettings(context)
                        else applicationSettings(context))
                }) { Text(stringResource(R.string.open_phone_settings)) }
            }

            if (!game.waiting) roster()

            if (game.playing && game.isHost) {
                TextButton(onClick = { confirm = "finish" }, enabled = !busy) {
                    Text(stringResource(R.string.finish_round))
                }
            }
            TextButton(
                onClick = { if (game.ended) act("leave") else confirm = "leave" }, enabled = !busy
            ) { Text(stringResource(if (game.ended) R.string.back_home else R.string.leave_lobby)) }
        }
        if (waitingHost) {
            Surface(color = MaterialTheme.colorScheme.surface, tonalElevation = 2.dp) {
                Column(
                    Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    startHint?.let {
                        Text(stringResource(it), style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { settingsOpen = true },
                            enabled = !busy,
                            modifier = Modifier.weight(1f).heightIn(min = 50.dp)
                        ) { Text(stringResource(R.string.lobby_settings)) }
                        Button(
                            onClick = { act("start", JSONObject().put("hunter_confirms", true)) },
                            enabled = !busy && startHint == null,
                            modifier = Modifier.weight(1f).heightIn(min = 50.dp)
                        ) { Text(stringResource(R.string.start_round)) }
                    }
                }
            }
        }
    }

    if (settingsOpen && waitingHost) {
        RoundSettings(
            game = game,
            busy = busy,
            error = error,
            onDismiss = { settingsOpen = false },
            onHeadStart = { act("head_start", JSONObject().put("minutes", it)) },
            onInterval = { act("interval", JSONObject().put("minutes", it)) },
            onCountdown = { act("runner_countdown", JSONObject().put("visible", it)) }
        )
    }

    if (inviteOpen && game?.waiting == true && !editing && !missing) {
        AlertDialog(
            onDismissRequest = { inviteOpen = false },
            title = { Text(stringResource(R.string.lobby_invitation)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) { invitation() }
            },
            confirmButton = {
                TextButton(onClick = { inviteOpen = false }) { Text(stringResource(R.string.close_dialog)) }
            }
        )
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

    val captureTarget = game?.takeIf {
        it.playing && it.isHunter && it.huntStartsAt == null && !missing &&
            it.players.any { player -> player.isMe && player.caught == null }
    }?.players?.firstOrNull { it.id == captureTargetId && !it.isHunter && it.caught == null }
    if (captureTarget != null) {
        AlertDialog(
            onDismissRequest = { captureTargetId = null },
            title = { Text(stringResource(R.string.confirm_capture)) },
            text = { Text(stringResource(R.string.confirm_capture_for_player, captureTarget.nickname)) },
            confirmButton = {
                Button(
                    onClick = {
                        captureTargetId = null
                        act("capture_confirm", JSONObject().put("player_id", captureTarget.id))
                    },
                    enabled = !busy
                ) { Text(stringResource(R.string.confirm_capture)) }
            },
            dismissButton = {
                TextButton(onClick = { captureTargetId = null }) { Text(stringResource(R.string.cancel_join)) }
            }
        )
    }

    confirm?.let { action ->
        val title = when (action) {
            "finish" -> R.string.finish_round
            else -> R.string.leave_lobby
        }
        val message = when (action) {
            "finish" -> R.string.finish_confirmation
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
private fun LobbyInvitation(code: String, onInvite: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        TextButton(onClick = onInvite, modifier = Modifier.weight(1f, fill = false)) {
            Text(stringResource(R.string.lobby_invite))
        }
        Text(
            code.chunked(4).joinToString("-"),
            modifier = Modifier.weight(2f),
            style = MaterialTheme.typography.labelLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun LobbyZone(zone: List<MapPoint>, isHost: Boolean, busy: Boolean, onEdit: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(
                stringResource(R.string.lobby_zone), style = MaterialTheme.typography.titleMedium,
                modifier = Modifier.weight(1f).semantics { heading() }
            )
            if (isHost) {
                FilledTonalButton(onClick = onEdit, enabled = !busy, modifier = Modifier.weight(1f, fill = false)) {
                    Text(stringResource(if (zone.isEmpty()) R.string.draw_zone else R.string.change_zone))
                }
            }
        }
        if (zone.isEmpty()) {
            Text(
                stringResource(R.string.lobby_zone_empty),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        } else {
            key(zone) {
                RoundMap(
                    zone = zone, players = emptyList(), onSelect = null,
                    modifier = Modifier.height(230.dp), preview = true
                )
            }
        }
    }
}

@Composable
private fun RoundPlayers(
    game: RoundState,
    busy: Boolean,
    canCapture: Boolean,
    onCapture: (RoundPlayer) -> Unit,
    onChangeRole: (RoundPlayer) -> Unit
) {
    LobbySection(stringResource(R.string.players_count, game.players.size)) {
        if (game.waiting) {
            Text(
                stringResource(R.string.lobby_ready_count, game.players.count { it.ready }, game.players.size),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.labelLarge
            )
            val (hunters, runners) = game.players.partition { it.isHunter }
            listOf(R.string.lobby_hunters to hunters, R.string.lobby_runners to runners).forEach { (label, team) ->
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Text(
                    stringResource(label), style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.primary, modifier = Modifier.semantics { heading() }
                )
                if (team.isEmpty()) {
                    Text(
                        stringResource(R.string.lobby_empty_team), style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                team.forEach { player ->
                    LobbyPlayer(
                        player = player, waiting = true, canAssign = game.isHost, busy = busy,
                        canCapture = false, onCapture = {}, onChangeRole = { onChangeRole(player) }
                    )
                }
            }
        } else {
            game.players.forEachIndexed { index, player ->
                if (index > 0) HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                LobbyPlayer(
                    player = player, waiting = false, canAssign = false, busy = busy,
                    canCapture = canCapture && !player.isHunter && player.caught == null,
                    onCapture = { onCapture(player) }, onChangeRole = {}
                )
            }
        }
    }
}

@Composable
private fun RoundSettings(
    game: RoundState,
    busy: Boolean,
    error: Int?,
    onDismiss: () -> Unit,
    onHeadStart: (Int) -> Unit,
    onInterval: (Int) -> Unit,
    onCountdown: (Boolean) -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.lobby_settings)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                error?.let { Text(stringResource(it), color = MaterialTheme.colorScheme.error) }
                MinuteStepper(
                    label = stringResource(R.string.head_start_setting, game.headStartMinutes),
                    minutes = game.headStartMinutes, range = 1..10, enabled = !busy,
                    onChange = onHeadStart
                )
                MinuteStepper(
                    label = stringResource(R.string.reveal_frequency, game.intervalMinutes),
                    minutes = game.intervalMinutes, range = 2..15, enabled = !busy,
                    onChange = onInterval
                )
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    val switchLabel = stringResource(R.string.runner_countdown_setting)
                    Column(Modifier.weight(1f)) {
                        Text(switchLabel)
                        Text(
                            stringResource(R.string.runner_countdown_description),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = game.runnersSeeCountdown, enabled = !busy, onCheckedChange = onCountdown,
                        modifier = Modifier.semantics { contentDescription = switchLabel }
                    )
                }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.close_dialog)) } }
    )
}

@Composable
private fun MinuteStepper(
    label: String,
    minutes: Int,
    range: IntRange,
    enabled: Boolean,
    onChange: (Int) -> Unit
) {
    val decreaseLabel = stringResource(R.string.decrease_minutes, label)
    val increaseLabel = stringResource(R.string.increase_minutes, label)
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(label, modifier = Modifier.weight(1f))
        OutlinedButton(
            onClick = { onChange(minutes - 1) },
            enabled = enabled && minutes > range.first,
            modifier = Modifier.semantics { contentDescription = decreaseLabel }
        ) { Text(stringResource(R.string.reduce_interval)) }
        OutlinedButton(
            onClick = { onChange(minutes + 1) },
            enabled = enabled && minutes < range.last,
            modifier = Modifier.semantics { contentDescription = increaseLabel }
        ) { Text(stringResource(R.string.increase_interval)) }
    }
}

@Composable
private fun LobbySection(title: String, content: @Composable ColumnScope.() -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, modifier = Modifier.semantics { heading() })
            content()
        }
    }
}

@Composable
private fun LobbyPlayer(
    player: RoundPlayer,
    waiting: Boolean,
    canAssign: Boolean,
    busy: Boolean,
    canCapture: Boolean,
    onCapture: () -> Unit,
    onChangeRole: () -> Unit
) {
    val role = stringResource(if (player.isHunter) R.string.hunter else R.string.runner)
    val name = if (player.isMe) stringResource(R.string.self_name, player.nickname) else player.nickname
    val status = when {
        player.caught == "outside" -> R.string.lobby_outside
        player.caught == "left" -> R.string.lobby_player_left
        player.caught != null -> R.string.lobby_caught
        waiting && player.ready -> R.string.lobby_gps_ready
        waiting -> R.string.lobby_waiting_gps
        else -> null
    }
    Row(
        modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(name, style = MaterialTheme.typography.titleSmall)
            if (!waiting) Text(
                role, style = MaterialTheme.typography.labelLarge,
                color = if (player.isHunter) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
            )
            val statusText = player.caughtBy?.let { stringResource(R.string.caught_by, it) }
                ?: status?.let { stringResource(it) }
            statusText?.let {
                Text(it, style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        if (canAssign) {
            OutlinedButton(
                onClick = onChangeRole, enabled = !busy && player.id.isNotEmpty(),
                modifier = Modifier.weight(1f, fill = false)
            ) {
                Text(stringResource(if (player.isHunter) R.string.choose_runner else R.string.choose_hunter))
            }
        } else if (canCapture) {
            OutlinedButton(
                onClick = onCapture, enabled = !busy,
                modifier = Modifier.weight(1f, fill = false)
            ) {
                Text(stringResource(R.string.request_capture))
            }
        }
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
