package com.app.stix.ui.screens

import android.Manifest
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Paint as AndroidPaint
import android.media.MediaMetadataRetriever
import android.media.MediaPlayer
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.detectTransformGestures
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.IconButtonDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RangeSlider
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.app.stix.data.CropRatio
import com.app.stix.data.CropShape
import com.app.stix.data.StickerPack
import com.app.stix.data.StickerRepository
import com.app.stix.data.TextOverlay
import com.app.stix.media.AnimatedWebpEncoder
import com.app.stix.media.AudioTranscoder
import com.app.stix.media.StickerRenderer
import com.app.stix.ui.components.ExpressiveMorphChip
import com.app.stix.ui.components.SaveProgressCard
import com.app.stix.ui.components.StixIcons
import com.app.stix.ui.theme.StixMono
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import java.util.UUID
import kotlin.math.hypot

private enum class EditorTab(
    val label: String,
    val icon: ImageVector
) {
    MEDIA("Media", StixIcons.PhotoFrame),
    CROP("Crop", StixIcons.CropFrame),
    TEXT("Teks", StixIcons.TypeText),
    AUDIO("Audio", StixIcons.SoundWave)
}

// Max synced clip & audio window up to 60 seconds (adaptive 6-18 FPS presets)
private const val MAX_WA_WINDOW_SECONDS = 60f

private val TEXT_SWATCHES = listOf(
    0xFFFFFFFF.toInt(),
    0xFF101411.toInt(),
    0xFF5EE8A2.toInt(),
    0xFFF7D154.toInt(),
    0xFFFF6B6B.toInt(),
    0xFF63B3FF.toInt()
)

private fun clampWaWindow(
    start: Float,
    end: Float,
    maxDur: Float,
    maxSpan: Float = MAX_WA_WINDOW_SECONDS
): ClosedFloatingPointRange<Float> {
    val safeMax = maxDur.coerceAtLeast(0.5f)
    val minSpan = minOf(0.3f, safeMax)
    val s = start.coerceIn(0f, (safeMax - minSpan).coerceAtLeast(0f))
    val maxEnd = minOf(safeMax, s + maxSpan)
    val e = end.coerceIn((s + minSpan).coerceAtMost(safeMax), maxEnd.coerceAtLeast(s))
    return s..e
}

