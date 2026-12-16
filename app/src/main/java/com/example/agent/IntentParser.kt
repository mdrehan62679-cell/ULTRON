package com.example.agent

/**
 * Instant, offline understanding of common phone commands (Hindi, Hinglish, English)
 * so ULTRON acts without waiting for any AI. Pure Kotlin — unit-testable.
 */
sealed interface QuickIntent {
    data class OpenApp(val app: String) : QuickIntent
    data class Call(val target: String) : QuickIntent
    data class YouTube(val query: String) : QuickIntent
    data class Music(val query: String) : QuickIntent
    data class Media(val command: String) : QuickIntent
    data class Torch(val on: Boolean) : QuickIntent
    data class Volume(val direction: String) : QuickIntent
    data class Alarm(val hour: Int, val minute: Int) : QuickIntent
    data class Timer(val seconds: Int) : QuickIntent
    data class Navigate(val place: String) : QuickIntent
    data class Search(val query: String) : QuickIntent
    data object Time : QuickIntent
    data object Date : QuickIntent
    data class ReadNotifications(val app: String) : QuickIntent
    data class Simulation(val sim: String) : QuickIntent
    data object VoiceMode : QuickIntent
}

object IntentParser {

    private val devanagariMap = linkedMapOf(
        "कॉल" to "call", "काॅल" to "call", "करो" to "karo", "कर" to "kar", "लगाओ" to "lagao", "लगा" to "laga",
        "खोलो" to "kholo", "खोल" to "khol", "ओपन" to "open", "चलाओ" to "chalao", "चला" to "chala", "बजाओ" to "bajao",
        "बजा" to "baja", "गाना" to "gaana", "गाने" to "gaane", "यूट्यूब" to "youtube", "स्पॉटिफाई" to "spotify",
        "टॉर्च" to "torch", "फ्लैशलाइट" to "flashlight", "बंद" to "band", "चालू" to "chalu", "ऑन" to "on", "ऑफ" to "off",
        "आवाज़" to "awaaz", "आवाज" to "awaaz", "वॉल्यूम" to "volume", "बढ़ाओ" to "badhao", "बढ़ा" to "badha",
        "कम" to "kam", "अलार्म" to "alarm", "बजे" to "baje", "टाइमर" to "timer", "मिनट" to "minute", "सेकंड" to "second",
        "रास्ता" to "rasta", "को" to "ko", "पे" to "pe", "पर" to "par", "पर्" to "par", "मेल" to "mail", "जीमेल" to "gmail",
        "सुनाओ" to "sunao", "पढ़ो" to "padho", "टाइम" to "time", "समय" to "samay", "कितने" to "kitne", "तारीख" to "tarikh",
        "रोको" to "roko", "अगला" to "agla", "अगले" to "agle", "पिछला" to "pichla", "व्हाट्सएप" to "whatsapp",
        "इंस्टाग्राम" to "instagram", "कैमरा" to "camera", "सेटिंग्स" to "settings", "मम्मी" to "mummy", "पापा" to "papa"
    )

    fun normalize(raw: String): String {
        var t = " " + raw.lowercase().trim() + " "
        devanagariMap.forEach { (k, v) -> t = t.replace(k, " $v ") }
        t = t.replace(Regex("[,.!?।]"), " ")
        t = t.replace(Regex("^\\s*(hey |ok |okay )?(ultron|altron|ultra)\\s*"), " ")
        t = t.replace(Regex("\\b(please|plz|zara|jara|jaldi|boss)\\b"), " ")
        return t.replace(Regex("\\s+"), " ").trim()
    }

    private val trailing = Regex("\\s*\\b(ka|ki|ke|ko|pe|par|mein|me|on|the|a|wala|waala|wale|song|songs|gaana|gaane|video|videos)\\s*$")

    private fun clean(s: String): String {
        var out = s.trim()
        while (true) {
            val next = out.replace(trailing, "").trim()
            if (next == out || next.isEmpty()) break
            out = next
        }
        return out.replace(Regex("\\s+"), " ")
    }

