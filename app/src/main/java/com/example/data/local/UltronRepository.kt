package com.example.data.local

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.withContext

data class ScoredMemory(
    val memory: MemoryEntity,
    val similarity: Float
)

class UltronRepository(database: UltronDatabase) {
    private val memoryDao = database.memoryDao()
    private val conversationDao = database.conversationDao()
    private val callReceptionDao = database.callReceptionDao()
    private val taskHistoryDao = database.taskHistoryDao()

    val memories: Flow<List<MemoryEntity>> = memoryDao.observeAll()
    val messages: Flow<List<ConversationMessageEntity>> = conversationDao.observeAll()
    val callReceptions: Flow<List<CallReceptionEntity>> = callReceptionDao.observeAll()
    val taskHistory: Flow<List<TaskHistoryEntity>> = taskHistoryDao.observeAll()

    suspend fun saveMemory(
        title: String,
        content: String,
        category: String,
        tags: String = "",
        importance: Int = 3
    ): Long = withContext(Dispatchers.Default) {
        val cleanContent = content.trim()
        val cleanTitle = title.trim().ifBlank { cleanContent.take(44) }
        val vector = LocalVectorEngine.embed("$cleanTitle $cleanContent", tags, category)
        val bytes = LocalVectorEngine.floatArrayToBytes(vector)

        val existing = memoryDao.getAllSnapshot()
        val duplicate = existing.firstOrNull { item ->
            LocalVectorEngine.cosineSimilarity(
                vector,
                LocalVectorEngine.bytesToFloatArray(item.embedding)
            ) >= 0.94f
        }
        if (duplicate != null) {
            memoryDao.incrementAccess(duplicate.id)
            return@withContext duplicate.id
        }

        memoryDao.insert(
            MemoryEntity(
                title = cleanTitle,
                content = cleanContent,
                category = category.ifBlank { "Context" },
                tags = tags.trim(),
                embedding = bytes,
                importance = importance.coerceIn(1, 5)
            )
        )
    }

    suspend fun updateMemory(
        existing: MemoryEntity,
        newTitle: String,
        newContent: String,
        newCategory: String,
        newTags: String
    ) = withContext(Dispatchers.Default) {
        val cleanTitle = newTitle.trim().ifBlank { newContent.trim().take(44) }
        val cleanContent = newContent.trim()
        val vector = LocalVectorEngine.embed("$cleanTitle $cleanContent", newTags, newCategory)
        memoryDao.update(
            existing.copy(
                title = cleanTitle,
                content = cleanContent,
                category = newCategory.ifBlank { existing.category },
                tags = newTags.trim(),
                embedding = LocalVectorEngine.floatArrayToBytes(vector),
                updatedAt = System.currentTimeMillis()
            )
        )
    }

    suspend fun recallMemories(
        query: String,
        topK: Int = 5,
        minScore: Float = 0.14f,
        markAccessed: Boolean = true
    ): List<ScoredMemory> = withContext(Dispatchers.Default) {
        val q = query.trim()
        if (q.isBlank()) return@withContext emptyList()
        val qVec = LocalVectorEngine.embed(q)
        val ranked = memoryDao.getAllSnapshot()
            .mapNotNull { entity ->
                val sim = LocalVectorEngine.cosineSimilarity(
                    qVec,
                    LocalVectorEngine.bytesToFloatArray(entity.embedding)
                )
                if (sim >= minScore) ScoredMemory(entity, sim) else null
            }
            .sortedByDescending { it.similarity + (it.memory.importance * 0.015f) }
            .take(topK)

        if (markAccessed) {
            ranked.forEach { memoryDao.incrementAccess(it.memory.id) }
        }
        ranked
    }

    suspend fun deleteMemory(id: Long) = memoryDao.deleteById(id)

    suspend fun clearAllMemories() = memoryDao.clearAll()

    suspend fun addMessage(
        role: String,
        content: String,
        providerUsed: String = "Gemini",
        sourcesJson: String = "",
        actionType: String = "NONE",
        actionLabel: String = "",
        actionPayload: String = ""
    ): Long = conversationDao.insert(
        ConversationMessageEntity(
            role = role,
            content = content,
            providerUsed = providerUsed,
            sourcesJson = sourcesJson,
            actionType = actionType,
            actionLabel = actionLabel,
            actionPayload = actionPayload
        )
    )

    suspend fun getRecentMessages(limit: Int = 10): List<ConversationMessageEntity> {
        return conversationDao.getRecent(limit).reversed()
    }

    suspend fun clearConversation() = conversationDao.clearAll()

    suspend fun saveCallReception(entry: CallReceptionEntity): Long = callReceptionDao.insert(entry)

    suspend fun markCallReviewed(id: Long) = callReceptionDao.markReviewed(id)

    suspend fun deleteCallReception(id: Long) = callReceptionDao.deleteById(id)

    suspend fun logTask(
        title: String,
        category: String,
        detail: String,
        provider: String,
        status: String = "COMPLETED"
    ): Long = taskHistoryDao.insert(
        TaskHistoryEntity(
            title = title,
            category = category,
            detail = detail,
            provider = provider,
            status = status
        )
    )

    suspend fun clearTaskHistory() = taskHistoryDao.clearAll()
}
