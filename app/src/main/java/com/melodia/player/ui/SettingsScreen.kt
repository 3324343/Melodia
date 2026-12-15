package com.melodia.player.ui

import android.os.Build
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.melodia.player.PlayerViewModel
import com.melodia.player.data.AlbumColorMode
import com.melodia.player.data.NavLabels
import com.melodia.player.data.ThemeMode
import com.melodia.player.data.isFfmpegAvailable
import kotlin.math.roundToInt

private val ACCENTS = listOf(
    0xFF6750A4L, 0xFF3D5AFEL, 0xFF1E88E5L, 0xFF00897BL,
    0xFF43A047L, 0xFFFB8C00L, 0xFFE53935L, 0xFFD81B60L,
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(vm: PlayerViewModel, onOpenLibrarySettings: () -> Unit) {
    val t by vm.theme.collectAsStateWithLifecycle()
    val dynamicAvailable = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val usingDynamic = t.dynamicColor && dynamicAvailable

    LazyColumn(
        Modifier.fillMaxSize().statusBarsPadding(),
        contentPadding = PaddingValues(bottom = 24.dp)
    ) {
        item {
            Text(
                "Settings",
                style = MaterialTheme.typography.headlineLarge.copy(fontWeight = FontWeight.ExtraBold),
                modifier = Modifier.padding(start = 20.dp, top = 16.dp, end = 20.dp, bottom = 4.dp)
            )
        }

        // ---------------------------------------------------------------- Theme
        item {
            SectionTitle("Theme")
            ChoiceRow(listOf("Auto", "Light", "Dark"), t.mode.ordinal) { i ->
                vm.updateTheme { s -> s.copy(mode = ThemeMode.values()[i]) }
            }
            SwitchRow("Pure black in dark mode", "True-black backgrounds, easier on OLED screens", t.amoled) { v ->
                vm.updateTheme { s -> s.copy(amoled = v) }
            }
        }

        // ---------------------------------------------------------------- Colors
        item {
            SectionTitle("Colors")
            SwitchRow(
                "Material You",
                if (dynamicAvailable) "Colors follow your wallpaper" else "Requires Android 12 or newer",
                usingDynamic, enabled = dynamicAvailable
            ) { v -> vm.updateTheme { s -> s.copy(dynamicColor = v) } }

            if (!usingDynamic) {
                Text(
                    "Accent color", style = MaterialTheme.typography.bodyLarge,
                    modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 8.dp)
                )
                FlowRow(
                    Modifier.padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    ACCENTS.forEach { c ->
                        AccentDot(Color(c), selected = t.accentSeed == c.toInt()) {
                            vm.updateTheme { s -> s.copy(accentSeed = c.toInt()) }
                        }
                    }
                }
            }

            Text(
                "Album art colors", style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 16.dp, bottom = 4.dp)
            )
            ChoiceRow(listOf("Off", "Now Playing", "Whole app"), t.albumColors.ordinal) { i ->
                vm.updateTheme { s -> s.copy(albumColors = AlbumColorMode.values()[i]) }
            }
            Text(
                "Pulls the dominant color from the current song's artwork and themes the player with it.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // ---------------------------------------------------------------- Shape
        item {
            SectionTitle("Shape")
            // Local state while dragging so the whole app doesn't re-theme on every pixel.
            var radius by remember(t.cornerRadius) { mutableFloatStateOf(t.cornerRadius.toFloat()) }
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Corner radius", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text("${radius.roundToInt()} dp", style = MaterialTheme.typography.labelLarge)
            }
            Slider(
                value = radius,
                onValueChange = { radius = it },
                onValueChangeFinished = { vm.updateTheme { s -> s.copy(cornerRadius = radius.roundToInt()) } },
                valueRange = 0f..40f,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            val k = radius / 28f
            Row(
                Modifier.padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    Modifier.size(64.dp).clip(RoundedCornerShape((22 * k).dp))
                        .background(MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) { Icon(Icons.Rounded.MusicNote, null, tint = MaterialTheme.colorScheme.onPrimaryContainer) }
                Box(
                    Modifier.height(48.dp).weight(1f).clip(RoundedCornerShape((30 * k).dp))
                        .background(MaterialTheme.colorScheme.secondaryContainer),
                    contentAlignment = Alignment.Center
                ) { Text("Preview", color = MaterialTheme.colorScheme.onSecondaryContainer) }
            }
        }

        // ---------------------------------------------------------------- Navigation bar
        item {
            SectionTitle("Navigation bar")
            Text(
                "Labels", style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp)
            )
            ChoiceRow(listOf("Always", "Selected", "Hidden"), t.navLabels.ordinal) { i ->
                vm.updateTheme { s -> s.copy(navLabels = NavLabels.values()[i]) }
            }
            SwitchRow("Floating bar", "A rounded bar that floats above the content", t.floatingNav) { v ->
                vm.updateTheme { s -> s.copy(floatingNav = v) }
            }
        }

        // ---------------------------------------------------------------- Motion
        item {
            SectionTitle("Motion")
            SwitchRow(
                "Smooth animations",
                "Page transitions, press effects and animated controls. Turn off to reduce motion.",
                t.animations
            ) { v -> vm.updateTheme { s -> s.copy(animations = v) } }
        }

        // ---------------------------------------------------------------- Playback
        item {
            val pb by vm.playbackSettings.collectAsStateWithLifecycle()
            var cross by remember(pb.crossfadeSec) { mutableFloatStateOf(pb.crossfadeSec.toFloat()) }
            SectionTitle("Playback")
            Row(Modifier.padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                Text("Crossfade", Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge)
                Text(
                    if (cross.roundToInt() == 0) "Off" else "${cross.roundToInt()} s",
                    style = MaterialTheme.typography.labelLarge
                )
            }
            Slider(
                value = cross,
                onValueChange = { cross = it },
                onValueChangeFinished = { vm.updatePlayback { s -> s.copy(crossfadeSec = cross.roundToInt()) } },
                valueRange = 0f..12f, steps = 11,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Text(
                "Playback is always gapless. With crossfade on, the end of a song blends into the start of the next. " +
                    "Skipping with the buttons is never delayed. Not used while casting.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            SwitchRow("Keep albums gapless", "No crossfade between tracks of the same album", pb.keepAlbumsGapless) { v ->
                vm.updatePlayback { s -> s.copy(keepAlbumsGapless = v) }
            }
            SwitchRow(
                "Resume where you left off",
                "Restores your queue, position, shuffle and repeat, also from headset buttons",
                pb.restoreQueue
            ) { v -> vm.updatePlayback { s -> s.copy(restoreQueue = v) } }

            val ffmpeg = remember { isFfmpegAvailable() }
            Text(
                "FFmpeg decoders", style = MaterialTheme.typography.bodyLarge,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 12.dp)
            )
            Text(
                if (ffmpeg) "Included in this build."
                else "Not included in this build. Set melodia.ffmpeg=true in gradle.properties and rebuild.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, bottom = 4.dp)
            )
            ChoiceRow(listOf("Off", "Fallback", "Prefer"), pb.ffmpegMode) { i ->
                vm.updatePlayback { s -> s.copy(ffmpegMode = i) }
            }
            Text(
                "Fallback uses FFmpeg only for audio Android can't decode itself. Restart the app after changing.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
        }

        // ---------------------------------------------------------------- Library
        item {
            SectionTitle("Library")
            Row(
                Modifier.fillMaxWidth().clickable(onClick = onOpenLibrarySettings)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(Icons.Rounded.Folder, null, tint = MaterialTheme.colorScheme.primary)
                Column(Modifier.padding(start = 16.dp)) {
                    Text("Library settings", style = MaterialTheme.typography.bodyLarge)
                    Text(
                        "Folders to scan, formats and filters",
                        style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun ChoiceRow(options: List<String>, selected: Int, onSelect: (Int) -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp, vertical = 4.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        options.forEachIndexed { i, label ->
            FilterChip(selected = selected == i, onClick = { onSelect(i) }, label = { Text(label) })
        }
    }
}

@Composable
private fun SwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    enabled: Boolean = true,
    onChange: (Boolean) -> Unit,
) {
    Row(
        Modifier.fillMaxWidth().clickable(enabled = enabled) { onChange(!checked) }
            .padding(horizontal = 16.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(checked = checked, onCheckedChange = onChange, enabled = enabled)
    }
}

@Composable
private fun AccentDot(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        Modifier.size(44.dp)
            .then(
                if (selected) Modifier.border(3.dp, MaterialTheme.colorScheme.onSurface, CircleShape)
                else Modifier
            )
            .padding(if (selected) 4.dp else 0.dp)
            .clip(CircleShape).background(color).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (selected) Icon(Icons.Rounded.Check, "Selected", tint = Color.White)
    }
}
