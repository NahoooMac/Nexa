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
import androidx.compose.material.icons.filled.Fingerprint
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
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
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
    fun clear(c: Context) = prefs(c).edit().remove("pinHash").remove("pinSalt").remove("fails").remove("lockedUntil").remove("biometric").apply()
    /** Fingerprint / face unlock on top of the PIN (the PIN always stays as the fallback). */
    fun biometricOn(c: Context) = isSet(c) && prefs(c).getBoolean("biometric", false)
    fun setBiometric(c: Context, on: Boolean) = prefs(c).edit().putBoolean("biometric", on).apply()
    fun resetFails(c: Context) = prefs(c).edit().putInt("fails", 0).remove("lockedUntil").apply()
    fun check(c: Context, pin: String): Boolean {
        val p = prefs(c)
        val salt = p.getString("pinSalt", null)?.chunked(2)?.map { it.toInt(16).toByte() }?.toByteArray() ?: return false
        val ok = hash(pin, salt) == p.getString("pinHash", null)
        val fails = if (ok) 0 else p.getInt("fails", 0) + 1
        val e = p.edit().putInt("fails", fails)
        if (fails > 0 && fails % 5 == 0) { val len = 30_000L * (fails / 5); e.putLong("lockedUntil", System.currentTimeMillis() + len).putLong("lockLen", len) }
        e.apply()
        return ok
    }
    /** The PIN hash is deliberately slow (about half a second on a phone), so it never runs on the UI thread. */
    suspend fun checkAsync(c: Context, pin: String) = withContext(Dispatchers.Default) { check(c, pin) }
    suspend fun setAsync(c: Context, pin: String) = withContext(Dispatchers.Default) { set(c, pin) }
    /** Wrong tries left before the next wait. */
    fun triesLeft(c: Context) = 5 - prefs(c).getInt("fails", 0) % 5
    fun lockLength(c: Context) = prefs(c).getLong("lockLen", 30_000L).coerceAtLeast(1)
    /** How long NEXA may stay in the background before asking for the PIN again (seconds; 0 = immediately). */
    val LOCK_CHOICES = listOf(0 to "Immediately", 30 to "After 30 seconds", 60 to "After 1 minute", 300 to "After 5 minutes")
    fun lockAfter(c: Context) = prefs(c).getInt("lockAfter", 30)
    fun setLockAfter(c: Context, seconds: Int) = prefs(c).edit().putInt("lockAfter", seconds).apply()
    /** After every 5 wrong tries, wait 30 s (then 60 s, …). */
    fun waitMillis(c: Context) = (prefs(c).getLong("lockedUntil", 0) - System.currentTimeMillis()).coerceAtLeast(0)
}

