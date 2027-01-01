package com.app.stix.ui.screens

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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Videocam
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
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
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil.compose.rememberAsyncImagePainter
import com.app.stix.data.StickerPack
import com.app.stix.data.StickerRepository
import com.app.stix.ui.components.QuietTag
import com.app.stix.ui.components.StixBrandMark
import com.app.stix.ui.theme.StixColors

@Composable
fun HomeScreen(
    packs: List<StickerPack>,
    whitelistedIds: Set<String>,
    repository: StickerRepository,
    onCreatePack: (name: String, author: String, isAnimated: Boolean) -> Unit,
    onOpenPack: (StickerPack) -> Unit
) {
    var showCreateDialog by remember { mutableStateOf(false) }

    Scaffold(
        containerColor = StixColors.Background,
        topBar = {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .statusBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 16.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StixBrandMark(size = 28.dp)
                    Text(
                        text = "Stix",
                        fontSize = 20.sp,
                        fontWeight = FontWeight.SemiBold,
                        color = StixColors.TextPrimary
                    )
                }
                Text(
                    text = "${packs.size} pack",
                    style = TextStyle(
                        fontSize = 13.sp,
                        color = StixColors.TextMuted,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
        },
        bottomBar = {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .background(StixColors.Background)
                    .border(1.dp, StixColors.Hairline, RoundedCornerShape(0.dp))
                    .navigationBarsPadding()
                    .padding(horizontal = 20.dp, vertical = 12.dp)
            ) {
                Button(
                    onClick = { showCreateDialog = true },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp),
                    shape = RoundedCornerShape(10.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = StixColors.Accent,
                        contentColor = StixColors.OnAccent
                    )
                ) {
                    Icon(
                        imageVector = Icons.Rounded.Add,
                        contentDescription = null,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        text = "Buat pack baru",
                        fontSize = 14.sp,
                        fontWeight = FontWeight.Medium
                    )
                }
            }
        }
    ) { innerPadding ->
        if (packs.isEmpty()) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding)
                    .padding(horizontal = 28.dp),
                contentAlignment = Alignment.Center
            ) {
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StixBrandMark(size = 52.dp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        text = "Belum ada pack stiker",
                        fontSize = 17.sp,
                        fontWeight = FontWeight.Medium,
                        color = StixColors.TextPrimary
                    )
                    Text(
                        text = "Buat pack pertama, isi nama author, lalu mulai edit stiker foto, video, atau stiker bersuara untuk WhatsApp.",
                        fontSize = 14.sp,
                        lineHeight = 20.sp,
                        color = StixColors.TextSecondary,
                        textAlign = androidx.compose.ui.text.style.TextAlign.Center
                    )
                }
            }
        } else {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(innerPadding),
                contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(packs, key = { it.identifier }) { pack ->
                    PackRowCard(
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
            onConfirm = { name, author, isAnimated ->
                showCreateDialog = false
                onCreatePack(name, author, isAnimated)
            }
        )
    }
}

