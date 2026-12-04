package com.example.ui.screens

import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Movie
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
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
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.example.data.local.StickerItemEntity
import com.example.data.local.StickerPackEntity
import com.example.data.local.StickerPackWithItems
import com.example.ui.theme.WhatsAppGreen
import java.io.File

@Composable
fun PackManagerScreen(
    packs: List<StickerPackWithItems>,
    playingStickerId: String?,
    renderingVideoForId: String?,
    onCreatePack: (String, String) -> Unit,
    onUpdatePackMeta: (StickerPackEntity, String, String) -> Unit,
    onDeletePack: (String) -> Unit,
    onAddStickerToPackClick: (String) -> Unit,
    onAddToWhatsApp: (StickerPackEntity) -> Unit,
    onPlaySticker: (StickerItemEntity) -> Unit,
    onShareVoice: (StickerItemEntity) -> Unit,
    onRenderAndShareVideo: (StickerItemEntity) -> Unit,
    onDeleteSticker: (StickerItemEntity) -> Unit,
    modifier: Modifier = Modifier,
) {
    var showCreateDialog by remember { mutableStateOf(false) }
    var editingPack by remember { mutableStateOf<StickerPackEntity?>(null) }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        item {
            HeroBannerHeader(
                totalPacks = packs.size,
                totalStickers = packs.sumOf { it.stickers.size },
                onCreatePackClick = { showCreateDialog = true },
            )
        }

        if (packs.isEmpty()) {
            item {
                EmptyPacksCard(onCreatePackClick = { showCreateDialog = true })
            }
        } else {
            items(packs, key = { it.pack.id }) { packWithItems ->
                StickerPackCard(
                    packWithItems = packWithItems,
                    playingStickerId = playingStickerId,
                    renderingVideoForId = renderingVideoForId,
                    onEditClick = { editingPack = packWithItems.pack },
                    onDeletePackClick = { onDeletePack(packWithItems.pack.id) },
                    onAddStickerClick = { onAddStickerToPackClick(packWithItems.pack.id) },
                    onAddToWhatsAppClick = { onAddToWhatsApp(packWithItems.pack) },
                    onPlaySticker = onPlaySticker,
                    onShareVoice = onShareVoice,
                    onRenderAndShareVideo = onRenderAndShareVideo,
                    onDeleteSticker = onDeleteSticker,
                )
            }
        }
    }

    if (showCreateDialog) {
        PackMetaDialog(
            title = "Buat Paket Stiker Baru",
            initialName = "",
            initialPublisher = "Kreator HIHUUU",
            confirmLabel = "Buat Paket",
            onDismiss = { showCreateDialog = false },
            onConfirm = { name, pub ->
                onCreatePack(name, pub)
                showCreateDialog = false
            },
        )
    }

    editingPack?.let { target ->
        PackMetaDialog(
            title = "Edit Paket Stiker",
            initialName = target.name,
            initialPublisher = target.publisher,
            confirmLabel = "Simpan",
            onDismiss = { editingPack = null },
            onConfirm = { name, pub ->
                onUpdatePackMeta(target, name, pub)
                editingPack = null
            },
        )
    }
}

@Composable
private fun HeroBannerHeader(
    totalPacks: Int,
    totalStickers: Int,
    onCreatePackClick: () -> Unit,
) {
    Card(
        shape = RoundedCornerShape(22.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .background(
                    Brush.linearGradient(
                        listOf(
                            MaterialTheme.colorScheme.primary.copy(alpha = 0.16f),
                            MaterialTheme.colorScheme.secondary.copy(alpha = 0.12f),
                            MaterialTheme.colorScheme.surface,
                        )
                    )
                )
                .padding(18.dp),
        ) {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "HIHUUU",
                            style = MaterialTheme.typography.displaySmall,
                            color = MaterialTheme.colorScheme.primary,
                        )
                        Text(
                            text = "Sound Sticker Studio • Foto, Audio & Video untuk WhatsApp",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                    Button(
                        onClick = onCreatePackClick,
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 10.dp),
                        modifier = Modifier.testTag("create_pack_button"),
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(4.dp))
                        Text("Paket Baru")
                    }
                }

                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    StatBadge(label = "$totalPacks Paket")
                    StatBadge(label = "$totalStickers Stiker")
                    StatBadge(label = "Dual-Output WA")
                }
            }
        }
    }
}

