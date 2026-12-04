package com.example.ui

import android.app.Application
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Color
import android.net.Uri
import androidx.annotation.DrawableRes
import androidx.core.content.FileProvider
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.R
import com.example.data.StickerRepository
import com.example.data.local.StickerItemEntity
import com.example.data.local.StickerPackEntity
import com.example.data.local.StickerPackWithItems
import com.example.data.local.SuaraStikerDatabase
import com.example.media.AudioProcessor
import com.example.media.CaptionPosition
import com.example.media.CutoutMode
import com.example.media.MemeSoundBank
import com.example.media.RecordingLiveState
import com.example.media.StickerCropShape
import com.example.media.StickerImageProcessor
import com.example.media.StickerRenderConfig
import com.example.media.VideoStickerRenderer
import com.example.media.VoiceFilter
import com.example.provider.WhatsAppShareHelper
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class StudioUiState(
    val hasSourceImage: Boolean = false,
    val previewBitmap: Bitmap? = null,
    val cutoutMode: CutoutMode = CutoutMode.AUTO_SUBJECT,
    val cropShape: StickerCropShape = StickerCropShape.FREE,
    val outlineThicknessDp: Float = 14f,
    val outlineColor: Int = Color.WHITE,
    val captionText: String = "",
    val captionPosition: CaptionPosition = CaptionPosition.BOTTOM,
    val emojis: String = "😂,🔊",
    val isProcessingImage: Boolean = false,
    val selectedFilter: VoiceFilter = VoiceFilter.NORMAL,
    val trimRange: ClosedFloatingPointRange<Float> = 0f..1f,
    val waveformPeaks: List<Float> = emptyList(),
    val audioDurationMs: Long = 0L,
    val hasAudio: Boolean = false,
    val isProcessingAudio: Boolean = false,
    val isPlayingPreview: Boolean = false,
    val playbackAmplitude: Float = 0f,
    val selectedPackId: String? = null,
    val isSavingSticker: Boolean = false,
    val playingStickerId: String? = null,
    val isRenderingVideoForId: String? = null,
)

sealed interface StudioEvent {
    data class ShowMessage(val message: String) : StudioEvent
    data class LaunchIntent(val intent: Intent) : StudioEvent
    data object NavigateToPacks : StudioEvent
    data object NavigateToStudio : StudioEvent
}

class StickerStudioViewModel(application: Application) : AndroidViewModel(application) {

    private val database = SuaraStikerDatabase.getInstance(application)
    private val imageProcessor = StickerImageProcessor(application)
    private val audioProcessor = AudioProcessor(application)
    private val videoRenderer = VideoStickerRenderer()
    private val repository = StickerRepository(
        context = application,
        dao = database.stickerDao(),
        imageProcessor = imageProcessor,
        audioProcessor = audioProcessor,
        videoRenderer = videoRenderer,
    )

    val packsWithItems: StateFlow<List<StickerPackWithItems>> = repository.packsWithItems
        .stateIn(
            scope = viewModelScope,
            started = SharingStarted.WhileSubscribed(5_000),
            initialValue = emptyList(),
        )

    val recordingState: StateFlow<RecordingLiveState> = audioProcessor.recordingState

    private val _studioState = MutableStateFlow(StudioUiState())
    val studioState: StateFlow<StudioUiState> = _studioState.asStateFlow()

    private val _events = MutableSharedFlow<StudioEvent>()
    val events = _events.asSharedFlow()

    private var sourceBitmap: Bitmap? = null
    private var cutoutBitmap: Bitmap? = null
    private var rawPcm: ShortArray? = null
    private var processedPcm: ShortArray? = null
    private var renderJob: Job? = null
    private var playbackJob: Job? = null
    private var pendingCameraFile: File? = null

    init {
        viewModelScope.launch {
            runCatching {
                repository.ensureStarterPackSeeded()
            }.onFailure { err ->
                _events.emit(StudioEvent.ShowMessage("Gagal menyiapkan paket awal: ${err.message}"))
            }
        }
        viewModelScope.launch {
            packsWithItems.collect { packs ->
                val currentId = _studioState.value.selectedPackId
                if (currentId == null || packs.none { it.pack.id == currentId }) {
                    packs.firstOrNull()?.let { first ->
                        _studioState.update { it.copy(selectedPackId = first.pack.id) }
                    }
                }
            }
        }
    }

    fun createTempCameraUri(): Uri {
        val dir = File(getApplication<Application>().cacheDir, "camera").apply { mkdirs() }
        val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
        pendingCameraFile = file
        return FileProvider.getUriForFile(
            getApplication(),
            "${getApplication<Application>().packageName}.fileprovider",
            file,
        )
    }

