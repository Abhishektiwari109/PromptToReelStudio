package com.prompttoreel.studio.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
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
import androidx.compose.material.icons.filled.MovieCreation
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Shield
import androidx.compose.material.icons.filled.Timeline
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.prompttoreel.studio.domain.model.AspectRatio
import com.prompttoreel.studio.domain.model.StageState
import com.prompttoreel.studio.domain.model.StageStatus
import com.prompttoreel.studio.domain.model.ToneStyle
import com.prompttoreel.studio.ui.viewmodel.StudioUiState

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun StudioScreen(
    uiState: StudioUiState,
    onPromptChange: (String) -> Unit,
    onAspectRatioChange: (AspectRatio) -> Unit,
    onDurationChange: (Int) -> Unit,
    onToneChange: (ToneStyle) -> Unit,
    onSafeModeToggle: (Boolean) -> Unit,
    onGenerateClick: () -> Unit,
    onOpenTimeline: () -> Unit,
    onOpenSettings: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(
                            imageVector = Icons.Default.MovieCreation,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary
                        )
                        Spacer(Modifier.width(8.dp))
                        Text("PromptToReel Studio", fontWeight = FontWeight.Bold)
                    }
                },
                actions = {
                    IconButton(onClick = onOpenSettings) {
                        Icon(Icons.Default.Settings, contentDescription = "Settings")
                    }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            if (uiState.bannerError != null) {
                Surface(
                    color = MaterialTheme.colorScheme.error.copy(alpha = 0.16f),
                    shape = RoundedCornerShape(12.dp),
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Text(
                        text = uiState.bannerError,
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodyMedium,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }

            OutlinedTextField(
                value = uiState.prompt,
                onValueChange = onPromptChange,
                label = { Text("Video Prompt") },
                placeholder = { Text("e.g., Why small acts of civic honesty rebuild neighborhood trust") },
                minLines = 3,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )

            // Aspect Ratio & Duration
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text("Aspect Ratio", style = MaterialTheme.typography.labelLarge)
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AspectRatio.entries.forEach { ratio ->
                            FilterChip(
                                selected = uiState.aspectRatio == ratio,
                                onClick = { onAspectRatioChange(ratio) },
                                label = { Text("${ratio.label} (${ratio.width}x${ratio.height})") }
                            )
                        }
                    }

                    Text(
                        "Target Duration: ${uiState.targetDurationSeconds}s",
                        style = MaterialTheme.typography.labelLarge
                    )
                    Slider(
                        value = uiState.targetDurationSeconds.toFloat(),
                        onValueChange = { onDurationChange(it.toInt()) },
                        valueRange = 12f..60f,
                        steps = 7
                    )

                    Text("Tone & Pacing", style = MaterialTheme.typography.labelLarge)
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        ToneStyle.entries.forEach { tone ->
                            FilterChip(
                                selected = uiState.tone == tone,
                                onClick = { onToneChange(tone) },
                                label = { Text(tone.label) }
                            )
                        }
                    }
                }
            }

            // No Brand Logos / Safe Mode Toggle
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(14.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            imageVector = Icons.Default.Shield,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.tertiary
                        )
                        Spacer(Modifier.width(10.dp))
                        Column {
                            Text("No Brand Logos / Safe Mode", fontWeight = FontWeight.SemiBold)
                            Text(
                                "Blocks corporate logos & watermarks for news & moral-integrity stories",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = uiState.noBrandLogosSafeMode,
                        onCheckedChange = onSafeModeToggle
                    )
                }
            }

            Button(
                onClick = onGenerateClick,
                enabled = !uiState.isRunningPipeline,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(52.dp)
            ) {
                if (uiState.isRunningPipeline) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(20.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.onPrimary
                    )
                    Spacer(Modifier.width(10.dp))
                    Text("Running Pipeline...")
                } else {
                    Icon(Icons.Default.PlayArrow, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Generate Reel (Free-First Pipeline)")
                }
            }

            // Pipeline Stages Card
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(
                    modifier = Modifier.padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Text(
                        "Pipeline Stages",
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold
                    )
                    uiState.stages.forEach { stageState ->
                        PipelineStageRow(stageState)
                    }
                }
            }

            if (uiState.activeProject != null) {
                OutlinedButton(
                    onClick = onOpenTimeline,
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(50.dp)
                ) {
                    Icon(Icons.Default.Timeline, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Open Timeline Preview & SFX Mixer (${uiState.activeProject.scenes.size} scenes)")
                }
            }
        }
    }
}

@Composable
private fun PipelineStageRow(state: StageState) {
    val badgeColor = when (state.status) {
        StageStatus.IDLE -> Color(0xFF475569)
        StageStatus.RUNNING -> Color(0xFF0284C7)
        StageStatus.SUCCESS -> Color(0xFF059669)
        StageStatus.FALLBACK_USED -> Color(0xFFD97706)
        StageStatus.QUOTA_EXCEEDED -> Color(0xFFEA580C)
        StageStatus.ERROR -> Color(0xFFDC2626)
    }

    Column(
        modifier = Modifier
            .fillMaxWidth()
            .background(MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.45f), RoundedCornerShape(10.dp))
            .padding(10.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                "${state.stage.stepNumber}. ${state.stage.title}",
                fontWeight = FontWeight.SemiBold,
                style = MaterialTheme.typography.bodyMedium
            )
            Box(
                modifier = Modifier
                    .background(badgeColor.copy(alpha = 0.22f), RoundedCornerShape(6.dp))
                    .padding(horizontal = 8.dp, vertical = 3.dp)
            ) {
                Text(
                    text = if (state.fromCache) "${state.status.badgeLabel} • Cached" else state.status.badgeLabel,
                    color = badgeColor,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Text(
            text = state.detail,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
