@file:OptIn(ExperimentalMaterial3Api::class)

package com.nexa.finance

import android.content.Context
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.Circle
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.launch
import java.math.BigDecimal
import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.util.Locale

internal val violetLight get() = limeText
internal fun hexColor(hex: String, fallback: Color = violet): Color = runCatching { Color(android.graphics.Color.parseColor(hex)) }.getOrDefault(fallback)
private fun cents(birr: Double): Long = BigDecimal.valueOf(birr).movePointRight(2).toLong()
private fun birr(centimes: Long): Double = BigDecimal.valueOf(centimes, 2).toDouble()
/** Whole-birr amounts for goals: "ETB 60,000". */
private fun etbWhole(v: Double, hide: Boolean) = if (hide) "ETB ••••" else "ETB " + String.format(Locale.US, "%,.0f", v)
private fun parseIso(s: String?): LocalDate? = runCatching { LocalDate.parse(s!!.take(10)) }.getOrNull()

/** "Today", "Tomorrow", "Yesterday", "Mon, Dec 8" */
internal fun dayLabel(d: LocalDate, today: LocalDate = LocalDate.now()): String = when (d) {
    today -> "Today"; today.plusDays(1) -> "Tomorrow"; today.minusDays(1) -> "Yesterday"
    else -> d.format(DateTimeFormatter.ofPattern(if (d.year == today.year) "EEE, MMM d" else "MMM d, yyyy", Locale.ENGLISH))
}
private fun time12(hhmm: String?): String? = hhmm?.let { runCatching { java.time.LocalTime.parse(it.take(5)).format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)) }.getOrNull() }

// ═══ Sign in ══════════════════════════════════════════════════════════════════

/** Android's Google account picker → a Google ID token for Firebase. */
internal suspend fun googleIdToken(context: Context): String {
    val option = com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption.Builder(BuildConfig.GOOGLE_WEB_CLIENT_ID).build()
    val request = androidx.credentials.GetCredentialRequest.Builder().addCredentialOption(option).build()
    val cred = try {
        androidx.credentials.CredentialManager.create(context).getCredential(context, request).credential
    } catch (e: androidx.credentials.exceptions.GetCredentialCancellationException) {
        throw IllegalStateException("cancelled")
    } catch (e: androidx.credentials.exceptions.NoCredentialException) {
        throw IllegalStateException("No Google account was found on this phone. Add one in Android Settings → Accounts.")
    } catch (e: Exception) {
        val t = "${e.javaClass.simpleName} ${e.message}"
        throw IllegalStateException(if ("28444" in t || "28433" in t || "eveloper console" in t || "10:" in t)
            "Google sign-in isn't registered for this app yet. Add the app's SHA-1 in Firebase (Project settings → Your apps → Android), or sign in with email."
            else "Google sign-in failed: ${e.message ?: e.javaClass.simpleName}")
    }
    if (cred is androidx.credentials.CustomCredential && cred.type == com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL)
        return com.google.android.libraries.identity.googleid.GoogleIdTokenCredential.createFrom(cred.data).idToken
    throw IllegalStateException("Google sign-in returned an unexpected result")
}

@Composable internal fun SignInSheet(onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = card) {
        SignInForm(Modifier.padding(horizontal = 22.dp).padding(bottom = 28.dp), onDone = onClose)
    }
}

