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
        return device.openInstalledApp(name).message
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
        "Flashlight control nahi ho paya: ${e.message}"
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

    fun openFile(uri: Uri, mime: String): Boolean {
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
}