    fun onCameraCaptureSuccess() {
        val file = pendingCameraFile ?: return
        if (file.exists()) {
            importImageFromUri(Uri.fromFile(file))
        }
    }

    fun importImageFromUri(uri: Uri) {
        viewModelScope.launch {
            _studioState.update { it.copy(isProcessingImage = true) }
            runCatching {
                val loaded = imageProcessor.loadBitmapFromUri(uri)
                applyLoadedSourceBitmap(loaded)
            }.onFailure { err ->
                _studioState.update { it.copy(isProcessingImage = false) }
                _events.emit(StudioEvent.ShowMessage("Gagal memuat foto: ${err.message}"))
            }
        }
    }

    fun loadSampleImage(@DrawableRes drawableRes: Int = R.drawable.img_sample_cat) {
        viewModelScope.launch {
            _studioState.update { it.copy(isProcessingImage = true) }
            runCatching {
                val loaded = imageProcessor.loadBitmapFromDrawable(drawableRes)
                applyLoadedSourceBitmap(loaded, defaultMode = CutoutMode.SOLID_CHROMA)
            }.onFailure { err ->
                _studioState.update { it.copy(isProcessingImage = false) }
                _events.emit(StudioEvent.ShowMessage("Gagal memuat contoh stiker: ${err.message}"))
            }
        }
    }

    private suspend fun applyLoadedSourceBitmap(
        loaded: Bitmap,
        defaultMode: CutoutMode = _studioState.value.cutoutMode,
    ) {
        sourceBitmap?.recycle()
        sourceBitmap = loaded
        _studioState.update { it.copy(hasSourceImage = true, cutoutMode = defaultMode) }
        recomputeCutoutAndRender()
    }

    fun setCutoutMode(mode: CutoutMode) {
        _studioState.update { it.copy(cutoutMode = mode) }
        if (sourceBitmap != null) {
            viewModelScope.launch { recomputeCutoutAndRender() }
        }
    }

    fun setCropShape(shape: StickerCropShape) {
        _studioState.update { it.copy(cropShape = shape) }
        scheduleRenderPreview()
    }

    fun setOutlineThickness(dp: Float) {
        _studioState.update { it.copy(outlineThicknessDp = dp) }
        scheduleRenderPreview()
    }

    fun setOutlineColor(colorInt: Int) {
        _studioState.update { it.copy(outlineColor = colorInt) }
        scheduleRenderPreview()
    }

    fun setCaptionText(text: String) {
        _studioState.update { it.copy(captionText = text.take(42)) }
        scheduleRenderPreview()
    }

    fun setCaptionPosition(position: CaptionPosition) {
        _studioState.update { it.copy(captionPosition = position) }
        scheduleRenderPreview()
    }

    fun setEmojis(emojis: String) {
        _studioState.update { it.copy(emojis = emojis) }
    }

    fun selectPackForSave(packId: String) {
        _studioState.update { it.copy(selectedPackId = packId) }
    }

    private suspend fun recomputeCutoutAndRender() {
        val src = sourceBitmap ?: return
        _studioState.update { it.copy(isProcessingImage = true) }
        runCatching {
            val mode = _studioState.value.cutoutMode
            val cut = imageProcessor.removeBackground(src, mode)
            cutoutBitmap?.let { if (it !== src) it.recycle() }
            cutoutBitmap = cut
            renderPreviewInternal()
        }.onFailure { err ->
            _studioState.update { it.copy(isProcessingImage = false) }
            _events.emit(StudioEvent.ShowMessage("Segmentasi gagal: ${err.message}"))
        }
    }

    private fun scheduleRenderPreview() {
        if (cutoutBitmap == null) return
        renderJob?.cancel()
        renderJob = viewModelScope.launch {
            renderPreviewInternal()
        }
    }

    private suspend fun renderPreviewInternal() {
        val cut = cutoutBitmap ?: return
        val state = _studioState.value
        val config = StickerRenderConfig(
            cropShape = state.cropShape,
            outlineThicknessDp = state.outlineThicknessDp,
            outlineColor = state.outlineColor,
            captionText = state.captionText,
            captionPosition = state.captionPosition,
        )
        val rendered = imageProcessor.renderStickerBitmap(cut, config, outputSize = 512)
        _studioState.update {
            it.copy(
                previewBitmap = rendered,
                isProcessingImage = false,
            )
        }
    }

    fun startVoiceRecording() {
        audioProcessor.stopPlayback()
        audioProcessor.startRecording(
            scope = viewModelScope,
            onAutoCompleted = { pcm ->
                onNewRawPcmLoaded(pcm)
            },
            onError = { msg ->
                viewModelScope.launch { _events.emit(StudioEvent.ShowMessage(msg)) }
            },
        )
    }

    fun stopVoiceRecording() {
        audioProcessor.stopRecording()
    }