@Composable private fun Keypad(onDigit: (Char) -> Unit, onBack: () -> Unit, enabled: Boolean, onBiometric: (() -> Unit)? = null) {
    Column(verticalArrangement = Arrangement.spacedBy(14.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        listOf("123", "456", "789", (if (onBiometric != null) "b" else " ") + "0<").forEach { row ->
            Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                row.forEach { ch ->
                    Box(Modifier.size(72.dp).clip(CircleShape).background(if (ch == ' ') androidx.compose.ui.graphics.Color.Transparent else raised)
                        .clickable(enabled = (enabled || ch == 'b') && ch != ' ') { when (ch) { '<' -> onBack(); 'b' -> onBiometric?.invoke(); else -> onDigit(ch) } },
                        contentAlignment = Alignment.Center) {
                        when (ch) {
                            '<' -> Icon(Icons.AutoMirrored.Filled.Backspace, "Delete", tint = ink)
                            'b' -> Icon(Icons.Default.Fingerprint, "Unlock with fingerprint or face", tint = limeText, modifier = Modifier.size(32.dp))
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
@Composable internal fun PinLockScreen(onUnlock: () -> Unit, allowBiometric: Boolean = true) {
    val context = LocalContext.current
    // Fingerprint / face first (if turned on); the keypad stays for the PIN.
    val bio = allowBiometric && Pin.biometricOn(context) && Biometric.status(context) == Biometric.Status.READY
    fun askBiometric() {
        val activity = context.findActivity() ?: return
        Biometric.prompt(activity, "Unlock NEXA", "Use your fingerprint or face") { ok -> if (ok) { Pin.resetFails(context); onUnlock() } }
    }
    LaunchedEffect(bio) { if (bio) { delay(350); askBiometric() } }
    val scope = rememberCoroutineScope()
    var entry by remember { mutableStateOf("") }
    var message by remember { mutableStateOf<String?>(null) }
    var wait by remember { mutableLongStateOf(Pin.waitMillis(context)) }
    var forgot by remember { mutableStateOf(false) }
    var checking by remember { mutableStateOf(false) }
    val shake = remember { Animatable(0f) }
    // Countdown: ticks until the wait is over, then the keypad comes back on its own.
    LaunchedEffect(wait > 0) { while (wait > 0) { delay(200); wait = Pin.waitMillis(context) } }
    fun submit(pin: String) = scope.launch {
        checking = true
        val ok = Pin.checkAsync(context, pin)
        checking = false
        if (ok) onUnlock() else {
            entry = ""; wait = Pin.waitMillis(context)
            val left = Pin.triesLeft(context)
            message = if (wait > 0) null else if (left <= 3) "Wrong PIN · $left ${if (left == 1) "try" else "tries"} left" else "Wrong PIN"
            repeat(3) { shake.animateTo(18f); shake.animateTo(-18f) }; shake.animateTo(0f)
        }
    }
    Column(Modifier.fillMaxSize().background(bg).clickable(enabled = false) {}.systemBarsPadding().padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
        Box(Modifier.size(60.dp).clip(RoundedCornerShape(20.dp)).background(lime), contentAlignment = Alignment.Center) { Icon(Icons.Default.Lock, null, tint = onLime) }
        Text(tr("Enter your PIN"), color = ink, fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(top = 18.dp, bottom = 22.dp))
        if (wait > 0) LockCountdown(wait, Pin.lockLength(context)) else {
            Dots(entry.length, shake.value)
            Box(Modifier.height(48.dp), contentAlignment = Alignment.Center) {
                if (checking) CircularProgressIndicator(Modifier.size(20.dp), color = lime, strokeWidth = 2.dp)
                else Text(message ?: " ", color = coral, fontSize = 13.sp)
            }
        }
        Spacer(Modifier.height(10.dp))
        Keypad(onDigit = { d ->
            if (entry.length < Pin.LENGTH) { entry += d; message = null; if (entry.length == Pin.LENGTH) submit(entry) }
        }, onBack = { entry = entry.dropLast(1) }, enabled = wait == 0L && !checking, onBiometric = if (bio) ({ askBiometric() }) else null)
        TextButton(onClick = { forgot = true }, modifier = Modifier.padding(top = 18.dp)) { Text(tr("Forgot PIN?"), color = muted) }
    }
    if (forgot) ForgotPinDialog(onClose = { forgot = false }) { Pin.clear(context); forgot = false; onUnlock() }
}

/** Ring that empties as the wrong-PIN wait runs out, with the time left in the middle. */
@Composable internal fun LockCountdown(waitMs: Long, totalMs: Long) {
    val secs = (waitMs + 999) / 1000
    Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(Modifier.size(84.dp), contentAlignment = Alignment.Center) {
            CircularProgressIndicator(progress = { (waitMs.toFloat() / totalMs).coerceIn(0f, 1f) }, modifier = Modifier.fillMaxSize(),
                color = coral, trackColor = raised, strokeWidth = 5.dp)
            Text(tr("%d:%02d").format(secs / 60, secs % 60), color = ink, fontSize = 20.sp, fontWeight = FontWeight.Bold)
        }
        Text(tr("Too many wrong tries. Try again when the timer ends."), color = muted, fontSize = 13.sp, textAlign = TextAlign.Center)
    }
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
    AlertDialog(onDismissRequest = onClose, containerColor = raised, title = { Text(tr("Reset your PIN")) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (user == null) Text(tr("You're not signed in to a Nexa account, so the PIN can only be removed by clearing NEXA's data in Android Settings → Apps → NEXA → Storage. That also deletes records stored only on this phone."), color = muted, fontSize = 14.sp)
            else {
                Text("Confirm it's you with your Nexa account (${user.email ?: "Google"}). Your PIN will be removed; you can set a new one in Settings.", color = muted, fontSize = 14.sp)
                if (!google) OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text(tr("Account password")) }, singleLine = true,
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
            TextButton(onClick = onClose, modifier = Modifier.padding(top = 8.dp)) { Text(tr("Cancel"), color = muted) }
        }
    }
}

/** Android's own fingerprint / face screen (Android 10+). NEXA never sees the fingerprint or face, only "yes, it's the owner". */
object Biometric {
    enum class Status { READY, NOT_ENROLLED, UNSUPPORTED }
    // Weak includes the face unlock most phones have; strong is fingerprint and secure face.
    private val authenticators = android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_WEAK

    fun status(c: Context): Status {
        if (android.os.Build.VERSION.SDK_INT < 29) return Status.UNSUPPORTED
        // Fail safe: an odd phone (or test tool) without the service must never crash Settings or the lock screen.
        val bm = runCatching { c.getSystemService(android.hardware.biometrics.BiometricManager::class.java) }.getOrNull() ?: return Status.UNSUPPORTED
        val r = runCatching { if (android.os.Build.VERSION.SDK_INT >= 30) bm.canAuthenticate(authenticators) else @Suppress("DEPRECATION") bm.canAuthenticate() }
            .getOrDefault(android.hardware.biometrics.BiometricManager.BIOMETRIC_ERROR_HW_UNAVAILABLE)
        return when (r) {
            android.hardware.biometrics.BiometricManager.BIOMETRIC_SUCCESS -> Status.READY
            android.hardware.biometrics.BiometricManager.BIOMETRIC_ERROR_NONE_ENROLLED -> Status.NOT_ENROLLED
            else -> Status.UNSUPPORTED
        }
    }

    fun prompt(activity: android.app.Activity, title: String, subtitle: String, done: (Boolean) -> Unit) {
        if (android.os.Build.VERSION.SDK_INT < 29) { done(false); return }
        val executor = activity.mainExecutor
        val builder = android.hardware.biometrics.BiometricPrompt.Builder(activity).setTitle(title).setSubtitle(subtitle)
            .setNegativeButton("Use PIN", executor) { _, _ -> done(false) }
        if (android.os.Build.VERSION.SDK_INT >= 30) builder.setAllowedAuthenticators(authenticators)
        builder.build().authenticate(android.os.CancellationSignal(), executor, object : android.hardware.biometrics.BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: android.hardware.biometrics.BiometricPrompt.AuthenticationResult?) = done(true)
            override fun onAuthenticationError(errorCode: Int, errString: CharSequence?) = done(false)
        })
    }
}

internal fun Context.findActivity(): android.app.Activity? {
    var c: Context? = this
    while (c is android.content.ContextWrapper) { if (c is android.app.Activity) return c; c = c.baseContext }
    return null
}