@Composable internal fun SignInForm(modifier: Modifier = Modifier, onDone: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var register by remember { mutableStateOf(false) }
    var name by remember { mutableStateOf("") }
    var email by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }
    fun run(block: suspend () -> Unit) = scope.launch {
        busy = true; error = null
        runCatching { block() }.onSuccess { onDone() }.onFailure { e -> if (e.message != "cancelled") error = if (e is IllegalStateException) e.message else Cloud.message(e) }
        busy = false
    }
    Column(modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(lime), contentAlignment = Alignment.Center) {
            Text(tr("N"), color = onLime, fontSize = 28.sp, fontWeight = FontWeight.Black)
        }
        Text(if (register) "Create your Nexa account" else "Sign in to Nexa", fontSize = 22.sp, fontWeight = FontWeight.Black, color = ink)
        Text(tr("Same account as your Nexa web app. Goals, tasks, reminders and bank transactions stay in sync on both."), color = muted, fontSize = 13.sp, textAlign = TextAlign.Center)
        OutlinedButton(onClick = { run { Cloud.signInWithGoogleToken(context, googleIdToken(context)) } }, enabled = !busy, modifier = Modifier.fillMaxWidth().height(52.dp),
            shape = RoundedCornerShape(16.dp), border = BorderStroke(1.dp, Color(0x33FFFFFF))) {
            Box(Modifier.size(22.dp).clip(CircleShape).background(Color.White), contentAlignment = Alignment.Center) { Text(tr("G"), color = Color(0xFF4285F4), fontWeight = FontWeight.Black, fontSize = 13.sp) }
            Text(tr("   Continue with Google"), color = ink, fontWeight = FontWeight.SemiBold)
        }
        Row(verticalAlignment = Alignment.CenterVertically) { HorizontalDivider(Modifier.weight(1f), color = line); Text(tr("  or  "), color = muted, fontSize = 12.sp); HorizontalDivider(Modifier.weight(1f), color = line) }
        if (register) OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text(tr("Name")) }, singleLine = true, shape = RoundedCornerShape(14.dp))
        OutlinedTextField(email, { email = it }, Modifier.fillMaxWidth(), label = { Text(tr("Email")) }, singleLine = true, shape = RoundedCornerShape(14.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email))
        OutlinedTextField(password, { password = it }, Modifier.fillMaxWidth(), label = { Text(tr("Password")) }, singleLine = true, shape = RoundedCornerShape(14.dp),
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password))
        error?.let { Text(it, color = coral, fontSize = 13.sp, textAlign = TextAlign.Center) }
        Button(onClick = { run { if (register) Cloud.register(context, name, email, password) else Cloud.signIn(context, email, password) } },
            enabled = !busy && email.isNotBlank() && password.length >= 6, modifier = Modifier.fillMaxWidth().height(52.dp), shape = RoundedCornerShape(16.dp)) {
            if (busy) CircularProgressIndicator(Modifier.size(20.dp), color = onLime, strokeWidth = 2.dp) else Text(if (register) "Create account" else "Sign in", fontWeight = FontWeight.Bold)
        }
        TextButton(onClick = { register = !register; error = null }) { Text(if (register) "I already have an account" else "New here? Create an account", color = violetLight) }
    }
}

@Composable internal fun SignInPrompt(icon: ImageVector, title: String, body: String, onSignIn: () -> Unit) =
    EmptyState(icon, title, body, "Sign in to Nexa", onSignIn)

// ═══ Home pieces ══════════════════════════════════════════════════════════════

private val QUICK = listOf<Pair<String, Period>>("Today" to Period.Today, "This month" to Period.Month(0), "Last month" to Period.Month(-1), "All time" to Period.All)

/** Total balance (latest bank balances) with a Today / This month / Last month / All time switch for money in and out. */
@Composable internal fun HomeBalance(balance: Long, rows: List<Record>, web: List<WebTx>, cal: Cal, hidden: Boolean, syncing: Boolean = false, toggle: () -> Unit) {
    var choice by rememberSaveableString("This month")
    val range = QUICK.first { it.first == choice }.second.range(LocalDate.now(), cal)
    val s = remember(rows, range) { summary(rows.filter { localDate(it.date) in range }) }
    val webIn = remember(web, range) { web.filter { it.type == "income" && parseIso(it.date)?.let { d -> d in range } == true }.sumOf { cents(it.amount) } }
    val webOut = remember(web, range) { web.filter { it.type == "expense" && parseIso(it.date)?.let { d -> d in range } == true }.sumOf { cents(it.amount) } }
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Total balance"), color = muted, fontSize = 15.sp)
            Icon(if (hidden) Icons.Default.VisibilityOff else Icons.Default.Visibility, if (hidden) "Show amounts" else "Hide amounts", tint = muted,
                modifier = Modifier.padding(start = 8.dp).size(18.dp).clip(CircleShape).clickable(onClick = toggle))
            if (syncing) {
                CircularProgressIndicator(Modifier.padding(start = 10.dp).size(13.dp), color = limeText, strokeWidth = 2.dp)
                Text(tr("  ") + tr("Updating…"), color = muted, fontSize = 12.sp)
            }
        }
        // While new bank messages are read on open, show a placeholder instead of a stale balance.
        if (syncing) Box(Modifier.padding(vertical = 6.dp).width(220.dp).height(36.dp).clip(RoundedCornerShape(12.dp)).background(raised))
        else MoneyText(balance, 40.sp, ink, hidden, FontWeight.Bold)
        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            QUICK.forEach { (label, _) ->
                val sel = label == choice
                Text(tr(label), Modifier.clip(CircleShape).background(if (sel) lime else card).clickable { choice = label }.padding(horizontal = 14.dp, vertical = 7.dp),
                    color = if (sel) onLime else muted, fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
            }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(18.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.SouthWest, null, tint = limeText, modifier = Modifier.size(15.dp)); Text(tr(" In "), color = muted, fontSize = 13.sp); Text(etb(s.income + webIn, hidden), color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
            Row(verticalAlignment = Alignment.CenterVertically) { Icon(Icons.Default.NorthEast, null, tint = lavender, modifier = Modifier.size(15.dp)); Text(tr(" Out "), color = muted, fontSize = 13.sp); Text(etb(s.spending + webOut, hidden), color = ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold) }
        }
    }
}

