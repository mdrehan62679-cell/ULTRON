package com.example.license

import com.example.v6.holoBackground
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.agent.Holo
import com.example.agent.HologramOrb

private fun copy(context: Context, text: String) {
    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    cm.setPrimaryClip(ClipData.newPlainText("ULTRON", text))
    Toast.makeText(context, "Copied", Toast.LENGTH_SHORT).show()
}

@Composable
private fun HoloButton(label: String, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .fillMaxWidth()
            .height(52.dp)
            .clip(RoundedCornerShape(16.dp))
            .background(Brush.horizontalGradient(listOf(Holo.Cyan, Holo.Violet)))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Text(label, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 16.sp) }
}

@Composable
private fun HoloField(value: String, hint: String, onChange: (String) -> Unit) {
    Box(
        Modifier.fillMaxWidth()
            .border(1.dp, Holo.Cyan.copy(alpha = 0.5f), RoundedCornerShape(14.dp))
            .background(Color(0xFF1B1A2B), RoundedCornerShape(14.dp))
            .padding(16.dp)
    ) {
        if (value.isEmpty()) Text(hint, color = Holo.Ice.copy(alpha = 0.4f), fontFamily = FontFamily.Monospace)
        BasicTextField(
            value, onChange, singleLine = true,
            textStyle = TextStyle(color = Color.White, fontSize = 18.sp, fontFamily = FontFamily.Monospace),
            cursorBrush = SolidColor(Holo.Cyan), modifier = Modifier.fillMaxWidth()
        )
    }
}

/** Shown until the phone is unlocked (₹149 via UPI) or the owner code is entered. */
@Composable
fun PaywallScreen(onUnlocked: () -> Unit) {
    val context = LocalContext.current
    val deviceId = remember { License.deviceId(context) }
    var code by remember { mutableStateOf("") }
    var message by remember { mutableStateOf("") }

    Column(
        Modifier.fillMaxSize().holoBackground().statusBarsPadding().navigationBarsPadding().imePadding()
            .verticalScroll(rememberScrollState()).padding(20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        HologramOrb(Modifier.size(190.dp))
        Text("ULTRON", color = Holo.Cyan, fontSize = 30.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text("Your personal AI assistant", color = Holo.Ice, fontSize = 14.sp)
        Text(
            "Unlock lifetime access for ₹${License.PRICE_INR}",
            color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center
        )
        Column(
            Modifier.fillMaxWidth().border(1.dp, Holo.Violet.copy(alpha = 0.6f), RoundedCornerShape(16.dp)).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Text("1. Pay ₹${License.PRICE_INR} by UPI to ${License.OWNER_UPI_ID}", color = Holo.Ice, fontSize = 14.sp)
            Text("2. Send the payment screenshot + your Device ID to the owner", color = Holo.Ice, fontSize = 14.sp)
            Text("3. Enter the unlock code you receive", color = Holo.Ice, fontSize = 14.sp)
        }
        Text("YOUR DEVICE ID", color = Holo.Cyan, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
        Text(
            deviceId, color = Color.White, fontSize = 26.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold,
            modifier = Modifier.clickable { copy(context, deviceId) }
        )
        Text("Tap to copy", color = Holo.Ice.copy(alpha = 0.5f), fontSize = 11.sp)
        HoloButton("Pay ₹${License.PRICE_INR} with UPI") {
            val ok = runCatching {
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(License.upiLink(context))).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }.isSuccess
            if (!ok) message = "No UPI app found. Pay manually to ${License.OWNER_UPI_ID}"
        }
        Spacer(Modifier.height(4.dp))
        HoloField(code, "XXXX-XXXX-XXXX") { code = it }
        HoloButton("Unlock ULTRON") {
            when (License.redeem(context, code)) {
                "owner" -> { message = "Welcome back, Boss."; onUnlocked() }
                "unlocked" -> { message = "Unlocked. Welcome!"; onUnlocked() }
                else -> message = "Wrong code for this device."
            }
        }
        if (message.isNotBlank()) Text(message, color = Holo.Pink, fontSize = 14.sp)
    }
}

/** Owner-only: turn a buyer's Device ID into their unlock code. */
@Composable
fun OwnerPanel(onClose: () -> Unit) {
    val context = LocalContext.current
    var buyer by remember { mutableStateOf("") }
    val result = remember(buyer) {
        val clean = buyer.uppercase().filter { it.isLetterOrDigit() }
        if (clean.length == 8) License.unlockCodeFor(clean) else ""
    }
    Column(
        Modifier.fillMaxSize().holoBackground().statusBarsPadding().imePadding().padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Text("OWNER PANEL", color = Holo.Cyan, fontSize = 22.sp, fontWeight = FontWeight.Bold, fontFamily = FontFamily.Monospace)
        Text("Payment check karke buyer ka Device ID daaliye. Unlock code sirf usi phone par chalega.", color = Holo.Ice, fontSize = 13.sp)
        HoloField(buyer, "Buyer Device ID (XXXX-XXXX)") { buyer = it }
        if (result.isNotEmpty()) {
            Text("UNLOCK CODE", color = Holo.Cyan, fontSize = 11.sp, fontFamily = FontFamily.Monospace)
            Text(result, color = Color.White, fontSize = 28.sp, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold)
            HoloButton("Copy code") { copy(context, result) }
        }
        Spacer(Modifier.weight(1f))
        HoloButton("Close", onClick = onClose)
    }
}
