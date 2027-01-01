package com.app.stix.ui.screens

import android.media.MediaPlayer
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.rememberAsyncImagePainter
import com.app.stix.data.StickerItem
import com.app.stix.data.StickerPack
import com.app.stix.data.StickerRepository
import com.app.stix.ui.components.QuietTag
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
    var showEditMeta by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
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

    fun togglePlay(item: StickerItem) {
        val soundFile = item.soundFileName ?: return
        val file = repository.getAssetFile(pack.identifier, soundFile)
        if (!file.exists()) return
        try {
            if (playingStickerId == item.id && mediaPlayer.isPlaying) {
                mediaPlayer.stop()
                playingStickerId = null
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
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pack.name,
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = StixColors.TextPrimary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        text = pack.publisher,
                        fontSize = 12.sp,
                        color = StixColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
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
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StixColors.Background)
                    .border(1.dp, StixColors.Hairline, RoundedCornerShape(0.dp))
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                if (isWhitelisted) {
                    // Pack is already in WhatsApp -> button automatically becomes "+ Tambah stiker"
                    Button(
                        onClick = onAddSticker,
                        enabled = pack.stickers.size < 30,
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp),
                        shape = RoundedCornerShape(10.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = StixColors.Accent,
                            contentColor = StixColors.OnAccent
                        )
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = if (pack.stickers.size < 30) "Tambah stiker" else "Pack penuh (30/30)",
                            fontSize = 14.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                    Text(
                        text = "Terpasang di WhatsApp — stiker baru otomatis tersinkron ke pack ini",
                        fontSize = 12.sp,
                        color = StixColors.TextMuted
                    )
                } else {
                    if (pack.stickers.size < 3) {
                        Text(
                            text = "Minimal 3 stiker agar bisa ditambahkan ke WhatsApp (${pack.stickers.size}/3)",
                            style = TextStyle(
                                fontSize = 12.sp,
                                color = StixColors.TextSecondary,
                                fontFeatureSettings = "tnum"
                            )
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
                                .height(48.dp),
                            shape = RoundedCornerShape(10.dp),
                            border = androidx.compose.foundation.BorderStroke(1.dp, StixColors.HairlineStrong),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = StixColors.TextPrimary
                            )
                        ) {
                            Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Stiker", fontSize = 14.sp, fontWeight = FontWeight.Medium)
                        }
                        Button(
                            onClick = onAddPackToWhatsApp,
                            enabled = pack.stickers.size >= 3,
                            modifier = Modifier
                                .weight(1.4f)
                                .height(48.dp),
                            shape = RoundedCornerShape(10.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = StixColors.Accent,
                                contentColor = StixColors.OnAccent,
                                disabledContainerColor = StixColors.SurfaceRaised,
                                disabledContentColor = StixColors.TextMuted
                            )
                        ) {
                            Text("Tambah pack ke WA", fontSize = 14.sp, fontWeight = FontWeight.Medium)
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
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                QuietTag(text = if (pack.isAnimatedPack) "Pack video" else "Pack foto")
                QuietTag(
                    text = "${pack.stickers.size}/30 stiker",
                    accent = isWhitelisted
                )
                if (pack.soundCount > 0) {
                    QuietTag(text = "${pack.soundCount} bersuara", accent = true)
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
                        fontSize = 14.sp,
                        color = StixColors.TextSecondary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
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
                        val isPlaying = playingStickerId == item.id

                        Box(
                            modifier = Modifier
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(12.dp))
                                .background(StixColors.Surface)
                                .border(
                                    1.dp,
                                    if (isPlaying) StixColors.Accent else StixColors.Hairline,
                                    RoundedCornerShape(12.dp)
                                )
                                .clickable(enabled = item.hasSound) { togglePlay(item) }
                                .padding(8.dp)
                        ) {
                            Image(
                                painter = rememberAsyncImagePainter(model = imgFile),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit
                            )

                            if (item.hasSound) {
                                SoundWavePill(
                                    modifier = Modifier.align(Alignment.BottomStart)
                                )
                            }

                            Box(
                                modifier = Modifier
                                    .align(Alignment.TopEnd)
                                    .size(24.dp)
                                    .clip(RoundedCornerShape(6.dp))
                                    .background(StixColors.Background.copy(alpha = 0.8f))
                                    .clickable { onDeleteSticker(item) },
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

    if (showEditMeta) {
        var newName by remember { mutableStateOf(pack.name) }
        var newAuthor by remember { mutableStateOf(pack.publisher) }
        val fieldColors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = StixColors.Accent,
            unfocusedBorderColor = StixColors.HairlineStrong,
            focusedTextColor = StixColors.TextPrimary,
            unfocusedTextColor = StixColors.TextPrimary,
            focusedLabelColor = StixColors.Accent,
            unfocusedLabelColor = StixColors.TextSecondary,
            cursorColor = StixColors.Accent
        )
        AlertDialog(
            onDismissRequest = { showEditMeta = false },
            containerColor = StixColors.Surface,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Edit info pack", color = StixColors.TextPrimary, fontSize = 18.sp) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedTextField(
                        value = newName,
                        onValueChange = { if (it.length <= 40) newName = it },
                        label = { Text("Nama pack") },
                        singleLine = true,
                        colors = fieldColors
                    )
                    OutlinedTextField(
                        value = newAuthor,
                        onValueChange = { if (it.length <= 40) newAuthor = it },
                        label = { Text("Nama author") },
                        singleLine = true,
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
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StixColors.Accent,
                        contentColor = StixColors.OnAccent
                    )
                ) { Text("Simpan") }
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
            containerColor = StixColors.Surface,
            shape = RoundedCornerShape(16.dp),
            title = { Text("Hapus pack ini?", color = StixColors.TextPrimary, fontSize = 18.sp) },
            text = {
                Text(
                    "Semua stiker dan audio di dalam ${pack.name} akan dihapus dari perangkat.",
                    color = StixColors.TextSecondary,
                    fontSize = 14.sp
                )
            },
            confirmButton = {
                Button(
                    onClick = {
                        showDeleteConfirm = false
                        onDeletePack()
                    },
                    shape = RoundedCornerShape(8.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StixColors.Danger,
                        contentColor = StixColors.TextPrimary
                    )
                ) { Text("Hapus") }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) {
                    Text("Batal", color = StixColors.TextSecondary)
                }
            }
        )
    }
}