@Composable private fun rememberSaveableString(initial: String): MutableState<String> = androidx.compose.runtime.saveable.rememberSaveable { mutableStateOf(initial) }

@Composable internal fun TodayPanel(tasks: List<Task>, reminders: List<Reminder>, onToggle: (Task) -> Unit, openTasks: () -> Unit, openReminders: () -> Unit) {
    val today = LocalDate.now()
    val due = tasks.filter { !it.completed && (parseIso(it.dueDate)?.let { d -> !d.isAfter(today) } ?: false) }
    val soon = reminders.filter { !it.dismissed && (parseIso(it.dueDate)?.let { d -> !d.isAfter(today.plusDays(1)) } ?: false) }
    Panel(Modifier, 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(tr("Today"), fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
            Text("${due.size} tasks · ${soon.size} reminders", color = muted, fontSize = 12.sp)
        }
        if (due.isEmpty() && soon.isEmpty()) Text(tr("Nothing due. Add a task or reminder with the + button."), color = muted, fontSize = 13.sp)
        due.take(4).forEach { TaskRow(it, onToggle = { onToggle(it) }, onDelete = null) }
        if (due.size > 4) TextButton(onClick = openTasks) { Text("See all ${due.size} tasks", color = violetLight) }
        soon.take(2).forEach { r -> ReminderLine(r) { openReminders() } }
    }
}

@Composable private fun ReminderLine(r: Reminder, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 8.dp, horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(sand), contentAlignment = Alignment.Center) { Icon(Icons.Default.NotificationsActive, null, tint = amber, modifier = Modifier.size(16.dp)) }
        Text(r.title, Modifier.weight(1f).padding(horizontal = 10.dp), fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Text(listOfNotNull(parseIso(r.dueDate)?.let { dayLabel(it) }, time12(r.dueTime)).joinToString(" · "), color = muted, fontSize = 12.sp)
    }
}

@Composable internal fun GoalsStrip(goals: List<Goal>, balances: Map<String, Long>, hidden: Boolean, open: () -> Unit) {
    val active = goals.filter { it.status != "completed" }
    if (active.isEmpty()) return
    LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        items(active, key = { it.id }) { g ->
            val c = hexColor(g.color)
            val p = goalProgress(g, balances)
            Surface(Modifier.width(170.dp).clickable(onClick = open), shape = RoundedCornerShape(20.dp), color = card, border = BorderStroke(1.dp, line)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(28.dp).clip(RoundedCornerShape(9.dp)).background(c.copy(alpha = .18f)), contentAlignment = Alignment.Center) { Icon(categoryIcon(g.category), null, tint = c, modifier = Modifier.size(15.dp)) }
                        Text("  $p%", fontWeight = FontWeight.Bold, color = c, fontSize = 13.sp)
                    }
                    Text(g.title, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    LinearProgressIndicator(progress = { p / 100f }, Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), color = c, trackColor = raised, strokeCap = StrokeCap.Round, drawStopIndicator = {})
                    Text(if (g.isSavings) "${etbWhole(goalSaved(g, balances), hidden)} of ${etbWhole(g.targetBudget!!, hidden)}" else "${g.milestones.count { it.completed }}/${g.milestones.size} steps",
                        color = muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
        }
    }
}

// ═══ Goals ════════════════════════════════════════════════════════════════════

internal fun categoryIcon(c: String): ImageVector = when (c) {
    "savings" -> Icons.Default.Savings; "purchase" -> Icons.Default.ShoppingCart; "travel" -> Icons.Default.Flight
    "education" -> Icons.Default.School; "fitness" -> Icons.Default.FitnessCenter; "personal" -> Icons.Default.Star; else -> Icons.Default.Flag
}
/** Savings goals linked to an account follow that account's balance. */
internal fun goalSaved(g: Goal, balances: Map<String, Long>): Double = g.linkedAccount?.let { balances[it] }?.let(::birr) ?: g.currentSavings
internal fun goalProgress(g: Goal, balances: Map<String, Long>): Int = when {
    g.isSavings -> (goalSaved(g, balances) / g.targetBudget!! * 100).toInt().coerceIn(0, 100)
    g.milestones.isNotEmpty() -> g.milestones.count { it.completed } * 100 / g.milestones.size
    else -> g.progress.coerceIn(0, 100)
}

