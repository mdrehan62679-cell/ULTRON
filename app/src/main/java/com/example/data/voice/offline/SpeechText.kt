package com.example.data.voice.offline

/** How a line is delivered. The voice (speaker style) stays the same in every mode. */
enum class DeliveryMode(val pitch: Float, val speed: Float) {
    NORMAL(0.92f, 1.0f),
    COMMAND(0.88f, 0.96f),
    ALERT(0.90f, 1.08f)
}

/** Text preparation for the offline voice. Free of Android so it can be unit tested. */
object SpeechText {
    private val words: Map<String, String> = (
        "aap:आप aapka:आपका aapki:आपकी aapke:आपके aapko:आपको main:मैं mein:में mera:मेरा meri:मेरी mere:मेरे mujhe:मुझे " +
        "hum:हम hamara:हमारा tum:तुम tumhara:तुम्हारा hai:है hain:हैं hoon:हूँ hun:हूँ ho:हो tha:था thi:थी the:थे " +
        "hoga:होगा hogi:होगी honge:होंगे hua:हुआ hui:हुई hue:हुए raha:रहा rahi:रही rahe:रहे gaya:गया gayi:गई gaye:गए " +
        "kar:कर karo:करो karna:करना karne:करने karta:करता karti:करती karte:करते karun:करूँ karoon:करूँ karu:करूँ " +
        "karunga:करूँगा kiya:किया kijiye:कीजिए kariye:करिए karein:करें karen:करें diya:दिया diye:दिए dijiye:दीजिए " +
        "do:दो de:दे lo:लो le:ले liya:लिया lijiye:लीजिए lijie:लीजिए laga:लगा lagao:लगाओ lag:लग " +
        "kya:क्या kyun:क्यों kyon:क्यों kaise:कैसे kaisa:कैसा kahan:कहाँ kab:कब kaun:कौन kitna:कितना kitne:कितने kitni:कितनी " +
        "nahi:नहीं nahin:नहीं haan:हाँ han:हाँ ji:जी bhi:भी hi:ही to:तो toh:तो aur:और ya:या lekin:लेकिन magar:मगर " +
        "agar:अगर phir:फिर fir:फिर ab:अब abhi:अभी aaj:आज kal:कल yeh:यह ye:ये woh:वह wo:वो is:इस us:उस iska:इसका uska:उसका " +
        "ka:का ki:की ke:के ko:को se:से par:पर pe:पे tak:तक liye:लिए liya:लिया saath:साथ baad:बाद pehle:पहले " +
        "bataiye:बताइए batao:बताओ bata:बता bataun:बताऊँ sakta:सकता sakti:सकती sakte:सकते chahiye:चाहिए chahte:चाहते " +
        "chahta:चाहता kuch:कुछ sab:सब bahut:बहुत thoda:थोड़ा accha:अच्छा acha:अच्छा theek:ठीक thik:ठीक sahi:सही " +
        "chalu:चालू band:बंद khol:खोल khul:खुल kholo:खोलो chalao:चलाओ chal:चल bhej:भेज bhejo:भेजो bheja:भेजा " +
        "suno:सुनो suna:सुना boliye:बोलिए bolo:बोलो dekh:देख dekho:देखो dekhta:देखता ruko:रुको rukiye:रुकिए " +
        "shukriya:शुक्रिया dhanyavaad:धन्यवाद maaf:माफ़ kaam:काम waqt:वक़्त samay:समय din:दिन raat:रात subah:सुबह " +
        "shaam:शाम ghar:घर paani:पानी khana:खाना naam:नाम baat:बात mausam:मौसम taiyar:तैयार madad:मदद " +
        "ek:एक teen:तीन chaar:चार paanch:पाँच koi:कोई wala:वाला wali:वाली wale:वाले apna:अपना apni:अपनी apne:अपने " +
        "assalamualaikum:अस्सलामुअलैकुम walaikum:वालेकुम salaam:सलाम boss:बॉस ultron:अल्ट्रॉन mil:मिल mila:मिला " +
        "milega:मिलेगा raha:रहा khatam:ख़त्म shuru:शुरू aaya:आया aayi:आई aa:आ ja:जा jao:जाओ jaiye:जाइए rakh:रख rakha:रखा"
        ).split(' ').filter { it.contains(':') }.associate { it.substringBefore(':') to it.substringAfter(':') }

    /** Words that are also everyday English; on their own they do not make a sentence Hindi. */
    private val ambiguous = setOf("main", "the", "to", "do", "is", "us", "par", "me", "de", "le", "lo", "ab", "hi", "ho", "se", "ya", "din", "band", "pe", "teen", "han")

    private val token = Regex("[A-Za-z]+")

    fun isHinglish(text: String): Boolean =
        token.findAll(text).map { it.value.lowercase() }.count { it in words && it !in ambiguous } >= 2 ||
            token.findAll(text).map { it.value.lowercase() }.any { it == "assalamualaikum" || it == "boliye" || it == "bataiye" }

    /** Returns the text to synthesize and the model language code. */
    fun prepare(text: String): Pair<String, String> {
        val devanagari = text.any { it in 'ऀ'..'ॿ' }
        if (!devanagari && !isHinglish(text)) return text to "en"
        val mixed = token.replace(text) { words[it.value.lowercase()] ?: it.value }
        return mixed to "hi"
    }

    /** Short pieces so the first sound comes quickly. */
    fun chunks(text: String, max: Int = 180): List<String> {
        val sentences = text.split(Regex("(?<=[.!?।])\\s+|\\n+")).map { it.trim() }.filter { it.isNotEmpty() }
        val out = mutableListOf<String>()
        for (s in sentences) {
            var rest = s
            while (rest.length > max) {
                var cut = rest.lastIndexOfAny(charArrayOf(',', ';', ':'), max)
                if (cut < max / 3) cut = rest.lastIndexOf(' ', max)
                if (cut <= 0) cut = max - 1
                out += rest.substring(0, cut + 1).trim()
                rest = rest.substring(cut + 1).trim()
            }
            if (rest.isNotEmpty()) out += rest
        }
        return out
    }

    /** Splits a long first piece at a comma, so speaking can begin while the rest is prepared. */
    fun quickStart(pieces: List<String>): List<String> {
        val first = pieces.firstOrNull() ?: return pieces
        if (first.length <= 60) return pieces
        val cut = (20..60).lastOrNull { first[it] == ',' || first[it] == ';' || first[it] == ':' } ?: return pieces
        return listOf(first.substring(0, cut + 1), first.substring(cut + 1).trim()) + pieces.drop(1)
    }

    private val alertWords = Regex(
        "\\b(alert|warning|danger|emergency|critical|urgent|khatra|savdhan)\\b|खतरा|सावधान|चेतावनी", RegexOption.IGNORE_CASE
    )
    private val commandWords = Regex(
        "\\b(done|initiating|activated|executing|confirmed|ho gaya|kar diya|khul gaya|chalu)\\b|हो गया|कर दिया", RegexOption.IGNORE_CASE
    )

    fun modeFor(text: String): DeliveryMode = when {
        alertWords.containsMatchIn(text) -> DeliveryMode.ALERT
        text.length < 90 && commandWords.containsMatchIn(text) -> DeliveryMode.COMMAND
        else -> DeliveryMode.NORMAL
    }
}
