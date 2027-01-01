package com.app.stix.ui.screens

import android.media.MediaPlayer
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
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
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.rememberAsyncImagePainter
import coil.request.ImageRequest
import com.app.stix.data.PackMode
import com.app.stix.data.StickerItem
import com.app.stix.data.StickerPack
import com.app.stix.data.StickerRepository
import com.app.stix.ui.components.ExpressiveBadge
import com.app.stix.ui.components.SoundWavePill
import com.app.stix.ui.theme.StixColors

@Composable
fun PackDetailScreen(
    pack: StickerPack,
    isWhitelisted: Boolean,
    repository: StickerRepository,
    onBack: () -> Unit,
    onAddSticker: () -> Unit,
    onAddPackToWhatsApp: () -> Unit,
    onDeleteSticker: (StickerItem) -> Unit,
    onUpdateMeta: (name: String, author: String) -> Unit,
    onDeletePack: () -> Unit
) {
    val context = LocalContext.current
    var showEditMeta by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var pendingDeleteSticker by remember { mutableStateOf<StickerItem?>(null) }
    var playingStickerId by remember { mutableStateOf<String?>(null) }

    val mediaPlayer = remember { MediaPlayer() }
    DisposableEffect(Unit) {
        onDispose {
            try {
                if (mediaPlayer.isPlaying) mediaPlayer.stop()
                mediaPlayer.release()
            } catch (_: Exception) {
            }
        }
    }

    fun stopAudio() {
        try {
            if (mediaPlayer.isPlaying) mediaPlayer.stop()
        } catch (_: Exception) {
        }
        playingStickerId = null
    }

    fun togglePlay(item: StickerItem) {
        val soundFile = item.soundFileName ?: return
        val file = repository.getAssetFile(pack.identifier, soundFile)
        if (!file.exists()) return
        try {
            if (playingStickerId == item.id && mediaPlayer.isPlaying) {
                stopAudio()
                return
            }
            mediaPlayer.reset()
            mediaPlayer.setDataSource(file.absolutePath)
            mediaPlayer.setOnCompletionListener { playingStickerId = null }
            mediaPlayer.prepare()
            mediaPlayer.start()
            playingStickerId = item.id
        } catch (_: Exception) {
            playingStickerId = null
        }
    }

    val trayRequest = remember(pack.identifier, pack.imageDataVersion) {
        ImageRequest.Builder(context)
            .data(repository.getAssetFile(pack.identifier, pack.trayImageFile))
            .memoryCacheKey("${pack.identifier}_tray_v${pack.imageDataVersion}")
            .diskCacheKey("${pack.identifier}_tray_v${pack.imageDataVersion}")
            .build()
    }

    Scaffold(
        containerColor = StixColors.Background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 8.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                IconButton(onClick = onBack) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Rounded.ArrowBack,
                        contentDescription = "Kembali",
                        tint = StixColors.TextPrimary
                    )
                }
                Text(
                    text = "Detail pack",
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { showEditMeta = true }) {
                    Icon(
                        imageVector = Icons.Rounded.Edit,
                        contentDescription = "Edit pack",
                        tint = StixColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                IconButton(onClick = { showDeleteConfirm = true }) {
                    Icon(
                        imageVector = Icons.Rounded.DeleteOutline,
                        contentDescription = "Hapus pack",
                        tint = StixColors.TextSecondary,
                        modifier = Modifier.size(20.dp)
                    )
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
                        .padding(horizontal = 20.dp, vertical = 14.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    if (isWhitelisted) {
                        Button(
                            onClick = onAddSticker,
                            enabled = pack.stickers.size < 30,
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(52.dp),
                            shape = CircleShape,
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StixColors.Accent,
                                contentColor = StixColors.OnAccent
                            )
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(20.dp))
                            Spacer(Modifier.width(8.dp))
                            Text(
                                text = if (pack.stickers.size < 30) "Tambah stiker" else "Pack penuh (30/30)",
                                style = MaterialTheme.typography.labelLarge,
                                color = StixColors.OnAccent
                            )
                        }
                        Text(
                            text = "Terpasang di WhatsApp — stiker baru otomatis tersinkron ke pack ini",
                            fontSize = 12.sp,
                            color = StixColors.TextSecondary,
                            textAlign = TextAlign.Center,
                            modifier = Modifier.fillMaxWidth()
                        )
                    } else {
                        if (pack.stickers.size < 3) {
                            Text(
                                text = "Minimal 3 stiker untuk ditambahkan ke WhatsApp (${pack.stickers.size}/3)",
                                style = TextStyle(
                                    fontSize = 12.sp,
                                    color = StixColors.TextSecondary,
                                    fontFeatureSettings = "tnum"
                                ),
                                modifier = Modifier.padding(horizontal = 4.dp)
                            )
                        }
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            OutlinedButton(
                                onClick = onAddSticker,
                                enabled = pack.stickers.size < 30,
                                modifier = Modifier
                                    .weight(1f)
                                    .height(52.dp),
                                shape = CircleShape,
                                border = BorderStroke(1.dp, StixColors.Outline),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = StixColors.TextPrimary
                                )
                            ) {
                                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Stiker", style = MaterialTheme.typography.labelLarge)
                            }
                            Button(
                                onClick = onAddPackToWhatsApp,
                                enabled = pack.stickers.size >= 3,
                                modifier = Modifier
                                    .weight(1.45f)
                                    .height(52.dp),
                                shape = CircleShape,
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = StixColors.Accent,
                                    contentColor = StixColors.OnAccent,
                                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                                    disabledContentColor = StixColors.TextMuted
                                )
                            ) {
                                Text(
                                    "Tambah ke WA",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (pack.stickers.size >= 3) StixColors.OnAccent else StixColors.TextMuted
                                )
                            }
                        }
                    }
                }
            }
        }
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding)
        ) {
            // Expressive Pack Hero Header Card
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                shape = RoundedCornerShape(26.dp),
                color = MaterialTheme.colorScheme.surfaceContainerLow
            ) {
                Row(
                    modifier = Modifier.padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(60.dp)
                            .clip(RoundedCornerShape(18.dp))
                            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
                    ) {
                        Image(
                            painter = rememberAsyncImagePainter(model = trayRequest),
                            contentDescription = pack.name,
                            modifier = Modifier.fillMaxSize(),
                            contentScale = ContentScale.Crop
                        )
                    }
                    Column(
                        modifier = Modifier.weight(1f),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Text(
                                text = pack.name,
                                style = MaterialTheme.typography.titleLarge,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f, fill = false)
                            )
                            if (isWhitelisted) {
                                Icon(
                                    imageVector = Icons.Rounded.CheckCircle,
                                    contentDescription = "Aktif di WA",
                                    tint = StixColors.Accent,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                        }
                        Text(
                            text = pack.publisher,
                            fontSize = 13.sp,
                            color = StixColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            val modeIcon = when (pack.packMode) {
                                PackMode.PHOTO -> Icons.Rounded.Image
                                PackMode.VIDEO -> Icons.Rounded.Videocam
                                PackMode.AUDIO -> Icons.Rounded.GraphicEq
                            }
                            ExpressiveBadge(
                                text = pack.packMode.shortLabel,
                                containerColor = if (pack.packMode == PackMode.VIDEO) StixColors.VideoContainer else MaterialTheme.colorScheme.surfaceContainerHigh,
                                contentColor = if (pack.packMode == PackMode.VIDEO) StixColors.VideoAccent else StixColors.TextPrimary,
                                icon = modeIcon
                            )
                            ExpressiveBadge(
                                text = "${pack.stickers.size}/30",
                                containerColor = MaterialTheme.colorScheme.surfaceContainer,
                                contentColor = StixColors.TextSecondary
                            )
                            if (pack.soundCount > 0) {
                                ExpressiveBadge(
                                    text = "${pack.soundCount} suara",
                                    containerColor = StixColors.AccentContainer,
                                    contentColor = StixColors.AccentSoft
                                )
                            }
                        }
                    }
                }
            }

            if (pack.stickers.isEmpty()) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(horizontal = 28.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        text = "Belum ada stiker di pack ini. Tekan tombol Stiker di bawah untuk mulai mengedit.",
                        style = MaterialTheme.typography.bodyMedium,
                        textAlign = TextAlign.Center
                    )
                }
            } else {
                LazyVerticalGrid(
                    columns = GridCells.Fixed(3),
                    contentPadding = PaddingValues(horizontal = 20.dp, vertical = 12.dp),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                    modifier = Modifier.fillMaxSize()
                ) {
                    items(pack.stickers, key = { it.id }) { item ->
                        val imgFile = remember(pack.identifier, item.imageFileName) {
                            repository.getAssetFile(pack.identifier, item.imageFileName)
                        }
                        val imgReq = remember(pack.identifier, item.id) {
                            ImageRequest.Builder(context)
                                .data(imgFile)
                                .memoryCacheKey("${pack.identifier}_${item.id}")
                                .build()
                        }
                        val isPlaying = playingStickerId == item.id

                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(20.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .border(
                                    width = if (isPlaying) 2.dp else 1.dp,
                                    color = if (isPlaying) StixColors.Accent else StixColors.OutlineVariant,
                                    shape = RoundedCornerShape(20.dp)
                                )
                                .clickable(enabled = item.hasSound) { togglePlay(item) }
                                .padding(8.dp)
                        ) {
                            Image(
                                painter = rememberAsyncImagePainter(model = imgReq),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit
                            )

                            if (item.hasSound) {
                                SoundWavePill(
                                    isPlaying = isPlaying,
                                    modifier = Modifier.align(Alignment.BottomStart)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(26.dp)
                                    .clip(CircleShape)
                                    .background(StixColors.Background.copy(alpha = 0.82f))
                                    .clickable { pendingDeleteSticker = item },
                                contentAlignment = Alignment.Center
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Hapus stiker",
                                    tint = StixColors.TextSecondary,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    pendingDeleteSticker?.let { target ->
        AlertDialog(
            onDismissRequest = { pendingDeleteSticker = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Hapus stiker ini?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "Stiker dan audio terkait akan dihapus dari pack ${pack.name}.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (playingStickerId == target.id) stopAudio()
                        pendingDeleteSticker = null
                        onDeleteSticker(target)
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StixColors.Danger,
                        contentColor = StixColors.OnDanger
                    )
                ) { Text("Hapus", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { pendingDeleteSticker = null }) {
                    Text("Batal", color = StixColors.TextSecondary)
                }
            }
        )
    }

    if (showEditMeta) {
        var newName by remember { mutableStateOf(pack.name) }
        var newAuthor by remember { mutableStateOf(pack.publisher) }
        val fieldColors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = StixColors.Accent,
            unfocusedBorderColor = StixColors.Outline,
            focusedTextColor = StixColors.TextPrimary,
            unfocusedTextColor = StixColors.TextPrimary,
            focusedLabelColor = StixColors.Accent,
            unfocusedLabelColor = StixColors.TextSecondary,
            cursorColor = StixColors.Accent
        )
        AlertDialog(
            onDismissRequest = { showEditMeta = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Edit info pack", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { if (it.length <= 40) newName = it },
                        label = { Text("Nama pack") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = fieldColors
                    )
                    OutlinedTextField(
                        value = newAuthor,
                        onValueChange = { if (it.length <= 40) newAuthor = it },
                        label = { Text("Nama author") },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        colors = fieldColors
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        showEditMeta = false
                        onUpdateMeta(newName, newAuthor)
                    },
                    enabled = newName.isNotBlank() && newAuthor.isNotBlank(),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StixColors.Accent,
                        contentColor = StixColors.OnAccent
                    )
                ) { Text("Simpan", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { showEditMeta = false }) {
                    Text("Batal", color = StixColors.TextSecondary)
                }
            }
        )
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Hapus pack ini?", style = MaterialTheme.typography.titleLarge) },
            text = {
                Text(
                    "Semua stiker dan audio di dalam ${pack.name} akan dihapus dari perangkat.",
                    style = MaterialTheme.typography.bodyMedium
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        stopAudio()
                        showDeleteConfirm = false
                        onDeletePack()
                    },
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StixColors.Danger,
                        contentColor = StixColors.OnDanger
                    )
                ) { Text("Hapus", fontWeight = FontWeight.SemiBold) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Batal", color = StixColors.TextSecondary)
                }
            }
        )
    }
}
