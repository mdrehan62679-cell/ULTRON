package com.example.data.local

import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlin.math.sqrt

/**
 * On-device 256-dimensional semantic vector engine supporting English, Hindi (Devanagari),
 * and Hinglish tokenization for local long-term memory recall.
 */
object LocalVectorEngine {
    const val VECTOR_DIMENSION = 256

    private val stopWords = setOf(
        "a", "an", "and", "are", "as", "at", "be", "but", "by", "for", "from", "has",
        "have", "i", "if", "in", "is", "it", "me", "my", "of", "on", "or", "the", "this",
        "to", "was", "we", "what", "when", "where", "who", "with", "you", "your",
        "hai", "hain", "ho", "ka", "ki", "ke", "ko", "se", "mein", "par", "aur", "kya",
        "main", "mera", "meri", "mere", "aap", "tum", "ye", "woh", "ultron", "please"
    )

    private val conceptClusters: Map<String, Set<String>> = mapOf(
        "CLUSTER_COMMS" to setOf(
            "call", "phone", "dial", "contact", "sms", "message", "whatsapp", "baat", "number", "ring"
        ),
        "CLUSTER_DEVICE" to setOf(
            "open", "launch", "wifi", "bluetooth", "brightness", "volume", "alarm", "timer",
            "settings", "notification", "app", "file", "document", "kholo", "band", "chalu"
        ),
        "CLUSTER_RESEARCH" to setOf(
            "research", "search", "find", "explain", "compare", "analyze", "study", "paper",
            "algorithm", "architecture", "code", "debug", "technical", "reason", "batao", "samjhao"
        ),
        "CLUSTER_PREFERENCE" to setOf(
            "prefer", "like", "always", "never", "rule", "instruction", "habit", "favorite",
            "pasand", "hamesha", "yaad", "remember", "important", "priority", "goal", "task"
        ),
        "CLUSTER_RECEPTION" to setOf(
            "caller", "receptionist", "busy", "missed", "urgent", "critical", "spam", "callback",
            "assalamualaikum", "rehan"
        )
    )

    fun embed(text: String, tags: String = "", category: String = ""): FloatArray {
        val vector = FloatArray(VECTOR_DIMENSION)
        val combined = buildString {
            append(text)
            if (tags.isNotBlank()) {
                append(' ').append(tags).append(' ').append(tags)
            }
            if (category.isNotBlank()) {
                append(' ').append(category)
            }
        }
        val rawTokens = tokenize(combined)
        val tokens = rawTokens.filter { it.length > 1 && it !in stopWords }.ifEmpty { rawTokens }
        if (tokens.isEmpty()) return vector

        for (token in tokens) {
            val stem = lightStem(token)
            project(vector, "U:$stem", 1.8f)
            if (stem.length >= 4) {
                val padded = "^$stem$"
                for (i in 0..(padded.length - 3)) {
                    project(vector, "C:${padded.substring(i, i + 3)}", 0.35f)
                }
            }
            for ((cluster, terms) in conceptClusters) {
                if (token in terms || stem in terms) {
                    project(vector, cluster, 2.0f)
                }
            }
        }
        for (i in 0 until tokens.size - 1) {
            project(vector, "B:${lightStem(tokens[i])}_${lightStem(tokens[i + 1])}", 1.3f)
        }
        return normalize(vector)
    }

    fun cosineSimilarity(a: FloatArray, b: FloatArray): Float {
        if (a.size != b.size || a.isEmpty()) return 0f
        var dot = 0f
        for (i in a.indices) dot += a[i] * b[i]
        return dot.coerceIn(-1f, 1f)
    }

    fun floatArrayToBytes(values: FloatArray): ByteArray {
        val buf = ByteBuffer.allocate(values.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        values.forEach { buf.putFloat(it) }
        return buf.array()
    }

    fun bytesToFloatArray(bytes: ByteArray): FloatArray {
        val count = bytes.size / 4
        val arr = FloatArray(count)
        val buf = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        for (i in 0 until count) arr[i] = buf.float
        return arr
    }

    private fun tokenize(text: String): List<String> {
        return text.lowercase(Locale.ROOT)
            .replace(Regex("[^\\p{L}\\p{Nd}\\s]"), " ")
            .split(Regex("\\s+"))
            .filter { it.isNotBlank() }
    }

    private fun lightStem(word: String): String {
        if (word.length <= 3) return word
        return when {
            word.endsWith("ing") && word.length > 5 -> word.dropLast(3)
            word.endsWith("ed") && word.length > 4 -> word.dropLast(2)
            word.endsWith("es") && word.length > 4 -> word.dropLast(2)
            word.endsWith("s") && !word.endsWith("ss") -> word.dropLast(1)
            else -> word
        }
    }

    private fun project(vector: FloatArray, feature: String, weight: Float) {
        val h1 = fnv1a(feature, 0x811c9dc5.toInt())
        val h2 = fnv1a(feature, 0x9e3779b9.toInt())
        val idx1 = (h1 and 0x7FFFFFFF) % VECTOR_DIMENSION
        val s1 = if ((h1 ushr 31) == 0) 1f else -1f
        vector[idx1] += s1 * weight

        val idx2 = (h2 and 0x7FFFFFFF) % VECTOR_DIMENSION
        val s2 = if ((h2 ushr 31) == 0) 1f else -1f
        vector[idx2] += s2 * (weight * 0.65f)
    }

    private fun fnv1a(input: String, seed: Int): Int {
        var h = seed
        for (ch in input) {
            h = h xor ch.code
            h *= 0x01000193
        }
        return h
    }

    private fun normalize(v: FloatArray): FloatArray {
        var sum = 0.0
        for (x in v) sum += (x * x).toDouble()
        val norm = sqrt(sum).toFloat()
        if (norm <= 1e-6f) return v
        for (i in v.indices) v[i] /= norm
        return v
    }
}
