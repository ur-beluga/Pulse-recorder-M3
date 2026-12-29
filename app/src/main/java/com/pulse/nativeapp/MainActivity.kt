package com.pulse.nativeapp

import android.Manifest
import android.content.Context
import android.content.Intent
import android.media.MediaPlayer
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import java.io.File
import kotlinx.coroutines.delay

private val accents = listOf(Color(0xFFB51E4D), Color(0xFF6750A4), Color(0xFF00696B), Color(0xFF8B5000))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            val prefs = remember { getSharedPreferences("pulse", MODE_PRIVATE) }
            var accent by remember { mutableIntStateOf(prefs.getInt("accent", 0)) }
            val scheme = if (isSystemInDarkTheme()) darkColorScheme(primary = accents[accent], onPrimary = Color.White)
                else lightColorScheme(primary = accents[accent])
            MaterialTheme(colorScheme = scheme) {
                Surface(Modifier.fillMaxSize()) {
                    PulseScreen {
                        accent = (accent + 1) % accents.size
                        prefs.edit().putInt("accent", accent).apply()
                    }
                }
            }
        }
    }
}

private fun time(ms: Long) = "%02d:%02d".format(ms / 60000, ms / 1000 % 60)

private fun share(context: Context, file: File) {
    val uri = FileProvider.getUriForFile(context, "com.pulse.nativeapp.files", file)
    val send = Intent(Intent.ACTION_SEND).setType("audio/mp4")
        .putExtra(Intent.EXTRA_STREAM, uri).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    context.startActivity(Intent.createChooser(send, "Share clip"))
}

@Composable
fun PulseScreen(nextColor: () -> Unit) {
    val context = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val clips = remember(version, Rec.active) {
        context.filesDir.listFiles { f -> f.extension == "m4a" && !(Rec.active && f == Rec.file) }
            .orEmpty().sortedByDescending { it.lastModified() }
    }
    var now by remember { mutableLongStateOf(0L) }
    var playing by remember { mutableStateOf<File?>(null) }
    val player = remember { MediaPlayer() }
    DisposableEffect(Unit) { onDispose { player.release() } }
    var renaming by remember { mutableStateOf<File?>(null) }
    var trimming by remember { mutableStateOf<File?>(null) }
    var deleting by remember { mutableStateOf<File?>(null) }

    LaunchedEffect(Rec.active) {
        while (Rec.active) {
            Rec.sample()
            now = Rec.elapsed()
            delay(60)
        }
        now = 0
    }

    fun stopPlaying() {
        player.reset()
        playing = null
    }
    fun play(file: File) {
        if (playing == file) return stopPlaying()
        stopPlaying()
        runCatching {
            player.setDataSource(file.path)
            player.prepare()
            player.setOnCompletionListener { playing = null }
            player.start()
            playing = file
        }
    }
    val askMic = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) Rec.start(context)
        else Toast.makeText(context, "Microphone permission is needed", Toast.LENGTH_LONG).show()
    }

    Column(Modifier.safeDrawingPadding().padding(16.dp)) {
        Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween, Alignment.CenterVertically) {
            Text("Pulse", style = MaterialTheme.typography.headlineMedium)
            TextButton(onClick = nextColor) { Text("Color") }
        }
        Text(time(now), Modifier.align(Alignment.CenterHorizontally), style = MaterialTheme.typography.displayLarge)
        val color = MaterialTheme.colorScheme.primary
        Canvas(Modifier.fillMaxWidth().height(90.dp)) {
            val step = size.width / 48
            for (i in 0 until 48) {
                val level = Rec.levels.getOrElse(Rec.levels.size - 48 + i) { 0f }
                val half = (level * size.height / 2).coerceAtLeast(3f)
                val x = step * i + step / 2
                drawLine(color, Offset(x, center.y - half), Offset(x, center.y + half), step * 0.55f, StrokeCap.Round)
            }
        }
        Row(Modifier.fillMaxWidth().padding(vertical = 12.dp), Arrangement.Center) {
            if (!Rec.active) {
                Button(onClick = { stopPlaying(); askMic.launch(Manifest.permission.RECORD_AUDIO) }) { Text("Record") }
            } else {
                OutlinedButton(onClick = { Rec.togglePause() }) { Text(if (Rec.paused) "Resume" else "Pause") }
                Spacer(Modifier.width(12.dp))
                Button(onClick = { Rec.stop(context); version++ }) { Text("Stop") }
            }
        }
        LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            items(clips, key = { it.name }) { file ->
                Card(Modifier.fillMaxWidth().clickable(enabled = !Rec.active) { play(file) }) {
                    Column(Modifier.padding(12.dp)) {
                        Text(file.nameWithoutExtension, style = MaterialTheme.typography.titleMedium)
                        Text((if (playing == file) "Playing • " else "") + time(remember(file) { durationMs(file) }))
                        if (!Rec.active) Row {
                            TextButton(onClick = { stopPlaying(); trimming = file }) { Text("Trim") }
                            TextButton(onClick = { stopPlaying(); renaming = file }) { Text("Rename") }
                            TextButton(onClick = { share(context, file) }) { Text("Share") }
                            TextButton(onClick = { stopPlaying(); deleting = file }) { Text("Delete") }
                        }
                    }
                }
            }
        }
    }

    deleting?.let { file ->
        AlertDialog(
            onDismissRequest = { deleting = null },
            title = { Text("Delete this clip?") },
            confirmButton = { TextButton(onClick = { file.delete(); version++; deleting = null }) { Text("Delete") } },
            dismissButton = { TextButton(onClick = { deleting = null }) { Text("Cancel") } })
    }
    renaming?.let { file ->
        var name by remember(file) { mutableStateOf(file.nameWithoutExtension) }
        AlertDialog(
            onDismissRequest = { renaming = null },
            title = { Text("Rename clip") },
            text = { OutlinedTextField(name, { name = it }, singleLine = true) },
            confirmButton = {
                TextButton(onClick = {
                    val target = File(file.parentFile, name.trim().replace("/", "_") + ".m4a")
                    if (name.isNotBlank() && !target.exists() && file.renameTo(target)) {
                        version++
                        renaming = null
                    } else Toast.makeText(context, "Choose a different name", Toast.LENGTH_SHORT).show()
                }) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { renaming = null }) { Text("Cancel") } })
    }
    trimming?.let { file ->
        val total = remember(file) { durationMs(file).toFloat().coerceAtLeast(1f) }
        var range by remember(file) { mutableStateOf(0f..total) }
        AlertDialog(
            onDismissRequest = { trimming = null },
            title = { Text("Trim clip") },
            text = {
                Column {
                    Text("Keep ${time(range.start.toLong())} to ${time(range.endInclusive.toLong())}")
                    RangeSlider(range, { range = it }, valueRange = 0f..total)
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    if (trim(file, range.start.toLong(), range.endInclusive.toLong())) version++
                    else Toast.makeText(context, "Trim failed", Toast.LENGTH_LONG).show()
                    trimming = null
                }) { Text("Save copy") }
            },
            dismissButton = { TextButton(onClick = { trimming = null }) { Text("Cancel") } })
    }
}