@Composable internal fun GoalsScreen(padding: PaddingValues, store: CloudStore?, goals: List<Goal>, balances: Map<String, Long>, hidden: Boolean, signIn: () -> Unit, add: () -> Unit) {
    var moneyFor by remember { mutableStateOf<Goal?>(null) }
    var deleting by remember { mutableStateOf<Goal?>(null) }
    LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (store == null) { item { SignInPrompt(Icons.Default.Flag, "Your goals live in Nexa", "Sign in to see and add savings goals and life goals. They sync with your Nexa web app.", signIn) }; return@LazyColumn }
        val active = goals.filter { goalProgress(it, balances) < 100 }
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Active goals", "${active.size}", Icons.Default.Flag, lilac, Modifier.weight(1f))
                StatTile("Saved for goals", etbWhole(goals.filter { it.isSavings }.sumOf { goalSaved(it, balances) }, hidden), Icons.Default.Savings, mint, Modifier.weight(1f))
            }
        }
        if (goals.isEmpty()) item { EmptyState(Icons.Default.Flag, "No goals yet", "Save toward something (a laptop, a trip) or set a life goal with steps.", "Add a goal", add) }
        items(goals, key = { it.id }) { g -> GoalCard(g, balances, hidden, onMoney = { moneyFor = g }, onToggle = { i -> store.toggleMilestone(g, i) }, onDelete = { deleting = g }) }
    }
    moneyFor?.let { g ->
        SavingsDialog(g, hidden, onClose = { moneyFor = null }) { amount -> store?.setSavings(g, amount); moneyFor = null }
    }
    deleting?.let { g ->
        AlertDialog(onDismissRequest = { deleting = null }, containerColor = raised, title = { Text("Delete \"${g.title}\"?") }, text = { Text(tr("It's removed here and from Nexa web.")) },
            confirmButton = { TextButton(onClick = { store?.deleteGoal(g); deleting = null }) { Text(tr("Delete"), color = coral) } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text(tr("Cancel")) } })
    }
}

@Composable private fun GoalCard(g: Goal, balances: Map<String, Long>, hidden: Boolean, onMoney: () -> Unit, onToggle: (Int) -> Unit, onDelete: () -> Unit) {
    val c = hexColor(g.color)
    val p = goalProgress(g, balances)
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(RoundedCornerShape(13.dp)).background(c.copy(alpha = .18f)), contentAlignment = Alignment.Center) { Icon(categoryIcon(g.category), null, tint = c, modifier = Modifier.size(21.dp)) }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text(g.title, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 2, overflow = TextOverflow.Ellipsis)
                Text(listOfNotNull(GOAL_CATEGORIES.firstOrNull { it.first == g.category }?.second, parseIso(g.targetDate)?.let { "by " + it.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)) }).joinToString(" · "),
                    color = muted, fontSize = 12.sp)
            }
            Text("$p%", fontWeight = FontWeight.Black, color = c, fontSize = 18.sp)
            IconButton(onClick = onDelete) { Icon(Icons.Default.DeleteOutline, "Delete goal", tint = muted, modifier = Modifier.size(19.dp)) }
        }
        if (g.description.isNotBlank()) Text(g.description, color = muted, fontSize = 13.sp)
        LinearProgressIndicator(progress = { p / 100f }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = c, trackColor = raised, strokeCap = StrokeCap.Round, drawStopIndicator = {})
        if (g.isSavings) {
            val saved = goalSaved(g, balances)
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${etbWhole(saved, hidden)} of ${etbWhole(g.targetBudget!!, hidden)}", fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                    Text(if (saved >= g.targetBudget) "Goal reached 🎉" else "${etbWhole(g.targetBudget - saved, hidden)} to go", color = muted, fontSize = 12.sp)
                }
                if (g.linkedAccount != null) Row(verticalAlignment = Alignment.CenterVertically) {
                    Avatar(g.linkedAccount, palette[0], 26); Text(tr("  Follows balance"), color = muted, fontSize = 11.sp)
                } else FilledTonalButton(onClick = onMoney, shape = RoundedCornerShape(12.dp)) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Text(tr(" Update saved")) }
            }
        }
        g.milestones.forEachIndexed { i, m ->
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable { onToggle(i) }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (m.completed) Icons.Default.CheckCircle else Icons.Outlined.Circle, null, tint = if (m.completed) green else muted, modifier = Modifier.size(20.dp))
                Text("  ${m.title}", fontSize = 14.sp, color = if (m.completed) muted else ink, textDecoration = if (m.completed) TextDecoration.LineThrough else null)
            }
        }
    }
}

