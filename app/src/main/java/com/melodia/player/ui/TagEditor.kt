package com.melodia.player.ui

import android.app.Activity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melodia.player.PlayerViewModel
import com.melodia.player.TagEditorState
import com.melodia.player.data.TAG_FIELDS

/** Full-screen tag editor (TagLib: MP3, FLAC, M4A, Ogg, Opus, WAV). */
@Composable
fun TagEditorDialog(vm: PlayerViewModel, state: TagEditorState) {
    // Android asks the user once before an app may change a file it doesn't own.
    val writeRequest by vm.tagWriteRequest.collectAsStateWithLifecycle()
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { r ->
        vm.onTagWriteResult(r.resultCode == Activity.RESULT_OK)
    }
    LaunchedEffect(writeRequest) {
        writeRequest?.let { sender ->
            vm.tagWriteRequest.value = null
            launcher.launch(IntentSenderRequest.Builder(sender).build())
        }
    }

    val originalText = remember(state.original) {
        TAG_FIELDS.associate { (key, _) -> key to state.original[key].orEmpty().joinToString("; ") }
    }
    val fields = remember(state.original) { mutableStateMapOf<String, String>().apply { putAll(originalText) } }
    val changed = TAG_FIELDS.any { (key, _) -> fields[key].orEmpty() != originalText[key].orEmpty() }
    val busy = state.loading || state.saving
    val song = state.song

    Dialog(
        onDismissRequest = { if (!state.saving) vm.closeTagEditor() },
        properties = DialogProperties(usePlatformDefaultWidth = false)
    ) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
            Column(Modifier.fillMaxSize().systemBarsPadding().imePadding()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { vm.closeTagEditor() }, enabled = !state.saving) {
                        Icon(Icons.Rounded.Close, "Close")
                    }
                    Text("Edit tags", Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                    Button(
                        onClick = {
                            vm.saveTags(
                                TAG_FIELDS.mapNotNull { (key, _) ->
                                    val v = fields[key].orEmpty()
                                    if (v != originalText[key].orEmpty()) key to v else null
                                }.toMap()
                            )
                        },
                        enabled = changed && !busy && state.supported,
                        modifier = Modifier.padding(end = 12.dp)
                    ) { Text("Save") }
                }
                if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())

                Column(
                    Modifier.weight(1f).verticalScroll(rememberScrollState())
                        .padding(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Art(song, Modifier.size(72.dp))
                        Column(Modifier.padding(start = 14.dp)) {
                            Text(song.fileName, maxLines = 2, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                song.format + " \u2022 " + formatTime(song.durationMs),
                                style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Text(
                                song.folder.ifBlank { "/" }, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    state.error?.let {
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (state.supported && !state.loading) {
                        TAG_FIELDS.forEach { (key, label) ->
                            val multiLine = key == "LYRICS" || key == "COMMENT"
                            OutlinedTextField(
                                value = fields[key].orEmpty(),
                                onValueChange = { fields[key] = it },
                                label = { Text(label) },
                                enabled = !busy,
                                singleLine = !multiLine,
                                minLines = if (key == "LYRICS") 5 else 1,
                                modifier = Modifier.fillMaxWidth()
                            )
                        }
                        Text(
                            "Changes are written into the file itself. Fields left blank are removed. " +
                                "Android will ask for permission the first time.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}