@Composable
private fun PackRowCard(
    pack: StickerPack,
    isWhitelisted: Boolean,
    repository: StickerRepository,
    onClick: () -> Unit
) {
    val trayFile = remember(pack.identifier, pack.imageDataVersion) {
        repository.getAssetFile(pack.identifier, pack.trayImageFile)
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(StixColors.Surface)
            .border(1.dp, StixColors.Hairline, RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(10.dp))
                .background(StixColors.SurfaceRaised)
                .border(1.dp, StixColors.Hairline, RoundedCornerShape(10.dp)),
            contentAlignment = Alignment.Center
        ) {
            Image(
                painter = rememberAsyncImagePainter(model = trayFile),
                contentDescription = pack.name,
                modifier = Modifier.fillMaxSize(),
                contentScale = ContentScale.Crop
            )
        }

        Spacer(Modifier.width(14.dp))

        Column(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text(
                    text = pack.name,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.Medium,
                    color = StixColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (isWhitelisted) {
                    Box(
                        modifier = Modifier
                            .size(7.dp)
                            .clip(CircleShape)
                            .background(StixColors.Accent)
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

            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                QuietTag(text = if (pack.isAnimatedPack) "Video" else "Foto")
                if (pack.soundCount > 0) {
                    QuietTag(text = "${pack.soundCount} audio", accent = true)
                }
                Text(
                    text = "${pack.stickers.size}/30",
                    style = TextStyle(
                        fontSize = 12.sp,
                        color = StixColors.TextMuted,
                        fontFeatureSettings = "tnum"
                    )
                )
            }
        }

        Icon(
            imageVector = Icons.Rounded.ChevronRight,
            contentDescription = null,
            tint = StixColors.TextMuted,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun CreatePackDialog(
    onDismiss: () -> Unit,
    onConfirm: (name: String, author: String, isAnimated: Boolean) -> Unit
) {
    var packName by remember { mutableStateOf("") }
    var authorName by remember { mutableStateOf("") }
    var isAnimated by remember { mutableStateOf(false) }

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
        onDismissRequest = onDismiss,
        containerColor = StixColors.Surface,
        shape = RoundedCornerShape(16.dp),
        title = {
            Text(
                text = "Buat pack stiker",
                fontSize = 18.sp,
                fontWeight = FontWeight.Medium,
                color = StixColors.TextPrimary
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    value = packName,
                    onValueChange = { if (it.length <= 40) packName = it },
                    label = { Text("Nama pack") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )
                OutlinedTextField(
                    value = authorName,
                    onValueChange = { if (it.length <= 40) authorName = it },
                    label = { Text("Nama author") },
                    singleLine = true,
                    colors = fieldColors,
                    modifier = Modifier.fillMaxWidth()
                )

                Text(
                    text = "Jenis pack",
                    fontSize = 13.sp,
                    color = StixColors.TextSecondary
                )
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    PackTypeOption(
                        label = "Foto / statis",
                        selected = !isAnimated,
                        icon = Icons.Rounded.Image,
                        onClick = { isAnimated = false },
                        modifier = Modifier.weight(1f)
                    )
                    PackTypeOption(
                        label = "Video / GIF",
                        selected = isAnimated,
                        icon = Icons.Rounded.Videocam,
                        onClick = { isAnimated = true },
                        modifier = Modifier.weight(1f)
                    )
                }
                Text(
                    text = "Kedua jenis pack bisa diisi stiker bersuara hingga 10 detik.",
                    fontSize = 12.sp,
                    color = StixColors.TextMuted
                )
            }
        },
        confirmButton = {
            val valid = packName.isNotBlank() && authorName.isNotBlank()
            Button(
                onClick = { onConfirm(packName, authorName, isAnimated) },
                enabled = valid,
                shape = RoundedCornerShape(8.dp),
                colors = ButtonDefaults.buttonColors(
                    containerColor = StixColors.Accent,
                    contentColor = StixColors.OnAccent,
                    disabledContainerColor = StixColors.SurfaceRaised,
                    disabledContentColor = StixColors.TextMuted
                )
            ) {
                Text("Lanjut edit", fontWeight = FontWeight.Medium)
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
private fun PackTypeOption(
    label: String,
    selected: Boolean,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .height(44.dp)
            .clip(RoundedCornerShape(10.dp))
            .background(if (selected) StixColors.AccentTint else StixColors.SurfaceRaised)
            .border(
                1.dp,
                if (selected) StixColors.Accent else StixColors.Hairline,
                RoundedCornerShape(10.dp)
            )
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (selected) StixColors.Accent else StixColors.TextSecondary,
            modifier = Modifier.size(16.dp)
        )
        Spacer(Modifier.width(6.dp))
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = FontWeight.Medium,
            color = if (selected) StixColors.Accent else StixColors.TextSecondary,
            maxLines = 1
        )
    }
}
