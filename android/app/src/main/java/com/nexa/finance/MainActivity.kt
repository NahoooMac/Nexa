@file:OptIn(ExperimentalMaterial3Api::class)

package com.nexa.finance

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.automirrored.filled.TrendingUp
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.math.BigDecimal
import java.time.*
import java.time.format.DateTimeFormatter
import java.util.Locale

// ---------- Helpers ----------
private var zoneCache: ZoneId = ZoneId.systemDefault()
internal fun localDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(zoneCache).toLocalDate()
internal fun refreshZone() { zoneCache = ZoneId.systemDefault() }
internal fun gFmt(d: LocalDate, p: String) = d.format(DateTimeFormatter.ofPattern(p, Locale.ENGLISH))
internal fun ethText(d: LocalDate) = Ethiopic.of(d).let { "${it.day} ${Ethiopic.monthName(it.month)} ${it.year}" }
internal fun dual(ms: Long) = localDate(ms).let { "${ethText(it)} · ${gFmt(it, "MMM d, yyyy")}" }
internal fun etb(n: Long, hide: Boolean = false) = if (hide) "ETB ••••" else "ETB " + String.format(Locale.US, "%,.2f", BigDecimal.valueOf(n, 2))
internal fun parseMoney(s: String): Long? = runCatching { BigDecimal(s.replace(",", "").trim()).movePointRight(2).longValueExact() }.getOrNull()?.takeIf { it >= 0 }
private fun List<Record>.within(r: DateRange) = if (r.start == null && r.endExclusive == null) this else filter { localDate(it.date) in r }
internal fun utcDate(ms: Long): LocalDate = Instant.ofEpochMilli(ms).atZone(ZoneOffset.UTC).toLocalDate()
internal fun utcMillis(d: LocalDate): Long = d.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private data class KindStyle(val icon: ImageVector, val tint: Color, val back: Color, val label: String, val sign: String)
private fun kindStyle(kind: String) = when (kind) {
    "INCOME" -> KindStyle(Icons.Default.SouthWest, green, mint, "Money received", "+")
    "EXPENSE" -> KindStyle(Icons.Default.NorthEast, coral, peach, "Money sent", "−")
    "LOAN" -> KindStyle(Icons.Default.AccountBalance, indigo, lilac, "Loan received", "+")
    "REPAYMENT" -> KindStyle(Icons.Default.Payments, indigo, lilac, "Loan repayment", "−")
    "TRANSFER" -> KindStyle(Icons.Default.SwapHoriz, muted, Color(0x1494A3B8), "Own-account transfer", "")
    else -> KindStyle(Icons.Default.QuestionMark, amber, sand, "Needs review", "")
}

class MainActivity : ComponentActivity() {
    /** Set by a reminder notification ("tab") or Nexa web's nexa-finance://open/add link. */
    private val launch = mutableStateOf<String?>(null)
    private fun read(intent: Intent?) {
        intent?.getStringExtra("tab")?.let { launch.value = it }
        if (intent?.action == Intent.ACTION_VIEW && intent.data?.scheme == "nexa-finance") launch.value = if (intent.data?.path == "/add") "add" else "Money"
    }
    override fun onNewIntent(intent: Intent) { super.onNewIntent(intent); read(intent) }
    /** App PIN: locked on start and after the chosen time in the background (Settings → Security). */
    private var locked by mutableStateOf(false)
    private var stoppedAt = 0L
    override fun onStop() { super.onStop(); stoppedAt = System.currentTimeMillis() }
    override fun onStart() { super.onStart(); refreshZone()
        if (Pin.isSet(this) && stoppedAt > 0 && System.currentTimeMillis() - stoppedAt >= Pin.lockAfter(this) * 1000L) locked = true }
    override fun onCreate(savedInstanceState: Bundle?) {
        CrashNote.install(this)
        read(intent)
        locked = Pin.isSet(this)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT))
        super.onCreate(savedInstanceState)
        // Financial views never appear in screenshots or the recent-apps preview.
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        themeMode = getSharedPreferences("privacy", Context.MODE_PRIVATE).getString("theme", "dark") ?: "dark"
        setContent {
            val systemDark = androidx.compose.foundation.isSystemInDarkTheme()
            val wantDark = when (themeMode) { "light" -> false; "system" -> systemDark; else -> true }
            // Only write when it changes; writing every frame made the whole app redraw again.
            if (isDark != wantDark) isDark = wantDark
            val view = androidx.compose.ui.platform.LocalView.current
            SideEffect {
                androidx.core.view.WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !isDark; isAppearanceLightNavigationBars = !isDark
                }
            }
            val scheme = if (isDark) darkColorScheme(primary = lime, onPrimary = onLime, primaryContainer = Color(0xFF2A3A12),
                onPrimaryContainer = ink, secondaryContainer = Color(0xFF2A3A12), onSecondaryContainer = ink, background = bg, onBackground = ink,
                surface = card, onSurface = ink, onSurfaceVariant = muted, outline = Color(0x33FFFFFF), outlineVariant = line,
                surfaceContainerHighest = raised, surfaceContainerHigh = raised, surfaceContainer = raised, surfaceContainerLow = card, error = coral)
            else lightColorScheme(primary = Color(0xFF111111), onPrimary = Color.White, primaryContainer = Color(0xFFE8F8C9), onPrimaryContainer = ink,
                secondaryContainer = Color(0xFFE8F8C9), onSecondaryContainer = ink, background = bg, onBackground = ink, surface = card, onSurface = ink,
                onSurfaceVariant = muted, outline = Color(0x33000000), outlineVariant = line, surfaceContainerHighest = raised, surfaceContainerHigh = card,
                surfaceContainer = card, surfaceContainerLow = card, error = coral)
            MaterialTheme(colorScheme = scheme) {
                Box(Modifier.fillMaxSize().background(bg)) {
                    FinanceApp(launch.value) { launch.value = null }
                    // New version prompt (optional dialog, or a full screen when the version is too old)
                    val ctx = LocalContext.current
                    UpdateGate(UpdateCheck.request) { msg -> android.widget.Toast.makeText(ctx, msg, android.widget.Toast.LENGTH_SHORT).show() }
                    if (locked) PinLockScreen(onUnlock = { locked = false })
                }
            }
        }
    }
}