    fun parse(raw: String): QuickIntent? {
        val t = normalize(raw)
        if (t.isBlank() || t.split(' ').size > 12) return null

        // Simulation Lab: "pendulum simulation kholo". Requests to build a new one go to the AI.
        Regex("^(?:(?:open|show|start) )?(?:(projectile|pendulum|circuit|ohm|rc|capacitor|logic gates?|wave|orbit|ev|electric vehicle) )?(?:simulations?|simulator|sim lab|simulation lab)(?: (?:kholo|khol|dikhao|chalao|open karo|open))?$").find(t)?.let {
            val word = it.groupValues[1]
            val sim = when {
                word == "ohm" -> "circuit"
                word == "electric vehicle" -> "ev"
                word == "capacitor" -> "rc"
                word.startsWith("logic") -> "logic"
                else -> word
            }
            return QuickIntent.Simulation(sim)
        }

        if (Regex("^(?:(?:start|open) )?(?:voice|conversation) mode(?: (?:on|kholo|chalu karo|start karo|shuru karo))?$").matches(t)) {
            return QuickIntent.VoiceMode
        }

        // Time / date
        if (Regex("\\b(time kya|kitne baje|samay kya|what time|what's the time|time batao|time bolo)\\b").containsMatchIn(t)) return QuickIntent.Time
        if (Regex("\\b(aaj (ki )?tarikh|date kya|today's date|what date|aaj kya din)\\b").containsMatchIn(t)) return QuickIntent.Date

        // Notifications / Gmail
        Regex("\\b(gmail|mail|email|emails|mails|whatsapp|messages|notifications?)\\b.*\\b(sunao|padho|read|batao|check|dikhao|kya aaya)\\b|\\b(read|check)\\b.*\\b(gmail|mail|emails|messages|notifications)\\b")
            .find(t)?.let {
                val app = when {
                    Regex("whatsapp").containsMatchIn(t) -> "whatsapp"
                    Regex("mail").containsMatchIn(t) -> "gmail"
                    else -> "all"
                }
                return QuickIntent.ReadNotifications(app)
            }

        // Torch
        if (Regex("\\b(torch|flashlight|flash light)\\b").containsMatchIn(t)) {
            val off = Regex("\\b(off|band|bujhao|bujha)\\b").containsMatchIn(t)
            return QuickIntent.Torch(!off)
        }

        // Volume
        if (Regex("\\b(volume|awaaz|sound)\\b").containsMatchIn(t)) {
            return when {
                Regex("\\b(mute|band|silent)\\b").containsMatchIn(t) -> QuickIntent.Volume("mute")
                Regex("\\b(full|max|maximum|poori)\\b").containsMatchIn(t) -> QuickIntent.Volume("max")
                Regex("\\b(kam|down|low|ghatao|decrease|lower)\\b").containsMatchIn(t) -> QuickIntent.Volume("down")
                Regex("\\b(badhao|badha|up|increase|high|zyada|tez)\\b").containsMatchIn(t) -> QuickIntent.Volume("up")
                else -> null
            }
        }

        // Media control
        when {
            Regex("^(pause|stop music|music (band|roko)|gaana (band|roko)|song (pause|roko)|roko)$").matches(t) -> return QuickIntent.Media("pause")
            Regex("^(next|next song|agla gaana|agle gaane|skip|skip song)$").matches(t) -> return QuickIntent.Media("next")
            Regex("^(previous|previous song|pichla gaana)$").matches(t) -> return QuickIntent.Media("previous")
            Regex("^(resume|play|play music|music chalao|resume music)$").matches(t) -> return QuickIntent.Media("play")
        }

        // Timer: "5 minute ka timer", "timer for 30 seconds"
        if (Regex("\\btimer\\b").containsMatchIn(t)) {
            val m = Regex("(\\d+)\\s*(minute|minutes|min|mins|second|seconds|sec|secs|ghanta|hour|hours)").find(t) ?: return null
            val n = m.groupValues[1].toInt()
            val unit = m.groupValues[2]
            val secs = when {
                unit.startsWith("s") -> n
                unit.startsWith("h") || unit.startsWith("g") -> n * 3600
                else -> n * 60
            }
            return QuickIntent.Timer(secs)
        }

        // Alarm: "7 baje ka alarm", "alarm at 6:30 am", "subah 6 baje alarm"
        if (Regex("\\balarm\\b").containsMatchIn(t)) {
            val m = Regex("(\\d{1,2})(?:[:. ](\\d{2}))?\\s*(am|pm|baje)?").find(t) ?: return null
            var h = m.groupValues[1].toInt()
            val min = m.groupValues[2].toIntOrNull() ?: 0
            val ampm = m.groupValues[3]
            val evening = ampm == "pm" || Regex("\\b(shaam|raat|evening|night)\\b").containsMatchIn(t)
            if (evening && h < 12) h += 12
            if (ampm == "am" && h == 12) h = 0
            if (h > 23 || min > 59) return null
            return QuickIntent.Alarm(h, min)
        }

        // YouTube: "youtube pe X chalao", "play X on youtube", "X youtube par lagao"
        Regex("^youtube (pe|par|on|mein|me) (.+?) (chalao|chala|lagao|laga|play karo|play|dikhao|search karo|kholo)$").find(t)?.let { return QuickIntent.YouTube(clean(it.groupValues[2])) }
        Regex("^(?:play|search) (.+?) on youtube$").find(t)?.let { return QuickIntent.YouTube(clean(it.groupValues[1])) }
        Regex("^(.+?) youtube (pe|par|on|mein|me) (chalao|chala|lagao|laga|play karo|play|dikhao|search karo)$").find(t)?.let { return QuickIntent.YouTube(clean(it.groupValues[1])) }

        // Music / Spotify
        Regex("^spotify (pe|par|on|mein|me) (.+?) (chalao|chala|lagao|laga|bajao|baja|play karo|play)$").find(t)?.let { return QuickIntent.Music(clean(it.groupValues[2])) }
        Regex("^(?:play) (.+?) on spotify$").find(t)?.let { return QuickIntent.Music(clean(it.groupValues[1])) }
        Regex("^(.+?) (ka |ke |ki )?(gaana|gaane|song|songs|music) (bajao|baja|chalao|chala|lagao|laga|play karo|play)$").find(t)?.let { return QuickIntent.Music(clean(it.groupValues[1])) }
        Regex("^play (.+?) (song|songs|music)$").find(t)?.let { return QuickIntent.Music(clean(it.groupValues[1])) }
        Regex("^(.+?) (bajao|baja)$").find(t)?.let { return QuickIntent.Music(clean(it.groupValues[1])) }

        // Navigation
        Regex("^(.+?) (ka|ki|ke) rasta( batao| dikhao| chalu karo)?$").find(t)?.let { return QuickIntent.Navigate(clean(it.groupValues[1])) }
        Regex("^(?:navigate to|directions to|take me to) (.+)$").find(t)?.let { return QuickIntent.Navigate(it.groupValues[1]) }

        // Call: "mummy ko call karo", "call papa", "rahul ko phone lagao"
        Regex("^(.+?) (ko )?(call|phone|fone) (karo|kar|lagao|laga|kar do|lagao na|milao|lagaiye|kijiye)$").find(t)?.let { return QuickIntent.Call(it.groupValues[1].trim()) }
        Regex("^(?:call|phone|dial) (.+)$").find(t)?.let { return QuickIntent.Call(it.groupValues[1].trim()) }

        // Open app: "youtube kholo", "open instagram"
        Regex("^(.+?) (kholo|khol|open karo|open kar|open|chalu karo|start karo|launch karo)( do| dena)?$").find(t)?.let {
            val app = clean(it.groupValues[1])
            if (app.split(' ').size <= 3) return QuickIntent.OpenApp(app)
        }
        Regex("^(?:open|launch|start) (.+)$").find(t)?.let {
            val app = it.groupValues[1].trim()
            if (app.split(' ').size <= 3) return QuickIntent.OpenApp(app)
        }

        // Google search
        Regex("^(?:google|search) (?:pe |par |on )?(.+?)( search karo| dhundo| khojo)?$").find(t)?.let {
            if (t.startsWith("google") || t.startsWith("search")) return QuickIntent.Search(it.groupValues[1].trim())
        }
        return null
    }
}
