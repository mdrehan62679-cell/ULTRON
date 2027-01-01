package com.example.agent

import android.animation.ValueAnimator
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.animation.OvershootInterpolator
import android.widget.LinearLayout
import android.widget.TextView
import androidx.core.app.NotificationCompat
import kotlin.math.abs

/**
 * ULTRON Dynamic Island — an iPhone-style floating pill that lives on top of every screen.
 * One tap opens ULTRON (animated overlay with the chat bar); long-press starts voice mode.
 * The pill itself is alive: it pulses while thinking, glows while speaking and bounces on
 * touch. Name optional — the island IS the access point, from any app, any screen.
 */
class DynamicIslandService : Service() {

    companion object {
        private const val CHANNEL = "ultron_island"
        private const val NOTIF_ID = 4243
        const val PREFS = "ultron_island"

        fun enabled(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("on", false)

        fun setEnabled(c: Context, on: Boolean) {
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit()
                .putBoolean("on", on).putBoolean("user_set", true).apply()
            if (on) start(c) else stop(c)
        }

        /** Purane installs jahan pill on tha: sirf tab tak off karo jab tak user khud toggle na kare. */
        fun migrateOff(c: Context) {
            val p = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (!p.getBoolean("user_set", false)) p.edit().putBoolean("on", false).apply()
        }

        /** Pill ka drag kiya hua position (dp). */
        fun savedY(c: Context): Int =
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt("y", 34).coerceIn(24, 1200)

        fun saveY(c: Context, y: Int) {
            c.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt("y", y.coerceIn(24, 1200)).apply()
        }

        fun start(context: Context) {
            if (!enabled(context)) return
            runCatching {
                context.startForegroundService(Intent(context, DynamicIslandService::class.java))
            }
        }

        fun stop(context: Context) {
            runCatching { context.stopService(Intent(context, DynamicIslandService::class.java)) }
        }

        fun running(context: Context): Boolean =
            DynamicIsland.instance?.isAlive == true
    }

    private object DynamicIsland {
        @Volatile var instance: Thread? = null
    }

    private val handler = Handler(Looper.getMainLooper())
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var windowManager: WindowManager? = null
    private var pill: LinearLayout? = null
    private var dot: View? = null
    private var label: TextView? = null
    private var pulse: ValueAnimator? = null
    private var bob: ValueAnimator? = null
    private var downX = 0f
    private var downY = 0f
    private var longPressed = false
    private var dragStartY = 0
    private var dragged = false

    override fun onBind(intent: Intent?): IBinder? = null

    @SuppressLint("ClickableViewAccessibility")
    override fun onCreate() {
        super.onCreate()
        promote()
        handler.post { showPill() }
        // Follow the assistant's state so the island feels alive even without taps.
        scope.launch { AssistantBus.state.collect { reflect(it.phase.name, it.heard) } }
    }

    private fun promote() {
        val nm = getSystemService(NotificationManager::class.java)
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL, "ULTRON Island", NotificationManager.IMPORTANCE_MIN)
            )
        }
        val open = PendingIntent.getActivity(
            this, 0, Intent(this, UltronOverlayActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val n: Notification = NotificationCompat.Builder(this, CHANNEL)
            .setContentTitle("ULTRON Island active")
            .setContentText("Tap the island anytime — ULTRON ek click door hai.")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setOngoing(true)
            .setContentIntent(open)
            .build()
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIF_ID, n, android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, n)
        }
    }

    @SuppressLint("ClickableViewAccessibility")
    private fun showPill() {
        if (pill != null) return
        val wm = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        windowManager = wm

        val density = resources.displayMetrics.density
        fun dp(v: Int) = (v * density).toInt()

        val bg = GradientDrawable().apply {
            colors = intArrayOf(0xE60A1C33.toInt(), 0xE6122E52.toInt())
            orientation = GradientDrawable.Orientation.LEFT_RIGHT
            cornerRadius = dp(22).toFloat()
            setStroke(dp(1), 0x6600E5FF)
        }

        val dotView = View(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(10), dp(10)).apply { marginEnd = dp(8) }
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(0xFF00E5FF.toInt()) }
        }

        val labelText = TextView(this).apply {
            text = "ULTRON"
            setTextColor(0xFFBFE3FF.toInt())
            textSize = 12f
            typeface = Typeface.create("sans-serif-medium", Typeface.BOLD)
            letterSpacing = 0.15f
        }

        val pillView = LinearLayout(this).apply {
            background = bg
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            addView(dotView)
            addView(labelText)
            alpha = 0f
            scaleX = 0.85f
            scaleY = 0.85f
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                WindowManager.LayoutParams.FLAG_WATCH_OUTSIDE_TOUCH,
            android.graphics.PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = dp(savedY(this@DynamicIslandService))
        }
        val baseY = savedY(this@DynamicIslandService)

        pillView.setOnTouchListener { _, ev ->
            when (ev.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = ev.rawX; downY = ev.rawY; longPressed = false; dragged = false
                    dragStartY = params.y
                    pillView.animate().scaleX(0.92f).scaleY(0.92f).setDuration(90).start()
                    handler.postDelayed({
                        if (abs(ev.rawX - downX) < 24 && pill != null) {
                            longPressed = true
                            com.example.v6.VoiceMode.open(this@DynamicIslandService)
                            bounce()
                        }
                    }, 550)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    pillView.animate().scaleX(1f).scaleY(1f).setDuration(120).start()
                    handler.removeCallbacksAndMessages(null)
                    if (dragged) {
                        // Pill kahin bhi drag karke rakho — position yaad rehti hai.
                        saveY(this@DynamicIslandService, (params.y / density).toInt())
                    } else if (!longPressed && abs(ev.rawX - downX) < 24 && abs(ev.rawY - downY) < 24) {
                        val open = Intent(this, UltronOverlayActivity::class.java)
                            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
                        runCatching { startActivity(open) }
                        bounce()
                    }
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    if (abs(ev.rawX - downX) > 30 || abs(ev.rawY - downY) > 30) {
                        handler.removeCallbacksAndMessages(null)
                        dragged = true
                        params.y = (dragStartY + (ev.rawY - downY).toInt()).coerceIn(dp(24), dp(1200))
                        runCatching { wm.updateViewLayout(pillView, params) }
                    }
                    true
                }
                else -> false
            }
        }

        wm.addView(pillView, params)
        pill = pillView
        dot = dotView
        label = labelText

        // Entrance: pop in with a springy overshoot.
        pillView.animate().alpha(1f).scaleX(1f).scaleY(1f).setDuration(420)
            .setInterpolator(OvershootInterpolator(2f)).start()

        // Pulse: the dot breathes, the island gently bobs — alive at rest.
        pulse = ValueAnimator.ofFloat(0.35f, 1f).apply {
            duration = 1100; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            addUpdateListener { a -> dotView.alpha = a.animatedValue as Float }
            start()
        }
        bob = ValueAnimator.ofFloat(0f, dp(3).toFloat()).apply {
            duration = 2600; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
            addUpdateListener { a ->
                if (pill != null && !dragged) {
                    params.y = dp(savedY(this@DynamicIslandService)) + (a.animatedValue as Float).toInt()
                    runCatching { wm.updateViewLayout(pillView, params) }
                }
            }
            start()
        }
    }

    private fun bounce() {
        val v = pill ?: return
        v.animate().scaleX(1.15f).scaleY(1.15f).setDuration(130)
            .setInterpolator(OvershootInterpolator(3f))
            .withEndAction { v.animate().scaleX(1f).scaleY(1f).setDuration(160).start() }
            .start()
    }

    /** Island reacts to the assistant: THINKING → fast cyan pulse, SPEAKING → glow, else rest. */
    private fun reflect(phase: String, heard: String) {
        val d = dot ?: return
        val l = label ?: return
        when (phase) {
            "THINKING" -> {
                l.text = "SOCH RAHA HOON…"
                (d.background as? GradientDrawable)?.setColor(0xFFFFC24B.toInt())
                pulse?.cancel()
                pulse = ValueAnimator.ofFloat(0.3f, 1f).apply {
                    duration = 420; repeatCount = ValueAnimator.INFINITE; repeatMode = ValueAnimator.REVERSE
                    addUpdateListener { a -> d.alpha = a.animatedValue as Float }; start()
                }
            }
            "SPEAKING" -> {
                l.text = "BOL RAHA HOON"
                (d.background as? GradientDrawable)?.setColor(0xFF2EE66B.toInt())
            }
            "LISTENING" -> {
                l.text = "SUN RAHA HOON"
                (d.background as? GradientDrawable)?.setColor(0xFF00E5FF.toInt())
            }
            else -> {
                l.text = "ULTRON"
                (d.background as? GradientDrawable)?.setColor(0xFF00E5FF.toInt())
            }
        }
        if (heard.isNotBlank() && phase == "THINKING") bounce()
    }

    override fun onDestroy() {
        scope.cancel()
        pulse?.cancel(); bob?.cancel()
        runCatching { windowManager?.removeView(pill) }
        pill = null; dot = null; label = null
        super.onDestroy()
    }
}
