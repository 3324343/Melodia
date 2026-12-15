package com.melodia.player.ui

import android.app.Activity
import android.content.Intent
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melodia.player.PlayerViewModel
import com.melodia.player.data.ExportFormat
import com.melodia.player.data.PendingImport
import com.melodia.player.data.StatsRange
import java.time.LocalDate

private fun fileName(format: ExportFormat, range: StatsRange): String {
    val date = LocalDate.now().toString()
    return when (format) {
        ExportFormat.HISTORY_JSON -> "melodia-history-$date.json"
        ExportFormat.HISTORY_CSV -> "melodia-history-$date.csv"
        ExportFormat.SUMMARY_JSON -> "melodia-stats-${range.name.lowercase()}-$date.json"
    }
}

/** Export / import of listening history and habit statistics through the system file picker. */
@Composable
fun BackupCard(vm: PlayerViewModel) {
    val ctx = LocalContext.current
    val range by vm.statsRange.collectAsStateWithLifecycle()
    val pending by vm.pendingImport.collectAsStateWithLifecycle()
    var chooseExport by remember { mutableStateOf(false) }
    var exportFormat by remember { mutableStateOf<ExportFormat?>(null) }

    val exportLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data
        val format = exportFormat
        if (r.resultCode == Activity.RESULT_OK && uri != null && format != null) vm.exportHistory(uri, format)
        exportFormat = null
    }
    val importLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { r ->
        val uri = r.data?.data
        if (r.resultCode == Activity.RESULT_OK && uri != null) vm.prepareImport(uri)
    }
    LaunchedEffect(Unit) {
        vm.messages.collect { Toast.makeText(ctx, it, Toast.LENGTH_LONG).show() }
    }

    fun startExport(format: ExportFormat) {
        chooseExport = false
        exportFormat = format
        exportLauncher.launch(
            Intent(Intent.ACTION_CREATE_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = format.mime
                putExtra(Intent.EXTRA_TITLE, fileName(format, range))
            }
        )
    }

    fun startImport() {
        importLauncher.launch(
            Intent(Intent.ACTION_OPEN_DOCUMENT).apply {
                addCategory(Intent.CATEGORY_OPENABLE)
                type = "*/*"
                putExtra(
                    Intent.EXTRA_MIME_TYPES,
                    arrayOf(
                        "application/json", "text/csv", "text/comma-separated-values",
                        "application/vnd.ms-excel", "text/plain", "application/octet-stream"
                    )
                )
            }
        )
    }

    Surface(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth(),
        shape = MaterialTheme.shapes.extraLarge, color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(Modifier.padding(16.dp)) {
            Text("Backup & transfer", style = MaterialTheme.typography.titleMedium)
            Text(
                "Save your listening history and habit stats to a file, or load a backup to move to a new phone.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = { chooseExport = true }) {
                    Icon(Icons.Rounded.FileUpload, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Export")
                }
                FilledTonalButton(onClick = { startImport() }) {
                    Icon(Icons.Rounded.FileDownload, null, Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Import")
                }
            }
        }
    }

    if (chooseExport) {
        AlertDialog(
            onDismissRequest = { chooseExport = false },
            title = { Text("Export") },
            text = {
                Column {
                    ExportOption(
                        "Full backup (JSON)", "Every listen. Can be imported again.",
                    ) { startExport(ExportFormat.HISTORY_JSON) }
                    ExportOption(
                        "Spreadsheet (CSV)", "Open in Excel or Google Sheets. Can be imported again.",
                    ) { startExport(ExportFormat.HISTORY_CSV) }
                    ExportOption(
                        "Stats summary (JSON)", "Habits, charts and top lists for \"${range.label}\" as a report.",
                    ) { startExport(ExportFormat.SUMMARY_JSON) }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { chooseExport = false }) { Text("Cancel") } }
        )
    }

    pending?.let { p ->
        ImportDialog(
            p,
            onMerge = { vm.confirmImport(replace = false) },
            onReplace = { vm.confirmImport(replace = true) },
            onCancel = { vm.cancelImport() }
        )
    }
}

@Composable
private fun ExportOption(title: String, subtitle: String, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 10.dp)
    ) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

@Composable
private fun ImportDialog(p: PendingImport, onMerge: () -> Unit, onReplace: () -> Unit, onCancel: () -> Unit) {
    val total = p.records.size
    val already = total - p.newCount
    AlertDialog(
        onDismissRequest = onCancel,
        title = { Text("Import listening history") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("This file contains $total listens: ${p.newCount} new and $already already in your history.")
                if (p.skippedRows > 0) {
                    Text(
                        "${p.skippedRows} unreadable rows were skipped.",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "Merge keeps your current history and adds the new listens. " +
                        "Replace deletes your current history first.",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        },
        confirmButton = {
            Row(horizontalArrangement = Arrangement.spacedBy(4.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = onCancel) { Text("Cancel") }
                TextButton(
                    onClick = onReplace,
                    colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Replace") }
                Button(onClick = onMerge, enabled = p.newCount > 0) { Text("Merge") }
            }
        }
    )
}
