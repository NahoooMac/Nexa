package com.nexa.finance

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/**
 * Settings, grouped by what people look for: account & sync, security, appearance & language,
 * privacy, bank messages, then data & app.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable internal fun SettingsSheet(account: String?, syncOn: Boolean, lastSync: Long, theme: String, onTheme: (String) -> Unit, pinOn: Boolean, onPin: (Boolean) -> Unit,
                                      onRecheck: () -> Unit, onSignIn: () -> Unit, onSignOut: () -> Unit, onSync: (Boolean) -> Unit,
                                      hidden: Boolean, cal: Cal, capturing: Boolean, onClose: () -> Unit, onHide: () -> Unit, onCal: (Cal) -> Unit,
                                      onAllow: () -> Unit, onImport: () -> Unit, onDisable: () -> Unit, onBanks: () -> Unit, onExport: () -> Unit) {
    val ctx = LocalContext.current
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = bg) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(tr("Settings"), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = ink, modifier = Modifier.weight(1f))
                Box(Modifier.size(38.dp).clip(CircleShape).background(card).clickable(onClick = onClose), contentAlignment = Alignment.Center) {
                    Icon(Icons.Default.Close, tr("Close"), tint = ink, modifier = Modifier.size(20.dp)) }
            }

            // ---- Profile ----
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(card).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(52.dp).clip(CircleShape).background(lime), contentAlignment = Alignment.Center) {
                    if (account != null) Text(account.take(1).uppercase(), color = onLime, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                    else Icon(Icons.Default.Person, null, tint = onLime)
                }
                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                    Text(account ?: tr("Not signed in"), fontWeight = FontWeight.SemiBold, fontSize = 16.sp, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(7.dp).clip(CircleShape).background(if (account != null && syncOn) green else muted))
                        Text("  " + when {
                            account == null -> tr("Sign in to sync with Nexa web")
                            !syncOn -> tr("Sync is off")
                            lastSync > 0 -> tr("Synced") + " " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(lastSync))
                            else -> tr("Waiting for first sync")
                        }, fontSize = 12.sp, color = muted)
                    }
                }
                if (account == null) Button(onClick = onSignIn, colors = ButtonDefaults.buttonColors(containerColor = lime, contentColor = onLime)) { Text(tr("Sign in")) }
            }

            if (account != null) Section(tr("Account & sync")) {
                SwitchRow(Icons.Default.CloudSync, lilac, tr("Send bank transactions to Nexa web"),
                    tr(if (syncOn) "Goals, tasks and balances stay in step" else "Off: bank records stay on this phone"), syncOn, onChange = onSync)
                Divider()
                LinkRow(Icons.Default.Logout, peach, tr("Sign out"), null, danger = true, onClick = onSignOut)
            }

            // ---- Security ----
            Section(tr("Security")) {
                SwitchRow(Icons.Default.Lock, lilac, tr("App PIN"),
                    if (pinOn) tr("Asked when you open NEXA") else tr("Lock NEXA with a 4-digit PIN"), pinOn, onChange = onPin)
                if (pinOn) {
                    val bioStatus = remember { Biometric.status(ctx) }
                    if (bioStatus != Biometric.Status.UNSUPPORTED) {
                        var bioOn by remember { mutableStateOf(Pin.biometricOn(ctx)) }
                        Divider()
                        SwitchRow(Icons.Default.Fingerprint, mint, tr("Fingerprint or face"),
                            tr(if (bioStatus == Biometric.Status.NOT_ENROLLED) "Add one in your phone's settings first" else "Your PIN still works as a backup"),
                            bioOn, enabled = bioStatus == Biometric.Status.READY || bioOn) { on ->
                            if (!on) { Pin.setBiometric(ctx, false); bioOn = false }
                            else ctx.findActivity()?.let { act ->
                                Biometric.prompt(act, tr("Turn on biometric unlock"), tr("Confirm with your fingerprint or face")) { ok -> if (ok) { Pin.setBiometric(ctx, true); bioOn = true } }
                            }
                        }
                    }
                    Divider()
                    var after by remember { mutableIntStateOf(Pin.lockAfter(ctx)) }
                    RowLabel(Icons.Default.Timer, sand, tr("Lock again after leaving"))
                    Chips(Pin.LOCK_CHOICES.map { it.first to tr(it.second.removePrefix("After ")) }, after) { after = it; Pin.setLockAfter(ctx, it) }
                }
            }

            // ---- Appearance & language ----
            Section(tr("Appearance & language")) {
                RowLabel(Icons.Default.Translate, mint, tr("Language"))
                Segments(listOf("en" to "English", "am" to "አማርኛ"), Lang.code) { Lang.set(ctx, it); NexaWidget.refresh(ctx) }
                Divider()
                RowLabel(Icons.Default.Palette, lilac, tr("Theme"))
                Segments(listOf("dark" to tr("Dark"), "light" to tr("Light"), "system" to tr("Phone")), theme, onTheme)
                Divider()
                RowLabel(Icons.Default.CalendarMonth, sand, tr("Months start on day 1 of"))
                Segments(listOf(Cal.GREGORIAN to tr("Gregorian"), Cal.ETHIOPIAN to tr("Ethiopian")), cal, onCal)
            }

            // ---- Privacy ----
            Section(tr("Privacy")) {
                SwitchRow(Icons.Default.VisibilityOff, lilac, tr("Hide amounts"), tr("Masks balances and charts"), hidden) { onHide() }
                Divider()
                var widgetAmounts by remember { mutableStateOf(NexaWidget.showAmounts(ctx)) }
                SwitchRow(Icons.Default.Widgets, mint, tr("Show amounts on widget"), tr("Off: the home-screen widget shows ETB ••••"), widgetAmounts) { on ->
                    widgetAmounts = on; NexaWidget.setShowAmounts(ctx, on) }
                Text(tr("NEXA reads SMS only with your permission. Codes and message text are never saved."), fontSize = 12.sp, color = muted,
                    modifier = Modifier.padding(start = 52.dp, top = 2.dp))
            }

            // ---- Bank messages ----
            Section(tr("Bank messages")) {
                Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(vertical = 4.dp)) {
                    IconTile(Icons.Default.Sms, if (capturing) mint else peach)
                    Column(Modifier.weight(1f).padding(start = 12.dp)) {
                        Text(tr(if (capturing) "Reading new bank SMS" else "SMS reading is off"), fontWeight = FontWeight.Medium, color = ink)
                        Text(tr("Ads and notices are skipped"), fontSize = 12.sp, color = muted)
                    }
                    Box(Modifier.size(9.dp).clip(CircleShape).background(if (capturing) green else muted))
                }
                if (!capturing) Button(onClick = onAllow, Modifier.fillMaxWidth(), colors = ButtonDefaults.buttonColors(containerColor = lime, contentColor = onLime)) {
                    Text(tr("Allow SMS & import history")) }
                Divider()
                LinkRow(Icons.Default.AccountBalance, lilac, tr("Banks & SMS senders"), null, onClick = onBanks)
                LinkRow(Icons.Default.Refresh, sand, tr("Import history again"), null, onClick = onImport)
                LinkRow(Icons.Default.FactCheck, mint, tr("Re-check review messages"), null, onClick = onRecheck)
                if (capturing) LinkRow(Icons.Default.PauseCircle, peach, tr("Stop reading new SMS"), null, danger = true, onClick = onDisable)
            }

            // ---- Data & app ----
            Section(tr("Data & app")) {
                LinkRow(Icons.Default.FileDownload, mint, tr("Export transactions (CSV)"), null, onClick = onExport)
                LinkRow(Icons.Default.SystemUpdate, lilac, tr("Check for updates"), tr("You have") + " " + BuildConfig.VERSION_NAME) { UpdateCheck.request++ }
                var crash by remember { mutableStateOf(CrashNote.last(ctx)) }
                crash?.let { report ->
                    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
                    LinkRow(Icons.Default.BugReport, peach, tr("Copy last crash report"), null) {
                        clip.setText(androidx.compose.ui.text.AnnotatedString(report))
                        android.widget.Toast.makeText(ctx, tr("Crash report copied"), android.widget.Toast.LENGTH_SHORT).show()
                    }
                    LinkRow(Icons.Default.DeleteOutline, sand, tr("Clear crash report"), null) { CrashNote.clear(ctx); crash = null }
                }
            }
            Text("NEXA ${BuildConfig.VERSION_NAME}", fontSize = 12.sp, color = muted, modifier = Modifier.align(Alignment.CenterHorizontally))
        }
    }
}

// ---------- building blocks ----------
@Composable private fun Section(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, color = muted, modifier = Modifier.padding(start = 6.dp))
        Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(card).padding(horizontal = 14.dp, vertical = 10.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp), content = content)
    }
}

@Composable private fun IconTile(icon: ImageVector, tint: Color) {
    Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(tint), contentAlignment = Alignment.Center) {
        Icon(icon, null, tint = ink, modifier = Modifier.size(19.dp)) }
}

@Composable private fun SwitchRow(icon: ImageVector, tint: Color, title: String, sub: String?, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon, tint)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontWeight = FontWeight.Medium, color = ink)
            sub?.let { Text(it, fontSize = 12.sp, color = muted) }
        }
        Switch(checked, onChange, enabled = enabled, colors = SwitchDefaults.colors(checkedThumbColor = onLime, checkedTrackColor = lime))
    }
}

@Composable private fun LinkRow(icon: ImageVector, tint: Color, title: String, sub: String?, danger: Boolean = false, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onClick).padding(vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon, tint)
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontWeight = FontWeight.Medium, color = if (danger) coral else ink)
            sub?.let { Text(it, fontSize = 12.sp, color = muted) }
        }
        if (!danger) Icon(Icons.Default.ChevronRight, null, tint = muted)
    }
}

@Composable private fun RowLabel(icon: ImageVector, tint: Color, title: String) {
    Row(Modifier.padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        IconTile(icon, tint); Text(title, fontWeight = FontWeight.Medium, color = ink, modifier = Modifier.padding(start = 12.dp)) }
}

@Composable private fun Divider() = HorizontalDivider(color = line, modifier = Modifier.padding(start = 50.dp))

@Composable private fun <T> Segments(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(start = 50.dp).clip(RoundedCornerShape(14.dp)).background(raised).padding(3.dp)) {
        options.forEach { (value, label) ->
            val sel = value == selected
            Text(label, Modifier.weight(1f).clip(RoundedCornerShape(11.dp)).background(if (sel) lime else Color.Transparent)
                .clickable { onSelect(value) }.padding(vertical = 9.dp),
                color = if (sel) onLime else muted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, textAlign = androidx.compose.ui.text.style.TextAlign.Center)
        }
    }
}

@Composable private fun <T> Chips(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Row(Modifier.padding(start = 50.dp).horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (value, label) ->
            val sel = value == selected
            Text(label, Modifier.clip(CircleShape).background(if (sel) lime else raised).clickable { onSelect(value) }.padding(horizontal = 14.dp, vertical = 8.dp),
                color = if (sel) onLime else ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}