@Composable internal fun FinanceApp(launchRequest: String? = null, onLaunchHandled: () -> Unit = {}) {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("privacy", Context.MODE_PRIVATE) }
    val store = remember { Store(context) }
    val rows by store.dao.records().collectAsState(initial = emptyList())
    val accounts by store.dao.accounts().collectAsState(initial = emptyList())
    val scope = rememberCoroutineScope()
    val snack = remember { SnackbarHostState() }
    var hidden by remember { mutableStateOf(prefs.getBoolean("hidden", true)) }
    var enabled by remember { mutableStateOf(prefs.getBoolean("smsEnabled", false)) }
    var cal by remember { mutableStateOf(if (prefs.getString("calendar", "G") == "E") Cal.ETHIOPIAN else Cal.GREGORIAN) }
    var period by remember { mutableStateOf<Period>(Period.Month(0)) }
    var tab by remember { mutableStateOf("Home") }
    var moneyView by remember { mutableStateOf("Transactions") }
    var planView by remember { mutableStateOf("Tasks") }
    var detail by remember { mutableStateOf<Record?>(null) }
    var pinOn by remember { mutableStateOf(Pin.isSet(context)) }
    var pinSetup by remember { mutableStateOf(false) }
    var pinRemove by remember { mutableStateOf(false) }
    var fixing by remember { mutableStateOf<Account?>(null) }
    var signIn by remember { mutableStateOf(false) }
    var quickAdd by remember { mutableStateOf(false) }
    var addGoal by remember { mutableStateOf(false) }
    var addTask by remember { mutableStateOf(false) }
    var addReminder by remember { mutableStateOf(false) }
    var syncOn by remember { mutableStateOf(prefs.getBoolean("syncFinance", true)) }
    var lastSync by remember { mutableStateOf(prefs.getLong("lastSync", 0L)) }
    val user by remember { Cloud.userFlow(context) }.collectAsState(initial = Cloud.auth(context).currentUser)
    val cloud = remember(user?.uid) { user?.let { CloudStore(context, it.uid).also { s -> s.start() } } }
    DisposableEffect(cloud) { onDispose { cloud?.stop() } }
    val tasks by (cloud?.tasks ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList<Task>()) }).collectAsState()
    val goals by (cloud?.goals ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList<Goal>()) }).collectAsState()
    val reminders by (cloud?.reminders ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList<Reminder>()) }).collectAsState()
    val webTx by (cloud?.webTransactions ?: remember { kotlinx.coroutines.flow.MutableStateFlow(emptyList<WebTx>()) }).collectAsState()
    val balances = remember(rows, accounts) { balancesOf(accounts, rows) }
    val deviceId = remember { prefs.getString("deviceId", null) ?: java.util.UUID.randomUUID().toString().also { prefs.edit().putString("deviceId", it).apply() } }
    val alarmManager = remember { context.getSystemService(android.app.AlarmManager::class.java) }
    var exactAllowed by remember { mutableStateOf(android.os.Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()) }
    val notifPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) {}
    var filter by remember { mutableStateOf("All") }
    var query by remember { mutableStateOf("") }
    var settings by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<Record?>(null) }
    var manual by remember { mutableStateOf(false) }
    var accountDialog by remember { mutableStateOf(false) }
    var confirmExport by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }
    val today = LocalDate.now()
    val range = period.range(today, cal)
    val inRange = remember(rows, range) { rows.within(range) }
    val reviewCount = remember(rows) { rows.count { it.kind == "REVIEW" } }
    // Accounts switched off (a wallet showing money already counted elsewhere) stay out of the total.
    val totalBalance = remember(balances, accounts) { accounts.filter { it.countInTotal }.sumOf { balances[it.name] ?: 0L } }
    val rowsByAccount = remember(rows) { rows.groupBy { it.account } }
    val byId = remember(rows) { rows.associateBy { it.id } }
    // Heavy list work is done once per change, not on every redraw.
    val visible = remember(inRange, filter, query) {
        inRange.filter { r ->
            (when (filter) { "All" -> true; "Fees" -> r.fee + r.vat > 0; "Loans" -> r.kind == "LOAN" || r.kind == "REPAYMENT"; else -> r.kind.equals(filter, true) }) &&
                (query.isBlank() || listOf(r.account, r.category, r.note, r.kind, r.counterparty.orEmpty()).any { it.contains(query, true) })
        }
    }
    val visibleSummary = remember(visible) { summary(visible) }
    val visibleDays = remember(visible) { visible.groupBy { localDate(it.date) }.map { (d, rs) -> Triple(d, rs, summary(rs)) } }
    val rangeSummary = remember(inRange) { summary(inRange) }
    val tips = remember(inRange, rows, range, today) {
        val start = range.start; val end = range.endExclusive
        if (start == null || end == null) Insights.of(inRange, emptyList(), 1, 1)
        else {
            val (ps, pe) = Insights.previous(start, end)
            val total = java.time.temporal.ChronoUnit.DAYS.between(start, end).toInt()
            val elapsed = java.time.temporal.ChronoUnit.DAYS.between(start, minOf(end, today.plusDays(1))).toInt().coerceIn(1, total)
            Insights.of(inRange, rows.filter { localDate(it.date).let { d -> !d.isBefore(ps) && d.isBefore(pe) } }, elapsed, total)
        }
    }
    val pairs by produceState(emptyList<Pair<String, String>>(), rows) {
        value = withContext(Dispatchers.Default) {
            val since = System.currentTimeMillis() - 90L * 86_400_000
            transferPairs(rows.filter { it.date >= since && (it.kind == "EXPENSE" || it.kind == "INCOME") }
                .map { TransferCandidate(it.id, it.account, Kind.valueOf(it.kind), it.amount, it.date) })
        }
    }

    fun say(msg: String) { scope.launch { snack.currentSnackbarData?.dismiss(); snack.showSnackbar(msg) } }
    val perms = arrayOf(Manifest.permission.READ_SMS, Manifest.permission.RECEIVE_SMS)
    fun has(p: String) = context.checkSelfPermission(p) == PackageManager.PERMISSION_GRANTED
    fun toggle() { hidden = !hidden; prefs.edit().putBoolean("hidden", hidden).apply() }
    fun setCal(c: Cal) { cal = c; prefs.edit().putString("calendar", if (c == Cal.ETHIOPIAN) "E" else "G").apply() }
    fun importHistory() { scope.launch { busy = true; try { say("Imported ${store.importSms()} new records.") } catch (e: Exception) { say("Import unavailable. Check SMS permission and device settings.") } finally { busy = false } } }
    val permissions = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        enabled = has(Manifest.permission.RECEIVE_SMS) || has(Manifest.permission.READ_SMS)
        prefs.edit().putBoolean("smsEnabled", enabled).apply()
        if (has(Manifest.permission.READ_SMS)) importHistory() else say("SMS history permission was not granted.")
    }
    val export = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) scope.launch {
            try { withContext(Dispatchers.IO) { context.contentResolver.openOutputStream(uri)?.bufferedWriter()?.use { it.write(csv(rows)) } ?: error("No output") }; say("CSV saved.") }
            catch (e: Exception) { say("Export failed.") }
        }
    }
    fun open(r: Record) { detail = r }
    fun edit(r: Record) { detail = null; editing = r; manual = true }
    fun goMoney(view: String) { tab = "Money"; moneyView = view }
    fun askNotifications() {
        if (android.os.Build.VERSION.SDK_INT >= 33 && !has(Manifest.permission.POST_NOTIFICATIONS)) notifPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
    }
    LaunchedEffect(launchRequest) {
        when (launchRequest) { null -> {}; "add" -> { editing = null; manual = true }; "Money" -> goMoney("Transactions"); "Reminders", "Tasks" -> { tab = "Plan"; planView = launchRequest }; else -> tab = launchRequest }
        if (launchRequest != null) onLaunchHandled()
    }
    LaunchedEffect(Unit) {
        if (!prefs.getBoolean("reviewCleanup1", false)) {
            store.recheckReviews()
            if (has(Manifest.permission.READ_SMS)) runCatching { store.importSms() }
            prefs.edit().putBoolean("reviewCleanup1", true).apply()
        }
        // 1.3: read the inbox again once so older messages get from/to, fees and balances with the new rules.
        if (has(Manifest.permission.READ_SMS)) { busy = true; store.refreshOnce("refresh130"); store.refreshOnce("refresh142"); busy = false }
        // 1.4: merge split accounts, remove double-saved messages, pair moves between your own accounts.
        store.reconcileOnce("reconcile140").let { n -> if (n > 0) say("Fixed $n double-counted item${if (n == 1) "" else "s"}: repeated accounts, copies and own transfers") }
    }
    // Phone notifications for every active reminder (cancelled when signed out)
    LaunchedEffect(cloud, reminders) { ReminderAlarms.sync(context, if (cloud == null) emptyList() else reminders) }
    // Home-screen widget follows any change (edits, imports, month calendar)
    LaunchedEffect(rows, accounts, cal) { kotlinx.coroutines.delay(800); NexaWidget.refresh(context) }
    // Bank transactions and balances → Nexa web
    LaunchedEffect(cloud, rows, accounts, syncOn) {
        if (cloud == null || !syncOn) return@LaunchedEffect
        kotlinx.coroutines.delay(1500)
        runCatching { cloud.syncFinance(rows, accounts, deviceId) }.onSuccess { lastSync = System.currentTimeMillis(); prefs.edit().putLong("lastSync", lastSync).apply() }
    }
    // Savings goals linked to an account follow its balance
    LaunchedEffect(goals, balances) {
        goals.filter { it.linkedAccount != null }.forEach { g ->
            val saved = goalSaved(g, balances)
            if (kotlin.math.abs(saved - g.currentSavings) > 0.009) cloud?.setSavings(g, saved)
        }
    }
    val periodBar: @Composable () -> Unit = { PeriodBar(period, cal, today) { period = it } }

    val lastActivity = remember(rows) { rows.filter { it.kind != "REVIEW" }.groupBy { it.account }.mapValues { e -> e.value.maxOf { it.date } } }
    fun androidx.compose.foundation.lazy.LazyListScope.moneyItems() {
            when (moneyView) {
                "Transactions" -> {
                    item { periodBar() }
                    item {
                        OutlinedTextField(query, { query = it }, Modifier.fillMaxWidth(), placeholder = { Text("Search account, category or note") }, singleLine = true,
                            leadingIcon = { Icon(Icons.Default.Search, null) }, shape = RoundedCornerShape(16.dp),
                            trailingIcon = { if (query.isNotEmpty()) IconButton(onClick = { query = "" }) { Icon(Icons.Default.Close, "Clear") } },
                            colors = OutlinedTextFieldDefaults.colors(unfocusedContainerColor = card, focusedContainerColor = card, unfocusedBorderColor = line))
                    }
                    item {
                        val kinds = listOf("All" to "All", "Income" to "Money in", "Expense" to "Money out", "Fees" to "Fees", "Transfer" to "Transfers", "Loans" to "Loans", "Review" to "Review")
                        Chips(kinds.map { it.second }, kinds.first { it.first == filter }.second) { label -> filter = kinds.first { it.second == label }.first }
                    }
                    item { SummaryStrip(visibleSummary, visible.size, hidden) { confirmExport = true } }
                    if (visible.isEmpty()) item { EmptyState(Icons.Default.SearchOff, "Nothing here", "No transactions match this period and filter.", if (period != Period.All) "Show all time" else null) { period = Period.All } }
                    visibleDays.forEach { (day, records, daySummary) ->
                        item(key = "h$day") { DayHeader(day, today, daySummary, hidden) }
                        item(key = "d$day") { Panel(Modifier, 8.dp) { records.forEach { TxRow(it, hidden, showDate = false) { open(it) } } } }
                    }
                    if (pairs.isNotEmpty()) {
                        item { SectionHeader("Possible own-account transfers") }
                        item {
                            Panel {
                                pairs.forEach { (a, b) ->
                                    val x = byId[a] ?: return@forEach; val y = byId[b] ?: return@forEach
                                    Row(verticalAlignment = Alignment.CenterVertically) {
                                        Icon(Icons.Default.SwapHoriz, null, tint = muted)
                                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) {
                                            Text("${x.account} → ${y.account}", fontWeight = FontWeight.Medium)
                                            Text("${etb(x.amount, hidden)} · ${Instant.ofEpochMilli(x.date).atZone(ZoneId.systemDefault()).format(rowDateFmt)}", color = muted, fontSize = 12.sp)
                                        }
                                        FilledTonalButton(onClick = { scope.launch { store.pair(a, b) } }) { Text("Confirm") }
                                    }
                                }
                            }
                        }
                    }
                }
                "Analytics" -> {
                    item { periodBar() }
                    val s = rangeSummary
                    item {
                        GradientCard {
                            Text("Net cash flow", color = Color.White.copy(alpha = .8f), fontSize = 13.sp)
                            Text((if (s.income - s.spending < 0) "−" else "") + etb(kotlin.math.abs(s.income - s.spending), hidden), fontSize = 30.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                Pill(if (s.income >= s.spending) "Positive cash flow" else "Spent more than received")
                                Pill("${inRange.count { it.kind != "REVIEW" }} records")
                            }
                            Row(Modifier.fillMaxWidth().padding(top = 4.dp)) {
                                HeroStat("Money in", etb(s.income, hidden), Icons.Default.SouthWest, Modifier.weight(1f))
                                HeroStat("Money out", etb(s.spending, hidden), Icons.Default.NorthEast, Modifier.weight(1f))
                            }
                        }
                    }
                    item {
                        val days = range.daysElapsed(today, rows.minOfOrNull { localDate(it.date) })
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            StatTile("Spent per day", etb(s.spending / days, hidden), Icons.Default.CalendarToday, peach, Modifier.weight(1f))
                            StatTile("Fees & VAT", etb(s.fees, hidden), Icons.Default.Percent, sand, Modifier.weight(1f))
                        }
                    }
                    if (tips.isNotEmpty()) item { SavingsTips(tips, hidden) { tab = "Goals" } }
                    item { AnalyticsTrend(rows, today, cal, period, hidden) { period = Period.Month(it) } }
                    item { CategoryPanel("Where your money goes", inRange.filter { it.kind == "EXPENSE" }, hidden, true) }
                    item { CategoryPanel("Where your money comes from", inRange.filter { it.kind == "INCOME" }, hidden, false) }
                    item {
                        Panel {
                            Text("Biggest expenses", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                            val biggest = inRange.filter { it.kind == "EXPENSE" }.sortedByDescending { it.amount }.take(5)
                            if (biggest.isEmpty()) Text("No expenses in this period", color = muted)
                            biggest.forEach { TxRow(it, hidden) { open(it) } }
                        }
                    }
                    item {
                        Panel(Modifier, 6.dp) {
                            listOf(Triple("Fees & VAT", "Fees", Icons.Default.Percent), Triple("Loans", "Loans", Icons.Default.AccountBalance), Triple("Own-account transfers", "Transfer", Icons.Default.SwapHoriz)).forEach { (label, f, ic) ->
                                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).clickable { filter = f; moneyView = "Transactions" }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    Icon(ic, null, tint = lime, modifier = Modifier.size(20.dp)); Text(label, Modifier.weight(1f).padding(start = 12.dp)); Icon(Icons.Default.ChevronRight, null, tint = muted)
                                }
                            }
                        }
                    }
                }
                "Accounts" -> {
                    val total = totalBalance
                    item { BalanceHero(total, accounts.size, hidden, "All accounts") { toggle() } }
                    item { periodBar() }
                    item { SectionHeader("Your accounts", "+ Add bank") { accountDialog = true } }
                    if (accounts.isEmpty()) item { EmptyState(Icons.Default.AccountBalance, "No accounts yet", "Accounts appear automatically after a recognized transaction, or add one yourself. All 32 Ethiopian banks and wallets are supported.", "Add a bank") { accountDialog = true } }
                    items(accounts.size) { i ->
                        val a = accounts[i]; val b = balances[a.name] ?: 0L; val ar = rowsByAccount[a.name].orEmpty()
                        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                            BankCard(a, b, lastActivity[a.name], hidden, Modifier.fillMaxWidth())
                            AccountCard(a, b, total, ar, summary(ar.within(range)), summary(ar), i, hidden, period.title(today, cal))
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                TextButton(onClick = { fixing = a }) { Icon(Icons.Default.Edit, null, Modifier.size(16.dp)); Text("  Correct balance", color = limeText) }
                                Spacer(Modifier.weight(1f))
                                Text("Count in total", color = muted, fontSize = 13.sp)
                                Spacer(Modifier.width(8.dp))
                                Switch(a.countInTotal, { on -> scope.launch { store.setCountInTotal(a, on)
                                    say(if (on) "${a.name} is counted in your total" else "${a.name} left out of your total") } })
                            }
                        }
                    }
                }
            }
    }
    val firstName = user?.displayName?.trim()?.substringBefore(' ')?.takeIf { it.isNotBlank() } ?: user?.email?.substringBefore('@') ?: "there"
    fun centerAction() = when (tab) {
        "Goals" -> if (cloud == null) signIn = true else addGoal = true
        "Plan" -> if (cloud == null) signIn = true else if (planView == "Tasks") addTask = true else { askNotifications(); addReminder = true }
        "Money" -> { editing = null; manual = true }
        else -> quickAdd = true
    }
    Scaffold(containerColor = bg, snackbarHost = { SnackbarHost(snack) }, topBar = {
        Surface(color = bg) {
            Row(Modifier.fillMaxWidth().statusBarsPadding().padding(start = 18.dp, end = 10.dp, top = 10.dp, bottom = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    if (tab == "Home") {
                        Text("${greeting()},", fontSize = 14.sp, color = muted)
                        Text(firstName.replaceFirstChar { it.uppercase() }, fontWeight = FontWeight.Bold, fontSize = 22.sp, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    } else {
                        Text(if (tab == "Plan") "Plan" else tab, fontWeight = FontWeight.Bold, fontSize = 24.sp, color = ink)
                        Text(dual(System.currentTimeMillis()), fontSize = 12.sp, color = muted)
                    }
                }
                Box(Modifier.size(44.dp).clip(CircleShape).background(raised).clickable { goMoney("Transactions"); period = Period.All; filter = "Review" }, contentAlignment = Alignment.Center) {
                    BadgedBox(badge = { if (reviewCount > 0) Badge(containerColor = coral) { Text(if (reviewCount > 99) "99+" else "$reviewCount") } }) {
                        Icon(Icons.Default.NotificationsNone, "Review messages", tint = ink)
                    }
                }
                Spacer(Modifier.width(8.dp))
                Box(Modifier.size(44.dp).clip(CircleShape).background(raised).clickable { settings = true }, contentAlignment = Alignment.Center) { Icon(Icons.Default.Tune, "Settings", tint = ink) }
            }
        }
    }, bottomBar = {
        NexaBottomBar(tab, onTab = { tab = it }, onCenter = { centerAction() })
    }) { padding ->
        when (tab) {
            "Goals" -> { GoalsScreen(padding, cloud, goals, balances, hidden, signIn = { signIn = true }, add = { addGoal = true }); return@Scaffold }
            "Plan" -> {
                Column(Modifier.padding(padding).fillMaxSize()) {
                    SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 6.dp)) {
                        listOf("Tasks", "Reminders").forEachIndexed { i, v ->
                            SegmentedButton(selected = planView == v, onClick = { planView = v }, shape = SegmentedButtonDefaults.itemShape(i, 2),
                                colors = SegmentedButtonDefaults.colors(activeContainerColor = lime, activeContentColor = onLime, inactiveContainerColor = card, inactiveContentColor = muted)) { Text(v) }
                        }
                    }
                    if (planView == "Tasks") TasksScreen(PaddingValues(0.dp), cloud, tasks, signIn = { signIn = true }, add = { addTask = true })
                    else RemindersScreen(PaddingValues(0.dp), cloud, reminders, exactAllowed, allowExact = {
                        runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, Uri.parse("package:${context.packageName}"))) }
                    }, signIn = { signIn = true }, add = { askNotifications(); addReminder = true })
                }
                return@Scaffold
            }
        }
        val listState = androidx.compose.foundation.lazy.rememberLazyListState()
        // Opening another view (e.g. Analytics → Fees) starts at the top instead of keeping a deep scroll position.
        LaunchedEffect(tab, moneyView, planView, filter) { listState.scrollToItem(0) }
        LazyColumn(Modifier.padding(padding).fillMaxSize(), state = listState, contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)) {
            if (busy) item { LinearProgressIndicator(Modifier.fillMaxWidth().clip(CircleShape), color = lime, trackColor = mint) }
            when (tab) {
                "Home" -> {
                    item { HomeBalance(totalBalance, rows, webTx, cal, hidden) { toggle() } }
                    item {
                        Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            ActionPill(Icons.Default.Add, "Add money") { editing = null; manual = true }
                            ActionPill(Icons.Default.Sms, "Import SMS") { settings = true }
                            ActionPill(Icons.Default.Flag, "New goal") { if (cloud == null) signIn = true else addGoal = true }
                            ActionPill(Icons.Default.NotificationsActive, "Remind me") { if (cloud == null) signIn = true else { askNotifications(); addReminder = true } }
                        }
                    }
                    item { SectionHeader("My Cards", "+ Add") { accountDialog = true } }
                    item {
                        if (accounts.isEmpty()) Box(Modifier.width(300.dp).height(182.dp).clip(RoundedCornerShape(26.dp)).background(raised).clickable { accountDialog = true }, contentAlignment = Alignment.Center) {
                            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                                Box(Modifier.size(46.dp).clip(CircleShape).background(lime), contentAlignment = Alignment.Center) { Icon(Icons.Default.Add, null, tint = onLime) }
                                Text("Add your bank", color = ink, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 10.dp))
                                Text("or import SMS from Settings", color = muted, fontSize = 12.sp)
                            }
                        } else LazyRow(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                            val byBalance = accounts.sortedByDescending { balances[it.name] ?: 0L }
                            items(byBalance.size) { i -> BankCard(byBalance[i], balances[byBalance[i].name] ?: 0L, lastActivity[byBalance[i].name], hidden) { goMoney("Accounts") } }
                        }
                    }
                    if (cloud == null) item {
                        Surface(Modifier.fillMaxWidth().clickable { signIn = true }, shape = RoundedCornerShape(22.dp), color = card, border = BorderStroke(1.dp, Color(0x33C5F26B))) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Box(Modifier.size(40.dp).clip(CircleShape).background(lime), contentAlignment = Alignment.Center) { Icon(Icons.Default.Sync, null, tint = onLime) }
                                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                                    Text("Sign in to Nexa", fontWeight = FontWeight.SemiBold); Text("Bring in your goals, tasks and reminders from Nexa web", color = muted, fontSize = 12.sp)
                                }
                                Icon(Icons.Default.ChevronRight, null, tint = muted)
                            }
                        }
                    } else {
                        item { TodayPanel(tasks, reminders, onToggle = { cloud.toggleTask(it) }, openTasks = { tab = "Plan"; planView = "Tasks" }, openReminders = { tab = "Plan"; planView = "Reminders" }) }
                        if (goals.any { it.status != "completed" }) {
                            item { SectionHeader("Goals", "See all") { tab = "Goals" } }
                            item { GoalsStrip(goals, balances, hidden) { tab = "Goals" } }
                        }
                    }
                    rows.filter { it.kind == "LOAN" && it.due != null && it.due >= System.currentTimeMillis() - 86400000 }.minByOrNull { it.due!! }?.let { r ->
                        item { LoanDueCard(r, hidden) { open(r) } }
                    }
                    item {
                        LightSheet("Latest Transactions", "See all", onAction = { goMoney("Transactions"); filter = "All" }) {
                            if (rows.isEmpty()) Text("No transactions yet. Import your bank SMS or add one.", color = Color(0xFF8A8A8A), fontSize = 13.sp, modifier = Modifier.padding(vertical = 14.dp))
                            else rows.take(6).forEach { LightTxRow(it, hidden) { open(it) } }
                        }
                    }
                }
                "Money" -> {
                    item {
                        SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                            listOf("Transactions", "Analytics", "Accounts").forEachIndexed { i, v ->
                                SegmentedButton(selected = moneyView == v, onClick = { moneyView = v }, shape = SegmentedButtonDefaults.itemShape(i, 3),
                                    colors = SegmentedButtonDefaults.colors(activeContainerColor = lime, activeContentColor = onLime, inactiveContainerColor = card, inactiveContentColor = muted)) { Text(v, fontSize = 13.sp) }
                            }
                        }
                    }
                    moneyItems()
                }
            }
        }
    }

    if (settings) SettingsSheet(user?.email ?: user?.displayName, syncOn, lastSync, theme = themeMode,
        onTheme = { themeMode = it; prefs.edit().putString("theme", it).apply() },
        pinOn = pinOn, onPin = { on -> if (on) pinSetup = true else pinRemove = true },
        onRecheck = { scope.launch { busy = true; val n = store.recheckReviews(); val added = if (has(Manifest.permission.READ_SMS)) runCatching { store.importSms() }.getOrDefault(0) else 0; busy = false
            say("Re-checked messages: removed $n, kept ${rows.count { it.kind == "REVIEW" }} for review") } },
        onSignIn = { settings = false; signIn = true }, onSignOut = { Cloud.signOut(context); say("Signed out") },
        onSync = { syncOn = it; prefs.edit().putBoolean("syncFinance", it).apply() }, hidden = hidden, cal = cal, enabled && has(Manifest.permission.RECEIVE_SMS), onClose = { settings = false }, onHide = { toggle() }, onCal = { setCal(it) },
        onAllow = { permissions.launch(perms) },
        onImport = { if (has(Manifest.permission.READ_SMS)) importHistory() else permissions.launch(perms) },
        onDisable = { enabled = false; prefs.edit().putBoolean("smsEnabled", false).apply(); say("Incoming capture disabled. Revoke SMS permissions in Android Settings if desired.") },
        onBanks = { settings = false; goMoney("Accounts"); accountDialog = true },
        onExport = { settings = false; confirmExport = true })
    if (signIn) SignInSheet { signIn = false }
    detail?.let { r ->
        TicketSheet(r, hidden, onClose = { detail = null }, onEdit = { edit(r) },
            onDelete = { scope.launch { if (r.pairedId != null) store.unpair(r); store.dao.remove(r.id); detail = null; say("Deleted") } })
    }
    if (pinSetup) PinSetupDialog(onClose = { pinSetup = false }) { pin -> pinSetup = false; scope.launch { Pin.setAsync(context, pin); pinOn = true; say(if (Biometric.status(context) == Biometric.Status.READY) "PIN set. You can also turn on fingerprint or face unlock in Security." else "PIN set. NEXA will ask for it when you open the app.") } }
    if (pinRemove) Dialog(onDismissRequest = { pinRemove = false }, properties = androidx.compose.ui.window.DialogProperties(usePlatformDefaultWidth = false)) {
        // Removing the PIN needs the PIN itself, not a fingerprint
        PinLockScreen(onUnlock = { Pin.clear(context); pinOn = false; pinRemove = false; say("PIN removed") }, allowBiometric = false)
    }
    fixing?.let { a ->
        var text by remember(a) { mutableStateOf("") }
        AlertDialog(onDismissRequest = { fixing = null }, containerColor = raised, title = { Text("Correct ${a.name} balance") }, text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Enter the balance your bank shows now. New SMS and transactions will continue from it.", color = muted, fontSize = 13.sp)
                OutlinedTextField(text, { text = it }, Modifier.fillMaxWidth(), label = { Text("Current balance") }, prefix = { Text("ETB ") }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal))
            }
        }, confirmButton = { Button(enabled = parseMoney(text) != null, onClick = { scope.launch { store.correctBalance(a, parseMoney(text)!!); fixing = null; say("Balance updated") } }) { Text("Save") } },
            dismissButton = { TextButton(onClick = { fixing = null }) { Text("Cancel") } })
    }
    if (quickAdd) ModalBottomSheet(onDismissRequest = { quickAdd = false }, containerColor = card) {
        Column(Modifier.padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text("Add", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            listOf(Triple("Transaction", Icons.Default.Payments, mint), Triple("Task", Icons.Default.TaskAlt, lilac), Triple("Reminder", Icons.Default.NotificationsActive, sand), Triple("Goal", Icons.Default.Flag, peach)).forEach { (label, ic, tint) ->
                Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(raised).clickable {
                    quickAdd = false
                    when (label) {
                        "Transaction" -> { editing = null; manual = true }
                        "Task" -> if (cloud == null) signIn = true else addTask = true
                        "Reminder" -> if (cloud == null) signIn = true else { askNotifications(); addReminder = true }
                        else -> if (cloud == null) signIn = true else addGoal = true
                    }
                }.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) { Icon(ic, null, tint = ink, modifier = Modifier.size(19.dp)) }
                    Text("  $label", fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f)); Icon(Icons.Default.ChevronRight, null, tint = muted)
                }
            }
        }
    }
    if (addGoal) AddGoalDialog(accounts.map { it.name }, onClose = { addGoal = false }) { t, d, c, col, date, target, saved, steps, linked ->
        cloud?.addGoal(t, d, c, col, date, target, saved, steps, linked); addGoal = false; say("Goal added")
    }
    if (addTask) AddTaskDialog(onClose = { addTask = false }) { t, p, due -> cloud?.addTask(t, p, due); addTask = false }
    if (addReminder) AddReminderDialog(onClose = { addReminder = false }) { t, note, date, time, repeat ->
        cloud?.addReminder(t, note, date, time, repeat); addReminder = false
        exactAllowed = android.os.Build.VERSION.SDK_INT < 31 || alarmManager.canScheduleExactAlarms()
        say("Reminder set for ${dayLabel(date)}${time?.let { " at $it" } ?: ""}")
    }
    if (manual) EditDialog(editing, accounts, onClose = { manual = false }, onSave = { r -> scope.launch { if (r.kind != "REVIEW") store.dao.add(Account(r.account)); store.dao.save(r); manual = false } },
        onUnpair = { r -> scope.launch { store.unpair(r); manual = false } }, onDelete = { r -> scope.launch { if (r.pairedId != null) store.unpair(r); store.dao.remove(r.id); manual = false } })
    if (accountDialog) AddAccountDialog(store.customBankNames(), { accountDialog = false }) { a, bank, sender ->
        if (!store.registerBank(bank, sender)) false else {
            scope.launch {
                store.dao.add(a); accountDialog = false
                say(if (sender.isNotBlank()) "Bank and SMS sender registered. Import history again to review earlier messages." else "Account added.")
            }; true
        }
    }
    if (confirmExport) AlertDialog(onDismissRequest = { confirmExport = false }, icon = { Icon(Icons.Default.FileDownload, null) }, title = { Text("Export all transactions?") },
        text = { Text("The CSV contains unmasked financial values. Choose a device location you trust; NEXA does not upload it.") },
        confirmButton = { Button(onClick = { confirmExport = false; export.launch("nexa-transactions.csv") }) { Text("Export") } },
        dismissButton = { TextButton(onClick = { confirmExport = false }) { Text("Cancel") } })
}

