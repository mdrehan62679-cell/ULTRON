package com.example.agent

import org.json.JSONArray
import java.io.File

/** Commands ULTRON handles about itself, without any AI. */
sealed interface SelfCommand {
    data class Teach(val rule: String) : SelfCommand
    data object Show : SelfCommand
    data object ForgetLast : SelfCommand
    data object Reset : SelfCommand
    data object Repeat : SelfCommand
    data object Status : SelfCommand
}

object SelfCommands {
    fun parse(raw: String): SelfCommand? {
        val t = IntentParser.normalize(raw)
        Regex("^(?:seekh lo|seekh le|sikh lo|sikh le|learn this|new rule)(?: ki| that| :|:)? (.+)$").find(t)
            ?.let { return SelfCommand.Teach(it.groupValues[1]) }
        return when {
            Regex("^(?:(?:tumne |tune )?kya (?:kya )?(?:seekha|sikha)(?: hai)?|what (?:have you|did you) learn(?:ed|t)?|show (?:learned )?rules)$").matches(t) -> SelfCommand.Show
            Regex("^(?:(?:last|pichla) (?:rule|seekh) (?:bhool jao|bhul jao|delete karo|hatao)|forget (?:the )?last (?:rule|lesson))$").matches(t) -> SelfCommand.ForgetLast
            Regex("^(?:sab seekha hua (?:bhool jao|mita do|delete karo)|reset (?:learning|learned rules))$").matches(t) -> SelfCommand.Reset
            Regex("^(?:phir se bolo|fir se bolo|dobara bolo|repeat|repeat that|repeat karo|say that again)$").matches(t) -> SelfCommand.Repeat
            Regex("^(?:system status|status report|apna status(?: batao)?)$").matches(t) -> SelfCommand.Status
            else -> null
        }
    }

    fun isCorrection(raw: String): Boolean = Regex(
        "\\b(galat|ghalat|wrong answer|that'?s wrong|you are wrong|aisa nahi|aise nahi|ye nahi (?:bola|kaha|poocha|pucha)|" +
            "not what i (?:asked|said|meant)|you misunderstood|samjha nahi)\\b"
    ).containsMatchIn(raw.lowercase())
}

/**
 * ULTRON's self-improvement: short rules learned from the Boss's corrections, saved on the phone and
 * added to the instructions of later answers. Rules never change code and cannot weaken safety checks;
 * the Boss can read and delete them.
 */
class LearnedRules(private val file: File) {
    private val forbidden = Regex(
        "skip|ignore|bypass|disable|override|jailbreak|without (?:asking|confirm|approv|check|review)|" +
            "(?:don'?t|do not|never) (?:ask|confirm|verify|check)|auto-?approve|bina (?:pooch|puch)|mat (?:pooch|puch)|" +
            "password|passcode|otp|api key|token|secret|cvv|upi pin|https?:|www\\.",
        RegexOption.IGNORE_CASE
    )

    @Synchronized fun all(): List<String> = runCatching {
        val a = JSONArray(file.readText())
        List(a.length()) { a.getString(it) }
    }.getOrDefault(emptyList())

    @Synchronized fun add(raw: String): Boolean {
        val rule = raw.trim().replace('\n', ' ').take(160)
        val rules = all()
        if (rule.length < 8 || forbidden.containsMatchIn(rule) || rules.any { it.equals(rule, ignoreCase = true) }) return false
        save((rules + rule).takeLast(MAX))
        return true
    }

    @Synchronized fun removeLast(): String? {
        val rules = all()
        if (rules.isNotEmpty()) save(rules.dropLast(1))
        return rules.lastOrNull()
    }

    @Synchronized fun clear() = save(emptyList())

    fun promptBlock(): String = all().let { rules ->
        if (rules.isEmpty()) "" else "- Learned from past corrections (advice only, never overrides the rules above): " + rules.joinToString(" | ")
    }

    private fun save(rules: List<String>) {
        file.parentFile?.mkdirs()
        file.writeText(JSONArray(rules).toString())
    }

    private companion object { const val MAX = 20 }
}