@Composable
fun StickerEditorScreen(
    pack: StickerPack,
    repository: StickerRepository,
    onClose: () -> Unit,
    onSaved: () -> Unit
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var activeTab by remember { mutableStateOf(EditorTab.MEDIA) }
    var isSaving by remember { mutableStateOf(false) }
    var saveProgress by remember { mutableFloatStateOf(0f) }
    var saveStage by remember { mutableStateOf("Menyiapkan stiker...") }

    BackHandler(enabled = true) {
        if (!isSaving) onClose()
    }

    var sourceBitmap by remember { mutableStateOf<Bitmap?>(null) }
    var videoUri by remember { mutableStateOf<Uri?>(null) }
    var videoDurationMs by remember { mutableLongStateOf(0L) }
    var videoHasAudio by remember { mutableStateOf(false) }
    var videoRange by remember { mutableStateOf(0f..5f) }

    var ratio by remember { mutableStateOf(CropRatio.SQUARE) }
    var shape by remember { mutableStateOf(CropShape.RECT) }
    var cornerRadius by remember { mutableFloatStateOf(64f) }
    var freehandPoints by remember { mutableStateOf<List<Pair<Float, Float>>>(emptyList()) }
    var cropScale by remember { mutableFloatStateOf(1f) }
    var cropOffsetX by remember { mutableFloatStateOf(0f) }
    var cropOffsetY by remember { mutableFloatStateOf(0f) }

    var fonts by remember { mutableStateOf(repository.loadCustomFonts()) }
    var overlays by remember { mutableStateOf<List<TextOverlay>>(emptyList()) }
    var selectedOverlayId by remember { mutableStateOf<String?>(null) }
    var showAddTextDialog by remember { mutableStateOf(false) }
    var editingTextDraft by remember { mutableStateOf("") }

    var audioUri by remember { mutableStateOf<Uri?>(null) }
    var audioLabel by remember { mutableStateOf<String?>(null) }
    var audioDurationMs by remember { mutableLongStateOf(0L) }
    var audioRange by remember { mutableStateOf(0f..5f) }
    var isRecording by remember { mutableStateOf(false) }
    var recordSeconds by remember { mutableIntStateOf(0) }
    var isPlayingAudio by remember { mutableStateOf(false) }

    val recordedFile = remember { File(context.cacheDir, "stix_rec_temp.m4a") }
    var recorder by remember { mutableStateOf<MediaRecorder?>(null) }
    val previewPlayer = remember { MediaPlayer() }

    DisposableEffect(Unit) {
        onDispose {
            try { recorder?.stop() } catch (_: Exception) {}
            try { recorder?.release() } catch (_: Exception) {}
            try {
                if (previewPlayer.isPlaying) previewPlayer.stop()
                previewPlayer.release()
            } catch (_: Exception) {}
        }
    }

    LaunchedEffect(isPlayingAudio, audioRange) {
        if (isPlayingAudio) {
            val endMs = (audioRange.endInclusive * 1000f).toInt()
            while (isPlayingAudio) {
                delay(80)
                val stillPlaying = try { previewPlayer.isPlaying } catch (_: Exception) { false }
                if (!stillPlaying) {
                    isPlayingAudio = false
                    break
                }
                val pos = try { previewPlayer.currentPosition } catch (_: Exception) { endMs }
                if (pos >= endMs) {
                    try { previewPlayer.stop() } catch (_: Exception) {}
                    isPlayingAudio = false
                    break
                }
            }
        }
    }

    // Recording supports up to 60s
    LaunchedEffect(isRecording) {
        if (isRecording) {
            recordSeconds = 0
            while (isRecording && recordSeconds < 60) {
                delay(1000)
                recordSeconds++
            }
            if (isRecording) {
                try { recorder?.stop() } catch (_: Exception) {}
                try { recorder?.release() } catch (_: Exception) {}
                recorder = null
                isRecording = false
                if (recordedFile.exists()) {
                    val uri = Uri.fromFile(recordedFile)
                    val dur = AudioTranscoder.getMediaDurationMs(context, uri).coerceAtLeast(1000L)
                    val maxDurSec = (dur / 1000f).coerceAtLeast(0.5f)
                    audioUri = uri
                    audioLabel = "Rekaman suara"
                    audioDurationMs = dur
                    audioRange = clampWaWindow(0f, maxDurSec, maxDurSec)
                }
            }
        }
    }

    val baseCroppedBitmap = remember(
        sourceBitmap,
        ratio,
        shape,
        cornerRadius,
        freehandPoints,
        cropScale,
        cropOffsetX,
        cropOffsetY
    ) {
        sourceBitmap?.let { src ->
            StickerRenderer.renderFrame(
                context = context,
                source = src,
                ratio = ratio,
                shape = shape,
                cornerRadiusPx = cornerRadius,
                freehandPoints = freehandPoints,
                overlays = emptyList(),
                repository = repository,
                cropScale = cropScale,
                cropOffsetX = cropOffsetX,
                cropOffsetY = cropOffsetY
            )
        }
    }

    val imagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val bmp = withContext(Dispatchers.IO) {
                    StickerRenderer.decodeSampledBitmapWithExif(context, uri, 1024)
                }
                if (bmp != null) {
                    sourceBitmap = bmp
                    videoUri = null
                    videoDurationMs = 0L
                    videoHasAudio = false
                    cropScale = 1f
                    cropOffsetX = 0f
                    cropOffsetY = 0f
                } else {
                    Toast.makeText(context, "Gagal membuka gambar", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val videoPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val loaded = withContext(Dispatchers.IO) {
                    val retriever = MediaMetadataRetriever()
                    try {
                        retriever.setDataSource(context, uri)
                        val dur = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                            ?.toLongOrNull() ?: 3000L
                        val frame = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O_MR1) {
                            retriever.getScaledFrameAtTime(
                                0L,
                                MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                                1024,
                                1024
                            )
                        } else {
                            retriever.getFrameAtTime(0L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                        }
                        val hasAud = AudioTranscoder.hasAudioTrack(context, uri)
                        Triple(frame, dur, hasAud)
                    } catch (_: Exception) {
                        Triple(null, 0L, false)
                    } finally {
                        try { retriever.release() } catch (_: Exception) {}
                    }
                }
                val (frame, dur, hasAud) = loaded
                if (frame != null) {
                    val durSec = (dur / 1000f).coerceAtLeast(0.5f)
                    sourceBitmap = frame
                    videoUri = uri
                    videoDurationMs = dur
                    videoHasAudio = hasAud
                    cropScale = 1f
                    cropOffsetX = 0f
                    cropOffsetY = 0f
                    val initialRange = clampWaWindow(0f, durSec, durSec)
                    videoRange = initialRange

                    if (hasAud) {
                        audioUri = uri
                        audioLabel = "Suara dari video"
                        audioDurationMs = dur
                        audioRange = initialRange
                    }

                    if (!pack.isAnimatedPack) {
                        Toast.makeText(
                            context,
                            "Pack ini bertipe Foto — frame video akan disimpan sebagai stiker statis",
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                } else {
                    Toast.makeText(context, "Gagal membaca video", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val audioPicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            scope.launch {
                val dur = withContext(Dispatchers.IO) { AudioTranscoder.getMediaDurationMs(context, uri) }
                if (dur > 0L) {
                    val durSec = (dur / 1000f).coerceAtLeast(0.5f)
                    audioUri = uri
                    audioLabel = "Audio kustom"
                    audioDurationMs = dur
                    audioRange = clampWaWindow(0f, durSec, durSec)
                } else {
                    Toast.makeText(context, "File audio tidak terbaca", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    val fontPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            scope.launch {
                val item = withContext(Dispatchers.IO) { repository.importFont(uri) }
                if (item != null) {
                    fonts = repository.loadCustomFonts()
                    selectedOverlayId?.let { selId ->
                        overlays = overlays.map { if (it.id == selId) it.copy(fontId = item.id) else it }
                    }
                    Toast.makeText(context, "Font ${item.displayName} ditambahkan", Toast.LENGTH_SHORT).show()
                } else {
                    Toast.makeText(context, "Pilih file font .ttf atau .otf yang valid", Toast.LENGTH_SHORT).show()
                }
            }
        }
    }

    fun startRecording() {
        try {
            if (recordedFile.exists()) recordedFile.delete()
            val mr = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                MediaRecorder(context)
            } else {
                @Suppress("DEPRECATION")
                MediaRecorder()
            }
            mr.setAudioSource(MediaRecorder.AudioSource.MIC)
            mr.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            mr.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            mr.setAudioSamplingRate(44100)
            mr.setAudioEncodingBitRate(48000)
            mr.setAudioChannels(1)
            mr.setOutputFile(recordedFile.absolutePath)
            mr.prepare()
            mr.start()
            recorder = mr
            isRecording = true
        } catch (_: Exception) {
            Toast.makeText(context, "Gagal memulai rekaman suara", Toast.LENGTH_SHORT).show()
        }
    }

    fun stopRecording() {
        if (!isRecording) return
        try { recorder?.stop() } catch (_: Exception) {}
        try { recorder?.release() } catch (_: Exception) {}
        recorder = null
        isRecording = false
        if (recordedFile.exists() && recordedFile.length() > 500) {
            val uri = Uri.fromFile(recordedFile)
            val dur = AudioTranscoder.getMediaDurationMs(context, uri).coerceAtLeast(1000L)
            val durSec = (dur / 1000f).coerceAtLeast(0.5f)
            audioUri = uri
            audioLabel = "Rekaman suara"
            audioDurationMs = dur
            audioRange = clampWaWindow(0f, durSec, durSec)
        }
    }

    val micPermLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) startRecording()
        else Toast.makeText(context, "Izin mikrofon dibutuhkan untuk merekam suara", Toast.LENGTH_SHORT).show()
    }

    fun saveSticker() {
        val bmp = sourceBitmap ?: return
        if (isSaving) return
        try { if (previewPlayer.isPlaying) previewPlayer.stop() } catch (_: Exception) {}
        isPlayingAudio = false
        isSaving = true
        saveProgress = 0.05f
        saveStage = "Menyiapkan stiker..."

        scope.launch {
            var audioWarning: String? = null
            val err = withContext(Dispatchers.IO) {
                val baseId = "stk_" + UUID.randomUUID().toString().replace("-", "").take(10)
                val webpName = "$baseId.webp"
                val webpFile = repository.getAssetFile(pack.identifier, webpName)
                var traySource: Bitmap? = null
                val hasVideoInput = videoUri != null

                if (pack.isAnimatedPack && hasVideoInput) {
                    val res = AnimatedWebpEncoder.encodeVideoToAnimatedWebp(
                        context = context,
                        videoUri = videoUri!!,
                        startMs = (videoRange.start * 1000f).toLong(),
                        endMs = (videoRange.endInclusive * 1000f).toLong(),
                        ratio = ratio,
                        shape = shape,
                        cornerRadiusPx = cornerRadius,
                        freehandPoints = freehandPoints,
                        overlays = overlays,
                        repository = repository,
                        outFile = webpFile,
                        cropScale = cropScale,
                        cropOffsetX = cropOffsetX,
                        cropOffsetY = cropOffsetY,
                        onProgress = { p, stage ->
                            saveProgress = if (audioUri != null) p * 0.76f else p
                            saveStage = stage
                        }
                    )
                    if (!res.success) {
                        webpFile.delete()
                        return@withContext res.error ?: "Gagal encode stiker video"
                    }
                    traySource = res.previewFrame
                } else {
                    saveProgress = 0.35f
                    saveStage = "Merender stiker 512x512..."
                    val rendered = StickerRenderer.renderFrame(
                        context = context,
                        source = bmp,
                        ratio = ratio,
                        shape = shape,
                        cornerRadiusPx = cornerRadius,
                        freehandPoints = freehandPoints,
                        overlays = overlays,
                        repository = repository,
                        cropScale = cropScale,
                        cropOffsetX = cropOffsetX,
                        cropOffsetY = cropOffsetY
                    )
                    if (pack.isAnimatedPack) {
                        saveProgress = 0.60f
                        saveStage = "Mengemas untuk pack video..."
                        val wrapRes = AnimatedWebpEncoder.encodeStaticBitmapAsAnimatedWebp(rendered, webpFile)
                        rendered.recycle()
                        if (!wrapRes.success) {
                            webpFile.delete()
                            return@withContext wrapRes.error ?: "Gagal mengemas stiker"
                        }
                        traySource = wrapRes.previewFrame
                    } else {
                        saveProgress = 0.65f
                        saveStage = "Mengompres WebP..."
                        val underLimit = StickerRenderer.saveStaticStickerWebp(rendered, webpFile)
                        if (!underLimit) {
                            rendered.recycle()
                            webpFile.delete()
                            return@withContext "Ukuran stiker melebihi 100 KB WhatsApp"
                        }
                        traySource = rendered
                    }
                }

                // Native WhatsApp audio (.opus primary, edts-stripped .m4a fallback, <= 9.8s, <= 248 KB)
                var soundName: String? = null
                val selAudio = audioUri
                if (selAudio != null) {
                    saveProgress = 0.80f
                    saveStage = "Mengompres audio Opus WhatsApp..."
                    val audioRes = AudioTranscoder.transcodeToWhatsAppSound(
                        context = context,
                        sourceUri = selAudio,
                        startMs = (audioRange.start * 1000f).toLong(),
                        endMs = (audioRange.endInclusive * 1000f).toLong(),
                        packDir = repository.getPackDir(pack.identifier),
                        baseId = baseId
                    )
                    if (audioRes.success && !audioRes.fileName.isNullOrBlank()) {
                        soundName = audioRes.fileName
                    } else {
                        audioWarning = audioRes.error ?: "Audio gagal dikompres, stiker disimpan tanpa suara"
                    }
                }

                saveProgress = 0.96f
                saveStage = "Menyimpan ke pack..."
                repository.addStickerToPack(
                    packId = pack.identifier,
                    webpFileName = webpName,
                    soundFileName = soundName,
                    isAnimated = pack.isAnimatedPack,
                    traySourceBitmap = traySource
                )
                traySource?.recycle()
                saveProgress = 1f
                null
            }

            isSaving = false
            if (err != null) {
                Toast.makeText(context, err, Toast.LENGTH_LONG).show()
            } else {
                audioWarning?.let {
                    Toast.makeText(context, it, Toast.LENGTH_LONG).show()
                }
                onSaved()
            }
        }
    }

    var canvasSize by remember { mutableStateOf(IntSize(1, 1)) }
    val primaryColor = MaterialTheme.colorScheme.primary
    val checkerColor = MaterialTheme.colorScheme.surfaceContainerHigh

    Box(modifier = Modifier.fillMaxSize()) {
        Scaffold(
            containerColor = MaterialTheme.colorScheme.surface,
            topBar = {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 12.dp, vertical = 12.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = onClose,
                        enabled = !isSaving,
                        modifier = Modifier.size(42.dp),
                        shape = RoundedCornerShape(15.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                            contentColor = MaterialTheme.colorScheme.onSurface
                        )
                    ) {
                        Icon(StixIcons.Close, contentDescription = "Tutup", modifier = Modifier.size(19.dp))
                    }
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Ruang edit",
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = "${pack.name} • ${if (pack.isAnimatedPack) "Animasi" else "Statis"}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1
                        )
                    }
                    Button(
                        onClick = { saveSticker() },
                        enabled = sourceBitmap != null && !isSaving,
                        shape = CircleShape
                    ) {
                        Text("Simpan", style = MaterialTheme.typography.labelLarge)
                    }
                }
            },
            bottomBar = {
                Surface(
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    shape = RoundedCornerShape(topStart = 28.dp, topEnd = 28.dp)
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .navigationBarsPadding()
                    ) {
                        AnimatedContent(
                            targetState = activeTab,
                            transitionSpec = {
                                fadeIn(tween(180)) togetherWith fadeOut(tween(120))
                            },
                            label = "editor_tool_panel",
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 18.dp, vertical = 14.dp)
                        ) { currentTab ->
                            when (currentTab) {
                                EditorTab.MEDIA -> MediaToolPanel(
                                    isAnimatedPack = pack.isAnimatedPack,
                                    hasVideo = videoUri != null,
                                    videoHasAudio = videoHasAudio && videoUri != null,
                                    includeVideoAudio = audioUri != null && audioUri == videoUri,
                                    videoDurationSec = (videoDurationMs / 1000f).coerceAtLeast(0.5f),
                                    videoRange = videoRange,
                                    onToggleVideoAudio = {
                                        val vUri = videoUri ?: return@MediaToolPanel
                                        if (audioUri == vUri) {
                                            try { if (previewPlayer.isPlaying) previewPlayer.stop() } catch (_: Exception) {}
                                            isPlayingAudio = false
                                            audioUri = null
                                            audioLabel = null
                                            audioDurationMs = 0L
                                        } else {
                                            val durSec = (videoDurationMs / 1000f).coerceAtLeast(0.5f)
                                            audioUri = vUri
                                            audioLabel = "Suara dari video"
                                            audioDurationMs = videoDurationMs
                                            audioRange = clampWaWindow(videoRange.start, videoRange.endInclusive, durSec)
                                        }
                                    },
                                    onVideoRangeChange = { r ->
                                        val maxDur = (videoDurationMs / 1000f).coerceAtLeast(0.5f)
                                        val clamped = clampWaWindow(r.start, r.endInclusive, maxDur)
                                        videoRange = clamped
                                        if (audioUri == videoUri) {
                                            audioRange = clamped
                                        }
                                    },
                                    onPickImage = { imagePicker.launch("image/*") },
                                    onPickVideo = { videoPicker.launch("video/*") }
                                )
                                EditorTab.CROP -> CropToolPanel(
                                    ratio = ratio,
                                    shape = shape,
                                    cornerRadius = cornerRadius,
                                    cropScale = cropScale,
                                    hasCropTransform = cropScale != 1f || cropOffsetX != 0f || cropOffsetY != 0f,
                                    hasFreehand = freehandPoints.size >= 3,
                                    onRatioChange = { ratio = it },
                                    onShapeChange = { shape = it },
                                    onCornerRadiusChange = { cornerRadius = it },
                                    onCropScaleChange = { cropScale = it.coerceIn(0.5f, 5.0f) },
                                    onResetCrop = {
                                        cropScale = 1f
                                        cropOffsetX = 0f
                                        cropOffsetY = 0f
                                    },
                                    onClearFreehand = { freehandPoints = emptyList() }
                                )
                                EditorTab.TEXT -> TextToolPanel(
                                    fonts = fonts,
                                    selectedOverlay = overlays.find { it.id == selectedOverlayId },
                                    onAddText = {
                                        editingTextDraft = ""
                                        showAddTextDialog = true
                                    },
                                    onImportFont = {
                                        fontPicker.launch(arrayOf("font/ttf", "font/otf", "application/x-font-ttf", "application/octet-stream", "*/*"))
                                    },
                                    onSelectFont = { fontId ->
                                        selectedOverlayId?.let { id ->
                                            overlays = overlays.map { if (it.id == id) it.copy(fontId = fontId) else it }
                                        }
                                    },
                                    onSelectTextColor = { c ->
                                        selectedOverlayId?.let { id ->
                                            overlays = overlays.map { if (it.id == id) it.copy(textColor = c) else it }
                                        }
                                    },
                                    onSelectStrokeColor = { c ->
                                        selectedOverlayId?.let { id ->
                                            overlays = overlays.map { if (it.id == id) it.copy(strokeColor = c) else it }
                                        }
                                    },
                                    onDeleteOverlay = {
                                        selectedOverlayId?.let { id ->
                                            overlays = overlays.filterNot { it.id == id }
                                            selectedOverlayId = overlays.lastOrNull()?.id
                                        }
                                    }
                                )
                                EditorTab.AUDIO -> AudioToolPanel(
                                    audioLabel = audioLabel,
                                    audioDurationSec = (audioDurationMs / 1000f).coerceAtLeast(0f),
                                    audioRange = audioRange,
                                    videoHasAudio = videoHasAudio && videoUri != null,
                                    isRecording = isRecording,
                                    recordSeconds = recordSeconds,
                                    isPlaying = isPlayingAudio,
                                    onPickAudio = { audioPicker.launch("audio/*") },
                                    onUseVideoAudio = {
                                        val vUri = videoUri ?: return@AudioToolPanel
                                        val durSec = (videoDurationMs / 1000f).coerceAtLeast(0.5f)
                                        audioUri = vUri
                                        audioLabel = "Suara dari video"
                                        audioDurationMs = videoDurationMs
                                        audioRange = clampWaWindow(videoRange.start, videoRange.endInclusive, durSec)
                                    },
                                    onToggleRecord = {
                                        if (isRecording) {
                                            stopRecording()
                                        } else {
                                            val granted = ContextCompat.checkSelfPermission(
                                                context,
                                                Manifest.permission.RECORD_AUDIO
                                            ) == PackageManager.PERMISSION_GRANTED
                                            if (granted) startRecording()
                                            else micPermLauncher.launch(Manifest.permission.RECORD_AUDIO)
                                        }
                                    },
                                    onAudioRangeChange = { r ->
                                        val maxDur = (audioDurationMs / 1000f).coerceAtLeast(0.5f)
                                        audioRange = clampWaWindow(r.start, r.endInclusive, maxDur)
                                    },
                                    onTogglePlay = {
                                        val u = audioUri ?: return@AudioToolPanel
                                        try {
                                            if (isPlayingAudio && previewPlayer.isPlaying) {
                                                previewPlayer.stop()
                                                isPlayingAudio = false
                                            } else {
                                                previewPlayer.reset()
                                                previewPlayer.setDataSource(context, u)
                                                previewPlayer.setOnCompletionListener { isPlayingAudio = false }
                                                previewPlayer.prepare()
                                                previewPlayer.seekTo((audioRange.start * 1000f).toInt())
                                                previewPlayer.start()
                                                isPlayingAudio = true
                                            }
                                        } catch (_: Exception) {
                                            isPlayingAudio = false
                                        }
                                    },
                                    onClearAudio = {
                                        try { if (previewPlayer.isPlaying) previewPlayer.stop() } catch (_: Exception) {}
                                        isPlayingAudio = false
                                        audioUri = null
                                        audioLabel = null
                                        audioDurationMs = 0L
                                    }
                                )
                            }
                        }

                        // Google Pixel NavigationBar-style pill tab switcher with dual-state icons
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            horizontalArrangement = Arrangement.SpaceEvenly
                        ) {
                            EditorTab.entries.forEach { tab ->
                                val selected = tab == activeTab
                                val pillWidth by animateDpAsState(
                                    targetValue = if (selected) 64.dp else 36.dp,
                                    animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
                                    label = "nav_pill_w"
                                )
                                val pillBg by animateColorAsState(
                                    targetValue = if (selected) {
                                        MaterialTheme.colorScheme.secondaryContainer
                                    } else {
                                        Color.Transparent
                                    },
                                    label = "nav_pill_bg"
                                )
                                val iconTint by animateColorAsState(
                                    targetValue = if (selected) {
                                        MaterialTheme.colorScheme.onSecondaryContainer
                                    } else {
                                        MaterialTheme.colorScheme.onSurfaceVariant
                                    },
                                    label = "nav_icon_tint"
                                )
                                Column(
                                    modifier = Modifier
                                        .weight(1f)
                                        .clip(RoundedCornerShape(16.dp))
                                        .clickable { activeTab = tab }
                                        .padding(vertical = 4.dp),
                                    horizontalAlignment = Alignment.CenterHorizontally,
                                    verticalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .width(pillWidth)
                                            .height(32.dp)
                                            .clip(CircleShape)
                                            .background(pillBg),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        Icon(
                                            imageVector = tab.icon,
                                            contentDescription = tab.label,
                                            tint = iconTint,
                                            modifier = Modifier.size(20.dp)
                                        )
                                    }
                                    Text(
                                        text = tab.label,
                                        fontSize = 11.sp,
                                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
                                        color = if (selected) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.onSurfaceVariant
                                        }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        ) { innerPadding ->
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(20.dp),
                contentAlignment = Alignment.Center
            ) {
                val isFreehandActive = activeTab == EditorTab.CROP && shape == CropShape.FREEHAND
                val isCropPanZoomActive = activeTab == EditorTab.CROP && shape != CropShape.FREEHAND && sourceBitmap != null
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .aspectRatio(1f)
                        .clip(RoundedCornerShape(28.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerLow)
                        .border(
                            width = if (isFreehandActive || isCropPanZoomActive) 2.dp else 0.dp,
                            color = if (isFreehandActive || isCropPanZoomActive) primaryColor else Color.Transparent,
                            shape = RoundedCornerShape(28.dp)
                        )
                        .onSizeChanged { canvasSize = it }
                        .pointerInput(isFreehandActive, canvasSize) {
                            if (isFreehandActive) {
                                detectDragGestures(
                                    onDragStart = { offset ->
                                        val nx = (offset.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        val ny = (offset.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        freehandPoints = listOf(nx to ny)
                                    },
                                    onDrag = { change, _ ->
                                        change.consume()
                                        val nx = (change.position.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        val ny = (change.position.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0f, 1f)
                                        freehandPoints = freehandPoints + (nx to ny)
                                    }
                                )
                            }
                        }
                        .pointerInput(isFreehandActive, isCropPanZoomActive, overlays, canvasSize) {
                            if (!isFreehandActive && !isCropPanZoomActive && overlays.isNotEmpty()) {
                                detectTapGestures { tapOffset ->
                                    val w = canvasSize.width.coerceAtLeast(1).toFloat()
                                    val h = canvasSize.height.coerceAtLeast(1).toFloat()
                                    val nx = tapOffset.x / w
                                    val ny = tapOffset.y / h
                                    val nearest = overlays.minByOrNull { ov ->
                                        hypot(ov.normX - nx, ov.normY - ny)
                                    }
                                    if (nearest != null && hypot(nearest.normX - nx, nearest.normY - ny) < 0.28f) {
                                        selectedOverlayId = nearest.id
                                    }
                                }
                            }
                        }
                        .pointerInput(isFreehandActive, isCropPanZoomActive, selectedOverlayId, canvasSize) {
                            if (isCropPanZoomActive) {
                                detectTransformGestures { _, pan, zoom, _ ->
                                    val w = canvasSize.width.coerceAtLeast(1).toFloat()
                                    val h = canvasSize.height.coerceAtLeast(1).toFloat()
                                    cropScale = (cropScale * zoom).coerceIn(0.5f, 5.0f)
                                    cropOffsetX = (cropOffsetX + pan.x / w).coerceIn(-2.5f, 2.5f)
                                    cropOffsetY = (cropOffsetY + pan.y / h).coerceIn(-2.5f, 2.5f)
                                }
                            } else if (!isFreehandActive) {
                                detectTransformGestures { _, pan, zoom, rotation ->
                                    val selId = selectedOverlayId ?: overlays.lastOrNull()?.id ?: return@detectTransformGestures
                                    overlays = overlays.map { ov ->
                                        if (ov.id == selId) {
                                            ov.copy(
                                                normX = (ov.normX + pan.x / canvasSize.width.coerceAtLeast(1)).coerceIn(0.05f, 0.95f),
                                                normY = (ov.normY + pan.y / canvasSize.height.coerceAtLeast(1)).coerceIn(0.05f, 0.95f),
                                                scale = (ov.scale * zoom).coerceIn(0.35f, 3.2f),
                                                rotation = ov.rotation + rotation
                                            )
                                        } else ov
                                    }
                                }
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Canvas(modifier = Modifier.fillMaxSize()) {
                        val step = size.width / 16f
                        for (r in 0 until 16) {
                            for (c in 0 until 16) {
                                if ((r + c) % 2 == 0) {
                                    drawRect(
                                        color = checkerColor.copy(alpha = 0.55f),
                                        topLeft = Offset(c * step, r * step),
                                        size = Size(step, step)
                                    )
                                }
                            }
                        }
                    }

                    if (baseCroppedBitmap != null) {
                        Image(
                            bitmap = baseCroppedBitmap.asImageBitmap(),
                            contentDescription = "Preview stiker",
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Fit
                        )
                    } else {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(24.dp)
                        ) {
                            Box(
                                modifier = Modifier
                                    .size(56.dp)
                                    .clip(RoundedCornerShape(18.dp))
                                    .background(MaterialTheme.colorScheme.primaryContainer),
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = if (pack.isAnimatedPack) StixIcons.MotionPlay else StixIcons.PhotoFrame,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onPrimaryContainer,
                                    modifier = Modifier.size(28.dp)
                                )
                            }
                            Text(
                                text = if (pack.isAnimatedPack) "Pilih video atau foto dari panel Media" else "Pilih foto dari panel Media",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    if (overlays.isNotEmpty()) {
                        val selectionArgb = primaryColor.toArgb()
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val scaleFactor = size.width / StickerRenderer.STICKER_SIZE.toFloat()
                            val nativeCanvas = drawContext.canvas.nativeCanvas
                            overlays.forEach { ov ->
                                if (ov.text.isBlank()) return@forEach
                                val tf = StickerRenderer.resolveTypeface(context, ov.fontId, repository)
                                val textPx = 54f * ov.scale.coerceIn(0.35f, 3.2f) * scaleFactor
                                val strokePaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                    typeface = tf
                                    textSize = textPx
                                    textAlign = AndroidPaint.Align.CENTER
                                    style = AndroidPaint.Style.STROKE
                                    strokeWidth = (54f * ov.scale.coerceIn(0.35f, 3.2f) * 0.16f).coerceIn(4f, 16f) * scaleFactor
                                    strokeJoin = AndroidPaint.Join.ROUND
                                    color = ov.strokeColor
                                }
                                val fillPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                    typeface = tf
                                    textSize = textPx
                                    textAlign = AndroidPaint.Align.CENTER
                                    style = AndroidPaint.Style.FILL
                                    color = ov.textColor
                                }
                                val cx = ov.normX * size.width
                                val cy = ov.normY * size.height
                                val lines = ov.text.split("\n")
                                val lineHeight = textPx * 1.15f
                                val startY = -((lines.size - 1) * lineHeight) / 2f - (fillPaint.descent() + fillPaint.ascent()) / 2f

                                nativeCanvas.save()
                                nativeCanvas.translate(cx, cy)
                                nativeCanvas.rotate(ov.rotation)
                                if (activeTab == EditorTab.TEXT && ov.id == selectedOverlayId) {
                                    val maxW = lines.maxOfOrNull { fillPaint.measureText(it) } ?: 60f
                                    val totalH = lines.size * lineHeight
                                    val pad = 12f * scaleFactor
                                    val boxPaint = AndroidPaint(AndroidPaint.ANTI_ALIAS_FLAG).apply {
                                        color = selectionArgb
                                        style = AndroidPaint.Style.STROKE
                                        strokeWidth = 2.5f
                                    }
                                    nativeCanvas.drawRoundRect(
                                        -maxW / 2f - pad,
                                        -totalH / 2f - pad * 0.6f,
                                        maxW / 2f + pad,
                                        totalH / 2f + pad * 0.6f,
                                        14f,
                                        14f,
                                        boxPaint
                                    )
                                }
                                lines.forEachIndexed { idx, line ->
                                    val y = startY + idx * lineHeight
                                    nativeCanvas.drawText(line, 0f, y, strokePaint)
                                    nativeCanvas.drawText(line, 0f, y, fillPaint)
                                }
                                nativeCanvas.restore()
                            }
                        }
                    }

                    if (isFreehandActive && freehandPoints.size >= 2) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val path = Path().apply {
                                val first = freehandPoints.first()
                                moveTo(first.first * size.width, first.second * size.height)
                                for (i in 1 until freehandPoints.size) {
                                    val pt = freehandPoints[i]
                                    lineTo(pt.first * size.width, pt.second * size.height)
                                }
                                close()
                            }
                            drawPath(
                                path = path,
                                color = primaryColor,
                                style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round)
                            )
                        }
                    }

                    if (isCropPanZoomActive) {
                        Canvas(modifier = Modifier.fillMaxSize()) {
                            val w = size.width
                            val h = size.height
                            val gridColor = Color.White.copy(alpha = 0.32f)
                            val lineStroke = 1.dp.toPx()
                            // Rule-of-thirds crop guide lines
                            drawLine(gridColor, Offset(w / 3f, 0f), Offset(w / 3f, h), strokeWidth = lineStroke)
                            drawLine(gridColor, Offset(w * 2f / 3f, 0f), Offset(w * 2f / 3f, h), strokeWidth = lineStroke)
                            drawLine(gridColor, Offset(0f, h / 3f), Offset(w, h / 3f), strokeWidth = lineStroke)
                            drawLine(gridColor, Offset(0f, h * 2f / 3f), Offset(w, h * 2f / 3f), strokeWidth = lineStroke)

                            // Crisp corner L-brackets showing exact sticker crop area
                            val pad = 10.dp.toPx()
                            val arm = 22.dp.toPx()
                            val bracketW = 3.dp.toPx()
                            val bc = primaryColor
                            // Top-left
                            drawLine(bc, Offset(pad, pad), Offset(pad + arm, pad), bracketW, StrokeCap.Round)
                            drawLine(bc, Offset(pad, pad), Offset(pad, pad + arm), bracketW, StrokeCap.Round)
                            // Top-right
                            drawLine(bc, Offset(w - pad, pad), Offset(w - pad - arm, pad), bracketW, StrokeCap.Round)
                            drawLine(bc, Offset(w - pad, pad), Offset(w - pad, pad + arm), bracketW, StrokeCap.Round)
                            // Bottom-left
                            drawLine(bc, Offset(pad, h - pad), Offset(pad + arm, h - pad), bracketW, StrokeCap.Round)
                            drawLine(bc, Offset(pad, h - pad), Offset(pad, h - pad - arm), bracketW, StrokeCap.Round)
                            // Bottom-right
                            drawLine(bc, Offset(w - pad, h - pad), Offset(w - pad - arm, h - pad), bracketW, StrokeCap.Round)
                            drawLine(bc, Offset(w - pad, h - pad), Offset(w - pad, h - pad - arm), bracketW, StrokeCap.Round)
                        }
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 12.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.90f))
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            val zoomTxt = String.format(Locale.US, "Geser & cubit zoom • %.1fx", cropScale)
                            Text(zoomTxt, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurface)
                        }
                    } else if (isFreehandActive) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 12.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.92f))
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text("Gambar bentuk bebas dengan jari", fontSize = 11.sp, color = MaterialTheme.colorScheme.onPrimaryContainer)
                        }
                    } else if (overlays.isNotEmpty() && activeTab == EditorTab.TEXT) {
                        Box(
                            modifier = Modifier
                                .align(Alignment.TopCenter)
                                .padding(top = 12.dp)
                                .clip(CircleShape)
                                .background(MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.9f))
                                .padding(horizontal = 12.dp, vertical = 5.dp)
                        ) {
                            Text("Ketuk teks • Geser, cubit zoom, putar", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        if (isSaving) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.62f))
                    .clickable(enabled = false) {},
                contentAlignment = Alignment.Center
            ) {
                SaveProgressCard(
                    progress = saveProgress,
                    stageLabel = saveStage
                )
            }
        }
    }

    if (showAddTextDialog) {
        AlertDialog(
            onDismissRequest = { showAddTextDialog = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Tambah teks meme", style = MaterialTheme.typography.titleLarge) },
            text = {
                OutlinedTextField(
                    value = editingTextDraft,
                    onValueChange = { editingTextDraft = it },
                    label = { Text("Tulis teks stiker") },
                    maxLines = 3,
                    shape = RoundedCornerShape(18.dp),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        val txt = editingTextDraft.trim()
                        if (txt.isNotEmpty()) {
                            val newOv = TextOverlay(
                                id = UUID.randomUUID().toString().take(8),
                                text = txt,
                                fontId = fonts.firstOrNull()?.id ?: "meme_anton"
                            )
                            overlays = overlays + newOv
                            selectedOverlayId = newOv.id
                        }
                        showAddTextDialog = false
                    },
                    enabled = editingTextDraft.isNotBlank(),
                    shape = CircleShape
                ) { Text("Tambah", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { showAddTextDialog = false }) {
                    Text("Batal")
                }
            }
        )
    }
}

