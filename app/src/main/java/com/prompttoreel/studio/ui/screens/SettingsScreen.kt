package com.prompttoreel.studio.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.prompttoreel.studio.data.settings.ProviderSettings
import com.prompttoreel.studio.data.settings.StoryboardProviderChoice
import com.prompttoreel.studio.data.settings.VisualProviderChoice
import com.prompttoreel.studio.data.settings.VoiceoverProviderChoice

@OptIn(ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    settings: ProviderSettings,
    cacheSizeBytes: Long,
    onUpdateSettings: ((ProviderSettings) -> ProviderSettings) -> Unit,
    onClearCache: () -> Unit,
    onBack: () -> Unit
) {
    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("BYOK Providers & Cache", fontWeight = FontWeight.Bold) },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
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
            // Storyboard Providers
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("1. Script / Storyboard Provider", fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StoryboardProviderChoice.entries.forEach { choice ->
                            FilterChip(
                                selected = settings.storyboardProvider == choice,
                                onClick = { onUpdateSettings { it.copy(storyboardProvider = choice) } },
                                label = { Text(choice.label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = settings.geminiApiKey,
                        onValueChange = { v -> onUpdateSettings { it.copy(geminiApiKey = v) } },
                        label = { Text("Gemini Free-Tier API Key (BYOK)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = settings.geminiModel,
                        onValueChange = { v -> onUpdateSettings { it.copy(geminiModel = v) } },
                        label = { Text("Gemini Model") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = settings.openRouterApiKey,
                        onValueChange = { v -> onUpdateSettings { it.copy(openRouterApiKey = v) } },
                        label = { Text("OpenRouter API Key (BYOK)") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = settings.openRouterModel,
                        onValueChange = { v -> onUpdateSettings { it.copy(openRouterModel = v) } },
                        label = { Text("OpenRouter Free Model ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Visual Providers
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("2. Visual / Animation Provider", fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VisualProviderChoice.entries.forEach { choice ->
                            FilterChip(
                                selected = settings.visualProvider == choice,
                                onClick = { onUpdateSettings { it.copy(visualProvider = choice) } },
                                label = { Text(choice.label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = settings.customImageEndpoint,
                        onValueChange = { v -> onUpdateSettings { it.copy(customImageEndpoint = v) } },
                        label = { Text("Free-Tier / Custom Image Endpoint URL") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = settings.customImageApiKey,
                        onValueChange = { v -> onUpdateSettings { it.copy(customImageApiKey = v) } },
                        label = { Text("Optional Image API Key") },
                        visualTransformation = PasswordVisualTransformation(),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            }

            // Voiceover & SFX
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("3. Voiceover & SFX Engine", fontWeight = FontWeight.Bold)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        VoiceoverProviderChoice.entries.forEach { choice ->
                            FilterChip(
                                selected = settings.voiceoverProvider == choice,
                                onClick = { onUpdateSettings { it.copy(voiceoverProvider = choice) } },
                                label = { Text(choice.label) }
                            )
                        }
                    }
                    OutlinedTextField(
                        value = settings.customTtsEndpoint,
                        onValueChange = { v -> onUpdateSettings { it.copy(customTtsEndpoint = v) } },
                        label = { Text("Custom TTS Endpoint URL (Optional)") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Procedural PCM SFX Fallback", modifier = Modifier.weight(1f))
                        Switch(
                            checked = settings.proceduralSfxFallbackEnabled,
                            onCheckedChange = { v -> onUpdateSettings { it.copy(proceduralSfxFallbackEnabled = v) } }
                        )
                    }
                    Text("Ambience Ducking under VO: ${settings.ambienceDuckingDb.toInt()} dB")
                    Slider(
                        value = settings.ambienceDuckingDb,
                        onValueChange = { v -> onUpdateSettings { it.copy(ambienceDuckingDb = v) } },
                        valueRange = -24f..-4f
                    )
                }
            }

            // Cache Management
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("4. Local Generation Cache", fontWeight = FontWeight.Bold)
                    val kb = cacheSizeBytes / 1024.0
                    Text(
                        text = String.format("Cached scenes, storyboards, VO & SFX: %.1f KB", kb),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Button(
                        onClick = onClearCache,
                        colors = ButtonDefaults.buttonColors(containerColor = MaterialTheme.colorScheme.error),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.DeleteSweep, contentDescription = null)
                        Spacer(Modifier.width(8.dp))
                        Text("Clear Cache")
                    }
                }
            }
        }
    }
}