@Composable private fun SavingsDialog(g: Goal, hidden: Boolean, onClose: () -> Unit, onSave: (Double) -> Unit) {
    var add by remember { mutableStateOf("") }
    var mode by remember { mutableStateOf("Add") }
    AlertDialog(onDismissRequest = onClose, containerColor = raised, title = { Text(g.title, fontWeight = FontWeight.Bold) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Saved so far: ${etb(cents(g.currentSavings), hidden)}", color = muted)
            Chips(listOf("Add", "Take out", "Set total"), mode) { mode = it }
            OutlinedTextField(add, { add = it }, Modifier.fillMaxWidth(), label = { Text(tr("Amount")) }, prefix = { Text(tr("ETB ")) }, singleLine = true,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
        }
    }, confirmButton = {
        val v = add.replace(",", "").toDoubleOrNull()
        Button(enabled = v != null && v >= 0, onClick = {
            onSave(when (mode) { "Add" -> g.currentSavings + v!!; "Take out" -> (g.currentSavings - v!!).coerceAtLeast(0.0); else -> v!! })
        }) { Text(tr("Save")) }
    }, dismissButton = { TextButton(onClick = onClose) { Text(tr("Cancel")) } })
}

@Composable internal fun AddGoalDialog(accounts: List<String>, onClose: () -> Unit, onSave: (title: String, desc: String, category: String, color: String, date: LocalDate?, target: Double?, saved: Double, steps: List<String>, linked: String?) -> Unit) {
    var savings by remember { mutableStateOf(true) }
    var title by remember { mutableStateOf("") }
    var desc by remember { mutableStateOf("") }
    var category by remember { mutableStateOf("savings") }
    var color by remember { mutableStateOf(GOAL_COLORS[2]) }
    var target by remember { mutableStateOf("") }
    var saved by remember { mutableStateOf("") }
    var linked by remember { mutableStateOf<String?>(null) }
    var date by remember { mutableStateOf<LocalDate?>(null) }
    val steps = remember { mutableStateListOf("", "") }
    var picking by remember { mutableStateOf(false) }
    var linkMenu by remember { mutableStateOf(false) }
    val targetValue = target.replace(",", "").toDoubleOrNull()
    val valid = title.isNotBlank() && (!savings || (targetValue != null && targetValue > 0))
    AlertDialog(onDismissRequest = onClose, containerColor = raised, title = { Text(tr("New goal"), fontWeight = FontWeight.Bold) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf(true to "Savings goal", false to "Life goal").forEachIndexed { i, (v, l) ->
                    SegmentedButton(selected = savings == v, onClick = { savings = v; category = if (v) "savings" else "personal" }, shape = SegmentedButtonDefaults.itemShape(i, 2),
                        colors = SegmentedButtonDefaults.colors(activeContainerColor = lime, activeContentColor = onLime, inactiveContainerColor = card, inactiveContentColor = muted)) { Text(tr(l)) }
                }
            }
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text(if (savings) "What are you saving for?" else "Goal") }, singleLine = true)
            if (savings) {
                OutlinedTextField(target, { target = it }, Modifier.fillMaxWidth(), label = { Text(tr("Target amount")) }, prefix = { Text(tr("ETB ")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
                Box {
                    OutlinedButton(onClick = { linkMenu = true }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Default.AccountBalance, null, Modifier.size(18.dp)); Text(tr("  ") + (linked?.let { "Follows $it balance" } ?: "Track a bank account (optional)"), maxLines = 1, overflow = TextOverflow.Ellipsis)
                    }
                    DropdownMenu(linkMenu, { linkMenu = false }) {
                        DropdownMenuItem(text = { Text(tr("Don't link · I'll update it myself")) }, onClick = { linked = null; linkMenu = false })
                        accounts.forEach { a -> DropdownMenuItem(text = { Text(a) }, leadingIcon = { Avatar(a, palette[0], 24) }, onClick = { linked = a; linkMenu = false }) }
                    }
                }
                if (linked == null) OutlinedTextField(saved, { saved = it }, Modifier.fillMaxWidth(), label = { Text(tr("Already saved (optional)")) }, prefix = { Text(tr("ETB ")) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
            Text(tr("Category"), fontSize = 12.sp, color = muted)
            Chips(GOAL_CATEGORIES.map { it.second }, GOAL_CATEGORIES.first { it.first == category }.second) { l -> category = GOAL_CATEGORIES.first { it.second == l }.first }
            OutlinedButton(onClick = { picking = true }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                Icon(Icons.Default.Event, null, Modifier.size(18.dp)); Text(tr("  ") + (date?.let { "Target date: " + it.format(DateTimeFormatter.ofPattern("MMM d, yyyy", Locale.ENGLISH)) } ?: "Target date (optional)"))
            }
            Text(if (savings) "Steps (optional)" else "Steps to get there", fontSize = 12.sp, color = muted)
            steps.forEachIndexed { i, s -> OutlinedTextField(s, { steps[i] = it }, Modifier.fillMaxWidth(), placeholder = { Text("Step ${i + 1}") }, singleLine = true) }
            TextButton(onClick = { steps.add("") }) { Icon(Icons.Default.Add, null, Modifier.size(16.dp)); Text(tr(" Add step")) }
            OutlinedTextField(desc, { desc = it }, Modifier.fillMaxWidth(), label = { Text(tr("Note (optional)")) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GOAL_COLORS.forEach { h -> Box(Modifier.size(26.dp).clip(CircleShape).background(hexColor(h)).border(2.dp, if (h == color) Color.White else Color.Transparent, CircleShape).clickable { color = h }) }
            }
        }
    }, confirmButton = {
        Button(enabled = valid, onClick = {
            onSave(title, desc, category, color, date, if (savings) targetValue else null, if (savings && linked == null) saved.replace(",", "").toDoubleOrNull() ?: 0.0 else 0.0,
                steps.toList(), if (savings) linked else null)
        }) { Text(tr("Create")) }
    }, dismissButton = { TextButton(onClick = onClose) { Text(tr("Cancel")) } })
    if (picking) DatePick(date ?: LocalDate.now().plusMonths(3), { date = it; picking = false }) { picking = false }
}

@Composable internal fun DatePick(initial: LocalDate, onPick: (LocalDate) -> Unit, onClose: () -> Unit) {
    val state = rememberDatePickerState(initialSelectedDateMillis = utcMillis(initial))
    DatePickerDialog(onDismissRequest = onClose, confirmButton = { TextButton(onClick = { state.selectedDateMillis?.let { onPick(utcDate(it)) } ?: onClose() }) { Text(tr("OK")) } },
        dismissButton = { TextButton(onClick = onClose) { Text(tr("Cancel")) } }) { DatePicker(state) }
}

// ═══ Tasks ════════════════════════════════════════════════════════════════════

@Composable internal fun TasksScreen(padding: PaddingValues, store: CloudStore?, tasks: List<Task>, signIn: () -> Unit, add: () -> Unit) {
    var filter by remember { mutableStateOf("Today") }
    var deleting by remember { mutableStateOf<Task?>(null) }
    val today = LocalDate.now()
    LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (store == null) { item { SignInPrompt(Icons.Default.TaskAlt, "Your tasks live in Nexa", "Sign in to see today's tasks and add new ones. They sync with your Nexa web app.", signIn) }; return@LazyColumn }
        val open = tasks.filter { !it.completed }
        val doneToday = tasks.count { it.completed && parseIso(it.dueDate) == today }
        val shown = when (filter) {
            "Today" -> open.filter { parseIso(it.dueDate)?.let { d -> !d.isAfter(today) } ?: false }
            "Upcoming" -> open.filter { parseIso(it.dueDate)?.isAfter(today) == true }.sortedBy { it.dueDate }
            "No date" -> open.filter { it.dueDate == null }
            else -> tasks.filter { it.completed }
        }.sortedWith(compareByDescending<Task> { it.priority }.thenBy { it.dueDate ?: "9999" })
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                StatTile("Open tasks", "${open.size}", Icons.Default.TaskAlt, lilac, Modifier.weight(1f))
                StatTile("Done today", "$doneToday", Icons.Default.CheckCircle, mint, Modifier.weight(1f))
            }
        }
        item { Chips(listOf("Today", "Upcoming", "No date", "Done"), filter) { filter = it } }
        if (shown.isEmpty()) item { EmptyState(Icons.Default.TaskAlt, if (filter == "Done") "Nothing done yet" else "All clear", if (filter == "Today") "No tasks due today." else "Nothing here.", if (filter == "Done") null else "Add a task", add) }
        else item { Panel(Modifier, 8.dp) { shown.forEach { t -> TaskRow(t, onToggle = { store.toggleTask(t) }, onDelete = { deleting = t }) } } }
    }
    deleting?.let { t ->
        AlertDialog(onDismissRequest = { deleting = null }, containerColor = raised, title = { Text(tr("Delete task?")) }, text = { Text(t.title) },
            confirmButton = { TextButton(onClick = { store?.deleteTask(t); deleting = null }) { Text(tr("Delete"), color = coral) } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text(tr("Cancel")) } })
    }
}

