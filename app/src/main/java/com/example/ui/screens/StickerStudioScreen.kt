package com.example.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Color as AndroidColor
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.AutoFixHigh
import androidx.compose.material.icons.filled.CameraAlt
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.PhotoLibrary
import androidx.compose.material.icons.filled.Save
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.example.R
import com.example.data.local.StickerPackWithItems
import com.example.media.CaptionPosition
import com.example.media.CutoutMode
import com.example.media.MemeSoundBank
import com.example.media.RecordingLiveState
import com.example.media.StickerCropShape
import com.example.media.VoiceFilter
import com.example.ui.StudioUiState

@Composable
fun StickerStudioScreen(
    uiState: StudioUiState,
    recordingState: RecordingLiveState,
    packs: List<StickerPackWithItems>,
    onCreateCameraUri: () -> android.net.Uri,
    onCameraCaptured: () -> Unit,
    onImportPhotoUri: (android.net.Uri) -> Unit,
    onLoadSampleDrawable: (Int) -> Unit,
    onCutoutModeChange: (CutoutMode) -> Unit,
    onCropShapeChange: (StickerCropShape) -> Unit,
    onOutlineThicknessChange: (Float) -> Unit,
    onOutlineColorChange: (Int) -> Unit,
    onCaptionChange: (String) -> Unit,
    onCaptionPositionChange: (CaptionPosition) -> Unit,
    onEmojisChange: (String) -> Unit,
    onStartRecording: () -> Unit,
    onStopRecording: () -> Unit,
    onImportAudioUri: (android.net.Uri) -> Unit,
    onSelectMemePreset: (String) -> Unit,
    onTrimRangeChange: (ClosedFloatingPointRange<Float>) -> Unit,
    onVoiceFilterChange: (VoiceFilter) -> Unit,
    onTogglePlayPreview: () -> Unit,
    onSelectTargetPack: (String) -> Unit,
    onSaveSticker: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    var micPermissionDenied by remember { mutableStateOf(false) }

    val photoPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.PickVisualMedia(),
        onResult = { uri -> uri?.let(onImportPhotoUri) },
    )

    val cameraLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.TakePicture(),
        onResult = { success -> if (success) onCameraCaptured() },
    )

    val audioPickerLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenDocument(),
        onResult = { uri -> uri?.let(onImportAudioUri) },
    )

    val recordAudioPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { granted ->
            if (granted) {
                micPermissionDenied = false
                onStartRecording()
            } else {
                micPermissionDenied = true
            }
        },
    )

    fun handleRecordButtonTap() {
        if (recordingState.isRecording) {
            onStopRecording()
            return
        }
        val granted = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.RECORD_AUDIO,
        ) == PackageManager.PERMISSION_GRANTED
        if (granted) {
            micPermissionDenied = false
            onStartRecording()
        } else {
            recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
        }
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Text(
                    text = "Studio Stiker & Suara",
                    style = MaterialTheme.typography.headlineSmall,
                )
                Text(
                    text = "Potong subjek otomatis, tambah border stiker & teks meme, lalu rekam suara hingga 15 detik.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        // SECTION 1: Visual Canvas & Image Editor
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Text(
                        text = "1. KANVAS STIKER VISUAL (512×512 WEBP)",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                    )

                    StickerCanvasPreview(
                        uiState = uiState,
                        onPickSample = { onLoadSampleDrawable(R.drawable.img_sample_cat) },
                    )

                    // Source buttons
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = {
                                photoPickerLauncher.launch(
                                    PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("studio_pick_photo"),
                        ) {
                            Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Galeri")
                        }

                        OutlinedButton(
                            onClick = {
                                val uri = onCreateCameraUri()
                                cameraLauncher.launch(uri)
                            },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("studio_take_photo"),
                        ) {
                            Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Kamera")
                        }

                        OutlinedButton(
                            onClick = { onLoadSampleDrawable(R.drawable.img_sample_coffee) },
                            modifier = Modifier
                                .weight(0.9f)
                                .testTag("studio_load_sample"),
                        ) {
                            Icon(Icons.Default.AutoFixHigh, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Sampel")
                        }
                    }

                    // Background removal mode
                    Text("Mode Hapus Latar (ML Kit)", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        CutoutMode.entries.forEach { mode ->
                            FilterChip(
                                selected = uiState.cutoutMode == mode,
                                onClick = { onCutoutModeChange(mode) },
                                label = { Text(mode.label) },
                                modifier = Modifier.testTag("cutout_mode_${mode.name}"),
                            )
                        }
                    }

                    // Crop shapes
                    Text("Bentuk Potongan", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        StickerCropShape.entries.forEach { shape ->
                            FilterChip(
                                selected = uiState.cropShape == shape,
                                onClick = { onCropShapeChange(shape) },
                                label = { Text(shape.label) },
                                modifier = Modifier.testTag("crop_shape_${shape.name}"),
                            )
                        }
                    }

                    // Outline thickness & color
                    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text("Ketebalan Garis Tepi", style = MaterialTheme.typography.labelLarge)
                            Text(
                                text = "${uiState.outlineThicknessDp.toInt()} px",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.primary,
                            )
                        }
                        Slider(
                            value = uiState.outlineThicknessDp,
                            onValueChange = onOutlineThicknessChange,
                            valueRange = 0f..26f,
                            modifier = Modifier.testTag("outline_slider"),
                        )
                    }

                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Text("Warna Tepi:", style = MaterialTheme.typography.labelLarge)
                        val swatches = listOf(
                            AndroidColor.WHITE,
                            AndroidColor.parseColor("#B8FF48"),
                            AndroidColor.parseColor("#FF5E6C"),
                            AndroidColor.parseColor("#38E8FF"),
                            AndroidColor.BLACK,
                        )
                        swatches.forEach { colorInt ->
                            val selected = uiState.outlineColor == colorInt
                            Box(
                                modifier = Modifier
                                    .size(34.dp)
                                    .clip(CircleShape)
                                    .background(Color(colorInt))
                                    .border(
                                        width = if (selected) 3.dp else 1.dp,
                                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
                                        shape = CircleShape,
                                    )
                                    .clickable { onOutlineColorChange(colorInt) }
                                    .testTag("outline_color_$colorInt"),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (selected) {
                                    Icon(
                                        Icons.Default.Check,
                                        contentDescription = "Dipilih",
                                        tint = if (colorInt == AndroidColor.BLACK) Color.White else Color.Black,
                                        modifier = Modifier.size(16.dp),
                                    )
                                }
                            }
                        }
                    }

                    // Meme Caption & Position
                    OutlinedTextField(
                        value = uiState.captionText,
                        onValueChange = onCaptionChange,
                        label = { Text("Teks Meme (Font Anton Tebal)") },
                        placeholder = { Text("Contoh: WADUH KAGET!") },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("studio_caption_input"),
                    )

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        CaptionPosition.entries.forEach { pos ->
                            FilterChip(
                                selected = uiState.captionPosition == pos,
                                onClick = { onCaptionPositionChange(pos) },
                                label = { Text("Teks ${pos.label}") },
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        Text(
                            text = uiState.emojis,
                            style = MaterialTheme.typography.titleMedium,
                        )
                    }

                    // Emoji tag chips
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        val emojiPresets = listOf("😂,🔊", "😱,🔥", "☕,😴", "🎙️,🎵", "💀,😭")
                        emojiPresets.forEach { pair ->
                            FilterChip(
                                selected = uiState.emojis == pair,
                                onClick = { onEmojisChange(pair) },
                                label = { Text(pair) },
                            )
                        }
                    }
                }
            }
        }

        // SECTION 2: Voice Recorder & DSP Studio
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(
                            text = "2. STUDIO SUARA & VOICE CHANGER",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.secondary,
                        )
                        Text(
                            text = if (recordingState.isRecording) {
                                "${"%.1f".format(recordingState.elapsedMs / 1000f)}s / 15.0s"
                            } else if (uiState.hasAudio) {
                                "${"%.1f".format(uiState.audioDurationMs / 1000f)}s"
                            } else {
                                "Maks 15s"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }

                    AnimatedVisibility(visible = micPermissionDenied) {
                        Surface(
                            shape = RoundedCornerShape(14.dp),
                            color = MaterialTheme.colorScheme.secondaryContainer,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Column(
                                modifier = Modifier.padding(12.dp),
                                verticalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Text(
                                    text = "Izin mikrofon dibutuhkan untuk merekam suara stiker.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSecondaryContainer,
                                )
                                OutlinedButton(onClick = {
                                    recordAudioPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                }) {
                                    Text("Izinkan Mikrofon")
                                }
                            }
                        }
                    }

                    // Live / Processed Waveform Canvas
                    AudioWaveformVisualizer(
                        peaks = if (recordingState.isRecording) {
                            recordingState.liveWaveform
                        } else {
                            uiState.waveformPeaks
                        },
                        isRecording = recordingState.isRecording,
                        isPlaying = uiState.isPlayingPreview,
                    )

                    // Record / Import / Play controls
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Button(
                            onClick = ::handleRecordButtonTap,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = if (recordingState.isRecording) {
                                    MaterialTheme.colorScheme.secondary
                                } else {
                                    MaterialTheme.colorScheme.primary
                                },
                                contentColor = if (recordingState.isRecording) {
                                    MaterialTheme.colorScheme.onSecondary
                                } else {
                                    MaterialTheme.colorScheme.onPrimary
                                },
                            ),
                            modifier = Modifier
                                .weight(1.2f)
                                .testTag("studio_record_button"),
                        ) {
                            Icon(
                                imageVector = if (recordingState.isRecording) Icons.Default.Stop else Icons.Default.Mic,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(6.dp))
                            Text(if (recordingState.isRecording) "Stop Rekam" else "Rekam")
                        }

                        OutlinedButton(
                            onClick = { audioPickerLauncher.launch(arrayOf("audio/*")) },
                            modifier = Modifier
                                .weight(1f)
                                .testTag("studio_import_audio"),
                        ) {
                            Icon(Icons.Default.AudioFile, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Impor")
                        }

                        OutlinedButton(
                            onClick = onTogglePlayPreview,
                            enabled = uiState.hasAudio,
                            modifier = Modifier
                                .weight(0.9f)
                                .testTag("studio_play_preview"),
                        ) {
                            Icon(
                                imageVector = if (uiState.isPlayingPreview) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(if (uiState.isPlayingPreview) "Stop" else "Putar")
                        }
                    }

                    // Quick Soundboard chips
                    Text("Atau Tempel Efek Soundboard Cepat:", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        MemeSoundBank.presets.forEach { preset ->
                            FilterChip(
                                selected = false,
                                onClick = { onSelectMemePreset(preset.id) },
                                label = { Text("${preset.emoji} ${preset.title}") },
                                modifier = Modifier.testTag("studio_preset_${preset.id}"),
                            )
                        }
                    }

                    // Voice Changer Filters
                    Text("Filter Pengubah Suara (DSP)", style = MaterialTheme.typography.labelLarge)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        VoiceFilter.entries.forEach { filter ->
                            FilterChip(
                                selected = uiState.selectedFilter == filter,
                                onClick = { onVoiceFilterChange(filter) },
                                label = { Text(filter.displayName) },
                                modifier = Modifier.testTag("voice_filter_${filter.name}"),
                            )
                        }
                    }

                    // Audio Trimmer
                    AnimatedVisibility(visible = uiState.hasAudio) {
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.SpaceBetween,
                            ) {
                                Text("Pemotong Durasi Audio (Trimmer)", style = MaterialTheme.typography.labelLarge)
                                Text(
                                    text = "${(uiState.trimRange.start * 100).toInt()}% – ${(uiState.trimRange.endInclusive * 100).toInt()}%",
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.tertiary,
                                )
                            }
                            RangeSlider(
                                value = uiState.trimRange,
                                onValueChange = onTrimRangeChange,
                                valueRange = 0f..1f,
                                modifier = Modifier.testTag("audio_trimmer_slider"),
                            )
                        }
                    }
                }
            }
        }

        // SECTION 3: Save to Sticker Pack
        item {
            Card(
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = "3. SIMPAN KE PAKET STIKER",
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.tertiary,
                    )

                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        packs.forEach { item ->
                            FilterChip(
                                selected = uiState.selectedPackId == item.pack.id,
                                onClick = { onSelectTargetPack(item.pack.id) },
                                label = { Text("${item.pack.name} (${item.stickers.size})") },
                                modifier = Modifier.testTag("target_pack_${item.pack.id}"),
                            )
                        }
                    }

                    Button(
                        onClick = onSaveSticker,
                        enabled = uiState.previewBitmap != null && !uiState.isSavingSticker,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(52.dp)
                            .testTag("studio_save_sticker"),
                    ) {
                        if (uiState.isSavingSticker) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(20.dp),
                            )
                            Spacer(Modifier.width(8.dp))
                            Text("Mengekspor WebP & Audio...")
                        } else {
                            Icon(Icons.Default.Save, contentDescription = null)
                            Spacer(Modifier.width(8.dp))
                            Text("Simpan Stiker ke Paket")
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StickerCanvasPreview(
    uiState: StudioUiState,
    onPickSample: () -> Unit,
) {
    val reactiveScale by animateFloatAsState(
        targetValue = 1f + (uiState.playbackAmplitude * 0.14f),
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "reactivePreviewScale",
    )

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(250.dp)
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(18.dp)),
        contentAlignment = Alignment.Center,
    ) {
        // Transparency checkerboard canvas
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cell = 20.dp.toPx()
            val cols = (size.width / cell).toInt() + 1
            val rows = (size.height / cell).toInt() + 1
            val light = Color(0xFF1E2235)
            val dark = Color(0xFF141726)
            for (r in 0..rows) {
                for (c in 0..cols) {
                    drawRect(
                        color = if ((r + c) % 2 == 0) light else dark,
                        topLeft = Offset(c * cell, r * cell),
                        size = Size(cell, cell),
                    )
                }
            }
        }

        val preview = uiState.previewBitmap
        if (preview != null) {
            Image(
                bitmap = preview.asImageBitmap(),
                contentDescription = "Pratinjau stiker 512x512",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .size(220.dp)
                    .scale(reactiveScale),
            )
        } else {
            Column(
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(8.dp),
                modifier = Modifier
                    .clickable(onClick = onPickSample)
                    .padding(24.dp),
            ) {
                Icon(
                    imageVector = Icons.Default.PhotoLibrary,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(40.dp),
                )
                Text(
                    text = "Pilih foto, kamera, atau ketuk untuk muat sampel",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }

        if (uiState.isProcessingImage) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.background.copy(alpha = 0.85f),
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    CircularProgressIndicator(strokeWidth = 2.dp, modifier = Modifier.size(18.dp))
                    Text("Memproses stiker...", style = MaterialTheme.typography.labelLarge)
                }
            }
        }
    }
}

