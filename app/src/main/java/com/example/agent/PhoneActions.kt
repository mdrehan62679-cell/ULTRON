package com.example.agent

import android.Manifest
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.provider.AlarmClock
import android.provider.MediaStore
import androidx.core.content.FileProvider
import com.example.data.device.AndroidDeviceController
import java.io.File

/**
 * Everything ULTRON can do on the phone itself: open apps, call, message,
 * play music/videos, navigate, save and open files.
 */
class PhoneActions(private val context: Context) {

    val device = AndroidDeviceController(context)

    private fun launch(intent: Intent): Boolean = try {
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        context.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    private fun installed(pkg: String): Boolean =
        context.packageManager.getLaunchIntentForPackage(pkg) != null

    suspend fun openApp(name: String): String {
        val known = mapOf(
            "youtube" to "com.google.android.youtube", "gmail" to "com.google.android.gm",
            "spotify" to "com.spotify.music", "whatsapp" to "com.whatsapp",
            "instagram" to "com.instagram.android", "chrome" to "com.android.chrome",
            "maps" to "com.google.android.apps.maps", "camera" to "",
            "telegram" to "org.telegram.messenger", "facebook" to "com.facebook.katana",
            "snapchat" to "com.snapchat.android", "play store" to "com.android.vending",
            "netflix" to "com.netflix.mediaclient", "amazon" to "in.amazon.mShop.android.shopping",
            "paytm" to "net.one97.paytm", "phonepe" to "com.phonepe.app",
            "gpay" to "com.google.android.apps.nbu.paisa.user", "google pay" to "com.google.android.apps.nbu.paisa.user"
        )
        val key = name.trim().lowercase()
        if (key == "camera") {
            return if (launch(Intent(MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA))) "Camera open kar diya, Boss." else "Camera open nahi ho paya."
        }
        known[key]?.takeIf { it.isNotEmpty() && installed(it) }?.let { pkg ->
            context.packageManager.getLaunchIntentForPackage(pkg)?.let { if (launch(it)) return "$name open kar diya, Boss." }
        }
        // One of the AI productivity tools: use its app only if one with exactly that name is installed,
        // otherwise open it in a Chrome tab that shares the Google sign-in. (Avoids "make" opening a random app.)
        AiToolsCatalog.find(name)?.let { tool ->
            val exact = device.listLaunchableApps().firstOrNull { app ->
                val l = app.label.lowercase()
                l == tool.name.lowercase() || l == key || tool.aliases.any { it == l }
            }
            exact?.let { app ->
                context.packageManager.getLaunchIntentForPackage(app.packageName)?.let { if (launch(it)) return "${app.label} open kar diya, Boss." }
            }
            return AiToolsCatalog.open(context, tool)
        }
        val result = device.openInstalledApp(name)
        if (result.success) return result.message
        // Not installed, or it would not launch: use the web version in the browser.
        return openWebVersion(name) ?: result.message
    }

    /** Websites for common apps. Used when the app itself is not on the phone. */
    private val webApps = linkedMapOf(
        "youtube" to "https://m.youtube.com", "gmail" to "https://mail.google.com", "spotify" to "https://open.spotify.com",
        "whatsapp" to "https://web.whatsapp.com", "instagram" to "https://www.instagram.com", "facebook" to "https://m.facebook.com",
        "telegram" to "https://web.telegram.org", "snapchat" to "https://web.snapchat.com", "twitter" to "https://x.com",
        "linkedin" to "https://www.linkedin.com", "pinterest" to "https://www.pinterest.com", "reddit" to "https://www.reddit.com",
        "google maps" to "https://www.google.com/maps", "maps" to "https://www.google.com/maps",
        "google drive" to "https://drive.google.com", "drive" to "https://drive.google.com",
        "google docs" to "https://docs.google.com", "docs" to "https://docs.google.com",
        "google sheets" to "https://sheets.google.com", "sheets" to "https://sheets.google.com",
        "google slides" to "https://slides.google.com", "slides" to "https://slides.google.com",
        "google photos" to "https://photos.google.com", "photos" to "https://photos.google.com",
        "calendar" to "https://calendar.google.com", "meet" to "https://meet.google.com", "translate" to "https://translate.google.com",
        "chatgpt" to "https://chatgpt.com", "gemini" to "https://gemini.google.com", "claude" to "https://claude.ai",
        "canva" to "https://www.canva.com", "notion" to "https://www.notion.so", "github" to "https://github.com",
        "netflix" to "https://www.netflix.com", "hotstar" to "https://www.hotstar.com", "jiosaavn" to "https://www.jiosaavn.com",
        "gaana" to "https://gaana.com", "amazon" to "https://www.amazon.in", "flipkart" to "https://www.flipkart.com",
        "zomato" to "https://www.zomato.com", "swiggy" to "https://www.swiggy.com", "paytm" to "https://paytm.com",
        "phonepe" to "https://www.phonepe.com", "gpay" to "https://pay.google.com", "google pay" to "https://pay.google.com",
        "play store" to "https://play.google.com/store", "wikipedia" to "https://www.wikipedia.org"
    )

    /** Opens the web version of [name] in the browser. Returns null only if nothing sensible can be opened. */
    private fun openWebVersion(name: String): String? {
        val key = name.trim().lowercase()
        if (key.isBlank()) return null
        val label = name.trim().replaceFirstChar { it.uppercase() }
        // A website the Boss named directly, e.g. "open canva.com".
        if (Regex("^[a-z0-9-]+(\\.[a-z0-9-]+)+(/\\S*)?$").matches(key)) {
            return if (launch(Intent(Intent.ACTION_VIEW, Uri.parse("https://$key")))) "$key browser mein khol diya, Boss." else null
        }
        val url = webApps[key]
            ?: webApps.entries.firstOrNull { (k, _) -> k.length >= 4 && (key.contains(k) || k.contains(key)) && key.length >= 3 }?.value
        if (url != null) {
            return if (launch(Intent(Intent.ACTION_VIEW, Uri.parse(url)))) "$label phone mein install nahi hai, Boss — browser mein web version khol diya."
            else null
        }
        // Unknown app: search for it on the web so the Boss lands on its website.
        val search = "https://www.google.com/search?q=${Uri.encode("$name online")}"
        return if (launch(Intent(Intent.ACTION_VIEW, Uri.parse(search)))) "'$name' phone mein nahi mila, Boss — browser mein web par search khol diya." else null
    }

    suspend fun call(target: String): String {
        val number = resolveNumber(target) ?: return "Boss, '$target' contacts mein nahi mila. Number bata dijiye."
        val hasCall = device.hasPermission(Manifest.permission.CALL_PHONE)
        val intent = Intent(if (hasCall) Intent.ACTION_CALL else Intent.ACTION_DIAL, Uri.parse("tel:${Uri.encode(number)}"))
        return if (launch(intent)) {
            if (hasCall) "Calling $target, Boss." else "Dialer ready hai, Boss — bas call button dabaiye. (Direct call ke liye Phone permission dijiye.)"
        } else "Call nahi lag paya."
    }

    suspend fun sms(target: String, message: String): String {
        val number = resolveNumber(target) ?: return "Boss, '$target' contacts mein nahi mila."
        return device.launchSmsComposer(number, message).message
    }

    suspend fun whatsapp(target: String, message: String): String {
        val number = resolveNumber(target)
        val digits = number?.filter { it.isDigit() }?.let { if (it.length == 10) "91$it" else it }
        val uri = if (digits != null) "https://wa.me/$digits?text=${Uri.encode(message)}"
        else "https://wa.me/?text=${Uri.encode(message)}"
        val i = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
        if (installed("com.whatsapp")) i.setPackage("com.whatsapp")
        return if (launch(i)) "WhatsApp par message ready hai, Boss — send dabaiye." else "WhatsApp open nahi ho paya."
    }

    fun email(to: String, subject: String, body: String): String {
        val i = Intent(Intent.ACTION_SENDTO, Uri.parse("mailto:")).apply {
            putExtra(Intent.EXTRA_EMAIL, to.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }.toTypedArray())
            putExtra(Intent.EXTRA_SUBJECT, subject)
            putExtra(Intent.EXTRA_TEXT, body)
        }
        if (installed("com.google.android.gm")) i.setPackage("com.google.android.gm")
        return if (launch(i)) "Gmail mein email draft ready hai, Boss — check karke send kar dijiye."
        else if (launch(Intent.createChooser(i.setPackage(null), "Send email"))) "Email draft ready hai, Boss."
        else "Email app nahi mila."
    }

