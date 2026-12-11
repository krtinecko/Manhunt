package com.example.manhunt

import android.os.SystemClock
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

internal data class RoundCountdown(val label: Int, val seconds: Long)

internal fun formatRoundTime(seconds: Long): String {
    val minutes = (seconds / 60).toString().padStart(2, '0')
    val remainder = (seconds % 60).toString().padStart(2, '0')
    return "$minutes:$remainder"
}

@Composable
internal fun roundCountdown(game: RoundState?): RoundCountdown? {
    val start = game?.huntStartsAt
    val reveal = game?.revealEndsAt
    val next = game?.nextRevealAt
    val countdown by produceState<RoundCountdown?>(null, start, reveal, next) {
        while (true) {
            val now = SystemClock.elapsedRealtime()
            val (label, deadline) = when {
                start != null && start > now -> R.string.countdown_hunt to start
                reveal != null && reveal > now -> R.string.countdown_hiding to reveal
                next != null -> R.string.countdown_next to next
                else -> {
                    value = null
                    break
                }
            }
            val remaining = (deadline - now).coerceAtLeast(0)
            value = RoundCountdown(label, (remaining + 999) / 1000)
            if (remaining == 0L) break
            delay((remaining - 1) % 1000 + 1)
        }
    }
    return countdown
}

@Composable
internal fun RoundHeader(hunter: Boolean, countdown: RoundCountdown?) {
    val accent = if (hunter) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.secondary
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Column(Modifier.padding(horizontal = 18.dp, vertical = 12.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                stringResource(if (hunter) R.string.hunter_heading else R.string.runner_heading),
                style = MaterialTheme.typography.titleLarge,
                color = accent,
                modifier = Modifier.semantics { heading() }
            )
            Text(
                stringResource(if (hunter) R.string.hunter_goal else R.string.runner_goal),
                style = MaterialTheme.typography.bodyMedium,
                color = accent
            )
            if (countdown != null) {
                Text(stringResource(countdown.label), style = MaterialTheme.typography.labelLarge)
                Text(
                    formatRoundTime(countdown.seconds),
                    fontFamily = FontFamily.Monospace,
                    style = MaterialTheme.typography.headlineSmall
                )
            }
        }
    }
}