    fun importAudioUri(uri: Uri) {
        viewModelScope.launch {
            _studioState.update { it.copy(isProcessingAudio = true) }
            runCatching {
                val pcm = audioProcessor.importAudioFromUri(uri)
                onNewRawPcmLoaded(pcm)
            }.onFailure { err ->
                _studioState.update { it.copy(isProcessingAudio = false) }
                _events.emit(StudioEvent.ShowMessage("Gagal impor audio: ${err.message}"))
            }
        }
    }

    fun loadMemePresetToStudio(presetId: String, autoPlay: Boolean = true) {
        viewModelScope.launch(Dispatchers.Default) {
            val pcm = MemeSoundBank.synthesizePreset(presetId)
            onNewRawPcmLoaded(pcm)
            if (autoPlay) {
                togglePlayStudioAudio()
            }
        }
    }

    fun previewMemePresetOnly(presetId: String) {
        playbackJob?.cancel()
        playbackJob = viewModelScope.launch {
            val pcm = MemeSoundBank.synthesizePreset(presetId)
            audioProcessor.playPcm(pcm)
        }
    }

    private fun onNewRawPcmLoaded(pcm: ShortArray) {
        rawPcm = pcm
        _studioState.update {
            it.copy(
                trimRange = 0f..1f,
                hasAudio = pcm.isNotEmpty(),
                isProcessingAudio = false,
            )
        }
        reprocessAudioDsp()
    }

    fun setTrimRange(range: ClosedFloatingPointRange<Float>) {
        val start = range.start.coerceIn(0f, 0.94f)
        val end = range.endInclusive.coerceIn(start + 0.06f, 1f)
        _studioState.update { it.copy(trimRange = start..end) }
        reprocessAudioDsp()
    }

    fun setVoiceFilter(filter: VoiceFilter) {
        _studioState.update { it.copy(selectedFilter = filter) }
        reprocessAudioDsp()
    }

    private fun reprocessAudioDsp() {
        val src = rawPcm ?: return
        viewModelScope.launch {
            _studioState.update { it.copy(isProcessingAudio = true) }
            val range = _studioState.value.trimRange
            val trimmed = audioProcessor.trimPcm(src, range.start, range.endInclusive)
            val filtered = audioProcessor.applyVoiceFilter(trimmed, _studioState.value.selectedFilter)
            processedPcm = filtered
            val peaks = audioProcessor.extractWaveformPeaks(filtered, bars = 42)
            val durationMs = audioProcessor.durationMsForPcm(filtered)
            _studioState.update {
                it.copy(
                    waveformPeaks = peaks,
                    audioDurationMs = durationMs,
                    hasAudio = filtered.isNotEmpty(),
                    isProcessingAudio = false,
                )
            }
        }
    }

    fun togglePlayStudioAudio() {
        if (_studioState.value.isPlayingPreview) {
            playbackJob?.cancel()
            audioProcessor.stopPlayback()
            _studioState.update { it.copy(isPlayingPreview = false, playbackAmplitude = 0f) }
            return
        }
        val pcm = processedPcm ?: return
        playbackJob?.cancel()
        playbackJob = viewModelScope.launch {
            _studioState.update { it.copy(isPlayingPreview = true) }
            audioProcessor.playPcm(
                pcm = pcm,
                onProgress = { amp ->
                    _studioState.update { it.copy(playbackAmplitude = amp) }
                },
                onComplete = {
                    _studioState.update { it.copy(isPlayingPreview = false, playbackAmplitude = 0f) }
                },
            )
        }
    }

    fun saveCurrentStickerToPack() {
        val state = _studioState.value
        val bitmap = state.previewBitmap
        if (bitmap == null) {
            viewModelScope.launch {
                _events.emit(StudioEvent.ShowMessage("Pilih foto atau sampel terlebih dahulu."))
            }
            return
        }
        val targetPackId = state.selectedPackId ?: packsWithItems.value.firstOrNull()?.pack?.id
        if (targetPackId == null) {
            viewModelScope.launch {
                _events.emit(StudioEvent.ShowMessage("Buat paket stiker terlebih dahulu."))
            }
            return
        }

        viewModelScope.launch {
            _studioState.update { it.copy(isSavingSticker = true) }
            runCatching {
                repository.saveStickerToPack(
                    packId = targetPackId,
                    renderedBitmap = bitmap,
                    emojis = state.emojis,
                    caption = state.captionText,
                    processedPcm = processedPcm,
                    filter = state.selectedFilter,
                )
            }.onSuccess {
                _studioState.update { it.copy(isSavingSticker = false) }
                _events.emit(StudioEvent.ShowMessage("Stiker berhasil disimpan dalam format WebP 512x512!"))
                _events.emit(StudioEvent.NavigateToPacks)
            }.onFailure { err ->
                _studioState.update { it.copy(isSavingSticker = false) }
                _events.emit(StudioEvent.ShowMessage("Gagal menyimpan stiker: ${err.message}"))
            }
        }
    }