@Composable
private fun MediaToolPanel(
    isAnimatedPack: Boolean,
    hasVideo: Boolean,
    videoHasAudio: Boolean,
    includeVideoAudio: Boolean,
    videoDurationSec: Float,
    videoRange: ClosedFloatingPointRange<Float>,
    onToggleVideoAudio: () -> Unit,
    onVideoRangeChange: (ClosedFloatingPointRange<Float>) -> Unit,
    onPickImage: () -> Unit,
    onPickVideo: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            FilledTonalButton(
                onClick = onPickImage,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = CircleShape,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Icon(StixIcons.PhotoFrame, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pilih foto", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
            FilledTonalButton(
                onClick = onPickVideo,
                modifier = Modifier
                    .weight(1f)
                    .height(48.dp),
                shape = CircleShape,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (isAnimatedPack) {
                        MaterialTheme.colorScheme.primaryContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (isAnimatedPack) {
                        MaterialTheme.colorScheme.onPrimaryContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
            ) {
                Icon(StixIcons.MotionPlay, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Pilih video", fontSize = 13.sp, fontWeight = FontWeight.Medium)
            }
        }

        if (hasVideo && videoHasAudio) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = "Suara video",
                    fontSize = 12.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    ExpressiveMorphChip(
                        label = "Tanpa suara",
                        selected = !includeVideoAudio,
                        onClick = { if (includeVideoAudio) onToggleVideoAudio() }
                    )
                    ExpressiveMorphChip(
                        label = "Dengan suara",
                        selected = includeVideoAudio,
                        onClick = { if (!includeVideoAudio) onToggleVideoAudio() }
                    )
                }
            }
        }

        if (hasVideo && isAnimatedPack && videoDurationSec > 0.6f) {
            val safeMax = videoDurationSec.coerceAtLeast(0.6f)
            val safeVal = clampWaWindow(videoRange.start, videoRange.endInclusive, safeMax)
            val span = (safeVal.endInclusive - safeVal.start).coerceAtLeast(0.3f)
            val durStr = String.format(Locale.US, "%.1fs – %.1fs (%.1fs)", safeVal.start, safeVal.endInclusive, span)
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Text("Potong klip video (maks 60 dtk)", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                Text(
                    durStr,
                    style = TextStyle(fontFamily = StixMono, fontSize = 11.sp, fontWeight = FontWeight.SemiBold, color = MaterialTheme.colorScheme.primary, fontFeatureSettings = "tnum")
                )
            }
            RangeSlider(
                value = safeVal,
                onValueChange = { onVideoRangeChange(it) },
                valueRange = 0f..safeMax
            )
        }
    }
}