@Composable internal fun TaskRow(t: Task, onToggle: () -> Unit, onDelete: (() -> Unit)?) {
    val today = LocalDate.now()
    val due = parseIso(t.dueDate)
    val overdue = !t.completed && due != null && due.isBefore(today)
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable(onClick = onToggle).padding(horizontal = 8.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(if (t.completed) Icons.Default.CheckCircle else Icons.Outlined.Circle, if (t.completed) "Mark not done" else "Mark done", tint = if (t.completed) green else muted, modifier = Modifier.size(24.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(t.title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = if (t.completed) muted else ink, textDecoration = if (t.completed) TextDecoration.LineThrough else null, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (due != null) Text(if (overdue) "Overdue · ${dayLabel(due)}" else dayLabel(due), fontSize = 12.sp, color = if (overdue) coral else muted)
        }
        if (t.priority) Icon(Icons.Default.Star, "Priority", tint = amber, modifier = Modifier.size(18.dp))
        if (onDelete != null) IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.Close, "Delete task", tint = muted, modifier = Modifier.size(17.dp)) }
    }
}

@Composable internal fun AddTaskDialog(onClose: () -> Unit, onSave: (String, Boolean, LocalDate?) -> Unit) {
    var title by remember { mutableStateOf("") }
    var priority by remember { mutableStateOf(false) }
    var due by remember { mutableStateOf<LocalDate?>(LocalDate.now()) }
    var picking by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onClose, containerColor = raised, title = { Text(tr("New task"), fontWeight = FontWeight.Bold) }, text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text(tr("What needs doing?")) })
            val today = LocalDate.now()
            Chips(listOf("Today", "Tomorrow", "Pick date", "No date"), when (due) { today -> "Today"; today.plusDays(1) -> "Tomorrow"; null -> "No date"; else -> "Pick date" }) {
                when (it) { "Today" -> due = today; "Tomorrow" -> due = today.plusDays(1); "No date" -> due = null; else -> picking = true }
            }
            if (due != null && due != today && due != today.plusDays(1)) Text("Due ${dayLabel(due!!)}", color = muted, fontSize = 13.sp)
            Row(Modifier.clip(RoundedCornerShape(12.dp)).clickable { priority = !priority }.padding(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(if (priority) Icons.Default.Star else Icons.Outlined.StarOutline, null, tint = if (priority) amber else muted); Text(tr("  Priority"), color = if (priority) ink else muted)
            }
        }
    }, confirmButton = { Button(enabled = title.isNotBlank(), onClick = { onSave(title, priority, due) }) { Text(tr("Add")) } },
        dismissButton = { TextButton(onClick = onClose) { Text(tr("Cancel")) } })
    if (picking) DatePick(due ?: LocalDate.now(), { due = it; picking = false }) { picking = false }
}