private fun greeting() = when (LocalTime.now().hour) { in 5..11 -> "Good morning"; in 12..16 -> "Good afternoon"; else -> "Good evening" }

// ---------- Period filter ----------
@Composable internal fun PeriodBar(period: Period, cal: Cal, today: LocalDate, onChange: (Period) -> Unit) {
    var picking by remember { mutableStateOf(false) }
    val r = period.range(today, cal)
    Surface(shape = RoundedCornerShape(22.dp), color = card, border = BorderStroke(1.dp, line)) {
        Column(Modifier.padding(vertical = 10.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(Modifier.padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                val month = period as? Period.Month
                IconButton(onClick = { onChange(Period.Month((month?.offset ?: 0) - 1)) }) { Icon(Icons.Default.ChevronLeft, "Previous month", tint = ink) }
                Column(Modifier.weight(1f).clip(RoundedCornerShape(12.dp)).clickable { picking = true }.padding(vertical = 2.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(period.title(today, cal), fontWeight = FontWeight.Bold, fontSize = 17.sp, color = ink)
                    Text(r.describe(cal), fontSize = 12.sp, color = muted, textAlign = TextAlign.Center, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 16.sp)
                }
                IconButton(onClick = { onChange(Period.Month((month?.offset ?: -1) + 1)) }, enabled = month == null || month.offset < 0) {
                    Icon(Icons.Default.ChevronRight, "Next month", tint = if (month == null || month.offset < 0) ink else line)
                }
            }
            val presets = listOf<Pair<String, Period>>("This month" to Period.Month(0), "Last month" to Period.Month(-1), "This week" to Period.Week,
                "Today" to Period.Today, "3 months" to Period.ThreeMonths, "This year" to Period.Year, "All time" to Period.All)
            Row(Modifier.horizontalScroll(rememberScrollState()).padding(horizontal = 12.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                presets.forEach { (label, p) -> AppChip(label, period == p) { onChange(p) } }
                AppChip("Custom", period is Period.Custom, Icons.Default.DateRange) { picking = true }
            }
        }
    }
    if (picking) {
        val initial = period as? Period.Custom
        val state = rememberDateRangePickerState(initialSelectedStartDateMillis = (initial?.start ?: r.start)?.let(::utcMillis),
            initialSelectedEndDateMillis = (initial?.end ?: r.endExclusive?.minusDays(1))?.let(::utcMillis))
        DatePickerDialog(onDismissRequest = { picking = false }, confirmButton = {
            TextButton(enabled = state.selectedStartDateMillis != null, onClick = {
                val s = utcDate(state.selectedStartDateMillis!!); val e = state.selectedEndDateMillis?.let(::utcDate) ?: s
                onChange(Period.Custom(s, e)); picking = false
            }) { Text("Apply") }
        }, dismissButton = { TextButton(onClick = { picking = false }) { Text("Cancel") } }) {
            DateRangePicker(state, Modifier.weight(1f), title = { Text("Choose a date range", Modifier.padding(start = 24.dp, top = 16.dp)) })
        }
    }
}

@Composable internal fun AppChip(label: String, selected: Boolean, icon: ImageVector? = null, onClick: () -> Unit) {
    FilterChip(selected, onClick, { Text(label, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Normal) }, shape = RoundedCornerShape(12.dp),
        leadingIcon = icon?.let { { Icon(it, null, Modifier.size(16.dp)) } },
        colors = FilterChipDefaults.filterChipColors(containerColor = raised, labelColor = ink, iconColor = muted, selectedContainerColor = lime, selectedLabelColor = onLime, selectedLeadingIconColor = onLime),
        border = FilterChipDefaults.filterChipBorder(enabled = true, selected = selected, borderColor = line, selectedBorderColor = Color.Transparent))
}
@Composable internal fun Chips(items: List<String>, selected: String, choose: (String) -> Unit) {
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) { items.forEach { AppChip(it, selected == it) { choose(it) } } }
}

// ---------- Building blocks ----------
@Composable internal fun SectionHeader(title: String, action: String? = null, onAction: () -> Unit = {}) {
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(title, Modifier.weight(1f), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = ink)
        if (action != null) TextButton(onClick = onAction) { Text(action, color = limeText, fontWeight = FontWeight.SemiBold) }
    }
}
@Composable internal fun Panel(modifier: Modifier = Modifier, pad: androidx.compose.ui.unit.Dp = 18.dp, content: @Composable ColumnScope.() -> Unit) {
    Surface(modifier = modifier.fillMaxWidth(), shape = RoundedCornerShape(22.dp), color = card, border = BorderStroke(1.dp, line)) {
        Column(Modifier.padding(pad), verticalArrangement = Arrangement.spacedBy(if (pad < 12.dp) 0.dp else 10.dp), content = content)
    }
}
@Composable internal fun GradientCard(content: @Composable ColumnScope.() -> Unit) {
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(26.dp)).background(Brush.linearGradient(listOf(Color(0xFF1F1F1F), Color(0xFF2A2A2A))))) {
        Box(Modifier.align(Alignment.TopEnd).offset(40.dp, (-50).dp).size(170.dp).clip(CircleShape).background(Color.White.copy(alpha = .07f)))
        Box(Modifier.align(Alignment.BottomEnd).offset(10.dp, 40.dp).size(110.dp).clip(CircleShape).background(Color.White.copy(alpha = .05f)))
        Column(Modifier.padding(22.dp), verticalArrangement = Arrangement.spacedBy(12.dp), content = content)
    }
}
@Composable internal fun Pill(text: String) {
    Text(text, Modifier.clip(CircleShape).background(Color.White.copy(alpha = .14f)).padding(horizontal = 10.dp, vertical = 5.dp), color = Color.White, fontSize = 12.sp)
}
@Composable internal fun HeroStat(label: String, value: String, icon: ImageVector, modifier: Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(30.dp).clip(CircleShape).background(Color.White.copy(alpha = .15f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = Color.White, modifier = Modifier.size(16.dp)) }
        Column(Modifier.padding(start = 8.dp)) {
            Text(label, color = Color.White.copy(alpha = .75f), fontSize = 11.sp)
            Text(value, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
@Composable internal fun BalanceHero(total: Long, count: Int, hidden: Boolean, label: String = "Current balance", toggle: () -> Unit) {
    GradientCard {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(label, color = Color.White.copy(alpha = .8f), fontSize = 14.sp, modifier = Modifier.weight(1f))
            IconButton(onClick = toggle, modifier = Modifier.size(36.dp).clip(CircleShape).background(Color.White.copy(alpha = .12f))) {
                Icon(if (hidden) Icons.Default.VisibilityOff else Icons.Default.Visibility, if (hidden) "Show amounts" else "Hide amounts", tint = Color.White, modifier = Modifier.size(18.dp))
            }
        }
        Text(etb(total, hidden), fontSize = 32.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, maxLines = 1, overflow = TextOverflow.Ellipsis)
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Pill("$count ${if (count == 1) "account" else "accounts"}"); Pill("Stored on this phone") }
    }
}
@Composable internal fun StatTile(label: String, value: String, icon: ImageVector, color: Color, modifier: Modifier) {
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(color).padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(ink.copy(alpha = .08f)), contentAlignment = Alignment.Center) { Icon(icon, null, tint = ink, modifier = Modifier.size(17.dp)) }
        Column {
            Text(label, fontSize = 12.sp, color = muted, fontWeight = FontWeight.Medium)
            Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}
@Composable internal fun MoneyGrid(s: Summary, all: Summary, hidden: Boolean) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Money in", etb(s.income, hidden), Icons.Default.SouthWest, mint, Modifier.weight(1f))
            StatTile("Money out", etb(s.spending, hidden), Icons.Default.NorthEast, peach, Modifier.weight(1f))
        }
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StatTile("Fees & VAT", etb(s.fees, hidden), Icons.Default.Percent, sand, Modifier.weight(1f))
            StatTile("Loan to repay", etb((all.borrowed - all.repaid).coerceAtLeast(0), hidden), Icons.Default.AccountBalance, lilac, Modifier.weight(1f))
        }
        Text("Loan to repay is all time; the rest follow the selected period.", color = muted, fontSize = 11.sp, modifier = Modifier.padding(start = 4.dp))
    }
}
@Composable internal fun SummaryStrip(s: Summary, count: Int, hidden: Boolean, onExport: () -> Unit) {
    Panel(Modifier, 14.dp) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) { Text("In", fontSize = 11.sp, color = muted); Text(etb(s.income, hidden), fontWeight = FontWeight.Bold, color = green, fontSize = 14.sp, maxLines = 1) }
            Column(Modifier.weight(1f)) { Text("Out", fontSize = 11.sp, color = muted); Text(etb(s.spending, hidden), fontWeight = FontWeight.Bold, color = coral, fontSize = 14.sp, maxLines = 1) }
            Column(Modifier.weight(.6f)) { Text("Records", fontSize = 11.sp, color = muted); Text("$count", fontWeight = FontWeight.Bold, fontSize = 14.sp) }
            IconButton(onClick = onExport) { Icon(Icons.Default.FileDownload, "Export CSV", tint = muted) }
        }
    }
}
@Composable internal fun DayHeader(day: LocalDate, today: LocalDate, s: Summary, hidden: Boolean) {
    val name = when (day) { today -> "Today"; today.minusDays(1) -> "Yesterday"; else -> gFmt(day, if (day.year == today.year) "EEE, MMM d" else "EEE, MMM d, yyyy") }
    Row(Modifier.fillMaxWidth().padding(start = 6.dp, end = 6.dp, top = 6.dp), verticalAlignment = Alignment.Bottom) {
        Text(name, fontWeight = FontWeight.Bold, fontSize = 14.sp, color = ink)
        Text("  ${ethText(day)}", fontSize = 12.sp, color = muted, modifier = Modifier.weight(1f))
        val net = s.income - s.spending
        if (s.income != 0L || s.spending != 0L) Text((if (net >= 0) "+" else "−") + etb(kotlin.math.abs(net), hidden), fontSize = 12.sp, color = if (net >= 0) green else muted, fontWeight = FontWeight.SemiBold)
    }
}
internal val rowDateFmt = DateTimeFormatter.ofPattern("MMM d, h:mm a", Locale.ENGLISH)
private val rowTimeFmt = DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH)
@Composable internal fun TxRow(r: Record, hidden: Boolean, showDate: Boolean = true, edit: () -> Unit) {
    val k = kindStyle(r.kind)
    val who = r.counterparty?.substringBefore(" · ")
    val title = when { r.kind == "REVIEW" || r.kind == "TRANSFER" -> k.label
        who != null -> (if (r.kind == "INCOME" || r.kind == "LOAN") "From " else "To ") + who
        r.category != "Other" -> r.category; else -> k.label }
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable(onClick = edit).padding(horizontal = 10.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        if (bankLogoKey(r.account) != null) Box {
            Avatar(r.account, muted, 42)
            Box(Modifier.align(Alignment.BottomEnd).offset(4.dp, 4.dp).size(20.dp).clip(CircleShape).background(card).padding(2.dp).clip(CircleShape).background(k.back), contentAlignment = Alignment.Center) {
                Icon(k.icon, null, tint = k.tint, modifier = Modifier.size(11.dp))
            }
        } else Box(Modifier.size(42.dp).clip(CircleShape).background(k.back), contentAlignment = Alignment.Center) { Icon(k.icon, null, tint = k.tint, modifier = Modifier.size(19.dp)) }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(title, fontWeight = FontWeight.SemiBold, fontSize = 15.sp, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text("${Instant.ofEpochMilli(r.date).atZone(ZoneId.systemDefault()).format(if (showDate) rowDateFmt else rowTimeFmt)} · ${r.account}",
                color = muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            if (r.note.isNotBlank() && r.kind != "REVIEW") Text(r.note, color = muted, fontSize = 11.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        Column(horizontalAlignment = Alignment.End) {
            if (r.kind != "REVIEW") Text(k.sign + etb(r.amount, hidden), fontWeight = FontWeight.Bold, fontSize = 15.sp, color = when (r.kind) { "INCOME", "LOAN" -> green; else -> ink })
            else Text("Review", fontSize = 12.sp, color = amber, fontWeight = FontWeight.SemiBold)
            if (r.fee + r.vat > 0) Text("Fee ${etb(r.fee + r.vat, hidden)}", fontSize = 11.sp, color = muted)
        }
    }
}
@Composable internal fun EmptyState(icon: ImageVector, title: String, body: String, action: String?, onAction: () -> Unit) {
    Panel {
        Column(Modifier.fillMaxWidth().padding(vertical = 8.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Box(Modifier.size(54.dp).clip(CircleShape).background(mint), contentAlignment = Alignment.Center) { Icon(icon, null, tint = green) }
            Text(title, fontWeight = FontWeight.Bold, fontSize = 16.sp)
            Text(body, color = muted, fontSize = 13.sp, textAlign = TextAlign.Center)
            if (action != null) FilledTonalButton(onClick = onAction) { Text(action) }
        }
    }
}
internal fun initials(name: String) = name.split(" ", "(").filter { it.isNotBlank() && it[0].isLetter() }.take(2).joinToString("") { it.take(1).uppercase() }.ifBlank { "B" }
@Composable internal fun Avatar(name: String, color: Color, size: Int = 40) {
    val context = LocalContext.current
    val key = remember(name) { bankLogoKey(name) }
    val logo = remember(key) { if (key == null) 0 else context.resources.getIdentifier("bank_$key", "drawable", context.packageName) }
    val shape = RoundedCornerShape((size / 3.3f).dp)
    if (logo != 0) {
        Box(Modifier.size(size.dp).clip(shape).background(Color.White), contentAlignment = Alignment.Center) {
            Image(painterResource(logo), name, Modifier.fillMaxSize().padding((size * 0.1f).dp), contentScale = ContentScale.Fit)
        }
    } else {
        Box(Modifier.size(size.dp).clip(shape).background(color.copy(alpha = .16f)), contentAlignment = Alignment.Center) {
            Text(initials(name), color = color, fontWeight = FontWeight.Black, fontSize = (size / 2.8).sp)
        }
    }
}
@Composable internal fun MiniAccountCard(a: Account, b: Long, i: Int, hidden: Boolean, onClick: () -> Unit) {
    Surface(Modifier.width(176.dp).clickable(onClick = onClick), shape = RoundedCornerShape(22.dp), color = card, border = BorderStroke(1.dp, line)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Avatar(a.name, palette[i % palette.size], 36)
            Column {
                Text(a.name, fontWeight = FontWeight.SemiBold, fontSize = 13.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(etb(b, hidden), fontSize = 18.sp, fontWeight = FontWeight.Bold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
    }
}
@Composable internal fun LoanDueCard(r: Record, hidden: Boolean, onClick: () -> Unit) {
    val days = java.time.temporal.ChronoUnit.DAYS.between(LocalDate.now(), localDate(r.due!!))
    Surface(Modifier.fillMaxWidth().clickable(onClick = onClick), shape = RoundedCornerShape(22.dp), color = card, border = BorderStroke(1.dp, Color(0x336366F1))) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(42.dp).clip(CircleShape).background(raised), contentAlignment = Alignment.Center) { Icon(Icons.Default.Event, null, tint = indigo) }
            Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                Text("Loan due · ${gFmt(localDate(r.due), "MMM d")}", fontWeight = FontWeight.SemiBold)
                Text(r.account, fontSize = 12.sp, color = muted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(etb(r.amount, hidden), fontWeight = FontWeight.Bold)
                Text(when { days < 0 -> "Overdue"; days == 0L -> "Today"; else -> "in $days days" }, fontSize = 12.sp, color = if (days <= 3) coral else muted)
            }
        }
    }
}
@Composable internal fun AccountCard(a: Account, b: Long, total: Long, ar: List<Record>, s: Summary, all: Summary, i: Int, hidden: Boolean, periodName: String) {
    val color = palette[i % palette.size]
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Avatar(a.name, color, 44)
            Column(Modifier.weight(1f).padding(start = 12.dp)) {
                Text(a.name, fontWeight = FontWeight.Bold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
                Text(if (ar.any { it.balance != null }) "Latest SMS balance + later movements" else if (ar.none { it.kind != "REVIEW" } && a.opened == 0L) "No balance confirmed · review SMS" else "Estimated from records",
                    color = muted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
        }
        Text(etb(b, hidden), fontWeight = FontWeight.ExtraBold, fontSize = 26.sp)
        if (!hidden && total > 0) LinearProgressIndicator(progress = { (b.toFloat() / total).coerceIn(0f, 1f) }, Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), color = color, trackColor = bg, strokeCap = StrokeCap.Round, drawStopIndicator = {})
        Text(periodName, fontSize = 11.sp, color = muted, fontWeight = FontWeight.SemiBold)
        Surface(shape = RoundedCornerShape(16.dp), color = bg) {
            Column(Modifier.fillMaxWidth().padding(horizontal = 14.dp, vertical = 6.dp)) {
                listOf(Triple("Money in", etb(s.income, hidden), green), Triple("Money out", etb(s.spending, hidden), coral), Triple("Fees & VAT", etb(s.fees, hidden), muted),
                    Triple("Loan owed (all time)", etb((all.borrowed - all.repaid).coerceAtLeast(0), hidden), indigo)).forEach { (l, v, c) ->
                    Row(Modifier.fillMaxWidth().padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).clip(CircleShape).background(c)); Text(l, Modifier.weight(1f).padding(start = 10.dp), fontSize = 13.sp, color = muted)
                        Text(v, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                    }
                }
            }
        }
    }
}

// ---------- Analytics ----------
@Composable internal fun MonthBars(all: List<Record>, today: LocalDate, cal: Cal, period: Period, hidden: Boolean, pick: (Int) -> Unit) {
    val buckets = (-5..0).map { o -> Triple(o, monthTitle(today, cal, o, short = true), summary(all.within(Period.Month(o).range(today, cal)))) }
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("Month by month", fontWeight = FontWeight.Bold, fontSize = 17.sp, modifier = Modifier.weight(1f))
            Box(Modifier.size(8.dp).clip(CircleShape).background(green)); Text(" In  ", fontSize = 12.sp, color = muted)
            Box(Modifier.size(8.dp).clip(CircleShape).background(palette[1])); Text(" Out", fontSize = 12.sp, color = muted)
        }
        Text("Tap a month to open it", fontSize = 12.sp, color = muted)
        if (hidden) Text("Chart hidden for privacy", color = muted) else {
            val max = buckets.maxOf { maxOf(it.third.income, it.third.spending) }.coerceAtLeast(1)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.Bottom) {
                buckets.forEach { (o, m, b) ->
                    val sel = period == Period.Month(o)
                    Column(Modifier.clip(RoundedCornerShape(12.dp)).background(if (sel) bg else Color.Transparent).clickable { pick(o) }.padding(horizontal = 6.dp, vertical = 6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally) {
                        Row(Modifier.height(120.dp), verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                            Box(Modifier.width(11.dp).height((b.income.toFloat() / max * 116).coerceAtLeast(3f).dp).clip(RoundedCornerShape(6.dp)).background(green))
                            Box(Modifier.width(11.dp).height((b.spending.toFloat() / max * 116).coerceAtLeast(3f).dp).clip(RoundedCornerShape(6.dp)).background(palette[1]))
                        }
                        Text(m, fontSize = 11.sp, color = if (sel) ink else muted, fontWeight = if (sel) FontWeight.Bold else FontWeight.Normal, modifier = Modifier.padding(top = 6.dp))
                    }
                }
            }
        }
    }
}
/** "Ways to save": what you spend most on, what grew, fees, pace and how much you kept. */
@Composable internal fun SavingsTips(tips: List<Insight>, hidden: Boolean, onGoal: () -> Unit) {
    Panel {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(34.dp).clip(CircleShape).background(lime), contentAlignment = Alignment.Center) {
                Icon(Icons.Default.Lightbulb, null, tint = onLime, modifier = Modifier.size(18.dp)) }
            Column(Modifier.padding(start = 12.dp)) {
                Text("Ways to save", fontSize = 17.sp, fontWeight = FontWeight.Bold)
                Text("From your spending in this period", fontSize = 12.sp, color = muted)
            }
        }
        tips.forEach { t ->
            val (icon, tint, back) = when (t.kind) {
                Insight.Kind.TOP -> Triple(Icons.Default.PieChart, coral, peach)
                Insight.Kind.RISING -> Triple(Icons.AutoMirrored.Filled.TrendingUp, coral, peach)
                Insight.Kind.PERSON -> Triple(Icons.Default.Person, indigo, lilac)
                Insight.Kind.FEES -> Triple(Icons.Default.Percent, amber, sand)
                Insight.Kind.PACE -> Triple(Icons.Default.Speed, indigo, lilac)
                Insight.Kind.RATE -> Triple(Icons.Default.Savings, amber, sand)
                Insight.Kind.GOOD -> Triple(Icons.Default.Savings, green, mint)
            }
            Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.Top) {
                Box(Modifier.size(38.dp).clip(RoundedCornerShape(12.dp)).background(back), contentAlignment = Alignment.Center) {
                    Icon(icon, null, tint = tint, modifier = Modifier.size(19.dp)) }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(if (hidden) t.title.replace(Regex("ETB [0-9,]+"), "ETB ••••") else t.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = ink)
                    Text(if (hidden) t.body.replace(Regex("ETB [0-9,]+"), "ETB ••••") else t.body, fontSize = 13.sp, color = muted)
                    if (t.kind == Insight.Kind.RATE || t.kind == Insight.Kind.GOOD)
                        Text("Start a savings goal →", color = limeText, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onGoal))
                }
            }
        }
    }
}
@Composable internal fun CategoryPanel(title: String, rows: List<Record>, hidden: Boolean, donut: Boolean) {
    val data = rows.groupBy { it.category }.mapValues { it.value.sumOf { r -> r.amount } }.entries.sortedByDescending { it.value }
    val total = data.sumOf { it.value }.coerceAtLeast(1)
    Panel {
        Text(title, fontSize = 17.sp, fontWeight = FontWeight.Bold)
        if (data.isEmpty()) Text("Nothing in this period", color = muted)
        else {
            if (donut && !hidden) Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(18.dp)) {
                Box(Modifier.size(128.dp), contentAlignment = Alignment.Center) {
                    Canvas(Modifier.fillMaxSize().padding(10.dp)) {
                        var angle = -90f
                        data.forEachIndexed { i, d -> val sweep = d.value.toFloat() / total * 360; drawArc(palette[i % palette.size], angle + 1f, (sweep - 2f).coerceAtLeast(0.5f), false, style = Stroke(width = 18.dp.toPx(), cap = StrokeCap.Butt)); angle += sweep }
                    }
                    Column(horizontalAlignment = Alignment.CenterHorizontally) { Text("${data.size}", fontWeight = FontWeight.Bold, fontSize = 18.sp); Text("categories", fontSize = 10.sp, color = muted) }
                }
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    data.take(5).forEachIndexed { i, d ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(8.dp).clip(CircleShape).background(palette[i % palette.size]))
                            Text("  ${d.key}", fontSize = 12.sp, modifier = Modifier.weight(1f, false), maxLines = 1, overflow = TextOverflow.Ellipsis); Text("  ${d.value * 100 / total}%", fontSize = 12.sp, color = muted)
                        }
                    }
                }
            }
            data.forEachIndexed { i, d ->
                Row(Modifier.fillMaxWidth()) { Text(d.key, Modifier.weight(1f), fontSize = 14.sp); Text(etb(d.value, hidden), fontWeight = FontWeight.SemiBold, fontSize = 14.sp) }
                if (!hidden) LinearProgressIndicator(progress = { d.value.toFloat() / total }, modifier = Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), color = palette[i % palette.size], trackColor = bg, strokeCap = StrokeCap.Round, drawStopIndicator = {})
            }
        }
    }
}