@Composable
private fun StatBadge(label: String) {
    Surface(
        shape = RoundedCornerShape(8.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHighest,
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
        )
    }
}

@Composable
private fun StickerPackCard(
    packWithItems: StickerPackWithItems,
    playingStickerId: String?,
    renderingVideoForId: String?,
    onEditClick: () -> Unit,
    onDeletePackClick: () -> Unit,
    onAddStickerClick: () -> Unit,
    onAddToWhatsAppClick: () -> Unit,
    onPlaySticker: (StickerItemEntity) -> Unit,
    onShareVoice: (StickerItemEntity) -> Unit,
    onRenderAndShareVideo: (StickerItemEntity) -> Unit,
    onDeleteSticker: (StickerItemEntity) -> Unit,
) {
    val pack = packWithItems.pack
    val stickers = packWithItems.stickers
    val isReadyForWhatsApp = stickers.size >= 3

    Card(
        shape = RoundedCornerShape(22.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
        modifier = Modifier.testTag("pack_card_${pack.id}"),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHighest,
                    modifier = Modifier.size(54.dp),
                ) {
                    AsyncImage(
                        model = File(pack.trayIconPath),
                        contentDescription = "Ikon paket ${pack.name}",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(4.dp),
                    )
                }

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = pack.name,
                        style = MaterialTheme.typography.titleMedium,
                        fontWeight = FontWeight.Bold,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    Text(
                        text = "Oleh ${pack.publisher} • ${stickers.size}/30 stiker",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }

                IconButton(
                    onClick = onEditClick,
                    modifier = Modifier.testTag("edit_pack_${pack.id}"),
                ) {
                    Icon(Icons.Default.Edit, contentDescription = "Edit paket")
                }
                IconButton(
                    onClick = onDeletePackClick,
                    modifier = Modifier.testTag("delete_pack_${pack.id}"),
                ) {
                    Icon(
                        Icons.Default.DeleteOutline,
                        contentDescription = "Hapus paket",
                        tint = MaterialTheme.colorScheme.secondary,
                    )
                }
            }

            if (stickers.isEmpty()) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surfaceContainerHigh,
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable { onAddStickerClick() }
                        .padding(vertical = 2.dp),
                ) {
                    Row(
                        modifier = Modifier.padding(16.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
                        Spacer(Modifier.width(8.dp))
                        Text(
                            text = "Tambahkan stiker pertama ke paket ini",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            } else {
                LazyRow(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(stickers, key = { it.id }) { sticker ->
                        StickerTileCard(
                            sticker = sticker,
                            isPlaying = playingStickerId == sticker.id,
                            isRenderingVideo = renderingVideoForId == sticker.id,
                            onTapSticker = { onPlaySticker(sticker) },
                            onShareVoice = { onShareVoice(sticker) },
                            onRenderVideo = { onRenderAndShareVideo(sticker) },
                            onDelete = { onDeleteSticker(sticker) },
                        )
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                OutlinedButton(
                    onClick = onAddStickerClick,
                    modifier = Modifier
                        .weight(0.42f)
                        .testTag("add_sticker_${pack.id}"),
                ) {
                    Icon(Icons.Default.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Stiker")
                }

                Button(
                    onClick = onAddToWhatsAppClick,
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (isReadyForWhatsApp) WhatsAppGreen else MaterialTheme.colorScheme.surfaceContainerHighest,
                        contentColor = if (isReadyForWhatsApp) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                    ),
                    modifier = Modifier
                        .weight(0.58f)
                        .testTag("export_whatsapp_${pack.id}"),
                ) {
                    Icon(
                        Icons.AutoMirrored.Filled.Send,
                        contentDescription = null,
                        modifier = Modifier.size(16.dp),
                    )
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = if (isReadyForWhatsApp) {
                            "Tambah ke WhatsApp"
                        } else {
                            "Butuh ${3 - stickers.size} lagi utk WA"
                        },
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                }
            }
        }
    }
}

@Composable
private fun StickerTileCard(
    sticker: StickerItemEntity,
    isPlaying: Boolean,
    isRenderingVideo: Boolean,
    onTapSticker: () -> Unit,
    onShareVoice: () -> Unit,
    onRenderVideo: () -> Unit,
    onDelete: () -> Unit,
) {
    val scale by animateFloatAsState(
        targetValue = if (isPlaying) 1.07f else 1f,
        animationSpec = spring(dampingRatio = Spring.DampingRatioMediumBouncy),
        label = "stickerBounce",
    )

    Card(
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (isPlaying) {
                MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)
            } else {
                MaterialTheme.colorScheme.surfaceContainerHigh
            }
        ),
        border = BorderStroke(
            width = if (isPlaying) 1.5.dp else 1.dp,
            color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outline,
        ),
        modifier = Modifier
            .width(152.dp)
            .testTag("sticker_tile_${sticker.id}"),
    ) {
        Column(
            modifier = Modifier.padding(10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(118.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(MaterialTheme.colorScheme.background)
                    .clickable(onClick = onTapSticker),
                contentAlignment = Alignment.Center,
            ) {
                AsyncImage(
                    model = File(sticker.webpPath),
                    contentDescription = "Stiker ${sticker.overlayText}",
                    contentScale = ContentScale.Fit,
                    modifier = Modifier
                        .size(106.dp)
                        .scale(scale),
                )

                if (!sticker.audioPath.isNullOrBlank()) {
                    Surface(
                        shape = CircleShape,
                        color = if (isPlaying) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(6.dp)
                            .size(28.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                imageVector = if (isPlaying) Icons.Default.Stop else Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = if (isPlaying) "Hentikan suara" else "Putar suara",
                                tint = if (isPlaying) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.primary,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(
                    text = if (sticker.audioDurationMs > 0) {
                        "${"%.1f".format(sticker.audioDurationMs / 1000f)}s • ${sticker.voiceFilterName}"
                    } else {
                        "Tanpa audio"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
                IconButton(
                    onClick = onDelete,
                    modifier = Modifier
                        .size(28.dp)
                        .testTag("delete_sticker_${sticker.id}"),
                ) {
                    Icon(
                        Icons.Default.DeleteOutline,
                        contentDescription = "Hapus stiker",
                        tint = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(16.dp),
                    )
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clickable(enabled = !sticker.audioPath.isNullOrBlank(), onClick = onShareVoice)
                        .testTag("share_voice_${sticker.id}"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    ) {
                        Icon(
                            Icons.Default.GraphicEq,
                            contentDescription = "Kirim Voice Note",
                            tint = MaterialTheme.colorScheme.tertiary,
                            modifier = Modifier.size(14.dp),
                        )
                        Spacer(Modifier.width(4.dp))
                        Text(
                            text = "Voice",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.tertiary,
                        )
                    }
                }

                Surface(
                    shape = RoundedCornerShape(10.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    modifier = Modifier
                        .weight(1f)
                        .height(36.dp)
                        .clickable(enabled = !isRenderingVideo, onClick = onRenderVideo)
                        .testTag("share_video_${sticker.id}"),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.Center,
                        modifier = Modifier.padding(horizontal = 6.dp),
                    ) {
                        if (isRenderingVideo) {
                            CircularProgressIndicator(
                                strokeWidth = 2.dp,
                                color = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(14.dp),
                            )
                        } else {
                            Icon(
                                Icons.Default.Movie,
                                contentDescription = "Render Video MP4",
                                tint = MaterialTheme.colorScheme.secondary,
                                modifier = Modifier.size(14.dp),
                            )
                            Spacer(Modifier.width(4.dp))
                            Text(
                                text = "MP4",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.secondary,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun EmptyPacksCard(onCreatePackClick: () -> Unit) {
    Card(
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(28.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Icon(
                imageVector = Icons.Default.GraphicEq,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(44.dp),
            )
            Text(
                text = "Belum Ada Paket Stiker",
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                text = "Buat paket pertamamu, tambahkan minimal 3 stiker bersuara, lalu kirim ke WhatsApp!",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            Button(onClick = onCreatePackClick) {
                Text("Buat Paket Sekarang")
            }
        }
    }
}

@Composable
private fun PackMetaDialog(
    title: String,
    initialName: String,
    initialPublisher: String,
    confirmLabel: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit,
) {
    var name by remember { mutableStateOf(initialName) }
    var publisher by remember { mutableStateOf(initialPublisher) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("Nama Paket") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pack_name_input"),
                )
                OutlinedTextField(
                    value = publisher,
                    onValueChange = { publisher = it },
                    label = { Text("Nama Pembuat / Kreator") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("pack_publisher_input"),
                )
            }
        },
        confirmButton = {
            Button(
                onClick = { onConfirm(name, publisher) },
                modifier = Modifier.testTag("pack_dialog_confirm"),
            ) {
                Text(confirmLabel)
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Batal")
            }
        },
    )
}
