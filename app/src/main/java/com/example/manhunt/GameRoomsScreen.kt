package com.example.manhunt

import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.edit
import com.google.zxing.BarcodeFormat
import com.google.zxing.qrcode.QRCodeWriter
import com.journeyapps.barcodescanner.ScanContract
import com.journeyapps.barcodescanner.ScanOptions
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

@Composable
internal fun GameRoomsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sessionStore = remember(context) { context.getSharedPreferences("manhunt_session", 0) }
    val playerToken = remember(sessionStore) {
        sessionStore.getString("token", null) ?: UUID.randomUUID().toString().also { token ->
            sessionStore.edit { putString("token", token) }
        }
    }
    val profile = remember(context) { context.getSharedPreferences("manhunt_profile", 0) }
    var nickname by remember { mutableStateOf(profile.getString("nickname", "").orEmpty()) }
    var darkMap by remember { mutableStateOf(profile.getBoolean("dark_map", false)) }
    var homeDialog by rememberSaveable { mutableStateOf<String?>(null) }
    var roomCode by rememberSaveable { mutableStateOf(sessionStore.getString("room", null)) }
    var setupDone by rememberSaveable { mutableStateOf(profile.getBoolean("setup_v2", false)) }
    var focus by remember { mutableStateOf<MapPoint?>(null) }
    var locating by remember { mutableStateOf(false) }
    var showJoin by rememberSaveable { mutableStateOf(false) }
    var enteredCode by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val code = roomCode
    val scanPrompt = stringResource(R.string.scan_room_code)
    LaunchedEffect(setupDone, code) {
        if (setupDone && code == null && focus == null && context.hasGameLocationPermission()) {
            focus = withTimeoutOrNull(5_000) { currentMapPoint(context) }
        }
    }
    val camera = rememberLauncherForActivityResult(ScanContract()) { result ->
        result.contents?.let { captured ->
            val candidate = normalizeRoomCode(captured)
            if (isRoomCode(candidate)) {
                enteredCode = candidate
                error = null
            } else {
                error = R.string.room_invalid_qr
            }
        }
    }

    fun focusHomeMap() {
        if (locating) return
        if (!context.hasGameLocationPermission()) {
            context.startActivity(applicationSettings(context))
            return
        }
        scope.launch {
            locating = true
            val point = withTimeoutOrNull(7_000) { currentMapPoint(context) }
            locating = false
            if (point == null) error = R.string.location_unavailable
            else focus = point
        }
    }

    fun openRoom(request: suspend () -> String) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                roomCode = request().also { saved -> sessionStore.edit { putString("room", saved) } }
                showJoin = false
                enteredCode = ""
            } catch (_: RoomNotFoundException) {
                error = R.string.room_not_found
            } catch (_: IOException) {
                error = R.string.room_network_error
            } finally {
                busy = false
            }
        }
    }

    if (!setupDone) {
        PlayerSetup(
            initialName = nickname,
            onDone = { saved ->
                nickname = saved
                profile.edit {
                    putString("nickname", saved)
                    putBoolean("setup_v2", true)
                }
                setupDone = true
            },
            modifier = modifier
        )
        return
    }

    if (code == null) {
        Column(
            modifier = modifier.fillMaxSize().imePadding().padding(horizontal = 18.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineLarge,
                    modifier = Modifier.semantics { heading() }.weight(1f)
                )
                TextButton(onClick = { homeDialog = "profile" }, modifier = Modifier.widthIn(max = 145.dp)) {
                    Text(
                        nickname.ifBlank { stringResource(R.string.profile_title) },
                        maxLines = 1, overflow = TextOverflow.Ellipsis
                    )
                }
            }
            RoundMap(
                zone = emptyList(), players = emptyList(), focus = focus, darkTiles = darkMap,
                onSelect = null, modifier = Modifier.weight(1f)
            )
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(onClick = { homeDialog = "rules" }) { Text(stringResource(R.string.rules_title)) }
                TextButton(onClick = { homeDialog = "feedback" }) { Text(stringResource(R.string.feedback_title)) }
                TextButton(onClick = ::focusHomeMap, enabled = !locating) {
                    Text(stringResource(if (locating) R.string.locating else R.string.focus_map))
                }
            }
            Button(
                onClick = { openRoom { GameRooms.create(playerToken, nickname) } },
                enabled = GameRooms.isConfigured && !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp),
                shape = RoundedCornerShape(14.dp)
            ) { Text(stringResource(if (busy && !showJoin) R.string.creating_room else R.string.create_room)) }
            OutlinedButton(
                onClick = { error = null; showJoin = true },
                enabled = GameRooms.isConfigured && !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 50.dp),
                shape = RoundedCornerShape(14.dp)
            ) { Text(stringResource(R.string.join_room)) }
            val message = if (GameRooms.isConfigured) error else R.string.supabase_missing_key
            if (!showJoin && message != null) {
                Text(stringResource(message), color = MaterialTheme.colorScheme.error)
            }
        }
    } else {
        RoundLobby(
            RoomSession(code, playerToken), darkMap, modifier,
            onExit = {
                sessionStore.edit { remove("room") }
                roomCode = null
            }
        ) {
            RoomInvitation(code)
        }
    }

    if (showJoin) {
        val normalized = normalizeRoomCode(enteredCode)
        val dismiss = {
            if (!busy) {
                showJoin = false
                enteredCode = ""
                error = null
            }
        }
        AlertDialog(
            onDismissRequest = dismiss,
            shape = RoundedCornerShape(22.dp),
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text(stringResource(R.string.join_room)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = enteredCode,
                        onValueChange = {
                            enteredCode = it.take(48)
                            error = null
                        },
                        enabled = !busy,
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                        label = { Text(stringResource(R.string.room_invite_label)) },
                        supportingText = { Text(stringResource(error ?: R.string.room_code_hint)) },
                        isError = error != null,
                        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Characters)
                    )
                    OutlinedButton(
                        onClick = {
                            camera.launch(ScanOptions()
                                .setDesiredBarcodeFormats(ScanOptions.QR_CODE)
                                .setBeepEnabled(false)
                                .setPrompt(scanPrompt))
                        },
                        enabled = !busy
                    ) { Text(stringResource(R.string.scan_room_code)) }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = { openRoom { GameRooms.join(normalized, playerToken, nickname) } },
                    enabled = !busy && isRoomCode(normalized)
                ) { Text(stringResource(if (busy) R.string.joining_room else R.string.confirm_join)) }
            },
            dismissButton = {
                TextButton(onClick = dismiss, enabled = !busy) {
                    Text(stringResource(R.string.cancel_join))
                }
            }
        )
    }

    homeDialog?.let { page ->
        var draft by rememberSaveable(page) { mutableStateOf(if (page == "profile") nickname else "") }
        var draftDarkMap by rememberSaveable(page) { mutableStateOf(darkMap) }
        val title = when (page) {
            "profile" -> R.string.profile_title
            "feedback" -> R.string.feedback_title
            else -> R.string.rules_title
        }
        AlertDialog(
            onDismissRequest = { homeDialog = null },
            title = { Text(stringResource(title)) },
            text = {
                if (page == "rules") {
                    Text(stringResource(R.string.rules_text), modifier = Modifier.verticalScroll(rememberScrollState()))
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        OutlinedTextField(
                            value = draft,
                            onValueChange = { draft = it.take(if (page == "profile") 20 else 1000) },
                            singleLine = page == "profile",
                            label = { Text(stringResource(if (page == "profile") R.string.nickname else R.string.feedback_message)) }
                        )
                        if (page == "profile") {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text(stringResource(R.string.dark_map))
                                Switch(checked = draftDarkMap, onCheckedChange = { draftDarkMap = it })
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        if (page == "profile") {
                            nickname = draft.trim().filterNot(Char::isISOControl)
                            darkMap = draftDarkMap
                            profile.edit {
                                putString("nickname", nickname)
                                putBoolean("dark_map", darkMap)
                            }
                        } else if (page == "feedback") {
                            val intent = Intent(Intent.ACTION_SEND).setType("text/plain")
                                .putExtra(Intent.EXTRA_TEXT, draft.trim())
                            context.startActivity(Intent.createChooser(intent, null))
                        }
                        homeDialog = null
                    },
                    enabled = page != "feedback" || draft.isNotBlank()
                ) {
                    Text(stringResource(when (page) {
                        "profile" -> R.string.save_profile
                        "feedback" -> R.string.share_feedback
                        else -> R.string.close_rules
                    }))
                }
            },
            dismissButton = {
                if (page != "rules") TextButton(onClick = { homeDialog = null }) { Text(stringResource(R.string.cancel_join)) }
            }
        )
    }
}