// ---------- Settings ----------
@Composable internal fun SettingsSheet(account: String?, syncOn: Boolean, lastSync: Long, theme: String, onTheme: (String) -> Unit, pinOn: Boolean, onPin: (Boolean) -> Unit,
                                      onRecheck: () -> Unit, onSignIn: () -> Unit, onSignOut: () -> Unit, onSync: (Boolean) -> Unit,
                                      hidden: Boolean, cal: Cal, capturing: Boolean, onClose: () -> Unit, onHide: () -> Unit, onCal: (Cal) -> Unit,
                                      onAllow: () -> Unit, onImport: () -> Unit, onDisable: () -> Unit, onBanks: () -> Unit, onExport: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = card) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 28.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text("Settings", fontSize = 22.sp, fontWeight = FontWeight.Bold)
            SettingGroup("Nexa account") {
                if (account == null) {
                    Text("Sign in with your Nexa web account to sync goals, tasks, reminders and bank transactions.", fontSize = 13.sp, color = muted)
                    Button(onClick = onSignIn, Modifier.fillMaxWidth()) { Text("Sign in") }
                } else {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Default.AccountCircle, null, tint = violetLight)
                        Column(Modifier.weight(1f).padding(horizontal = 10.dp)) { Text(account, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis); Text("Synced with Nexa web", fontSize = 12.sp, color = muted) }
                        TextButton(onClick = onSignOut) { Text("Sign out", color = coral) }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Send bank transactions to Nexa web", fontWeight = FontWeight.Medium)
                            Text(if (!syncOn) "Off: bank records stay on this phone" else if (lastSync > 0) "Last synced " + java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(java.util.Date(lastSync)) else "Waiting for first sync",
                                fontSize = 12.sp, color = muted)
                        }
                        Switch(syncOn, onSync)
                    }
                }
            }
            SettingGroup("Appearance") {
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf("dark" to "Dark", "light" to "Light", "system" to "Phone").forEachIndexed { i, (v, l) ->
                        SegmentedButton(selected = theme == v, onClick = { onTheme(v) }, shape = SegmentedButtonDefaults.itemShape(i, 3),
                            colors = SegmentedButtonDefaults.colors(activeContainerColor = lime, activeContentColor = onLime, inactiveContainerColor = card, inactiveContentColor = muted)) { Text(l) }
                    }
                }
            }
            SettingGroup("Security") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) {
                        Text("App PIN", fontWeight = FontWeight.Medium)
                        Text(if (pinOn) "Asked when you open NEXA; wrong tries start a timer" else "Lock NEXA with a ${Pin.LENGTH}-digit PIN", fontSize = 12.sp, color = muted)
                    }
                    Switch(pinOn, onPin)
                }
                if (pinOn) {
                    val ctx = LocalContext.current
                    // Fingerprint / face unlock (Android 10+). Turning it on asks for a fingerprint/face once to confirm.
                    val bioStatus = remember { Biometric.status(ctx) }
                    if (bioStatus != Biometric.Status.UNSUPPORTED) {
                        var bioOn by remember { mutableStateOf(Pin.biometricOn(ctx)) }
                        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 6.dp)) {
                            Icon(Icons.Default.Fingerprint, null, tint = limeText, modifier = Modifier.size(22.dp))
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text("Unlock with fingerprint or face", fontWeight = FontWeight.Medium)
                                Text(if (bioStatus == Biometric.Status.NOT_ENROLLED) "Add a fingerprint or face in your phone's settings first"
                                    else "Your PIN still works if it doesn't recognise you", fontSize = 12.sp, color = muted)
                            }
                            Switch(bioOn, { on ->
                                if (!on) { Pin.setBiometric(ctx, false); bioOn = false }
                                else ctx.findActivity()?.let { act ->
                                    Biometric.prompt(act, "Turn on biometric unlock", "Confirm with your fingerprint or face") { ok ->
                                        if (ok) { Pin.setBiometric(ctx, true); bioOn = true }
                                    }
                                }
                            }, enabled = bioStatus == Biometric.Status.READY || bioOn)
                        }
                    }
                    var after by remember { mutableIntStateOf(Pin.lockAfter(ctx)) }
                    Text("Lock again when NEXA is closed", fontSize = 13.sp, color = muted, modifier = Modifier.padding(top = 6.dp))
                    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Pin.LOCK_CHOICES.forEach { (sec, label) ->
                            val sel = after == sec
                            Text(label.removePrefix("After "), Modifier.clip(CircleShape).background(if (sel) lime else raised)
                                .clickable { after = sec; Pin.setLockAfter(ctx, sec) }.padding(horizontal = 14.dp, vertical = 8.dp),
                                color = if (sel) onLime else ink, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                        }
                    }
                }
            }
            SettingGroup("Months") {
                Text("Months always start on day 1 of the calendar you choose.", fontSize = 13.sp, color = muted)
                SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                    listOf(Cal.GREGORIAN to "Gregorian", Cal.ETHIOPIAN to "Ethiopian").forEachIndexed { i, (c, l) ->
                        SegmentedButton(selected = cal == c, onClick = { onCal(c) }, shape = SegmentedButtonDefaults.itemShape(i, 2),
                            colors = SegmentedButtonDefaults.colors(activeContainerColor = lime, activeContentColor = onLime, inactiveContainerColor = card, inactiveContentColor = muted)) { Text(l) }
                    }
                }
            }
            SettingGroup("Privacy") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Hide amounts", fontWeight = FontWeight.Medium); Text("Masks balances and charts", fontSize = 12.sp, color = muted) }
                    Switch(hidden, { onHide() })
                }
                val ctx = LocalContext.current
                var widgetAmounts by remember { mutableStateOf(NexaWidget.showAmounts(ctx)) }
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(Modifier.weight(1f)) { Text("Show amounts on widget", fontWeight = FontWeight.Medium)
                        Text("Off: the home-screen widget shows ETB ••••", fontSize = 12.sp, color = muted) }
                    Switch(widgetAmounts, { on -> widgetAmounts = on; NexaWidget.setShowAmounts(ctx, on) })
                }
                Text("NEXA reads SMS only with your permission. OTPs and message bodies are never saved. When you're signed in and sync is on, transaction amounts, accounts and balances are saved to your Nexa account.", fontSize = 12.sp, color = muted)
            }
            SettingGroup("SMS capture") {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(Modifier.size(8.dp).clip(CircleShape).background(if (capturing) green else muted))
                    Text(if (capturing) "  Capturing new bank SMS" else "  Off", fontWeight = FontWeight.Medium)
                }
                Button(onClick = onAllow, Modifier.fillMaxWidth()) { Text("Allow SMS & import history") }
                OutlinedButton(onClick = onImport, Modifier.fillMaxWidth()) { Text("Import history again") }
                OutlinedButton(onClick = onRecheck, Modifier.fillMaxWidth()) { Text("Re-check review messages") }
                Text("Only messages with an amount and a money movement are kept. Bank ads and notices are skipped.", fontSize = 12.sp, color = muted)
                if (capturing) TextButton(onClick = onDisable) { Text("Disable incoming capture", color = coral) }
            }
            SettingGroup("Data") {
                SettingLink(Icons.Default.AccountBalance, "Manage banks & SMS senders", onBanks)
                SettingLink(Icons.Default.FileDownload, "Export all transactions (CSV)", onExport)
                SettingLink(Icons.Default.SystemUpdate, "Check for updates · you have ${BuildConfig.VERSION_NAME}") { UpdateCheck.request++ }
                val ctx = LocalContext.current
                var crash by remember { mutableStateOf(CrashNote.last(ctx)) }
                crash?.let { report ->
                    val clip = androidx.compose.ui.platform.LocalClipboardManager.current
                    SettingLink(Icons.Default.BugReport, "Copy last crash report") {
                        clip.setText(androidx.compose.ui.text.AnnotatedString(report))
                        android.widget.Toast.makeText(ctx, "Crash report copied: paste it to Claude", android.widget.Toast.LENGTH_SHORT).show()
                    }
                    SettingLink(Icons.Default.DeleteOutline, "Clear crash report") { CrashNote.clear(ctx); crash = null }
                }
            }
        }
    }
}
@Composable internal fun SettingGroup(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(title.uppercase(), fontSize = 11.sp, fontWeight = FontWeight.Bold, color = muted, letterSpacing = 1.sp)
        Surface(shape = RoundedCornerShape(18.dp), color = bg) { Column(Modifier.fillMaxWidth().padding(14.dp), verticalArrangement = Arrangement.spacedBy(10.dp), content = content) }
    }
}
@Composable internal fun SettingLink(icon: ImageVector, text: String, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable(onClick = onClick).padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = lime, modifier = Modifier.size(20.dp)); Text(text, Modifier.weight(1f).padding(start = 12.dp)); Icon(Icons.Default.ChevronRight, null, tint = muted)
    }
}