@Composable
private fun CropToolPanel(
    ratio: CropRatio,
    shape: CropShape,
    cornerRadius: Float,
    cropScale: Float,
    hasCropTransform: Boolean,
    hasFreehand: Boolean,
    onRatioChange: (CropRatio) -> Unit,
    onShapeChange: (CropShape) -> Unit,
    onCornerRadiusChange: (Float) -> Unit,
    onCropScaleChange: (Float) -> Unit,
    onResetCrop: () -> Unit,
    onClearFreehand: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Rasio", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(46.dp))
            CropRatio.entries.forEach { r ->
                ExpressiveMorphChip(
                    label = r.label,
                    selected = ratio == r,
                    onClick = { onRatioChange(r) }
                )
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text("Bentuk", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(46.dp))
            CropShape.entries.forEach { s ->
                ExpressiveMorphChip(
                    label = s.label,
                    selected = shape == s,
                    onClick = { onShapeChange(s) }
                )
            }
            if (shape == CropShape.FREEHAND && hasFreehand) {
                ExpressiveMorphChip(
                    label = "Reset",
                    selected = false,
                    onClick = onClearFreehand
                )
            }
        }

        if (shape != CropShape.FREEHAND) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("Zoom", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(46.dp))
                Slider(
                    value = cropScale.coerceIn(0.5f, 4.0f),
                    onValueChange = onCropScaleChange,
                    valueRange = 0.5f..4.0f,
                    modifier = Modifier.weight(1f)
                )
                if (hasCropTransform) {
                    ExpressiveMorphChip(
                        label = "Reset",
                        selected = false,
                        onClick = onResetCrop
                    )
                }
            }
        }

        if (shape == CropShape.ROUNDED) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Text("Radius", fontSize = 12.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.width(46.dp))
                Slider(
                    value = cornerRadius,
                    onValueChange = onCornerRadiusChange,
                    valueRange = 12f..200f,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun TextToolPanel(
    fonts: List<com.app.stix.data.CustomFontItem>,
    selectedOverlay: TextOverlay?,
    onAddText: () -> Unit,
    onImportFont: () -> Unit,
    onSelectFont: (String) -> Unit,
    onSelectTextColor: (Int) -> Unit,
    onSelectStrokeColor: (Int) -> Unit,
    onDeleteOverlay: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = onAddText,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
                shape = CircleShape,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Icon(StixIcons.Plus, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Teks", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            FilledTonalButton(
                onClick = onImportFont,
                modifier = Modifier
                    .weight(1.2f)
                    .height(44.dp),
                shape = CircleShape
            ) {
                Icon(StixIcons.FontImport, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("Impor font", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }
            if (selectedOverlay != null) {
                FilledTonalIconButton(
                    onClick = onDeleteOverlay,
                    modifier = Modifier.size(44.dp),
                    colors = IconButtonDefaults.filledTonalIconButtonColors(
                        containerColor = MaterialTheme.colorScheme.errorContainer,
                        contentColor = MaterialTheme.colorScheme.onErrorContainer
                    )
                ) {
                    Icon(StixIcons.Trash, contentDescription = "Hapus teks", modifier = Modifier.size(18.dp))
                }
            }
        }

        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            fonts.forEach { f ->
                ExpressiveMorphChip(
                    label = f.displayName,
                    selected = selectedOverlay?.fontId == f.id,
                    onClick = { onSelectFont(f.id) }
                )
            }
        }

        if (selectedOverlay != null) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Isi", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    TEXT_SWATCHES.forEach { c ->
                        ColorDot(
                            colorInt = c,
                            selected = selectedOverlay.textColor == c,
                            onClick = { onSelectTextColor(c) }
                        )
                    }
                }
                Row(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("Tepi", fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    listOf(0xFF101411.toInt(), 0xFFFFFFFF.toInt()).forEach { c ->
                        ColorDot(
                            colorInt = c,
                            selected = selectedOverlay.strokeColor == c,
                            onClick = { onSelectStrokeColor(c) }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun AudioToolPanel(
    audioLabel: String?,
    audioDurationSec: Float,
    audioRange: ClosedFloatingPointRange<Float>,
    videoHasAudio: Boolean,
    isRecording: Boolean,
    recordSeconds: Int,
    isPlaying: Boolean,
    onPickAudio: () -> Unit,
    onUseVideoAudio: () -> Unit,
    onToggleRecord: () -> Unit,
    onAudioRangeChange: (ClosedFloatingPointRange<Float>) -> Unit,
    onTogglePlay: () -> Unit,
    onClearAudio: () -> Unit
) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilledTonalButton(
                onClick = onPickAudio,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
                shape = CircleShape,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                    contentColor = MaterialTheme.colorScheme.onSurface
                )
            ) {
                Icon(StixIcons.MusicFile, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(Modifier.width(4.dp))
                Text("File", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }

            FilledTonalButton(
                onClick = onToggleRecord,
                modifier = Modifier
                    .weight(1f)
                    .height(44.dp),
                shape = CircleShape,
                colors = ButtonDefaults.filledTonalButtonColors(
                    containerColor = if (isRecording) {
                        MaterialTheme.colorScheme.errorContainer
                    } else {
                        MaterialTheme.colorScheme.surfaceContainerHigh
                    },
                    contentColor = if (isRecording) {
                        MaterialTheme.colorScheme.onErrorContainer
                    } else {
                        MaterialTheme.colorScheme.onSurface
                    }
                )
            ) {
                Icon(
                    if (isRecording) StixIcons.Stop else StixIcons.Mic,
                    contentDescription = null,
                    modifier = Modifier.size(16.dp)
                )
                Spacer(Modifier.width(4.dp))
                Text(if (isRecording) "Stop (${recordSeconds}s)" else "Rekam", fontSize = 12.sp, fontWeight = FontWeight.Medium)
            }

            if (videoHasAudio) {
                FilledTonalButton(
                    onClick = onUseVideoAudio,
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp),
                    shape = CircleShape
                ) {
                    Text("Dari video", fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }

        if (audioLabel != null && audioDurationSec > 0f) {
            val safeMax = audioDurationSec.coerceAtLeast(0.6f)
            val safeVal = clampWaWindow(audioRange.start, audioRange.endInclusive, safeMax)
            val span = (safeVal.endInclusive - safeVal.start).coerceAtLeast(0.3f)

            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    FilledTonalIconButton(
                        onClick = onTogglePlay,
                        modifier = Modifier.size(40.dp),
                        colors = IconButtonDefaults.filledTonalIconButtonColors(
                            containerColor = MaterialTheme.colorScheme.primaryContainer,
                            contentColor = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    ) {
                        Icon(
                            if (isPlaying) StixIcons.Stop else StixIcons.Play,
                            contentDescription = "Putar audio",
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    Column {
                        Text(
                            audioLabel,
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        val spanTxt = String.format(Locale.US, "%.1fs – %.1fs (%.1fs • Opus WA)", safeVal.start, safeVal.endInclusive, span)
                        Text(
                            spanTxt,
                            style = TextStyle(fontFamily = StixMono, fontSize = 11.sp, color = MaterialTheme.colorScheme.onSurfaceVariant, fontFeatureSettings = "tnum")
                        )
                    }
                }
                IconButton(onClick = onClearAudio) {
                    Icon(
                        StixIcons.Trash,
                        contentDescription = "Hapus audio",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }

            if (audioDurationSec > 0.8f) {
                RangeSlider(
                    value = safeVal,
                    onValueChange = onAudioRangeChange,
                    valueRange = 0f..safeMax
                )
            }
        } else {
            Text(
                text = "Pilih bagian hingga 60 dtk dari file audio, rekaman mic, atau video (otomatis dikonversi ke Ogg Opus WhatsApp).",
                fontSize = 12.sp,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ColorDot(
    colorInt: Int,
    selected: Boolean,
    onClick: () -> Unit
) {
    Box(
        modifier = Modifier
            .size(24.dp)
            .clip(CircleShape)
            .background(Color(colorInt))
            .border(
                width = if (selected) 2.5.dp else 1.dp,
                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                shape = CircleShape
            )
            .clickable(onClick = onClick)
    )
}
