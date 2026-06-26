package com.ytdl.android.ui

import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.ytdl.android.download.DownloadEngine
import com.ytdl.android.download.DownloadMode
import com.ytdl.android.download.DownloadState
import com.ytdl.android.download.VideoMeta
import kotlinx.coroutines.launch

class DownloadViewModel : ViewModel() {
    private var _engine: DownloadEngine? = null

    fun getEngine(context: Context): DownloadEngine {
        if (_engine == null) {
            _engine = DownloadEngine(context.applicationContext)
        }
        return _engine!!
    }

    override fun onCleared() {
        _engine?.cancelDownload()
        super.onCleared()
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun MainScreen(viewModel: DownloadViewModel = androidx.lifecycle.viewmodel.compose.viewModel()) {
    val context = LocalContext.current
    val engine = remember { viewModel.getEngine(context) }
    val state by engine.state.collectAsState()

    var urlInput by remember { mutableStateOf("") }
    var selectedQuality by remember { mutableIntStateOf(720) }
    var downloadMode by remember { mutableStateOf(DownloadMode.VIDEO_WITH_AUDIO) }
    var outputFolder by remember { mutableStateOf<String?>(null) }

    // Clipboard check
    LaunchedEffect(Unit) {
        val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
        val clip = clipboard?.primaryClip?.getItemAt(0)?.text?.toString() ?: return@LaunchedEffect
        if (clip.contains("youtube.com") || clip.contains("youtu.be")) {
            urlInput = clip.trim()
        }
    }

    // Share intent
    val sharedText = (context as? MainActivity)?.sharedText
    LaunchedEffect(sharedText) {
        if (sharedText != null && (sharedText.contains("youtube.com") || sharedText.contains("youtu.be"))) {
            urlInput = sharedText.trim()
        }
    }

    // Folder picker
    val folderPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri: Uri? ->
        uri?.let {
            // Persist permission
            val flags = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            context.contentResolver.takePersistableUriPermission(it, flags)
            // Convert tree URI to a usable path — we'll store the URI and use it via SAF
            outputFolder = it.toString()
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("YTDL") },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.primaryContainer,
                    titleContentColor = MaterialTheme.colorScheme.onPrimaryContainer
                )
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.fillMaxSize().padding(padding).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Status card
            when (val s = state) {
                is DownloadState.Initializing -> {
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
                            Text(s.step, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    }
                }
                is DownloadState.FetchingInfo -> {
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            CircularProgressIndicator(modifier = Modifier.size(24.dp))
                            Text("Fetching video info...")
                        }
                    }
                }
                is DownloadState.Downloading -> {
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Downloading...", style = MaterialTheme.typography.titleMedium)
                            Spacer(Modifier.height(8.dp))
                            LinearProgressIndicator(progress = { s.progress }, modifier = Modifier.fillMaxWidth())
                            Spacer(Modifier.height(4.dp))
                            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                Text("${(s.progress * 100).toInt()}%", style = MaterialTheme.typography.bodySmall)
                                Text("ETA: ${s.eta}", style = MaterialTheme.typography.bodySmall)
                            }
                            Spacer(Modifier.height(8.dp))
                            OutlinedButton(onClick = { engine.cancelDownload() }, modifier = Modifier.align(Alignment.End)) {
                                Text("Cancel")
                            }
                        }
                    }
                }
                is DownloadState.Ready -> { VideoInfoCard(s.info) }
                is DownloadState.Done -> {
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)) {
                        Row(modifier = Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            Icon(Icons.Default.Download, null, tint = MaterialTheme.colorScheme.primary)
                            Column(modifier = Modifier.weight(1f)) {
                                Text("Download complete!", style = MaterialTheme.typography.titleMedium)
                                Text(s.filePath.substringAfterLast("/"), style = MaterialTheme.typography.bodySmall,
                                    maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            TextButton(onClick = { engine.reset() }) { Text("Done") }
                        }
                    }
                }
                is DownloadState.Error -> {
                    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text("Error", style = MaterialTheme.typography.titleMedium,
                                color = MaterialTheme.colorScheme.onErrorContainer)
                            Text(s.message, style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onErrorContainer)
                            Spacer(Modifier.height(8.dp))
                            TextButton(onClick = { engine.reset() }) { Text("Dismiss") }
                        }
                    }
                }
                is DownloadState.Idle -> {}
            }

            // URL input
            OutlinedTextField(
                value = urlInput,
                onValueChange = { urlInput = it },
                label = { Text("YouTube URL") },
                placeholder = { Text("https://youtube.com/watch?v=...") },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(12.dp),
                trailingIcon = {
                    if (urlInput.isNotEmpty()) {
                        IconButton(onClick = { urlInput = "" }) { Icon(Icons.Default.Close, "Clear") }
                    } else {
                        IconButton(onClick = {
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            val clip = clipboard?.primaryClip?.getItemAt(0)?.text?.toString()
                            if (clip != null && (clip.contains("youtube.com") || clip.contains("youtu.be"))) {
                                urlInput = clip.trim()
                            } else {
                                Toast.makeText(context, "No YouTube URL in clipboard", Toast.LENGTH_SHORT).show()
                            }
                        }) { Icon(Icons.Default.ContentPaste, "Paste") }
                    }
                },
                singleLine = true
            )

            // Download mode selector
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                FilterChip(
                    selected = downloadMode == DownloadMode.VIDEO_WITH_AUDIO,
                    onClick = { downloadMode = DownloadMode.VIDEO_WITH_AUDIO },
                    label = { Text("🎬 Video+Audio") },
                    modifier = Modifier.weight(1f)
                )
                FilterChip(
                    selected = downloadMode == DownloadMode.AUDIO_ONLY,
                    onClick = { downloadMode = DownloadMode.AUDIO_ONLY },
                    label = { Text("🎵 Audio Only") },
                    modifier = Modifier.weight(1f)
                )
            }

            // Quality selector (only for video mode)
            if (downloadMode == DownloadMode.VIDEO_WITH_AUDIO) {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    listOf(2160, 1080, 720, 480).forEach { q ->
                        FilterChip(selected = selectedQuality == q, onClick = { selectedQuality = q },
                            label = { Text(if (q == 2160) "4K" else "${q}p") }, modifier = Modifier.weight(1f))
                    }
                }
            }

            // Save location
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { folderPicker.launch(null) },
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Default.Folder, null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text(if (outputFolder != null) "Folder selected" else "Save to...", style = MaterialTheme.typography.bodyMedium)
                }
                if (outputFolder != null) {
                    IconButton(onClick = { outputFolder = null }) {
                        Icon(Icons.Default.Close, "Reset folder", modifier = Modifier.size(18.dp))
                    }
                }
            }

            // Download button
            val busy = state is DownloadState.Initializing || state is DownloadState.FetchingInfo || state is DownloadState.Downloading
            Button(
                onClick = {
                    if (urlInput.isNotBlank()) {
                        viewModel.viewModelScope.launch {
                            // For now use default output dir (SAF folder handling needs more work)
                            // TODO: implement SAF-based file saving for custom folders
                            engine.download(
                                urlInput.trim(),
                                quality = selectedQuality,
                                mode = downloadMode
                            )
                        }
                    }
                },
                modifier = Modifier.fillMaxWidth(),
                enabled = urlInput.isNotBlank() && !busy,
                shape = RoundedCornerShape(12.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.tertiary,
                    contentColor = MaterialTheme.colorScheme.onTertiary
                )
            ) {
                Icon(
                    if (downloadMode == DownloadMode.AUDIO_ONLY) Icons.Default.MusicNote else Icons.Default.Download,
                    null, modifier = Modifier.size(20.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (downloadMode == DownloadMode.AUDIO_ONLY) "Download MP3" else "Download Video",
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
    }
}

@Composable
fun VideoInfoCard(info: VideoMeta) {
    Card(modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
        Column(modifier = Modifier.padding(16.dp)) {
            Text(info.title, style = MaterialTheme.typography.titleMedium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            val mins = info.duration / 60; val secs = info.duration % 60
            Text("Duration: ${mins}:${secs.toString().padStart(2, '0')}",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            if (info.formats.isNotEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text("Available qualities:", style = MaterialTheme.typography.labelMedium)
                Text(info.formats.take(5).joinToString(", ") { it.description },
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
