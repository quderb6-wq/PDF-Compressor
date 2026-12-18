package com.example.database

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import kotlinx.coroutines.flow.Flow

@Dao
interface CompressionHistoryDao {
    @Query("SELECT * FROM compression_history ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<CompressionHistory>>

    @Query("SELECT * FROM compression_history ORDER BY timestamp DESC LIMIT :limit")
    fun observeRecent(limit: Int): Flow<List<CompressionHistory>>

    @Query("SELECT * FROM compression_history WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): CompressionHistory?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(record: CompressionHistory): Long

    @Delete
    suspend fun delete(record: CompressionHistory)

    @Query("DELETE FROM compression_history WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("SELECT * FROM compression_history ORDER BY timestamp DESC")
    suspend fun getAllOnce(): List<CompressionHistory>

    @Query("DELETE FROM compression_history")
    suspend fun deleteAll()
}
