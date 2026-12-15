package com.melodia.player.ui

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melodia.player.playback.SleepTimer
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SleepTimerSheet(onDismiss: () -> Unit) {
    val st by SleepTimer.state.collectAsStateWithLifecycle()
    val remaining by produceState(SleepTimer.remainingMs(), st) {
        while (true) { value = SleepTimer.remainingMs(); delay(500) }
    }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(Modifier.padding(horizontal = 24.dp).padding(bottom = 32.dp)) {
            Text("Sleep timer", style = MaterialTheme.typography.titleLarge)
            Text(
                when {
                    st.endOfTrack -> "Music will stop when this track ends."
                    st.endAtMs > 0 -> "Music will fade out and stop in ${formatTime(remaining)}."
                    else -> "Fade out and pause the music automatically."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp, bottom = 16.dp)
            )
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf(5, 10, 15, 30, 45, 60, 90).forEach { m ->
                    FilterChip(
                        selected = false,
                        onClick = { SleepTimer.start(m); onDismiss() },
                        label = { Text("$m min") }
                    )
                }
                FilterChip(
                    selected = st.endOfTrack,
                    onClick = { SleepTimer.endOfTrack(); onDismiss() },
                    label = { Text("End of track") }
                )
            }
            if (st.active) {
                Row(Modifier.padding(top = 20.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (st.endAtMs > 0) {
                        FilledTonalButton(onClick = { SleepTimer.extend(10) }) { Text("+10 min") }
                    }
                    OutlinedButton(onClick = { SleepTimer.cancel(); onDismiss() }) { Text("Cancel timer") }
                }
            }
        }
    }
}
