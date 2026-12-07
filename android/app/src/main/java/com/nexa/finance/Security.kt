package com.nexa.finance

import android.content.Context
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Backspace
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.google.firebase.auth.EmailAuthProvider
import com.google.firebase.auth.GoogleAuthProvider
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import java.security.SecureRandom
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.PBEKeySpec

/** App PIN, stored only as a salted PBKDF2 hash. */
object Pin {
    private const val PREFS = "security"
    const val LENGTH = 4
    private fun prefs(c: Context) = c.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
    private fun hash(pin: String, salt: ByteArray): String =
        SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(PBEKeySpec(pin.toCharArray(), salt, 120_000, 256)).encoded
            .joinToString("") { "%02x".format(it) }

    fun isSet(c: Context) = prefs(c).contains("pinHash")
    fun set(c: Context, pin: String) {
        val salt = ByteArray(16).also { SecureRandom().nextBytes(it) }
        prefs(c).edit().putString("pinSalt", salt.joinToString("") { "%02x".format(it) }).putString("pinHash", hash(pin, salt)).putInt("fails", 0).apply()
    }
    fun clear(c: Context) = prefs(c).edit().remove("pinHash").remove("pinSalt").remove("fails").remove("lockedUntil").apply()
    fun check(c: Context, pin: String): Boolean {
        val p = prefs(c)
        val salt = p.getString("pinSalt", null)?.chunked(2)?.map { it.toInt(16).toByte() }?.toByteArray() ?: return false
        val ok = hash(pin, salt) == p.getString("pinHash", null)
        val fails = if (ok) 0 else p.getInt("fails", 0) + 1
        p.edit().putInt("fails", fails).putLong("lockedUntil", if (fails > 0 && fails % 5 == 0) System.currentTimeMillis() + 30_000L * (fails / 5) else p.getLong("lockedUntil", 0)).apply()
        return ok
    }
    /** After every 5 wrong tries, wait 30 s (then 60 s, …). */
    fun waitMillis(c: Context) = (prefs(c).getLong("lockedUntil", 0) - System.currentTimeMillis()).coerceAtLeast(0)
}

@Composable private fun Keypad(onDigit: (Char) -> Unit, onBack: () -> Unit, enabled: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        listOf("123", "456", "789", " 0<").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                row.forEach { ch ->
                    Box(Modifier.size(72.dp).clip(CircleShape).background(if (ch == ' ') androidx.compose.ui.graphics.Color.Transparent else raised)
                        .clickable(enabled = enabled && ch != ' ') { if (ch == '<') onBack() else onDigit(ch) }, contentAlignment = Alignment.Center) {
                        when (ch) {
                            '<' -> Icon(Icons.AutoMirrored.Filled.Backspace, "Delete", tint = ink)
                            ' ' -> {}
                            else -> Text("$ch", fontSize = 26.sp, fontWeight = FontWeight.SemiBold, color = ink)
                        }
                    }
                }
            }
        }
    }
}

@Composable private fun Dots(count: Int, offset: Float) {
    Row(Modifier.offset { IntOffset(offset.toInt(), 0) }, horizontalArrangement = Arrangement.spacedBy(16.dp)) {
        repeat(Pin.LENGTH) { i -> Box(Modifier.size(16.dp).clip(CircleShape).background(if (i < count) lime else raised).border(1.dp, line, CircleShape)) }
    }
}

