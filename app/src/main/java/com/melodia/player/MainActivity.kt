package com.melodia.player

import android.Manifest
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.widget.Toast
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import java.io.File
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.appcompat.app.AppCompatActivity // AppCompat theme is required by MediaRouteButton
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melodia.player.ui.MelodiaApp
import com.melodia.player.ui.MelodiaTheme

class MainActivity : AppCompatActivity() {
    private val vm: PlayerViewModel by viewModels()

    private val audioPermission
        get() = if (Build.VERSION.SDK_INT >= 33) Manifest.permission.READ_MEDIA_AUDIO
        else Manifest.permission.READ_EXTERNAL_STORAGE

    private fun hasAudioPermission() =
        ContextCompat.checkSelfPermission(this, audioPermission) == PackageManager.PERMISSION_GRANTED

    private fun crashFile() = File(filesDir, MelodiaApplication.CRASH_FILE)
    private fun readCrash(): String? =
        runCatching { crashFile().takeIf { it.exists() }?.readText() }.getOrNull()
    private fun clearCrash() { runCatching { crashFile().delete() } }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val theme by vm.theme.collectAsStateWithLifecycle()
            val artSeed by vm.artSeed.collectAsStateWithLifecycle()
            MelodiaTheme(theme, artSeed) {
                val perms = remember {
                    buildList {
                        add(audioPermission)
                        if (Build.VERSION.SDK_INT >= 33) add(Manifest.permission.POST_NOTIFICATIONS)
                    }.toTypedArray()
                }
                var granted by remember { mutableStateOf(hasAudioPermission()) }
                val permLauncher = rememberLauncherForActivityResult(
                    ActivityResultContracts.RequestMultiplePermissions()
                ) {
                    granted = hasAudioPermission()
                    if (granted) vm.refresh()
                }
                val folderPicker = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocumentTree()
                ) { it?.let(vm::setLyricsFolder) }
                val lrcPicker = rememberLauncherForActivityResult(
                    ActivityResultContracts.OpenDocument()
                ) { it?.let(vm::importLyrics) }

                var crash by remember { mutableStateOf(readCrash()) }
                crash?.let { report ->
                    CrashDialog(
                        report,
                        onCopy = {
                            (getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager)
                                .setPrimaryClip(ClipData.newPlainText("Melodia crash", report))
                            Toast.makeText(this@MainActivity, "Copied", Toast.LENGTH_SHORT).show()
                        },
                        onDismiss = { clearCrash(); crash = null }
                    )
                }

                LaunchedEffect(Unit) { if (granted) vm.refresh() else permLauncher.launch(perms) }

                MelodiaApp(
                    vm = vm,
                    granted = granted,
                    onRequestPermission = { permLauncher.launch(perms) },
                    onPickFolder = { folderPicker.launch(null) },
                    onImportLrc = { lrcPicker.launch(arrayOf("*/*")) },
                )
            }
        }
    }
}

@Composable
private fun CrashDialog(report: String, onCopy: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Melodia crashed last time") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    report.take(4000),
                    style = MaterialTheme.typography.bodySmall,
                    fontFamily = FontFamily.Monospace
                )
            }
        },
        confirmButton = { TextButton(onClick = onCopy) { Text("Copy") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Dismiss") } }
    )
}
