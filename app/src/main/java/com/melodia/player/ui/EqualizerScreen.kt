package com.melodia.player.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Save
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melodia.player.audio.EqualizerManager
import kotlin.math.roundToInt

@Composable
fun EqualizerScreen() {
    val s by EqualizerManager.state.collectAsStateWithLifecycle()
    var saving by remember { mutableStateOf(false) }

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(20.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Equalizer", Modifier.weight(1f),
                    style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.ExtraBold)
                )
                Switch(checked = s.enabled, onCheckedChange = EqualizerManager::setEnabled)
            }
            Text(
                "Applies to playback on this device. Cast devices play the untouched audio.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }

        if (!s.ready) {
            item {
                Text(
                    "Start playing a song once to initialise the equalizer.",
                    modifier = Modifier.padding(vertical = 24.dp)
                )
            }
            return@LazyColumn
        }

        item {
            Text("Presets", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 12.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(EqualizerManager.presets.keys.toList()) { name ->
                    FilterChip(
                        selected = s.preset == name,
                        onClick = { EqualizerManager.applyPreset(name) },
                        label = { Text(name) }, enabled = s.enabled
                    )
                }
                items(s.custom.keys.toList()) { name ->
                    FilterChip(
                        selected = s.preset == name,
                        onClick = { EqualizerManager.applyPreset(name) },
                        label = { Text(name) }, enabled = s.enabled
                    )
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (s.preset == "Custom") "Custom curve" else "Preset: ${s.preset}",
                    Modifier.weight(1f), style = MaterialTheme.typography.labelLarge
                )
                if (s.preset in s.custom) {
                    TextButton(onClick = { EqualizerManager.deleteCustom(s.preset) }) { Text("Delete") }
                }
                TextButton(onClick = { saving = true }) {
                    Icon(Icons.Rounded.Save, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp)); Text("Save preset")
                }
            }
        }

        item { Text("Fine-tune", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 8.dp)) }
        items(s.freqsHz.indices.toList()) { i ->
            Column {
                Row {
                    Text(freqLabel(s.freqsHz[i]), Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
                    Text("%+.1f dB".format(s.levels.getOrElse(i) { 0 } / 100f), style = MaterialTheme.typography.labelLarge)
                }
                Slider(
                    value = s.levels.getOrElse(i) { 0 }.toFloat(),
                    onValueChange = { EqualizerManager.setBand(i, it.roundToInt()) },
                    valueRange = s.minMb.toFloat()..s.maxMb.toFloat(),
                    enabled = s.enabled
                )
            }
        }

        item {
            Text("Effects", style = MaterialTheme.typography.titleMedium, modifier = Modifier.padding(top = 16.dp))
            EffectSlider("Pre-amp", "+%.1f dB".format(s.preampMb / 100f), s.preampMb.toFloat(), 0f..1500f, s.enabled) {
                EqualizerManager.setPreamp(it.roundToInt())
            }
            EffectSlider("Bass boost", "${s.bass / 10}%", s.bass.toFloat(), 0f..1000f, s.enabled) {
                EqualizerManager.setBass(it.roundToInt())
            }
            EffectSlider("Virtualizer", "${s.virtualizer / 10}%", s.virtualizer.toFloat(), 0f..1000f, s.enabled) {
                EqualizerManager.setVirtualizer(it.roundToInt())
            }
        }
    }

    if (saving) {
        var name by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { saving = false },
            title = { Text("Save preset") },
            text = {
                OutlinedTextField(name, { name = it }, singleLine = true, label = { Text("Preset name") })
            },
            confirmButton = {
                TextButton(onClick = { EqualizerManager.saveCustom(name); saving = false }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { saving = false }) { Text("Cancel") } }
        )
    }
}

@Composable
private fun EffectSlider(
    label: String, value: String, v: Float, range: ClosedFloatingPointRange<Float>,
    enabled: Boolean, onChange: (Float) -> Unit,
) {
    Column {
        Row {
            Text(label, Modifier.weight(1f), style = MaterialTheme.typography.labelLarge)
            Text(value, style = MaterialTheme.typography.labelLarge)
        }
        Slider(value = v, onValueChange = onChange, valueRange = range, enabled = enabled)
    }
}

private fun freqLabel(hz: Int) =
    if (hz >= 1000) "%.1f kHz".format(hz / 1000f).replace(".0 ", " ") else "$hz Hz"
