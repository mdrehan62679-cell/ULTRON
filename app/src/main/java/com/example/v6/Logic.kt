package com.example.v6

import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/** Pure decision rules for V6. No Android imports, so they are unit tested. */

private fun normalized(text: String) =
    text.lowercase().replace(Regex("[.,!?।]"), " ").replace(Regex("\\s+"), " ").trim()

object ResponseStyle {
    fun hint(text: String): String? {
        val t = normalized(text)
        return when {
            Regex("\\b10 marks?\\b|\\bten marks?\\b").containsMatchIn(t) ->
                "Write a 10-mark exam answer: definition, explanation with headings, a diagram described in words, and a conclusion."
            Regex("\\binterview (preparation|prep)\\b|\\binterview ke liye\\b").containsMatchIn(t) ->
                "Answer as interview preparation: a crisp answer first, then likely follow-up questions."
            Regex("\\bshort (mein|me|main)\\b|\\bin short\\b|\\bbriefly\\b|\\bchhota\\b").containsMatchIn(t) ->
                "Keep it to at most two sentences."
            Regex("\\bdetail (mein|me|main)\\b|\\bin detail\\b|\\bvistar se\\b").containsMatchIn(t) ->
                "Give a detailed, well structured explanation."
            else -> null
        }
    }
}

/** Things that must never be written to memory. */
object Secrets {
    private val patterns = listOf(
        Regex("(?i)\\b(password|passcode|pin|otp|cvv|api[ _-]?key|secret|token)\\b\\s*(is|hai|=|:)\\s*\\S+"),
        Regex("\\b(sk-[A-Za-z0-9_-]{16,}|AIza[0-9A-Za-z_-]{20,}|gsk_[A-Za-z0-9]{20,}|ghp_[A-Za-z0-9]{20,})"),
        Regex("\\b\\d(?:[ -]?\\d){11,18}\\b")
    )

    fun looksSensitive(text: String): Boolean = patterns.any { it.containsMatchIn(text) }
}

object CallPriority {
    private val order = listOf("LOW_SPAM", "NORMAL", "HIGH", "CRITICAL")
    private val critical = Regex("(?i)emergency|accident|hospital|ambulance|police|fire|heart attack|bleeding|इमरजेंसी|अस्पताल|एक्सीडेंट")
    private val high = Regex("(?i)urgent|jaldi|turant|interview|deadline|bank fraud|today itself|aaj hi|ज़रूरी|जरूरी|तुरंत")
    private val spam = Regex("(?i)loan offer|credit card|insurance policy|lottery|prize|winner|investment plan|telemarketing|free offer")

    fun classify(words: String): String = when {
        critical.containsMatchIn(words) -> "CRITICAL"
        high.containsMatchIn(words) -> "HIGH"
        spam.containsMatchIn(words) -> "LOW_SPAM"
        else -> "NORMAL"
    }

    /** The rules can raise what the AI decided, never lower it. */
    fun atLeast(ai: String, words: String): String {
        val rule = classify(words)
        return if (rule != "LOW_SPAM" && order.indexOf(rule) > order.indexOf(ai)) rule else ai
    }
}

object NotificationRules {
    private val otp = Regex("(?i)\\b(otp|one[- ]time|verification code|passcode|cvv)\\b")
    private val urgent = Regex("(?i)urgent|emergency|immediately|asap|jaldi|turant|deadline|interview|failed|fraud|blocked")

    fun mask(text: String): String = if (otp.containsMatchIn(text)) text.replace(Regex("\\b\\d{4,8}\\b"), "••••") else text

    fun isUrgent(text: String): Boolean = urgent.containsMatchIn(text)
}

/** Words that approve or reject a held action. Only a whole utterance counts. */
object Approval {
    private val yes = setOf(
        "approve laptop", "laptop approve", "laptop approve karo", "haan chalao", "ha chalao", "yes run it", "run it",
        "हाँ चलाओ", "हां चलाओ", "लैपटॉप अप्रूव", "लैपटॉप अप्रूव करो"
    )

    fun isApproval(text: String): Boolean =
        normalized(text).removePrefix("ultron ").removePrefix("boss ") in yes
}