    fun createPack(name: String, publisher: String) {
        viewModelScope.launch {
            runCatching {
                val created = repository.createPack(name, publisher)
                _studioState.update { it.copy(selectedPackId = created.id) }
            }.onSuccess {
                _events.emit(StudioEvent.ShowMessage("Paket stiker baru berhasil dibuat!"))
            }.onFailure { err ->
                _events.emit(StudioEvent.ShowMessage("Gagal membuat paket: ${err.message}"))
            }
        }
    }

    fun updatePackMeta(pack: StickerPackEntity, newName: String, newPublisher: String) {
        viewModelScope.launch {
            repository.updatePackMeta(pack, newName, newPublisher)
            _events.emit(StudioEvent.ShowMessage("Info paket diperbarui."))
        }
    }

    fun deletePack(packId: String) {
        viewModelScope.launch {
            repository.deletePack(packId)
            _events.emit(StudioEvent.ShowMessage("Paket dihapus."))
        }
    }

    fun deleteSticker(sticker: StickerItemEntity) {
        viewModelScope.launch {
            repository.deleteSticker(sticker)
            _events.emit(StudioEvent.ShowMessage("Stiker dihapus dari paket."))
        }
    }

    fun playStickerVoice(sticker: StickerItemEntity) {
        val path = sticker.audioPath
        if (path.isNullOrBlank()) {
            viewModelScope.launch {
                _events.emit(StudioEvent.ShowMessage("Stiker ini belum memiliki rekaman suara."))
            }
            return
        }
        if (_studioState.value.playingStickerId == sticker.id) {
            audioProcessor.stopPlayback()
            _studioState.update { it.copy(playingStickerId = null) }
            return
        }
        _studioState.update { it.copy(playingStickerId = sticker.id) }
        audioProcessor.playAudioFile(path) {
            _studioState.update { it.copy(playingStickerId = null) }
        }
    }

    fun addPackToWhatsApp(pack: StickerPackEntity) {
        viewModelScope.launch {
            val result = WhatsAppShareHelper.addStickerPackToWhatsApp(
                context = getApplication(),
                packId = pack.id,
                packName = pack.name,
            )
            result.onSuccess { intent ->
                _events.emit(StudioEvent.LaunchIntent(intent))
            }.onFailure { err ->
                _events.emit(StudioEvent.ShowMessage(err.message ?: "Gagal ekspor ke WhatsApp."))
            }
        }
    }

    fun shareStickerVoiceNote(sticker: StickerItemEntity) {
        val path = sticker.audioPath
        if (path.isNullOrBlank()) {
            viewModelScope.launch {
                _events.emit(StudioEvent.ShowMessage("Stiker ini tidak memiliki file audio."))
            }
            return
        }
        WhatsAppShareHelper.shareAudioToWhatsApp(getApplication(), path)
            .onFailure { err ->
                viewModelScope.launch {
                    _events.emit(StudioEvent.ShowMessage(err.message ?: "Gagal membagikan suara."))
                }
            }
    }

    fun renderAndShareReactiveVideo(sticker: StickerItemEntity) {
        viewModelScope.launch {
            _studioState.update { it.copy(isRenderingVideoForId = sticker.id) }
            runCatching {
                repository.renderVideoForSticker(sticker)
            }.onSuccess { mp4File ->
                _studioState.update { it.copy(isRenderingVideoForId = null) }
                WhatsAppShareHelper.saveVideoToGallery(getApplication(), mp4File.absolutePath)
                    .onSuccess {
                        _events.emit(
                            StudioEvent.ShowMessage(
                                "Video stiker HIHUUU tersimpan di Galeri > Movies > HIHUUU. " +
                                    "Buka WhatsApp > Stiker > Buat stiker, pilih video ini, lalu tambahkan audio jika fitur Sound Sticker tersedia di akun Anda."
                            )
                        )
                    }.onFailure { err ->
                        _events.emit(
                            StudioEvent.ShowMessage("Video berhasil dirender, tetapi gagal disimpan ke Galeri: ${err.message}")
                        )
                    }
            }.onFailure { err ->
                _studioState.update { it.copy(isRenderingVideoForId = null) }
                _events.emit(StudioEvent.ShowMessage("Gagal membuat video stiker HIHUUU: ${err.message}"))
            }
        }
    }

    override fun onCleared() {
        super.onCleared()
        audioProcessor.stopRecording()
        audioProcessor.stopPlayback()
        sourceBitmap?.recycle()
        cutoutBitmap?.recycle()
    }
}
