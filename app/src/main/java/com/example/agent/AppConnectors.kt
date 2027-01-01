package com.example.agent

import android.content.Context
import android.content.Intent
import android.net.Uri

/**
 * ULTRON's app connectors: deep links, share targets and launchers for the apps the Boss
 * actually uses. No keys, no accounts for ULTRON — it simply opens the right app/screen
 * or shares text straight into it, falling back to the web version when the app is missing.
 */
data class AppConnector(
    val name: String,
    val aliases: List<String>,
    val appPackage: String? = null,
    val deepLink: String? = null,
    val webFallback: String,
    val sharePackage: String? = null
)

object AppConnectors {

    val connectors: List<AppConnector> = listOf(
        AppConnector("WhatsApp", listOf("whatsapp", "watssapp", "व्हाट्सएप"), "com.whatsapp",
            "https://wa.me", "https://web.whatsapp.com", "com.whatsapp"),
        AppConnector("Instagram", listOf("insta", "instagram"), "com.instagram.android",
            "https://www.instagram.com", "https://www.instagram.com", "com.instagram.android"),
        AppConnector("Telegram", listOf("telegram", "tg"), "org.telegram.messenger",
            "https://t.me/share/url", "https://web.telegram.org", "org.telegram.messenger"),
        AppConnector("YouTube", listOf("youtube", "yt"), "com.google.android.youtube",
            "https://www.youtube.com", "https://www.youtube.com", "com.google.android.youtube"),
        AppConnector("YouTube Music", listOf("ytmusic", "yt music"), "com.google.android.apps.youtube.music",
            null, "https://music.youtube.com"),
        AppConnector("Gmail", listOf("gmail", "email app"), "com.google.android.gm",
            null, "https://mail.google.com", "com.google.android.gm"),
        AppConnector("Google Maps", listOf("maps", "gmap"), "com.google.android.apps.maps",
            "https://maps.google.com", "https://maps.google.com"),
        AppConnector("Chrome", listOf("chrome", "browser"), "com.android.chrome",
            null, "https://www.google.com"),
        AppConnector("Spotify", listOf("spotify"), "com.spotify.music",
            null, "https://open.spotify.com", "com.spotify.music"),
        AppConnector("Paytm", listOf("paytm"), "net.one97.paytm", null, "https://paytm.com"),
        AppConnector("PhonePe", listOf("phonepe", "phone pe"), "com.phonepe.app", null, "https://www.phonepe.com"),
        AppConnector("Google Pay", listOf("gpay", "google pay", "tez"), "com.google.android.apps.nbu.paisa.user",
            null, "https://pay.google.com"),
        AppConnector("Amazon", listOf("amazon"), "in.amazon.mShop.android.shopping", null, "https://www.amazon.in"),
        AppConnector("Flipkart", listOf("flipkart"), "com.flipkart.android", null, "https://www.flipkart.com"),
        AppConnector("Zomato", listOf("zomato"), "com.application.zomato", null, "https://www.zomato.com"),
        AppConnector("Swiggy", listOf("swiggy"), "in.swiggy.android", null, "https://www.swiggy.com"),
        AppConnector("LinkedIn", listOf("linkedin"), "com.linkedin.android", null, "https://www.linkedin.com", "com.linkedin.android"),
        AppConnector("X / Twitter", listOf("twitter", "x app"), "com.twitter.android", null, "https://x.com", "com.twitter.android"),
        AppConnector("Facebook", listOf("facebook", "fb"), "com.facebook.katana", null, "https://www.facebook.com", "com.facebook.katana"),
        AppConnector("Snapchat", listOf("snapchat", "snap"), "com.snapchat.android", null, "https://www.snapchat.com"),
        AppConnector("Netflix", listOf("netflix"), "com.netflix.mediaclient", null, "https://www.netflix.com"),
        AppConnector("ChatGPT", listOf("chatgpt", "chat gpt"), "com.openai.chatgpt", null, "https://chatgpt.com"),
        AppConnector("Gemini", listOf("gemini app", "google gemini"), "com.google.android.apps.bard", null, "https://gemini.google.com"),
        AppConnector("Notion", listOf("notion"), "notion.id", null, "https://www.notion.so")
    )

    fun find(name: String): AppConnector? {
        val q = name.trim().lowercase()
        if (q.isBlank()) return null
        return connectors.firstOrNull { it.name.lowercase() == q || it.name.lowercase().contains(q) }
            ?: connectors.firstOrNull { c -> c.aliases.any { q.contains(it) || it.contains(q) } }
    }

    fun list(): String =
        "Connectors: " + connectors.joinToString(", ") { it.name } +
            " • Bolo: \"WhatsApp par share karo…\" ya \"Instagram kholo\""

    /** Opens the app (or its deep link / web fallback). Returns a status line for the Boss. */
    fun open(context: Context, name: String): String {
        val c = find(name) ?: return "Boss, '$name' ke liye connector nahi hai. Available: ${connectors.take(8).joinToString { it.name }}…"
        val deep = c.deepLink?.let { runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(it)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
        }.getOrDefault(false) }
        if (deep == true) return "Boss, ${c.name} khol diya."
        val app: Boolean = c.appPackage?.let { p ->
            runCatching {
                context.packageManager.getLaunchIntentForPackage(p)?.let {
                    context.startActivity(it.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
                } ?: false
            }.getOrDefault(false)
        } ?: false
        if (app) return "Boss, ${c.name} khol diya."
        val web = runCatching {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(c.webFallback)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); true
        }.getOrDefault(false)
        return if (web) "Boss, ${c.name} ka web version khul gaya (app install nahi hai)." else "Boss, ${c.name} nahi khul paya."
    }

    /** Shares text straight into the app's composer when it supports it, else the chooser. */
    fun share(context: Context, name: String, text: String): String {
        val c = find(name) ?: return "Boss, '$name' ke liye connector nahi hai. ${list()}"
        val send = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            if (c.sharePackage != null) `package` = c.sharePackage
        }
        val ok = runCatching {
            if (c.sharePackage != null) {
                context.startActivity(Intent.createChooser(send, "Share via ${c.name}").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            } else {
                context.startActivity(Intent.createChooser(send, "Share via").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            true
        }.getOrDefault(false)
        return if (ok) "Boss, ${c.name} mein share ka popup khul gaya — bas bhej dijiye."
        else "Boss, share nahi ho paya. App install hai kya?"
    }
}