/** Full-screen lock shown over the app until the right PIN is entered. */
@Composable internal fun PinLockScreen(onUnlock: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var entry by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var wait by remember { mutableLongStateOf(Pin.waitMillis(context)) }
    var forgot by remember { mutableStateOf(false) }
    val shake = remember { Animatable(0f) }
    LaunchedEffect(wait) { if (wait > 0) { delay(1000); wait = Pin.waitMillis(context) } }
    fun submit(pin: String) = scope.launch {
        if (Pin.check(context, pin)) onUnlock() else {
            entry = ""; message = "Wrong PIN"; wait = Pin.waitMillis(context)
            repeat(3) { shake.animateTo(18f); shake.animateTo(-18f) }; shake.animateTo(0f)
        }
    }
    Column(Modifier.fillMaxSize().background(bg).clickable(enabled = false) {}.systemBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(60.dp).clip(RoundedCornerShape(20.dp)).background(lime), contentAlignment = Alignment.Center) { Icon(Icons.Default.Lock, null, tint = onLime) }
        Text("Enter your PIN", color = ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 22.dp))
        Dots(entry.length, shake.value)
        Text(if (wait > 0) "Too many tries. Wait ${(wait + 999) / 1000} s" else message ?: " ", color = coral, fontSize = 13.sp, modifier = Modifier.padding(top = 14.dp, bottom = 26.dp))
        Keypad(onDigit = { d ->
            if (entry.length < Pin.LENGTH) { entry += d; message = null; if (entry.length == Pin.LENGTH) submit(entry) }
        }, onBack = { entry = entry.dropLast(1) }, enabled = wait == 0L)
        TextButton(onClick = { forgot = true }, modifier = Modifier.padding(top = 18.dp)) { Text("Forgot PIN?", color = muted) }
    }
    if (forgot) ForgotPinDialog(onClose = { forgot = false }) { Pin.clear(context); forgot = false; onUnlock() }
}

/** Resetting the PIN needs the Nexa account it belongs to (email password or Google). */
@Composable private fun ForgotPinDialog(onClose: () -> Unit, onReset: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val user = remember { Cloud.auth(context).currentUser }
    var password by remember { mutableStateOf("") }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    val google = user?.providerData?.any { it.providerId == "google.com" } == true
    AlertDialog(onDismissRequest = onClose, containerColor = raised, title = { Text("Reset your PIN") }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (user == null) Text("You're not signed in to a Nexa account, so the PIN can only be removed by clearing NEXA's data in Android Settings → Apps → NEXA → Storage. That also deletes records stored only on this phone.", color = muted, fontSize = 14.sp)
            else {
                Text("Confirm it's you with your Nexa account (${user.email ?: "Google"}). Your PIN will be removed; you can set a new one in Settings.", color = muted, fontSize = 14.sp)
                if (!google) OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text("Account password") }, singleLine = true,
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = androidx.compose.foundation.text.KeyboardOptions(keyboardType = KeyboardType.Password))
                error?.let { Text(it, color = coral, fontSize = 13.sp) }
            }
        }
    }, confirmButton = {
        if (user != null) Button(enabled = !busy && (google || password.length >= 6), onClick = {
            scope.launch {
                busy = true; error = null
                runCatching {
                    val cred = if (google) GoogleAuthProvider.getCredential(googleIdToken(context), null) else EmailAuthProvider.getCredential(user.email!!, password)
                    user.reauthenticate(cred).await()
                }.onSuccess { onReset() }.onFailure { e -> if (e.message != "cancelled") error = if (e is IllegalStateException) e.message else Cloud.message(e) }
                busy = false
            }
        }) { Text(if (google) "Confirm with Google" else "Confirm") }
    }, dismissButton = { TextButton(onClick = onClose) { Text(if (user == null) "OK" else "Cancel") } })
}

/** Enter a new PIN twice. */
@Composable internal fun PinSetupDialog(onClose: () -> Unit, onSet: (String) -> Unit) {
    var first by remember { mutableStateOf<String?>(null) }
    var entry by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    androidx.compose.ui.window.Dialog(onDismissRequest = onClose) {
        Column(Modifier.clip(RoundedCornerShape(28.dp)).background(card).padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            Text(if (first == null) "Choose a ${Pin.LENGTH}-digit PIN" else "Enter it again", color = ink, fontSize = 20.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center)
            Spacer(Modifier.height(18.dp)); Dots(entry.length, 0f)
            Text(message ?: " ", color = coral, fontSize = 13.sp, modifier = Modifier.padding(vertical = 12.dp))
            Keypad(onDigit = { d ->
                if (entry.length < Pin.LENGTH) {
                    entry += d; message = null
                    if (entry.length == Pin.LENGTH) {
                        val f = first
                        when { f == null -> { first = entry; entry = "" }; f == entry -> onSet(entry); else -> { first = null; entry = ""; message = "PINs didn't match. Try again." } }
                    }
                }
            }, onBack = { entry = entry.dropLast(1) }, enabled = true)
            TextButton(onClick = onClose, modifier = Modifier.padding(top = 8.dp)) { Text("Cancel", color = muted) }
        }
    }
}
