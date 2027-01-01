package com.app.stix.ui.screens

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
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
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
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
import com.app.stix.data.StickerPack
import com.app.stix.data.StickerRepository
import com.app.stix.ui.components.ExpressiveBadge
import com.app.stix.ui.components.ExpressiveMorphChip
import com.app.stix.ui.components.StixBrandMark
import com.app.stix.ui.theme.StixColors

private enum class HomeFilter(val label: String) {
    ALL("Semua"),
    PHOTO("Foto"),
    VIDEO("Video"),
    AUDIO("Audio")
}

@Composable
fun HomeScreen(
    packs: List<StickerPack>,
    whitelistedIds: Set<String>,
    repository: StickerRepository,
    onCreatePack: (name: String, author: String, mode: PackMode, isAnimated: Boolean) -> Unit,
    onOpenPack: (StickerPack) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var activeFilter by remember { mutableStateOf(HomeFilter.ALL) }

    val filteredPacks = remember(packs, activeFilter) {
        when (activeFilter) {
            HomeFilter.ALL -> packs
            HomeFilter.PHOTO -> packs.filter { it.packMode == PackMode.PHOTO }
            HomeFilter.VIDEO -> packs.filter { it.packMode == PackMode.VIDEO }
            HomeFilter.AUDIO -> packs.filter { it.packMode == PackMode.AUDIO || it.soundCount > 0 }
        }
    }

    Scaffold(
        containerColor = StixColors.Background,
        topBar = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(top = 16.dp, bottom = 8.dp)
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StixBrandMark(size = 34.dp)
                        Column {
                            Text(
                                text = "Stix",
                                style = MaterialTheme.typography.headlineMedium
                            )
                            Text(
                                text = "Studio stiker WhatsApp",
                                fontSize = 12.sp,
                                color = StixColors.TextSecondary
                            )
                        }
                    }
                    ExpressiveBadge(
                        text = "${packs.size} pack",
                        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                        contentColor = StixColors.TextPrimary
                    )
                }

                Spacer(Modifier.height(14.dp))

                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 20.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    HomeFilter.entries.forEach { f ->
                        val icon = when (f) {
                            HomeFilter.ALL -> null
                            HomeFilter.PHOTO -> Icons.Rounded.Image
                            HomeFilter.VIDEO -> Icons.Rounded.Videocam
                            HomeFilter.AUDIO -> Icons.Rounded.GraphicEq
                        }
                        ExpressiveMorphChip(
                            label = f.label,
                            selected = activeFilter == f,
                            icon = icon,
                            onClick = { activeFilter = f }
                        )
                    }
                }
            }
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StixColors.Background)
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Button(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(54.dp),
                    shape = CircleShape,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StixColors.Accent,
                        contentColor = StixColors.OnAccent
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Buat pack baru",
                        style = MaterialTheme.typography.labelLarge,
                        color = StixColors.OnAccent
                    )
                }
            }
        }
    ) { innerPadding ->
        if (filteredPacks.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                Surface(
                    shape = RoundedCornerShape(28.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerLow,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(
                        modifier = Modifier.padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        StixBrandMark(size = 56.dp)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = if (packs.isEmpty()) "Belum ada pack stiker" else "Belum ada pack di kategori ${activeFilter.label}",
                            style = MaterialTheme.typography.titleLarge,
                            textAlign = TextAlign.Center
                        )
                        Text(
                            text = "Pilih jenis pack Foto, Video, atau Audio hingga 60 detik, lalu mulai kreasikan stikermu langsung ke WhatsApp.",
                            style = MaterialTheme.typography.bodyMedium,
                            textAlign = TextAlign.Center
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                items(filteredPacks, key = { it.identifier }) { pack ->
                    ExpressivePackCard(
                        pack = pack,
                        isWhitelisted = whitelistedIds.contains(pack.identifier),
                        repository = repository,
                        onClick = { onOpenPack(pack) }
                    )
                }
            }
        }
    }

    if (showCreateDialog) {
        CreatePackDialog(
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, author, mode, isAnimated ->
                showCreateDialog = false
                onCreatePack(name, author, mode, isAnimated)
            }
        )
    }
}

