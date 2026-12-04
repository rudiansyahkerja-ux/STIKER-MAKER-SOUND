package com.example.data.local

import androidx.room.Embedded
import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey
import androidx.room.Relation

@Entity(tableName = "sticker_packs")
data class StickerPackEntity(
    @PrimaryKey val id: String,
    val name: String,
    val publisher: String,
    val trayIconPath: String,
    val imageDataVersion: Int = 1,
    val createdAt: Long = System.currentTimeMillis(),
)

@Entity(
    tableName = "sticker_items",
    foreignKeys = [
        ForeignKey(
            entity = StickerPackEntity::class,
            parentColumns = ["id"],
            childColumns = ["packId"],
            onDelete = ForeignKey.CASCADE,
        )
    ],
    indices = [Index("packId")],
)
data class StickerItemEntity(
    @PrimaryKey val id: String,
    val packId: String,
    val webpPath: String,
    val emojis: String,
    val overlayText: String = "",
    val audioPath: String? = null,
    val voiceFilterName: String = "Normal",
    val audioDurationMs: Long = 0L,
    val waveformPeaks: String = "",
    val createdAt: Long = System.currentTimeMillis(),
)

data class StickerPackWithItems(
    @Embedded val pack: StickerPackEntity,
    @Relation(
        parentColumn = "id",
        entityColumn = "packId",
    )
    val stickers: List<StickerItemEntity>,
)
