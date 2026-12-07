package com.example.manhunt

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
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
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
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
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
internal fun GameRoomsScreen(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val playerToken = rememberSaveable { UUID.randomUUID().toString() }
    var roomCode by rememberSaveable { mutableStateOf<String?>(null) }
    var showJoin by rememberSaveable { mutableStateOf(false) }
    var enteredCode by rememberSaveable { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<Int?>(null) }
    val code = roomCode

    fun openRoom(request: suspend () -> String) {
        if (busy) return
        busy = true
        error = null
        scope.launch {
            try {
                roomCode = request()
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

    BackHandler(enabled = code != null) { roomCode = null }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 32.dp),
        horizontalAlignment = Alignment.Start,
        verticalArrangement = Arrangement.spacedBy(14.dp, Alignment.CenterVertically)
    ) {
        if (code == null) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.displayMedium,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                stringResource(R.string.rooms_home_description),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            TerrainIllustration(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 10.dp)
                    .height(238.dp)
            )
            Button(
                onClick = { openRoom { GameRooms.create(playerToken) } },
                enabled = GameRooms.isConfigured && !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 60.dp),
                shape = RoundedCornerShape(14.dp)
            ) {
                Text(stringResource(if (busy && !showJoin) R.string.creating_room else R.string.create_room))
            }
            OutlinedButton(
                onClick = {
                    error = null
                    showJoin = true
                },
                enabled = GameRooms.isConfigured && !busy,
                modifier = Modifier.fillMaxWidth().heightIn(min = 56.dp),
                shape = RoundedCornerShape(14.dp)
            ) { Text(stringResource(R.string.join_room)) }
            val message = if (GameRooms.isConfigured) error else R.string.supabase_missing_key
            if (!showJoin && message != null) {
                Text(stringResource(message), color = MaterialTheme.colorScheme.error)
            }
        } else {
            val formattedCode = code.chunked(4).joinToString("-")
            Text(
                stringResource(R.string.room_heading),
                style = MaterialTheme.typography.headlineLarge,
                modifier = Modifier.semantics { heading() }
            )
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
            TextButton(
                onClick = { roomCode = null },
                modifier = Modifier.align(Alignment.CenterHorizontally)
            ) { Text(stringResource(R.string.back_home)) }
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
            },
            confirmButton = {
                TextButton(
                    onClick = { openRoom { GameRooms.join(normalized, playerToken) } },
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
}