@Composable
private fun ExpressivePackCard(
    pack: StickerPack,
    isWhitelisted: Boolean,
    repository: StickerRepository,
    onClick: () -> Unit
) {
    val context = LocalContext.current
    val trayFile = remember(pack.identifier, pack.imageDataVersion) {
        repository.getAssetFile(pack.identifier, pack.trayImageFile)
    }
    val trayRequest = remember(pack.identifier, pack.imageDataVersion) {
        ImageRequest.Builder(context)
            .data(trayFile)
            .memoryCacheKey("${pack.identifier}_tray_v${pack.imageDataVersion}")
            .diskCacheKey("${pack.identifier}_tray_v${pack.imageDataVersion}")
            .build()
    }

    val (modeBg, modeFg, modeIcon) = when (pack.packMode) {
        PackMode.PHOTO -> Triple(
            MaterialTheme.colorScheme.surfaceContainerHigh,
            StixColors.TextPrimary,
            Icons.Rounded.Image
        )
        PackMode.VIDEO -> Triple(
            StixColors.VideoContainer,
            StixColors.VideoAccent,
            Icons.Rounded.Videocam
        )
        PackMode.AUDIO -> Triple(
            StixColors.AudioContainer,
            StixColors.AudioAccent,
            Icons.Rounded.GraphicEq
        )
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(26.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(26.dp),
        color = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(18.dp))
                        .background(MaterialTheme.colorScheme.surfaceContainerHigh),
                    contentAlignment = Alignment.Center
                ) {
                    Image(
                        painter = rememberAsyncImagePainter(model = trayRequest),
                        contentDescription = pack.name,
                        modifier = Modifier.fillMaxSize(),
                        contentScale = ContentScale.Crop
                    )
                }

                Spacer(Modifier.width(14.dp))

                Column(
                    modifier = Modifier.weight(1f),
                    verticalArrangement = Arrangement.spacedBy(3.dp)
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = pack.name,
                            style = MaterialTheme.typography.titleMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.weight(1f, fill = false)
                        )
                        if (isWhitelisted) {
                            Icon(
                                imageVector = Icons.Rounded.CheckCircle,
                                contentDescription = "Terpasang di WhatsApp",
                                tint = StixColors.Accent,
                                modifier = Modifier.size(16.dp)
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
                }

                Icon(
                    imageVector = Icons.Rounded.ChevronRight,
                    contentDescription = null,
                    tint = StixColors.TextMuted,
                    modifier = Modifier.size(22.dp)
                )
            }

            // Semantic tags row
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                ExpressiveBadge(
                    text = pack.packMode.shortLabel,
                    containerColor = modeBg,
                    contentColor = modeFg,
                    icon = modeIcon
                )
                if (pack.soundCount > 0) {
                    ExpressiveBadge(
                        text = "${pack.soundCount} suara",
                        containerColor = StixColors.AccentContainer,
                        contentColor = StixColors.AccentSoft
                    )
                }
                ExpressiveBadge(
                    text = "${pack.stickers.size}/30",
                    containerColor = MaterialTheme.colorScheme.surfaceContainer,
                    contentColor = StixColors.TextSecondary
                )
            }

            // 4-sticker preview strip
            if (pack.stickers.isNotEmpty()) {
                val previewItems = remember(pack.stickers) { pack.stickers.take(4) }
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    previewItems.forEach { item ->
                        val f = remember(pack.identifier, item.imageFileName) {
                            repository.getAssetFile(pack.identifier, item.imageFileName)
                        }
                        val req = remember(pack.identifier, item.id) {
                            ImageRequest.Builder(context)
                                .data(f)
                                .memoryCacheKey("${pack.identifier}_${item.id}")
                                .build()
                        }
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainer)
                                .padding(6.dp)
                        ) {
                            Image(
                                painter = rememberAsyncImagePainter(model = req),
                                contentDescription = null,
                                modifier = Modifier.fillMaxSize(),
                                contentScale = ContentScale.Fit
                            )
                            if (item.hasSound) {
                                Box(
                                    modifier = Modifier
                                        .align(Alignment.BottomEnd)
                                        .size(16.dp)
                                        .clip(CircleShape)
                                        .background(StixColors.Accent),
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(
                                        imageVector = Icons.Rounded.GraphicEq,
                                        contentDescription = null,
                                        tint = StixColors.OnAccent,
                                        modifier = Modifier.size(10.dp)
                                    )
                                }
                            }
                        }
                    }
                    repeat((4 - previewItems.size).coerceAtLeast(0)) {
                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .clip(RoundedCornerShape(16.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLowest.copy(alpha = 0.5f))
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CreatePackDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, author: String, mode: PackMode, isAnimated: Boolean) -> Unit
) {
    var packName by remember { mutableStateOf("") }
    var authorName by remember { mutableStateOf("") }
    var selectedMode by remember { mutableStateOf(PackMode.PHOTO) }
    var audioUsesVideo by remember { mutableStateOf(false) }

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
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        title = {
            Text(
                text = "Buat pack stiker",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = packName,
                    onValueChange = { if (it.length <= 40) packName = it },
                    label = { Text("Nama pack") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = authorName,
                    onValueChange = { if (it.length <= 40) authorName = it },
                    label = { Text("Nama author") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Pilih jenis pack",
                    style = MaterialTheme.typography.labelMedium,
                    color = StixColors.TextSecondary
                )

                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    PackModeOptionCard(
                        title = "Stiker Foto",
                        subtitle = "Gambar statis tajam, bisa tambah teks & suara opsional",
                        icon = Icons.Rounded.Image,
                        selected = selectedMode == PackMode.PHOTO,
                        onClick = { selectedMode = PackMode.PHOTO }
                    )
                    PackModeOptionCard(
                        title = "Stiker Video / GIF",
                        subtitle = "Klip animasi hingga 60 dtk, suara video otomatis ikut",
                        icon = Icons.Rounded.Videocam,
                        selected = selectedMode == PackMode.VIDEO,
                        onClick = { selectedMode = PackMode.VIDEO }
                    )
                    PackModeOptionCard(
                        title = "Stiker Audio",
                        subtitle = "Fokus stiker bersuara hingga 60 dtk (file / rekam / video)",
                        icon = Icons.Rounded.GraphicEq,
                        selected = selectedMode == PackMode.AUDIO,
                        onClick = { selectedMode = PackMode.AUDIO }
                    )
                }

                if (selectedMode == PackMode.AUDIO) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        ExpressiveMorphChip(
                            label = "Foto + Audio",
                            selected = !audioUsesVideo,
                            onClick = { audioUsesVideo = false },
                            modifier = Modifier.weight(1f)
                        )
                        ExpressiveMorphChip(
                            label = "Video + Audio",
                            selected = audioUsesVideo,
                            onClick = { audioUsesVideo = true },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }
            }
        },
        confirmButton = {
            val valid = packName.isNotBlank() && authorName.isNotBlank()
            val isAnim = when (selectedMode) {
                PackMode.PHOTO -> false
                PackMode.VIDEO -> true
                PackMode.AUDIO -> audioUsesVideo
            }
            Button(
                onClick = { onConfirm(packName, authorName, selectedMode, isAnim) },
                enabled = valid,
                shape = CircleShape,
                colors = ButtonDefaults.buttonColors(
                    containerColor = StixColors.Accent,
                    contentColor = StixColors.OnAccent,
                    disabledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    disabledContentColor = StixColors.TextMuted
                )
            ) {
                Text("Lanjut edit", fontWeight = FontWeight.SemiBold)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal", color = StixColors.TextSecondary)
            }
        }
    )
}

