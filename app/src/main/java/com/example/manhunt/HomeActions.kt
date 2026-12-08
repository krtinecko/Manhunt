package com.example.manhunt

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.launch

@Composable
internal fun HomeAction(label: Int, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val rules = label == R.string.rules_title
    val accent = if (rules) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.secondary
    Surface(
        onClick = onClick,
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(
            Modifier.heightIn(min = 70.dp).padding(horizontal = 12.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            Canvas(Modifier.size(21.dp)) {
                val stroke = 1.6.dp.toPx()
                drawRoundRect(
                    color = accent, topLeft = Offset(stroke, stroke),
                    size = Size(size.width - 2 * stroke, size.height - (if (rules) 2 else 4) * stroke),
                    cornerRadius = CornerRadius(2.dp.toPx()), style = Stroke(stroke)
                )
                if (rules) {
                    drawLine(accent, Offset(size.width / 2, stroke),
                        Offset(size.width / 2, size.height - stroke), stroke, StrokeCap.Round)
                } else {
                    drawLine(accent, Offset(size.width * .32f, size.height * .75f),
                        Offset(size.width * .22f, size.height - stroke), stroke, StrokeCap.Round)
                    drawLine(accent, Offset(size.width * .27f, size.height * .40f),
                        Offset(size.width * .73f, size.height * .40f), stroke, StrokeCap.Round)
                }
            }
            Text(stringResource(label), style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
internal fun FeedbackDialog(onClose: () -> Unit) {
    val scope = rememberCoroutineScope()
    var draft by rememberSaveable { mutableStateOf("") }
    var submissionId by rememberSaveable { mutableStateOf(UUID.randomUUID().toString()) }
    var sending by remember { mutableStateOf(false) }
    var failed by remember { mutableStateOf(false) }
    var sent by rememberSaveable { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!sending) onClose() },
        title = { Text(stringResource(R.string.feedback_title)) },
        text = {
            if (sent) {
                Text(stringResource(R.string.feedback_sent))
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(stringResource(R.string.feedback_description))
                    OutlinedTextField(
                        value = draft,
                        onValueChange = {
                            val next = it.take(1000)
                            if (next != draft) {
                                draft = next
                                submissionId = UUID.randomUUID().toString()
                                failed = false
                            }
                        },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !sending,
                        minLines = 4,
                        maxLines = 6,
                        label = { Text(stringResource(R.string.feedback_message)) },
                        supportingText = { Text(stringResource(R.string.feedback_length, draft.length)) }
                    )
                    if (failed || !GameRooms.isConfigured) {
                        Text(
                            stringResource(if (failed) R.string.feedback_failed else R.string.supabase_missing_key),
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                enabled = sent || (!sending && draft.isNotBlank() && GameRooms.isConfigured),
                onClick = {
                    if (sent) {
                        onClose()
                    } else if (!sending) {
                        sending = true
                        failed = false
                        scope.launch {
                            try {
                                GameRooms.sendFeedback(submissionId, draft.trim())
                                sent = true
                            } catch (_: IOException) {
                                failed = true
                            } finally {
                                sending = false
                            }
                        }
                    }
                }
            ) {
                val label = when {
                    sent -> R.string.close_dialog
                    sending -> R.string.feedback_sending
                    else -> R.string.send_feedback
                }
                Text(stringResource(label))
            }
        },
        dismissButton = {
            if (!sent) {
                TextButton(onClick = onClose, enabled = !sending) { Text(stringResource(R.string.cancel_join)) }
            }
        }
    )
}