    fun youtube(query: String): String {
        val url = "https://www.youtube.com/results?search_query=${Uri.encode(query)}"
        val i = Intent(Intent.ACTION_SEARCH).apply { setPackage("com.google.android.youtube"); putExtra("query", query) }
        return if (installed("com.google.android.youtube") && launch(i)) "YouTube par '$query' chala raha hoon, Boss."
        else if (launch(Intent(Intent.ACTION_VIEW, Uri.parse(url)))) "YouTube par '$query' khol diya, Boss."
        else "YouTube open nahi ho paya."
    }

    fun spotify(query: String): String {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("spotify:search:${Uri.encode(query)}"))
        if (installed("com.spotify.music")) {
            i.setPackage("com.spotify.music")
            if (launch(i)) return "Spotify par '$query' laga diya, Boss — play daba dijiye agar auto-start na ho."
        }
        // Generic media search (YouTube Music, etc.)
        val play = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
            putExtra(android.app.SearchManager.QUERY, query)
        }
        return if (launch(play)) "'$query' play kar raha hoon, Boss." else youtube("$query song")
    }

    fun navigate(place: String): String {
        val i = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=${Uri.encode(place)}"))
        return if (launch(i) || launch(Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=${Uri.encode(place)}"))))
            "$place ka rasta Maps par shuru kar diya, Boss." else "Maps open nahi ho paya."
    }

    fun openUrl(url: String): String {
        val u = if (url.startsWith("http")) url else "https://$url"
        return if (launch(Intent(Intent.ACTION_VIEW, Uri.parse(u)))) "Open kar diya, Boss." else "Link open nahi ho paya."
    }

    fun googleSearch(q: String): String = openUrl("https://www.google.com/search?q=${Uri.encode(q)}")

    fun setAlarm(hour: Int, minute: Int, label: String): String = device.setAlarm(hour, minute, label).message

    fun setTimer(seconds: Int, label: String): String {
        val i = Intent(AlarmClock.ACTION_SET_TIMER).apply {
            putExtra(AlarmClock.EXTRA_LENGTH, seconds)
            putExtra(AlarmClock.EXTRA_MESSAGE, label)
            putExtra(AlarmClock.EXTRA_SKIP_UI, true)
        }
        return if (launch(i)) "Timer set, Boss — ${seconds / 60} min ${seconds % 60} sec." else "Timer set nahi ho paya."
    }

    fun flashlight(on: Boolean): String = try {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
        val id = cm.cameraIdList.first()
        cm.setTorchMode(id, on)
        if (on) "Flashlight on, Boss." else "Flashlight off."
    } catch (e: Exception) {
        "Boss, is phone par flashlight nahi mili."
    }

    fun volume(direction: String): String = device.adjustVolumeCommand(direction).message

    fun media(command: String): String {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val code = when (command.lowercase()) {
            "pause", "stop" -> android.view.KeyEvent.KEYCODE_MEDIA_PAUSE
            "play", "resume" -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY
            "next", "skip" -> android.view.KeyEvent.KEYCODE_MEDIA_NEXT
            "previous", "back" -> android.view.KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, code))
        am.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, code))
        return "Done, Boss."
    }

    fun settings(target: String): String = device.openSystemSettings(target).message

    private suspend fun resolveNumber(target: String): String? {
        val t = target.trim()
        if (t.count { it.isDigit() } >= 6) return t
        return device.searchContacts(t, limit = 1).firstOrNull()?.phoneNumber
    }

    // ---------- files ----------

    /** Saves bytes to the public Downloads/ULTRON (or Pictures/ULTRON) folder. Returns a content Uri. */
    fun saveFile(bytes: ByteArray, fileName: String, mime: String, pictures: Boolean = false): Uri {
        val folder = if (pictures) Environment.DIRECTORY_PICTURES else Environment.DIRECTORY_DOWNLOADS
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            val values = ContentValues().apply {
                put(MediaStore.MediaColumns.DISPLAY_NAME, fileName)
                put(MediaStore.MediaColumns.MIME_TYPE, mime)
                put(MediaStore.MediaColumns.RELATIVE_PATH, "$folder/ULTRON")
            }
            val collection = if (pictures) MediaStore.Images.Media.EXTERNAL_CONTENT_URI
            else MediaStore.Downloads.EXTERNAL_CONTENT_URI
            val uri = context.contentResolver.insert(collection, values)
                ?: throw IllegalStateException("Could not create $fileName")
            context.contentResolver.openOutputStream(uri)?.use { it.write(bytes) }
            return uri
        }
        val dir = File(context.getExternalFilesDir(folder), "ULTRON").apply { mkdirs() }
        val f = File(dir, fileName)
        f.writeBytes(bytes)
        return FileProvider.getUriForFile(context, "${context.packageName}.files", f)
    }

    /**
     * Saves a document twice: a private copy for ULTRON's own viewer and library, and a public copy
     * in Downloads/ULTRON so other apps can reach it too.
     */
    fun saveDocument(bytes: ByteArray, fileName: String, mime: String): CreatedFile {
        val privateCopy = DocStore.save(context, fileName, bytes)
        runCatching { saveFile(bytes, fileName, mime) }
        return CreatedFile(fileName, mime, privateCopy.absolutePath)
    }

    /** Opens a document inside ULTRON itself (PDF, Word, PowerPoint, image, text). */
    fun openDocument(file: CreatedFile): Boolean = DocViewerActivity.open(context, file)

    fun openFile(uri: Uri, mime: String): Boolean {
        // PDF, Word and PowerPoint open inside ULTRON; anything else goes to another app.
        if (DocMime.isOfficeOrPdf(mime)) {
            val imported = DocStore.importUri(context, uri, mime)
            if (imported != null && DocViewerActivity.open(context, imported)) return true
        }
        val i = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mime)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        return launch(i) || launch(
            Intent.createChooser(
                Intent(Intent.ACTION_SEND).apply {
                    type = mime; putExtra(Intent.EXTRA_STREAM, uri); addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }, "Open with"
            )
        )
    }

    // ---------------- call log & SMS memory (personal-assistant context) ----------------

    private fun granted(permission: String): Boolean =
        androidx.core.content.ContextCompat.checkSelfPermission(context, permission) ==
            android.content.pm.PackageManager.PERMISSION_GRANTED

    private fun contactName(context: Context, number: String): String? = runCatching {
        val uri = android.provider.ContactsContract.CommonDataKinds.Phone.CONTENT_URI
        context.contentResolver.query(
            uri, arrayOf(android.provider.ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME),
            "${android.provider.ContactsContract.CommonDataKinds.Phone.NUMBER} LIKE ?", arrayOf("%$number"), null
        )?.use { if (it.moveToFirst()) it.getString(0) else null }
    }.getOrNull()

    /** Privacy-first device awareness: time, ringer, DND, media, battery/thermal — screen content kabhi nahi padhte. */
    fun screenState(): String {
        val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
        val ringer = when (audio.ringerMode) {
            AudioManager.RINGER_MODE_SILENT -> "silent"
            AudioManager.RINGER_MODE_VIBRATE -> "vibrate"
            else -> "normal"
        }
        val nm = context.getSystemService(Context.NOTIFICATION_SERVICE) as android.app.NotificationManager
        val dnd = if (nm.currentInterruptionFilter >= android.app.NotificationManager.INTERRUPTION_FILTER_PRIORITY) "on" else "off"
        val live = com.example.power.MotoTuning.live(context)
        val now = java.text.SimpleDateFormat("EEE d MMM, h:mm a", java.util.Locale.getDefault()).format(java.util.Date())
        return buildString {
            appendLine("Time: $now")
            appendLine("Ringer: $ringer | Do Not Disturb: $dnd")
            appendLine("Media playing: ${if (audio.isMusicActive) "yes" else "no"}")
            appendLine("Battery: ${live.batteryPercent}%${if (live.charging) " (charging)" else ""} | ${live.tempC}C | profile: ${live.profile.label}")
            append("Device state se aage (screen ka text/notifications ka content) privacy ke liye nahi padha jaata.")
        }
    }

    /** Last N calls with names, direction and duration — personal memory for "kal kisne call kiya tha?". */
    fun recentCalls(count: Int = 6): String {
        if (!granted(Manifest.permission.READ_CALL_LOG)) {
            return "Boss, call log padhne ke liye Phone > Permissions mein Calls aur SMS allow kariye (Settings se)."
        }
        return runCatching {
            val rows = mutableListOf<String>()
            context.contentResolver.query(
                android.provider.CallLog.Calls.CONTENT_URI,
                arrayOf(
                    android.provider.CallLog.Calls.CACHED_NAME, android.provider.CallLog.Calls.NUMBER,
                    android.provider.CallLog.Calls.TYPE, android.provider.CallLog.Calls.DATE,
                    android.provider.CallLog.Calls.DURATION
                ), null, null,
                android.provider.CallLog.Calls.DATE + " DESC"
            )?.use { c ->
                var n = 0
                while (c.moveToNext() && n < count.coerceIn(1, 20)) {
                    val name = c.getString(0)?.takeIf { it.isNotBlank() }
                        ?: contactName(context, c.getString(1).orEmpty()) ?: c.getString(1)
                    val type = when (c.getInt(2)) {
                        android.provider.CallLog.Calls.OUTGOING_TYPE -> "outgoing"
                        android.provider.CallLog.Calls.INCOMING_TYPE -> "incoming"
                        android.provider.CallLog.Calls.MISSED_TYPE -> "missed"
                        else -> "call"
                    }
                    val dur = c.getLong(4)
                    val when2 = java.text.SimpleDateFormat("d MMM, h:mm a", java.util.Locale.ENGLISH).format(java.util.Date(c.getLong(3)))
                    rows += "• $name — $type, $when2${if (dur > 0) ", ${dur / 60}m${dur % 60}s" else ""}"
                    n++
                }
            }
            if (rows.isEmpty()) "Boss, call log khali hai." else "Recent calls:\n" + rows.joinToString("\n")
        }.getOrElse { "Boss, call log nahi padh paya: ${it.message?.take(60)}" }
    }

    /** Last N SMS messages — only read, never send without the Boss asking. */
    fun recentSms(count: Int = 6): String {
        if (!granted(Manifest.permission.READ_SMS)) {
            return "Boss, SMS padhne ke liye Phone > Permissions mein SMS allow kariye."
        }
        return runCatching {
            val rows = mutableListOf<String>()
            context.contentResolver.query(
                android.provider.Telephony.Sms.CONTENT_URI,
                arrayOf(android.provider.Telephony.Sms.ADDRESS, android.provider.Telephony.Sms.BODY,
                    android.provider.Telephony.Sms.DATE, android.provider.Telephony.Sms.TYPE),
                null, null, android.provider.Telephony.Sms.DATE + " DESC"
            )?.use { c ->
                var n = 0
                while (c.moveToNext() && n < count.coerceIn(1, 20)) {
                    val addr = c.getString(0)?.takeIf { it.isNotBlank() }
                        ?: contactName(context, c.getString(0).orEmpty()) ?: "unknown"
                    val dir = if (c.getInt(3) == android.provider.Telephony.Sms.MESSAGE_TYPE_SENT) "→ sent" else "← received"
                    val when2 = java.text.SimpleDateFormat("d MMM, h:mm a", java.util.Locale.ENGLISH).format(java.util.Date(c.getLong(2)))
                    rows += "• $addr $dir, $when2: ${c.getString(1)?.take(120)}"
                    n++
                }
            }
            if (rows.isEmpty()) "Boss, SMS inbox khali hai." else "Recent SMS:\n" + rows.joinToString("\n")
        }.getOrElse { "Boss, SMS nahi padh paya: ${it.message?.take(60)}" }
    }

}