@Composable
private fun PackModeOptionCard(
    title: String,
    subtitle: String,
    icon: ImageVector,
    selected: Boolean,
    onClick: () -> Unit
) {
    val corner by animateDpAsState(
        targetValue = if (selected) 20.dp else 14.dp,
        animationSpec = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow),
        label = "mode_card_corner"
    )
    val bg by animateColorAsState(
        targetValue = if (selected) StixColors.AccentContainer else MaterialTheme.colorScheme.surfaceContainer,
        label = "mode_card_bg"
    )
    val borderColor by animateColorAsState(
        targetValue = if (selected) StixColors.Accent else Color.Transparent,
        label = "mode_card_border"
    )

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(corner))
            .background(bg)
            .border(1.5.dp, borderColor, RoundedCornerShape(corner))
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Box(
            modifier = Modifier
                .size(34.dp)
                .clip(CircleShape)
                .background(if (selected) StixColors.Accent else MaterialTheme.colorScheme.surfaceContainerHighest),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = if (selected) StixColors.OnAccent else StixColors.TextSecondary,
                modifier = Modifier.size(18.dp)
            )
        }
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
                color = if (selected) StixColors.AccentSoft else StixColors.TextPrimary
            )
            Text(
                text = subtitle,
                fontSize = 11.sp,
                lineHeight = 14.sp,
                color = if (selected) StixColors.AccentSoft.copy(alpha = 0.8f) else StixColors.TextSecondary
            )
        }
    }
}