@Composable
private fun RoomInvitation(code: String) {
    val context = LocalContext.current
    val formattedCode = code.chunked(4).joinToString("-")
    Text(
        stringResource(R.string.room_invite_description),
        style = MaterialTheme.typography.bodyLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Surface(
        modifier = Modifier.fillMaxWidth().padding(vertical = 8.dp),
        shape = RoundedCornerShape(topStart = 28.dp, topEnd = 8.dp, bottomEnd = 28.dp, bottomStart = 8.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 23.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(
                stringResource(R.string.room_invite_label),
                color = MaterialTheme.colorScheme.secondary,
                style = MaterialTheme.typography.labelLarge
            )
            Text(
                formattedCode,
                color = MaterialTheme.colorScheme.primary,
                style = MaterialTheme.typography.titleMedium.copy(fontFamily = FontFamily.Monospace)
            )
            InviteQr(code)
            Text(
                stringResource(R.string.room_expiration),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                style = MaterialTheme.typography.bodyMedium
            )
        }
    }
    Button(
        onClick = {
            val send = Intent(Intent.ACTION_SEND)
                .setType("text/plain")
                .putExtra(Intent.EXTRA_TEXT, formattedCode)
            context.startActivity(Intent.createChooser(send, null))
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
        shape = RoundedCornerShape(14.dp)
    ) { Text(stringResource(R.string.share_room_code)) }
}

@Composable
private fun InviteQr(code: String) {
    val qr = remember(code) {
        val pixels = QRCodeWriter().encode(code, BarcodeFormat.QR_CODE, 222, 222)
        android.graphics.Bitmap.createBitmap(
            IntArray(pixels.width * pixels.height) { index ->
                if (pixels[index % pixels.width, index / pixels.width]) android.graphics.Color.BLACK
                else android.graphics.Color.WHITE
            }, pixels.width, pixels.height, android.graphics.Bitmap.Config.ARGB_8888
        ).asImageBitmap()
    }
    Image(qr, contentDescription = stringResource(R.string.invite_qr), modifier = Modifier.size(144.dp))
}