@Composable
private fun AudioWaveformVisualizer(
    peaks: List<Float>,
    isRecording: Boolean,
    isPlaying: Boolean,
) {
    val activeColor = when {
        isRecording -> MaterialTheme.colorScheme.secondary
        isPlaying -> MaterialTheme.colorScheme.primary
        else -> MaterialTheme.colorScheme.tertiary
    }
    val inactiveColor = MaterialTheme.colorScheme.surfaceContainerHighest

    Box(
        modifier = Modifier
            .fillMaxWidth()
            .height(74.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MaterialTheme.colorScheme.background)
            .border(1.dp, MaterialTheme.colorScheme.outline, RoundedCornerShape(14.dp))
            .padding(horizontal = 12.dp, vertical = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        if (peaks.isEmpty()) {
            Text(
                text = "Gelombang suara akan tampil di sini (rekam / impor / soundboard)",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        } else {
            Canvas(modifier = Modifier.fillMaxSize()) {
                val barCount = peaks.size
                val slotWidth = size.width / barCount.coerceAtLeast(1)
                val barWidth = (slotWidth * 0.58f).coerceAtLeast(3f)
                val centerY = size.height / 2f

                peaks.forEachIndexed { idx, amp ->
                    val normalized = amp.coerceIn(0.08f, 1f)
                    val barHeight = size.height * normalized
                    val x = idx * slotWidth + (slotWidth - barWidth) / 2f
                    drawRoundRect(
                        color = if (amp > 0.09f) activeColor else inactiveColor,
                        topLeft = Offset(x, centerY - barHeight / 2f),
                        size = Size(barWidth, barHeight),
                        cornerRadius = CornerRadius(barWidth / 2f, barWidth / 2f),
                    )
                }
            }
        }
    }
}
