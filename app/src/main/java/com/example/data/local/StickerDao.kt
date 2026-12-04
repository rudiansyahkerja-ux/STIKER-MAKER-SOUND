package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface StickerDao {
    @Transaction
    @Query("SELECT * FROM sticker_packs ORDER BY createdAt DESC")
    fun observePacksWithItems(): Flow<List<StickerPackWithItems>>

    @Transaction
    @Query("SELECT * FROM sticker_packs ORDER BY createdAt DESC")
    suspend fun getPacksWithItemsOnce(): List<StickerPackWithItems>

    @Transaction
    @Query("SELECT * FROM sticker_packs WHERE id = :packId")
    suspend fun getPackWithItemsById(packId: String): StickerPackWithItems?

    @Query("SELECT COUNT(*) FROM sticker_packs")
    suspend fun getPackCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPack(pack: StickerPackEntity)

    @Update
    suspend fun updatePack(pack: StickerPackEntity)

    @Query("DELETE FROM sticker_packs WHERE id = :packId")
    suspend fun deletePackById(packId: String)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSticker(sticker: StickerItemEntity)

    @Query("DELETE FROM sticker_items WHERE id = :stickerId")
    suspend fun deleteStickerById(stickerId: String)

    @Query("UPDATE sticker_packs SET imageDataVersion = imageDataVersion + 1 WHERE id = :packId")
    suspend fun bumpPackVersion(packId: String)
}
