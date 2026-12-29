package com.prompttoreel.studio.ui.screens

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeOff
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.MediaItem
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.PlayerView
import com.prompttoreel.studio.data.sfx.CanonicalSfxTag
import com.prompttoreel.studio.domain.model.ExportResult
import com.prompttoreel.studio.domain.model.SfxTrackItem
import com.prompttoreel.studio.ui.viewmodel.StudioUiState
import java.io.File

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun TimelinePreviewScreen(
    uiState: StudioUiState,
    onToggleSfxMute: (String) -> Unit,
    onSwapSfxTag: (String, CanonicalSfxTag) -> Unit,
    onExportMp4: () -> Unit,
    onBack: () -> Unit
) {
    val project = uiState.activeProject
    val context = LocalContext.current
    var selectedSceneIdx by remember { mutableIntStateOf(0) }
    var showFfmpegCmd by remember { mutableStateOf(false) }

    val exoPlayer = remember {
        ExoPlayer.Builder(context).build()
    }

    LaunchedEffect(project?.mixedAudioPath) {
        val path = project?.mixedAudioPath
        if (path != null && File(path).exists()) {
            exoPlayer.setMediaItem(MediaItem.fromUri(Uri.fromFile(File(path))))
            exoPlayer.prepare()
        }
    }

    DisposableEffect(Unit) {
        onDispose { exoPlayer.release() }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("Timeline Preview & SFX Mixer", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                    }
                }
            )
        }
    ) { padding ->
        if (project == null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding),
                contentAlignment = Alignment.Center
            ) {
                Text("No active timeline project yet.")
            }
            return@Scaffold
        }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // Visual Scene Preview + Media3 PlayerView for Mixed Audio
            val currentScene = project.scenes.getOrNull(selectedSceneIdx) ?: project.scenes.first()
            val bmp = remember(currentScene.imagePath) {
                BitmapFactory.decodeFile(currentScene.imagePath)
            }

            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    if (bmp != null) {
                        Image(
                            bitmap = bmp.asImageBitmap(),
                            contentDescription = currentScene.plan.headline,
                            contentScale = ContentScale.Crop,
                            modifier = Modifier
                                .fillMaxWidth()
                                .aspectRatio(16f / 9f)
                        )
                    }
                    Text(
                        "Scene ${currentScene.sceneIndex}: ${currentScene.plan.headline}",
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        currentScene.plan.voLine,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )

                    AndroidView(
                        factory = { ctx ->
                            PlayerView(ctx).apply {
                                player = exoPlayer
                                useController = true
                            }
                        },
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(78.dp)
                    )
                }
            }

            // Scene Selector & Per-Scene SFX Mute/Swap
            Text("Scenes & SFX Layers (Mute / Swap before Export)", fontWeight = FontWeight.Bold)

            project.scenes.forEachIndexed { idx, scene ->
                val sceneSfx = project.sfxTracks.filter { it.sceneIndex == scene.sceneIndex }
                Card(
                    onClick = { selectedSceneIdx = idx },
                    colors = CardDefaults.cardColors(
                        containerColor = if (selectedSceneIdx == idx) {
                            MaterialTheme.colorScheme.surfaceVariant
                        } else {
                            MaterialTheme.colorScheme.surface
                        }
                    ),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(12.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween
                        ) {
                            Text(
                                "Scene ${scene.sceneIndex} • ${scene.plan.durationSeconds}s",
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                scene.visualProviderUsed,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary
                            )
                        }
                        Text(
                            scene.plan.voLine,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )

                        FlowRow(
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            sceneSfx.forEach { sfx ->
                                SfxChipControl(
                                    item = sfx,
                                    onToggleMute = { onToggleSfxMute(sfx.id) },
                                    onSwapTag = { newTag -> onSwapSfxTag(sfx.id, newTag) }
                                )
                            }
                        }
                    }
                }
            }

            Button(
                onClick = onExportMp4,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                Icon(Icons.Default.Download, contentDescription = null)
                Spacer(Modifier.width(8.dp))
                Text("Export Final MP4 to Movies/PromptToReelStudio/")
            }

            when (val res = uiState.exportResult) {
                is ExportResult.Success -> {
                    Surface(
                        color = MaterialTheme.colorScheme.tertiary.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Exported successfully (${if (res.usedNativeFfmpeg) "FFmpeg" else "MediaCodec"}): ${res.outputPath}",
                            color = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                is ExportResult.Failed -> {
                    Surface(
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                        shape = RoundedCornerShape(10.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(
                            "Export failed: ${res.message}",
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(12.dp)
                        )
                    }
                }
                null -> Unit
            }

            OutlinedButton(
                onClick = { showFfmpegCmd = !showFfmpegCmd },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(if (showFfmpegCmd) "Hide FFmpeg Export Command" else "Inspect FFmpeg Export Command")
            }

            if (showFfmpegCmd && uiState.latestFfmpegCommand.isNotBlank()) {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceVariant,
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = uiState.latestFfmpegCommand,
                        fontFamily = FontFamily.Monospace,
                        style = MaterialTheme.typography.bodySmall,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun SfxChipControl(
    item: SfxTrackItem,
    onToggleMute: () -> Unit,
    onSwapTag: (CanonicalSfxTag) -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .background(
                if (item.isMuted) MaterialTheme.colorScheme.error.copy(alpha = 0.15f)
                else MaterialTheme.colorScheme.primary.copy(alpha = 0.15f),
                RoundedCornerShape(8.dp)
            )
            .padding(horizontal = 8.dp, vertical = 4.dp)
    ) {
        Text(
            text = "${item.displayName} (${item.sourceKind.label})",
            style = MaterialTheme.typography.labelSmall,
            color = if (item.isMuted) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
        )
        IconButton(onClick = onToggleMute, modifier = Modifier.size(26.dp)) {
            Icon(
                imageVector = if (item.isMuted) Icons.AutoMirrored.Filled.VolumeOff else Icons.AutoMirrored.Filled.VolumeUp,
                contentDescription = "Mute/Unmute SFX",
                modifier = Modifier.size(16.dp)
            )
        }
        Box {
            IconButton(onClick = { menuExpanded = true }, modifier = Modifier.size(26.dp)) {
                Icon(
                    imageVector = Icons.Default.SwapHoriz,
                    contentDescription = "Swap SFX",
                    modifier = Modifier.size(16.dp)
                )
            }
            DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                CanonicalSfxTag.entries.forEach { tag ->
                    DropdownMenuItem(
                        text = { Text("${tag.displayName} (${tag.tag})") },
                        onClick = {
                            menuExpanded = false
                            onSwapTag(tag)
                        }
                    )
                }
            }
        }
    }
}