object NetGuard {
    /** True only for addresses on the home network or the phone itself. */
    fun isPrivateHost(host: String): Boolean {
        val h = host.trim().lowercase()
        if (h == "localhost" || (h.endsWith(".local") && !h.contains('/'))) return true
        val parts = h.split('.').map { it.toIntOrNull() ?: return false }
        if (parts.size != 4 || parts.any { it !in 0..255 }) return false
        val (a, b) = parts
        return a == 10 || a == 127 || (a == 192 && b == 168) || (a == 172 && b in 16..31)
    }
}

object Signing {
    fun hmac(token: String, message: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(token.toByteArray(), "HmacSHA256"))
        return mac.doFinal(message.toByteArray()).joinToString("") { "%02x".format(it) }
    }
}

object ModelRank {
    private val notChat = Regex("(?i)whisper|tts|embed|guard|moderation|rerank|audio|image|vision-ocr|transcribe|speech|veo|imagen|aqa")

    fun isChatModel(id: String): Boolean = !notChat.containsMatchIn(id)

    /** Capability labels from the provider's flags and the model name. */
    fun tags(id: String, tools: Boolean, vision: Boolean): Set<String> {
        val m = id.lowercase()
        fun any(pattern: String) = Regex(pattern).containsMatchIn(m)
        return buildSet {
            when {
                any("whisper|transcribe|asr") -> add("speech-to-text")
                any("tts|speech") -> add("text-to-speech")
                any("embed") -> add("embeddings")
                any("rerank") -> add("rerank")
                any("guard|moderation|safety") -> add("safety")
                any("ocr") -> add("ocr")
                else -> add("chat")
            }
            if (any("coder|code|devstral|codestral")) add("coding")
            if (any("r1|reason|think|magistral")) add("reasoning")
            if (any("math|prover")) add("math")
            if (any("translat")) add("translation")
            if (vision || any("vision|-vl|llava|pixtral|multimodal")) add("vision")
            if (tools) add("tools")
        }
    }

    fun kindOf(task: String): String = normalized(task).let { t ->
        when {
            Regex("\\b(code|coding|kotlin|python|java|bug|debug|function|program)\\b").containsMatchIn(t) -> "coding"
            Regex("\\b(solve|calculate|derive|prove|why|analyse|analyze|plan|compare)\\b").containsMatchIn(t) -> "reasoning"
            else -> "chat"
        }
    }

    fun score(id: String, kind: String): Int {
        val m = id.lowercase()
        fun has(vararg words: String) = words.count { m.contains(it) }
        return when (kind) {
            "coding" -> 3 * has("coder", "codestral", "devstral") + has("qwen", "deepseek", "gpt-oss", "70b", "120b", "large")
            "reasoning" -> 3 * has("r1", "reason", "think", "magistral") + has("120b", "405b", "70b", "large", "pro")
            else -> 2 * has("instant", "flash", "mini", "small", "8b", "lite") + has("llama", "mistral", "gemma", "qwen")
        }
    }
}

/** Stops calling something that keeps failing, then tries again after a pause. */
class Breaker(
    private val limit: Int = 3,
    private val pauseMs: Long = 5 * 60_000L,
    private val now: () -> Long = System::currentTimeMillis
) {
    private val failures = HashMap<String, Int>()
    private val blockedUntil = HashMap<String, Long>()

    @Synchronized fun allows(key: String): Boolean = (blockedUntil[key] ?: 0L) <= now()

    @Synchronized fun success(key: String) {
        failures.remove(key); blockedUntil.remove(key)
    }

    /** [rateLimited] blocks at once: the quota will not come back on a retry. */
    @Synchronized fun failure(key: String, rateLimited: Boolean = false) {
        val n = (failures[key] ?: 0) + 1
        failures[key] = n
        if (rateLimited || n >= limit) {
            blockedUntil[key] = now() + pauseMs
            failures.remove(key)
        }
    }
}

/** Turns two battery readings into an honest summary. */
object BatteryMath {
    fun report(startPercent: Int, endPercent: Int, millis: Long, chargedDuring: Boolean): String {
        val minutes = millis / 60_000
        if (chargedDuring) return "The phone was charging, so this test says nothing about battery use. Unplug and start again."
        if (minutes < 30) return "Only $minutes minutes: too short to mean much. Run it for at least 30 minutes."
        val drop = startPercent - endPercent
        val perHour = drop * 60.0 / minutes
        return "Battery fell $drop% in $minutes minutes, about ${"%.1f".format(java.util.Locale.US, perHour)}% per hour. " +
            "This is the whole phone, not ULTRON alone."
    }
}