// ═══ Reminders ════════════════════════════════════════════════════════════════

@Composable internal fun RemindersScreen(padding: PaddingValues, store: CloudStore?, reminders: List<Reminder>, exactAllowed: Boolean, allowExact: () -> Unit, signIn: () -> Unit, add: () -> Unit) {
    var deleting by remember { mutableStateOf<Reminder?>(null) }
    val today = LocalDate.now()
    LazyColumn(Modifier.padding(padding).fillMaxSize(), contentPadding = PaddingValues(16.dp, 8.dp, 16.dp, 96.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
        if (store == null) { item { SignInPrompt(Icons.Default.NotificationsActive, "Your reminders live in Nexa", "Sign in to get reminders as phone notifications. They sync with your Nexa web app.", signIn) }; return@LazyColumn }
        val active = reminders.filter { !it.dismissed }
        if (!exactAllowed && active.isNotEmpty()) item {
            Surface(Modifier.fillMaxWidth().clickable(onClick = allowExact), shape = RoundedCornerShape(18.dp), color = sand) {
                Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.AlarmOn, null, tint = amber); Text(tr("  Allow exact alarms so reminders ring on time"), Modifier.weight(1f), fontSize = 13.sp); Icon(Icons.Default.ChevronRight, null, tint = muted)
                }
            }
        }
        val groups = listOf(
            "Overdue" to active.filter { parseIso(it.dueDate)?.isBefore(today) == true },
            "Today" to active.filter { parseIso(it.dueDate) == today },
            "Upcoming" to active.filter { parseIso(it.dueDate)?.isAfter(today) == true },
        ).filter { it.second.isNotEmpty() }
        if (groups.isEmpty()) item { EmptyState(Icons.Default.NotificationsActive, "No reminders", "Add one and your phone will notify you, even when Nexa is closed.", "Add a reminder", add) }
        groups.forEach { (name, list) ->
            item(key = "h$name") { SectionHeader(name) }
            item(key = "g$name") { Panel(Modifier, 8.dp) { list.forEach { r -> ReminderRow(r, overdue = name == "Overdue", onDone = { store.dismissReminder(r) }, onDelete = { deleting = r }) } } }
        }
        val history = reminders.filter { it.dismissed }.sortedByDescending { it.dueDate }.take(10)
        if (history.isNotEmpty()) {
            item(key = "hDone") { SectionHeader("Done") }
            item(key = "gDone") { Panel(Modifier, 8.dp) { history.forEach { r -> ReminderRow(r, overdue = false, onDone = null, onDelete = { deleting = r }) } } }
        }
    }
    deleting?.let { r ->
        AlertDialog(onDismissRequest = { deleting = null }, containerColor = raised, title = { Text(tr("Delete reminder?")) }, text = { Text(r.title) },
            confirmButton = { TextButton(onClick = { store?.deleteReminder(r); deleting = null }) { Text(tr("Delete"), color = coral) } }, dismissButton = { TextButton(onClick = { deleting = null }) { Text(tr("Cancel")) } })
    }
}

