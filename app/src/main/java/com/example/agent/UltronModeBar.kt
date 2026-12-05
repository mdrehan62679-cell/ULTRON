package com.example.agent

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.example.service.UltronVoiceForegroundService

private fun granted(c: Context, p: String) = ContextCompat.checkSelfPermission(c, p) == PackageManager.PERMISSION_GRANTED

/**
 * One switch that turns on "ULTRON MODE": asks for every permission ULTRON needs
 * (mic, contacts, calls, overlay, battery) and starts the always-on wake word.
 */
@SuppressLint("BatteryLife")
@Composable
fun UltronModeBar(active: Boolean, onToggle: (Boolean) -> Unit) {
    val context = LocalContext.current
    var hint by remember { mutableStateOf("") }

    fun finishEnable() {
        if (!granted(context, Manifest.permission.RECORD_AUDIO)) {
            hint = "Microphone permission zaroori hai"
            return
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(context)) {
            hint = "'Display over other apps' ON karke wapas aaiye, phir switch dabaiye"
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
            return
        }
        val pm = context.getSystemService(Context.POWER_SERVICE) as PowerManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !pm.isIgnoringBatteryOptimizations(context.packageName)) {
            runCatching {
                context.startActivity(
                    Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${context.packageName}"))
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            }
        }
        hint = ""
        onToggle(true)
    }

    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { _ ->
        finishEnable()
    }

    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 12.dp, vertical = 6.dp)
            .border(
                1.dp,
                Brush.horizontalGradient(listOf(Color(0xFF00E5FF), Color(0xFF8E5CFF), Color(0xFFFF4D9D))),
                RoundedCornerShape(16.dp)
            )
            .background(Color(0xCC050D1C), RoundedCornerShape(16.dp))
            .padding(horizontal = 14.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        androidx.compose.foundation.layout.Column(Modifier.weight(1f)) {
            Text(
                if (active) "ULTRON MODE • ON" else "ULTRON MODE • OFF",
                color = if (active) Color(0xFF00E5FF) else Color(0xFF7FA6C9),
                fontSize = 13.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace
            )
            Text(
                hint.ifBlank { if (active) "Kabhi bhi boliye \"Ultron\"…" else "ON karein — phir kahin se bhi \"Ultron\" boliye" },
                color = Color(0xFF9FB7D0), fontSize = 11.sp
            )
        }
        Text(
            "Apps", color = Color(0xFF00E5FF), fontSize = 12.sp,
            modifier = Modifier.clickable {
                context.startActivity(Intent(context, MiniAppActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.padding(6.dp)
        )
        if (active) {
            Text(
                "Talk", color = Color(0xFFFF4D9D), fontSize = 12.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.clickable { UltronVoiceForegroundService.activate(context) }.padding(6.dp)
            )
        }
        Switch(
            checked = active,
            onCheckedChange = { on ->
                if (!on) { onToggle(false); return@Switch }
                val perms = mutableListOf(
                    Manifest.permission.RECORD_AUDIO,
                    Manifest.permission.READ_CONTACTS,
                    Manifest.permission.CALL_PHONE
                )
                if (Build.VERSION.SDK_INT >= 33) perms += Manifest.permission.POST_NOTIFICATIONS
                val missing = perms.filter { !granted(context, it) }
                if (missing.isEmpty()) finishEnable() else launcher.launch(missing.toTypedArray())
            },
            colors = SwitchDefaults.colors(checkedTrackColor = Color(0xFF00B8D4), checkedThumbColor = Color.White)
        )
    }
}
