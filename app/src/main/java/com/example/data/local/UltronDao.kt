package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import kotlinx.coroutines.flow.Flow

@Dao
interface MemoryDao {
    @Query("SELECT * FROM personal_memories ORDER BY updatedAt DESC")
    fun observeAll(): Flow<List<MemoryEntity>>

    @Query("SELECT * FROM personal_memories")
    suspend fun getAllSnapshot(): List<MemoryEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(memory: MemoryEntity): Long

    @Update
    suspend fun update(memory: MemoryEntity)

    @Query("UPDATE personal_memories SET accessCount = accessCount + 1 WHERE id = :id")
    suspend fun incrementAccess(id: Long)

    @Query("DELETE FROM personal_memories WHERE id = :id")
    suspend fun deleteById(id: Long)

    @Query("DELETE FROM personal_memories")
    suspend fun clearAll()
}

@Dao
interface ConversationDao {
    @Query("SELECT * FROM conversation_messages ORDER BY timestamp ASC")
    fun observeAll(): Flow<List<ConversationMessageEntity>>

    @Query("SELECT * FROM conversation_messages ORDER BY timestamp DESC LIMIT :limit")
    suspend fun getRecent(limit: Int = 12): List<ConversationMessageEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(message: ConversationMessageEntity): Long

    @Query("SELECT * FROM conversation_messages WHERE timestamp >= :from AND timestamp < :to ORDER BY timestamp ASC LIMIT 400")
    suspend fun between(from: Long, to: Long): List<ConversationMessageEntity>

    @Query("DELETE FROM conversation_messages WHERE timestamp >= :since")
    suspend fun deleteSince(since: Long)

    @Query("DELETE FROM conversation_messages")
    suspend fun clearAll()
}

@Dao
interface CallReceptionDao {
    @Query("SELECT * FROM call_receptions ORDER BY timestamp DESC")
    fun observeAll(): Flow<List<CallReceptionEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: CallReceptionEntity): Long

    @Query("UPDATE call_receptions SET isReviewed = 1 WHERE id = :id")
    suspend fun markReviewed(id: Long)

    @Query("DELETE FROM call_receptions WHERE id = :id")
    suspend fun deleteById(id: Long)
}

@Dao
interface TaskHistoryDao {
    @Query("SELECT * FROM task_history ORDER BY timestamp DESC LIMIT 100")
    fun observeAll(): Flow<List<TaskHistoryEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insert(entry: TaskHistoryEntity): Long

    @Query("SELECT * FROM task_history ORDER BY timestamp DESC LIMIT :limit")
    suspend fun recent(limit: Int): List<TaskHistoryEntity>

    @Query("DELETE FROM task_history WHERE timestamp >= :since")
    suspend fun deleteSince(since: Long)

    @Query("DELETE FROM task_history")
    suspend fun clearAll()
}