// ---------- Dialogs ----------
@Composable internal fun EditDialog(old: Record?, accounts: List<Account>, onClose: () -> Unit, onSave: (Record) -> Unit, onUnpair: (Record) -> Unit, onDelete: (Record) -> Unit) {
    var account by remember { mutableStateOf(old?.account ?: accounts.firstOrNull()?.name.orEmpty()) }
    var kind by remember { mutableStateOf(old?.kind?.takeUnless { it == "REVIEW" || it == "TRANSFER" } ?: "EXPENSE") }
    var amount by remember { mutableStateOf(old?.amount?.takeIf { it > 0 }?.let { BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty()) }
    var fee by remember { mutableStateOf(old?.fee?.takeIf { it > 0 }?.let { BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty()) }
    var vat by remember { mutableStateOf(old?.vat?.takeIf { it > 0 }?.let { BigDecimal.valueOf(it, 2).toPlainString() }.orEmpty()) }
    var category by remember { mutableStateOf(old?.category ?: "Other") }
    var note by remember { mutableStateOf(old?.note.orEmpty()) }
    val zone = ZoneId.systemDefault()
    var date by remember { mutableStateOf(Instant.ofEpochMilli(old?.date ?: System.currentTimeMillis()).atZone(zone).toLocalDate()) }
    var due by remember { mutableStateOf(old?.due?.let { Instant.ofEpochMilli(it).atZone(zone).toLocalDate() }) }
    var error by remember { mutableStateOf("") }
    var deleting by remember { mutableStateOf(false) }
    var pickDate by remember { mutableStateOf<String?>(null) }
    var accountMenu by remember { mutableStateOf(false) }
    val money = KeyboardOptions(keyboardType = KeyboardType.Decimal)
    AlertDialog(onDismissRequest = onClose, containerColor = raised, title = { Text(if (old == null) "Add transaction" else "Edit transaction", fontWeight = FontWeight.Bold) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            if (old?.pairedId != null) {
                Text("This entry belongs to a confirmed own-account transfer. Undo the pairing before editing.")
                OutlinedButton(onClick = { onUnpair(old) }) { Text("Undo transfer") }
            } else {
                Chips(listOf("Money out", "Money in", "Loan", "Repayment", "Review"),
                    when (kind) { "INCOME" -> "Money in"; "LOAN" -> "Loan"; "REPAYMENT" -> "Repayment"; "REVIEW" -> "Review"; else -> "Money out" }) {
                    kind = when (it) { "Money in" -> "INCOME"; "Loan" -> "LOAN"; "Repayment" -> "REPAYMENT"; "Review" -> "REVIEW"; else -> "EXPENSE" }
                }
                OutlinedTextField(amount, { amount = it }, Modifier.fillMaxWidth(), label = { Text("Amount") }, prefix = { Text("ETB ") }, singleLine = true, keyboardOptions = money,
                    textStyle = LocalTextStyle.current.copy(fontSize = 20.sp, fontWeight = FontWeight.Bold))
                Box {
                    OutlinedTextField(account, { account = it }, Modifier.fillMaxWidth(), label = { Text("Account") }, singleLine = true,
                        trailingIcon = { if (accounts.isNotEmpty()) IconButton(onClick = { accountMenu = true }) { Icon(Icons.Default.ArrowDropDown, "Choose account") } })
                    DropdownMenu(accountMenu, { accountMenu = false }) { accounts.forEach { a -> DropdownMenuItem(text = { Text(a.name) }, onClick = { account = a.name; accountMenu = false }) } }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(fee, { fee = it }, Modifier.weight(1f), label = { Text("Fee") }, placeholder = { Text("0") }, singleLine = true, keyboardOptions = money)
                    OutlinedTextField(vat, { vat = it }, Modifier.weight(1f), label = { Text("VAT") }, placeholder = { Text("0") }, singleLine = true, keyboardOptions = money)
                }
                Text("Category", fontSize = 12.sp, color = muted)
                Chips(listOf("People", "Food & drink", "Cash withdrawal", "Shopping", "Transfer", "Airtime & data", "Utilities", "Loans", "Other"), category) { category = it }
                OutlinedButton(onClick = { pickDate = "date" }, Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                    Icon(Icons.Default.CalendarToday, null, Modifier.size(18.dp)); Text("  ${gFmt(date, "EEE, MMM d, yyyy")} · ${ethText(date)}", maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
                if (kind == "LOAN") Row(verticalAlignment = Alignment.CenterVertically) {
                    OutlinedButton(onClick = { pickDate = "due" }, Modifier.weight(1f), shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Default.Event, null, Modifier.size(18.dp)); Text("  " + (due?.let { "Due ${gFmt(it, "MMM d, yyyy")}" } ?: "Add due date (optional)"))
                    }
                    if (due != null) IconButton(onClick = { due = null }) { Icon(Icons.Default.Close, "Remove due date") }
                }
                OutlinedTextField(note, { note = it }, Modifier.fillMaxWidth(), label = { Text("Note") })
            }
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
            if (old != null) TextButton(onClick = { deleting = true }) { Icon(Icons.Default.DeleteOutline, null, tint = MaterialTheme.colorScheme.error); Text(" Delete record", color = MaterialTheme.colorScheme.error) }
        }
    }, confirmButton = {
        if (old?.pairedId == null) Button(onClick = {
            val a = parseMoney(amount.ifBlank { "0" }); val f = parseMoney(fee.ifBlank { "0" }); val v = parseMoney(vat.ifBlank { "0" })
            if (account.isBlank() || a == null || f == null || v == null || (a == 0L && kind != "REVIEW")) error = "Check the account, a positive amount, and fees."
            else {
                val base = old ?: Record(account = account, kind = kind, amount = a)
                val timestamp = if (date == Instant.ofEpochMilli(base.date).atZone(zone).toLocalDate()) base.date else date.atStartOfDay(zone).toInstant().toEpochMilli()
                val dd = due?.atStartOfDay(zone)?.toInstant()?.toEpochMilli()
                onSave(base.copy(account = account.trim(), kind = kind, amount = a, fee = f, vat = v, category = category, note = note, date = timestamp,
                    due = if (kind == "LOAN") dd else null, balance = if (old != null && old.account == account && old.date == timestamp) old.balance else null))
            }
        }) { Text("Save") }
    }, dismissButton = { TextButton(onClick = onClose) { Text("Cancel") } })
    pickDate?.let { which ->
        val state = rememberDatePickerState(initialSelectedDateMillis = utcMillis(if (which == "due") due ?: LocalDate.now().plusMonths(1) else date))
        DatePickerDialog(onDismissRequest = { pickDate = null }, confirmButton = {
            TextButton(onClick = { state.selectedDateMillis?.let { ms -> if (which == "due") due = utcDate(ms) else date = utcDate(ms) }; pickDate = null }) { Text("OK") }
        }, dismissButton = { TextButton(onClick = { pickDate = null }) { Text("Cancel") } }) { DatePicker(state) }
    }
    if (deleting && old != null) AlertDialog(onDismissRequest = { deleting = false }, title = { Text("Delete this record?") }, text = { Text("This removes it from NEXA, not from your SMS inbox.") },
        confirmButton = { TextButton(onClick = { onDelete(old) }) { Text("Delete", color = MaterialTheme.colorScheme.error) } }, dismissButton = { TextButton(onClick = { deleting = false }) { Text("Cancel") } })
}
@Composable internal fun AddAccountDialog(custom: Set<String>, close: () -> Unit, save: (Account, String, String) -> Boolean) {
    val choices = remember(custom) { (BankDirectory.all.map { it.name } + custom).distinct().sorted() }
    var name by remember { mutableStateOf("") }; var opening by remember { mutableStateOf("") }
    var suffix by remember { mutableStateOf("") }; var sender by remember { mutableStateOf("") }
    var search by remember { mutableStateOf("") }; var customMode by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf("") }
    AlertDialog(onDismissRequest = close, containerColor = raised, title = { Text("Add bank or wallet", fontWeight = FontWeight.Bold) }, text = {
        Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            SingleChoiceSegmentedButtonRow(Modifier.fillMaxWidth()) {
                listOf("Directory", "New bank").forEachIndexed { i, l ->
                    SegmentedButton(selected = customMode == (i == 1), onClick = { customMode = i == 1; name = ""; error = "" }, shape = SegmentedButtonDefaults.itemShape(i, 2),
                        colors = SegmentedButtonDefaults.colors(activeContainerColor = lime, activeContentColor = onLime, inactiveContainerColor = card, inactiveContentColor = muted)) { Text(l) }
                }
            }
            if (customMode) OutlinedTextField(name, { name = it }, Modifier.fillMaxWidth(), label = { Text("New institution name") }, singleLine = true)
            else {
                OutlinedTextField(search, { search = it }, Modifier.fillMaxWidth(), placeholder = { Text("Search banks and wallets") }, singleLine = true, leadingIcon = { Icon(Icons.Default.Search, null) })
                val found = choices.filter { it.contains(search, true) || BankDirectory.find(search)?.name == it }
                if (found.isEmpty()) Text("No match. Switch to New bank to register it.", color = muted, fontSize = 13.sp)
                Surface(shape = RoundedCornerShape(14.dp), color = bg) {
                    Column(Modifier.heightIn(max = 190.dp).verticalScroll(rememberScrollState()).padding(4.dp)) {
                        found.forEachIndexed { i, bank ->
                            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (name == bank) mint else Color.Transparent).clickable { name = bank }.padding(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Avatar(bank, palette[i % palette.size], 28); Text(bank, Modifier.weight(1f).padding(start = 10.dp), fontSize = 14.sp)
                                if (name == bank) Icon(Icons.Default.Check, null, tint = green, modifier = Modifier.size(18.dp))
                            }
                        }
                    }
                }
            }
            OutlinedTextField(suffix, { suffix = it.filter(Char::isDigit).take(4) }, Modifier.fillMaxWidth(), label = { Text("Last 3–4 account digits (optional)") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            OutlinedTextField(sender, { sender = it }, Modifier.fillMaxWidth(), label = { Text("Exact SMS sender ID (optional)") }, singleLine = true,
                supportingText = { Text("Only from a genuine bank SMS. Future messages from it are parsed on the phone.") })
            OutlinedTextField(opening, { opening = it }, Modifier.fillMaxWidth(), label = { Text("Opening balance (optional)") }, prefix = { Text("ETB ") }, singleLine = true, keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
                supportingText = { Text("Leave blank to calculate from history.") })
            if (error.isNotEmpty()) Text(error, color = MaterialTheme.colorScheme.error)
        }
    }, confirmButton = {
        Button(enabled = name.isNotBlank() && (opening.isBlank() || parseMoney(opening) != null) && (suffix.isBlank() || suffix.length in 3..4), onClick = {
            val bank = BankDirectory.find(name)?.name ?: choices.firstOrNull { it.equals(name.trim(), true) } ?: name.trim()
            val account = bank + if (suffix.isBlank()) "" else " ($suffix)"
            if (!save(Account(account, parseMoney(opening) ?: 0, if (opening.isBlank()) 0 else System.currentTimeMillis()), bank, sender.trim()))
                error = "This sender ID is invalid or already assigned to another institution."
        }) { Text("Add") }
    }, dismissButton = { TextButton(onClick = close) { Text("Cancel") } })
}

@Composable internal fun ActionPill(icon: ImageVector, label: String, onClick: () -> Unit) {
    Row(Modifier.clip(CircleShape).background(card).border(1.dp, line, CircleShape).clickable(onClick = onClick).padding(start = 6.dp, end = 16.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(32.dp).clip(CircleShape).border(1.5.dp, ink.copy(alpha = .7f), CircleShape), contentAlignment = Alignment.Center) { Icon(icon, null, tint = ink, modifier = Modifier.size(16.dp)) }
        Text("  $label", color = ink, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
    }
}

/** White bottom bar with a raised lime button in the middle, as in the reference design. */
@Composable internal fun NexaBottomBar(tab: String, onTab: (String) -> Unit, onCenter: () -> Unit) {
    val items = listOf(Triple("Home", Icons.Default.Home, "Home"), Triple("Money", Icons.Default.SwapHoriz, "Money"), null,
        Triple("Goals", Icons.Default.Flag, "Goals"), Triple("Plan", Icons.Default.TaskAlt, "Plan"))
    Box(Modifier.fillMaxWidth()) {
        Column(Modifier.fillMaxWidth().padding(top = 22.dp).background(card)) {
            HorizontalDivider(color = line)
            Row(Modifier.fillMaxWidth().navigationBarsPadding().height(64.dp), verticalAlignment = Alignment.CenterVertically) {
                items.forEach { item ->
                    if (item == null) Spacer(Modifier.weight(1f)) else {
                        val (id, icon, label) = item
                        val sel = tab == id
                        Column(Modifier.weight(1f).fillMaxHeight().clickable { onTab(id) }, horizontalAlignment = Alignment.CenterHorizontally) {
                            Box(Modifier.width(28.dp).height(3.dp).clip(RoundedCornerShape(bottomStart = 3.dp, bottomEnd = 3.dp)).background(if (sel) limeText else Color.Transparent))
                            Spacer(Modifier.height(9.dp))
                            Icon(icon, label, tint = if (sel) limeText else muted, modifier = Modifier.size(24.dp))
                            Text(label, fontSize = 11.sp, fontWeight = if (sel) FontWeight.Bold else FontWeight.Medium, color = if (sel) ink else muted)
                        }
                    }
                }
            }
        }
        Box(Modifier.align(Alignment.TopCenter).size(62.dp).clip(CircleShape).background(lime).clickable(onClick = onCenter), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.Add, "Add", tint = onLime, modifier = Modifier.size(30.dp))
        }
    }
}

/** Money in vs out over the last six months as two smooth lines, plus totals and the month-on-month change. */
@Composable internal fun AnalyticsTrend(rows: List<Record>, today: LocalDate, cal: Cal, period: Period, hidden: Boolean, pick: (Int) -> Unit) {
    val offsets = (-5..0).toList()
    val sums = remember(rows, today, cal) { offsets.map { o -> summary(rows.within(Period.Month(o).range(today, cal))) } }
    val selected = ((period as? Period.Month)?.offset ?: 0).let { offsets.indexOf(it) }.takeIf { it >= 0 } ?: offsets.lastIndex
    val cur = sums[selected]; val prev = sums.getOrNull(selected - 1)
    Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
        MonthLines(offsets.map { monthTitle(today, cal, it, short = true) }, sums.map { it.income }, sums.map { it.spending }, selected, hidden) { pick(offsets[it]) }
        Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            listOf(Triple("Total income", cur.income, lime), Triple("Total outcome", cur.spending, lavender)).forEach { (label, v, c) ->
                Column(Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Box(Modifier.size(38.dp).clip(CircleShape).background(c), contentAlignment = Alignment.Center) { Icon(if (c == lime) Icons.Default.SouthWest else Icons.Default.NorthEast, null, tint = onLime, modifier = Modifier.size(18.dp)) }
                    Column { MoneyText(v, 18.sp, ink, hidden); Text(label, color = muted, fontSize = 12.sp) }
                }
            }
        }
        if (prev != null && prev.spending > 0) {
            val change = (cur.spending - prev.spending) * 100.0 / prev.spending
            Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(lavender).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("${if (change >= 0) "+" else "−"}${String.format(Locale.US, "%.1f", kotlin.math.abs(change))}% ${if (change >= 0) "↑" else "↓"}", color = onLime, fontWeight = FontWeight.Black, fontSize = 20.sp)
                    Text(if (change >= 0) "Spending was up from the month before" else "Spending was down from the month before", color = onLime.copy(alpha = .7f), fontSize = 12.sp)
                }
                Icon(Icons.Default.ChevronRight, null, tint = onLime)
            }
        }
    }
}