@Composable private fun ReminderRow(r: Reminder, overdue: Boolean, onDone: (() -> Unit)?, onDelete: () -> Unit) {
    Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(40.dp).clip(CircleShape).background(if (r.dismissed) raised else if (overdue) peach else sand), contentAlignment = Alignment.Center) {
            Icon(if (r.dismissed) Icons.Default.Done else Icons.Default.NotificationsActive, null, tint = if (r.dismissed) muted else if (overdue) coral else amber, modifier = Modifier.size(19.dp))
        }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(r.title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = if (r.dismissed) muted else ink, maxLines = 2, overflow = TextOverflow.Ellipsis)
            Text(listOfNotNull(parseIso(r.dueDate)?.let { dayLabel(it) }, time12(r.dueTime), when (r.repeat) { "daily" -> "Repeats daily"; "weekly" -> "Repeats weekly"; else -> null }).joinToString(" · "),
                fontSize = 12.sp, color = if (overdue) coral else muted)
            if (r.description.isNotBlank()) Text(r.description, fontSize = 12.sp, color = muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
        if (onDone != null) FilledTonalIconButton(onClick = onDone, modifier = Modifier.size(36.dp)) { Icon(Icons.Default.Check, "Done", modifier = Modifier.size(18.dp)) }
        IconButton(onClick = onDelete, modifier = Modifier.size(34.dp)) { Icon(Icons.Default.Close, "Delete reminder", tint = muted, modifier = Modifier.size(17.dp)) }
    }
}

@Composable internal fun AddReminderDialog(onClose: () -> Unit, onSave: (String, String, LocalDate, String?, String) -> Unit) {
    var title by remember { mutableStateOf("") }
    var note by remember { mutableStateOf("") }
    var date by remember { mutableStateOf(LocalDate.now()) }
    var time by remember { mutableStateOf<String?>(java.time.LocalTime.now().plusHours(1).withMinute(0).toString().take(5)) }
    var repeat by remember { mutableStateOf("none") }
    var pickDate by remember { mutableStateOf(false) }
    var pickTime by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onClose, containerColor = raised, title = { Text(tr("New reminder"), fontWeight = FontWeight.Bold) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            OutlinedTextField(title, { title = it }, Modifier.fillMaxWidth(), label = { Text(tr("Remind me to…")) })
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                OutlinedButton(onClick = { pickDate = true }, Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Icon(Icons.Default.Event, null, Modifier.size(17.dp)); Text(tr(" ") + dayLabel(date), maxLines = 1) }
                OutlinedButton(onClick = { pickTime = true }, Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) { Icon(Icons.Default.Schedule, null, Modifier.size(17.dp)); Text(tr(" ") + (time12(time) ?: "Any time"), maxLines = 1) }
            }
            Text(tr("Repeat"), fontSize = 12.sp, color = muted)
            Chips(listOf("Once", "Daily", "Weekly"), when (repeat) { "daily" -> "Daily"; "weekly" -> "Weekly"; else -> "Once" }) { repeat = when (it) { "Daily" -> "daily"; "Weekly" -> "weekly"; else -> "none" } }
            OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text(tr("Note (optional)")) })
        }
    }, confirmButton = { Button(enabled = title.isNotBlank(), onClick = { onSave(title, note, date, time, repeat) }) { Text(tr("Add")) } },
        dismissButton = { TextButton(onClick = onClose) { Text(tr("Cancel")) } })
    if (pickDate) DatePick(date, { date = it; pickDate = false }) { pickDate = false }
    if (pickTime) {
        val start = runCatching { java.time.LocalTime.parse(time ?: "09:00") }.getOrDefault(java.time.LocalTime.of(9, 0))
        val state = rememberTimePickerState(initialHour = start.hour, initialMinute = start.minute, is24Hour = false)
        AlertDialog(onDismissRequest = { pickTime = false }, containerColor = raised, text = { TimePicker(state) },
            confirmButton = { TextButton(onClick = { time = "%02d:%02d".format(state.hour, state.minute); pickTime = false }) { Text(tr("OK")) } },
            dismissButton = { TextButton(onClick = { time = null; pickTime = false }) { Text(tr("No time")) } })
    }
}
