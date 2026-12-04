package com.example

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.Collections
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.outlined.AutoFixHigh
import androidx.compose.material.icons.outlined.Collections
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavDestination.Companion.hasRoute
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import com.example.ui.StickerStudioViewModel
import com.example.ui.StudioEvent
import com.example.ui.screens.PackManagerScreen
import com.example.ui.screens.SoundboardScreen
import com.example.ui.screens.StickerStudioScreen
import com.example.ui.theme.SuaraStikerTheme
import kotlinx.serialization.Serializable

@Serializable
data object RoutePacks

@Serializable
data object RouteStudio

@Serializable
data object RouteSoundboard

private data class TopLevelDestination(
    val route: Any,
    val label: String,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
    val testTag: String,
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            SuaraStikerTheme {
                SuaraStikerApp()
            }
        }
    }
}

@Composable
fun SuaraStikerApp(
    viewModel: StickerStudioViewModel = viewModel(),
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val context = LocalContext.current

    val packs by viewModel.packsWithItems.collectAsStateWithLifecycle()
    val studioState by viewModel.studioState.collectAsStateWithLifecycle()
    val recordingState by viewModel.recordingState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.events.collect { event ->
            when (event) {
                is StudioEvent.ShowMessage -> snackbarHostState.showSnackbar(event.message)
                is StudioEvent.LaunchIntent -> {
                    runCatching { context.startActivity(event.intent) }
                        .onFailure { snackbarHostState.showSnackbar("Gagal membuka WhatsApp: ${it.message}") }
                }
                StudioEvent.NavigateToPacks -> {
                    navController.navigate(RoutePacks) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
                StudioEvent.NavigateToStudio -> {
                    navController.navigate(RouteStudio) {
                        popUpTo(navController.graph.findStartDestination().id) { saveState = true }
                        launchSingleTop = true
                        restoreState = true
                    }
                }
            }
        }
    }

    val destinations = remember {
        listOf(
            TopLevelDestination(
                route = RoutePacks,
                label = "Paket Saya",
                selectedIcon = Icons.Filled.Collections,
                unselectedIcon = Icons.Outlined.Collections,
                testTag = "nav_packs",
            ),
            TopLevelDestination(
                route = RouteStudio,
                label = "Studio",
                selectedIcon = Icons.Filled.AutoFixHigh,
                unselectedIcon = Icons.Outlined.AutoFixHigh,
                testTag = "nav_studio",
            ),
            TopLevelDestination(
                route = RouteSoundboard,
                label = "Suara Meme",
                selectedIcon = Icons.Filled.GraphicEq,
                unselectedIcon = Icons.Outlined.GraphicEq,
                testTag = "nav_soundboard",
            ),
        )
    }

    val navBackStackEntry by navController.currentBackStackEntryAsState()
    val currentDestination = navBackStackEntry?.destination

    fun navigateTo(route: Any) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavRail = maxWidth >= 600.dp

        Scaffold(
            modifier = Modifier.fillMaxSize(),
            containerColor = MaterialTheme.colorScheme.background,
            contentWindowInsets = WindowInsets.safeDrawing,
            snackbarHost = { SnackbarHost(snackbarHostState) },
            bottomBar = {
                if (!useNavRail) {
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentDestination?.hasRoute(dest.route::class) == true
                            NavigationBarItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }
            },
        ) { innerPadding ->
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
            ) {
                if (useNavRail) {
                    NavigationRail(
                        containerColor = MaterialTheme.colorScheme.surface,
                    ) {
                        destinations.forEach { dest ->
                            val selected = currentDestination?.hasRoute(dest.route::class) == true
                            NavigationRailItem(
                                selected = selected,
                                onClick = { navigateTo(dest.route) },
                                icon = {
                                    Icon(
                                        imageVector = if (selected) dest.selectedIcon else dest.unselectedIcon,
                                        contentDescription = dest.label,
                                    )
                                },
                                label = { Text(dest.label) },
                                modifier = Modifier.testTag(dest.testTag),
                            )
                        }
                    }
                }

                NavHost(
                    navController = navController,
                    startDestination = RoutePacks,
                    modifier = Modifier.weight(1f),
                ) {
                    composable<RoutePacks> {
                        PackManagerScreen(
                            packs = packs,
                            playingStickerId = studioState.playingStickerId,
                            renderingVideoForId = studioState.isRenderingVideoForId,
                            onCreatePack = viewModel::createPack,
                            onUpdatePackMeta = viewModel::updatePackMeta,
                            onDeletePack = viewModel::deletePack,
                            onAddStickerToPackClick = { packId ->
                                viewModel.selectPackForSave(packId)
                                navigateTo(RouteStudio)
                            },
                            onAddToWhatsApp = viewModel::addPackToWhatsApp,
                            onPlaySticker = viewModel::playStickerVoice,
                            onShareVoice = viewModel::shareStickerVoiceNote,
                            onRenderAndShareVideo = viewModel::renderAndShareReactiveVideo,
                            onDeleteSticker = viewModel::deleteSticker,
                        )
                    }

                    composable<RouteStudio> {
                        StickerStudioScreen(
                            uiState = studioState,
                            recordingState = recordingState,
                            packs = packs,
                            onCreateCameraUri = viewModel::createTempCameraUri,
                            onCameraCaptured = viewModel::onCameraCaptureSuccess,
                            onImportPhotoUri = viewModel::importImageFromUri,
                            onLoadSampleDrawable = viewModel::loadSampleImage,
                            onCutoutModeChange = viewModel::setCutoutMode,
                            onCropShapeChange = viewModel::setCropShape,
                            onOutlineThicknessChange = viewModel::setOutlineThickness,
                            onOutlineColorChange = viewModel::setOutlineColor,
                            onCaptionChange = viewModel::setCaptionText,
                            onCaptionPositionChange = viewModel::setCaptionPosition,
                            onEmojisChange = viewModel::setEmojis,
                            onStartRecording = viewModel::startVoiceRecording,
                            onStopRecording = viewModel::stopVoiceRecording,
                            onImportAudioUri = viewModel::importAudioUri,
                            onSelectMemePreset = { presetId ->
                                viewModel.loadMemePresetToStudio(presetId, autoPlay = true)
                            },
                            onTrimRangeChange = viewModel::setTrimRange,
                            onVoiceFilterChange = viewModel::setVoiceFilter,
                            onTogglePlayPreview = viewModel::togglePlayStudioAudio,
                            onSelectTargetPack = viewModel::selectPackForSave,
                            onSaveSticker = viewModel::saveCurrentStickerToPack,
                        )
                    }

                    composable<RouteSoundboard> {
                        SoundboardScreen(
                            packs = packs,
                            playingStickerId = studioState.playingStickerId,
                            onPreviewPreset = viewModel::previewMemePresetOnly,
                            onUsePresetInStudio = { presetId ->
                                viewModel.loadMemePresetToStudio(presetId, autoPlay = false)
                                navigateTo(RouteStudio)
                            },
                            onPlaySticker = viewModel::playStickerVoice,
                            onShareVoice = viewModel::shareStickerVoiceNote,
                        )
                    }
                }
            }
        }
    }
}
