package com.example.data.local

import androidx.room.ColumnInfo
import androidx.room.Entity
import androidx.room.PrimaryKey

@Entity(tableName = "personal_memories")
data class MemoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val content: String,
    val category: String, // Preference, Instruction, Contact, Task, Context
    val tags: String = "",
    @ColumnInfo(typeAffinity = ColumnInfo.BLOB)
    val embedding: ByteArray,
    val importance: Int = 3,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val accessCount: Int = 0
) {
    override fun equals(other: Any?): Boolean {
        if (this === other) return true
        if (other !is MemoryEntity) return false
        return id == other.id &&
            title == other.title &&
            content == other.content &&
            category == other.category &&
            tags == other.tags &&
            embedding.contentEquals(other.embedding) &&
            importance == other.importance &&
            createdAt == other.createdAt &&
            updatedAt == other.updatedAt &&
            accessCount == other.accessCount
    }

    override fun hashCode(): Int {
        var result = id.hashCode()
        result = 31 * result + title.hashCode()
        result = 31 * result + content.hashCode()
        result = 31 * result + category.hashCode()
        result = 31 * result + tags.hashCode()
        result = 31 * result + embedding.contentHashCode()
        result = 31 * result + importance
        result = 31 * result + createdAt.hashCode()
        result = 31 * result + updatedAt.hashCode()
        result = 31 * result + accessCount
        return result
    }
}

@Entity(tableName = "conversation_messages")
data class ConversationMessageEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val role: String, // "user" or "ultron"
    val content: String,
    val providerUsed: String = "Gemini",
    val sourcesJson: String = "", // JSON array of {title, url}
    val actionType: String = "NONE",
    val actionLabel: String = "",
    val actionPayload: String = "",
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "call_receptions")
data class CallReceptionEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val callerName: String,
    val callerNumber: String,
    val reason: String,
    val importantDetails: String,
    val priority: String, // CRITICAL, HIGH, NORMAL, LOW_SPAM
    val callbackRecommendation: String,
    val suggestedAction: String,
    val hinglishSummary: String,
    val transcript: String,
    val isReviewed: Boolean = false,
    val timestamp: Long = System.currentTimeMillis()
)

@Entity(tableName = "task_history")
data class TaskHistoryEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val category: String, // Voice, Device Control, Research, Call Receptionist, Memory
    val detail: String,
    val provider: String,
    val status: String, // COMPLETED, CONFIRM_REQUIRED, UNSUPPORTED, FAILED
    val timestamp: Long = System.currentTimeMillis()
)
