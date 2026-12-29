package com.prompttoreel.studio

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.prompttoreel.studio.ui.screens.SettingsScreen
import com.prompttoreel.studio.ui.screens.StudioScreen
import com.prompttoreel.studio.ui.screens.TimelinePreviewScreen
import com.prompttoreel.studio.ui.theme.PromptToReelTheme
import com.prompttoreel.studio.ui.viewmodel.StudioViewModel

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as PromptToReelApp

        setContent {
            PromptToReelTheme {
                val navController = rememberNavController()
                val viewModel: StudioViewModel = viewModel(
                    factory = StudioViewModel.Factory(app.container)
                )
                val uiState by viewModel.uiState.collectAsState()
                val settings by viewModel.settingsState.collectAsState()

                NavHost(navController = navController, startDestination = "studio") {
                    composable("studio") {
                        StudioScreen(
                            uiState = uiState,
                            onPromptChange = viewModel::updatePrompt,
                            onAspectRatioChange = viewModel::updateAspectRatio,
                            onDurationChange = viewModel::updateDuration,
                            onToneChange = viewModel::updateTone,
                            onSafeModeToggle = viewModel::toggleSafeMode,
                            onGenerateClick = viewModel::runGenerationPipeline,
                            onOpenTimeline = { navController.navigate("timeline") },
                            onOpenSettings = { navController.navigate("settings") }
                        )
                    }
                    composable("timeline") {
                        TimelinePreviewScreen(
                            uiState = uiState,
                            onToggleSfxMute = viewModel::toggleSfxMute,
                            onSwapSfxTag = viewModel::swapSfxTag,
                            onExportMp4 = viewModel::exportFinalMp4,
                            onBack = { navController.popBackStack() }
                        )
                    }
                    composable("settings") {
                        SettingsScreen(
                            settings = settings,
                            cacheSizeBytes = uiState.cacheSizeBytes,
                            onUpdateSettings = viewModel::updateSettings,
                            onClearCache = viewModel::clearCache,
                            onBack = { navController.popBackStack() }
                        )
                    }
                }
            }
        }
    }
}
