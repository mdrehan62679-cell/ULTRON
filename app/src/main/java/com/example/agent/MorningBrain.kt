package com.example.agent

import android.content.Context
import com.example.data.ai.KeylessAi

/**
 * ULTRON's proactive morning brain: weather + news + reminders + memories khud se jod kar
 * ek short "aaj ka plan" banata hai — bina puche, roz subah. Free, keyless.
 */
object MorningBrain {

    /** Full proactive briefing; falls back to the plain digest when the lane is down. */
    fun daily(context: Context): String {
        val digest = runCatching { com.example.jarvis.FreeTools.digest(context) }.getOrDefault("")
        val reminders = runCatching { com.example.v6.Reminders.list(context) }.getOrDefault("")
        val memories = runCatching {
            kotlinx.coroutines.runBlocking {
                com.example.data.local.UltronRepository(com.example.data.local.UltronDatabase.getInstance(context))
                    .recallMemories("morning briefing today plan schedule", topK = 4)
                    .joinToString("\n") { "- ${it.memory.title}: ${it.memory.content.take(120)}" }
            }
        }.getOrDefault("")

        val brain = runCatching {
            KeylessAi.ask(
                prompt = """
                    Aaj ka poora data (aaj ki date dekho, sab current hai):
                    $digest

                    Boss ke pending reminders:
                    ${reminders.ifBlank { "koi nahi" }}

                    Boss ki yaad rakhi hui baatein:
                    ${memories.ifBlank { "kuch nahi" }}

                    Boss ke liye ek short Hinglish morning briefing banao (4-6 lines):
                    1) Sabse zaroori cheez pehle (weather/urgent reminder)
                    2) Aaj ka chhota plan (realistic, is data se hi)
                    3) Ek smart suggestion (data dekh kar; naya kuch invent na karo)
                    Warm "Good morning Boss" tone. Jo data mein nahi hai wo mat banao.
                """.trimIndent(),
                system = "You are ULTRON, the Boss's personal morning assistant. Crisp, warm, Hinglish, honest.",
                kind = "chat"
            )
        }.getOrDefault("")

        return brain.ifBlank { digest }
    }
}
