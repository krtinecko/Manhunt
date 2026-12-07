package com.example.manhunt

import android.content.Intent
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
        verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically)
    ) {
        if (code == null) {
            Text(
                stringResource(R.string.app_name),
                style = MaterialTheme.typography.displayMedium
            )
            Text(
                stringResource(R.string.rooms_home_description),
                style = MaterialTheme.typography.bodyLarge
            )
            Button(
                onClick = { openRoom { GameRooms.create(playerToken) } },
                enabled = GameRooms.isConfigured && !busy,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(if (busy && !showJoin) R.string.creating_room else R.string.create_room))
            }
            OutlinedButton(
                onClick = {
                    error = null
                    showJoin = true
                },
                enabled = GameRooms.isConfigured && !busy,
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.join_room)) }
            val message = if (GameRooms.isConfigured) error else R.string.supabase_missing_key
            if (!showJoin && message != null) {
                Text(stringResource(message), color = MaterialTheme.colorScheme.error)
            }
        } else {
            val formattedCode = code.chunked(4).joinToString("-")
            Text(
                stringResource(R.string.room_heading),
                style = MaterialTheme.typography.headlineLarge
            )
            Text(stringResource(R.string.room_invite_label))
            Text(
                formattedCode,
                style = MaterialTheme.typography.titleLarge.copy(fontFamily = FontFamily.Monospace)
            )
            Text(stringResource(R.string.room_expiration))
            Button(
                onClick = {
                    val send = Intent(Intent.ACTION_SEND)
                        .setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, formattedCode)
                    context.startActivity(Intent.createChooser(send, null))
                },
                modifier = Modifier.fillMaxWidth()
            ) { Text(stringResource(R.string.share_room_code)) }
            TextButton(onClick = { roomCode = null }) { Text(stringResource(R.string.back_home)) }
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
                    Text(stringResource(android.R.string.cancel))
                }
            }
        )
    }
}
