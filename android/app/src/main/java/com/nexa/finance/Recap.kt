package com.nexa.finance

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.app.NotificationCompat
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.TemporalAdjusters
import java.util.Locale

/**
 * Weekly recap (Monday–Sunday). It appears on Sunday at 6 PM, stays until it's read,
 * then disappears 24 hours after reading, and the next week starts counting.
 */
object WeeklyRecap {
    const val READY_HOUR = 18
    const val SHOW_FOR_MS = 24 * 60 * 60 * 1000L

    fun weekStart(d: LocalDate): LocalDate = d.with(TemporalAdjusters.previousOrSame(DayOfWeek.MONDAY))

    /** The Monday of the week whose recap is due at [now]: this week from Sunday 6 PM, otherwise last week. */
    fun dueWeek(now: LocalDateTime): LocalDate {
        val thisWeek = weekStart(now.toLocalDate())
        val ready = now.dayOfWeek == DayOfWeek.SUNDAY && now.hour >= READY_HOUR
        return if (ready) thisWeek else thisWeek.minusWeeks(1)
    }

    /** Which recap to show, if any. [readWeek]/[readAt] = the last recap opened and when. */
    fun visibleWeek(now: LocalDateTime, nowMs: Long, readWeek: LocalDate?, readAt: Long, firstUse: LocalDate?): LocalDate? {
        val week = dueWeek(now)
        if (firstUse != null && week.plusDays(6).isBefore(firstUse)) return null      // no recap for weeks before NEXA was used
        if (readWeek == week && nowMs - readAt >= SHOW_FOR_MS) return null           // read more than 24 h ago
        return week
    }

    data class GoalLine(val title: String, val percent: Int, val saved: Double, val target: Double?, val addedThisWeek: Double?)
    data class Data(
        val weekStart: LocalDate, val income: Long, val deposits: Int, val spending: Long, val cash: Long, val fees: Long,
        val lastWeekSpending: Long, val top: List<Pair<String, Long>>, val biggest: Record?, val goals: List<GoalLine>, val tips: List<Insight>,
    ) { val net get() = income - spending }

    fun build(week: LocalDate, records: List<Record>, goals: List<Goal>, balances: Map<String, Long>, goalSnapshot: Map<String, Double>): Data {
        fun inWeek(start: LocalDate, r: Record) = localDate(r.date).let { !it.isBefore(start) && it.isBefore(start.plusWeeks(1)) }
        val now = records.filter { inWeek(week, it) }
        val before = records.filter { inWeek(week.minusWeeks(1), it) }
        val s = summary(now)
        val spend = now.filter { it.kind == "EXPENSE" }
        val top = spend.groupBy(Insights::bucket).mapValues { e -> e.value.sumOf { it.amount } }.entries.sortedByDescending { it.value }.take(3).map { it.key to it.value }
        val goalLines = goals.filter { it.status != "completed" }.take(4).map { g ->
            val saved = goalSaved(g, balances)
            GoalLine(g.title, goalProgress(g, balances), saved, g.targetBudget, goalSnapshot[g.id]?.let { saved - it }?.takeIf { g.isSavings })
        }
        return Data(week, s.income, now.count { it.kind == "INCOME" }, s.spending, spend.filter { it.category == "Cash withdrawal" }.sumOf { it.amount },
            s.fees, summary(before).spending, top, spend.maxByOrNull { it.amount + it.fee + it.vat }, goalLines, Insights.of(now, before, 7, 7))
    }

    // ---- state kept on the phone ----
    private fun prefs(c: Context) = c.getSharedPreferences("recap", Context.MODE_PRIVATE)
    fun readWeek(c: Context) = prefs(c).getString("readWeek", null)?.let(LocalDate::parse)
    fun readAt(c: Context) = prefs(c).getLong("readAt", 0)
    fun markRead(c: Context, week: LocalDate) {
        if (readWeek(c) != week) prefs(c).edit().putString("readWeek", week.toString()).putLong("readAt", System.currentTimeMillis()).apply()
    }
    fun firstUse(c: Context): LocalDate {
        val p = prefs(c); p.getString("firstUse", null)?.let { return LocalDate.parse(it) }
        return LocalDate.now().also { p.edit().putString("firstUse", it.toString()).apply() }
    }
    /** Goal savings at the start of each week, so the recap can say "+ETB 500 this week". */
    fun snapshot(c: Context, week: LocalDate): Map<String, Double> =
        prefs(c).getStringSet("goals_$week", emptySet())!!.mapNotNull { e -> e.split('=').takeIf { it.size == 2 }?.let { it[0] to (it[1].toDoubleOrNull() ?: return@mapNotNull null) } }.toMap()
    fun saveSnapshotIfMissing(c: Context, week: LocalDate, saved: Map<String, Double>) {
        if (saved.isEmpty() || prefs(c).contains("goals_$week")) return
        val old = prefs(c).all.keys.filter { it.startsWith("goals_") && it < "goals_${week.minusWeeks(3)}" }
        prefs(c).edit().apply { old.forEach { remove(it) } }.putStringSet("goals_$week", saved.map { "${it.key}=${it.value}" }.toSet()).apply()
    }

    // ---- Sunday 6 PM notification ----
    private const val CHANNEL = "recap"
    fun schedule(c: Context) {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().with(TemporalAdjusters.nextOrSame(DayOfWeek.SUNDAY)).atTime(READY_HOUR, 0)
        if (!next.isAfter(now)) next = next.plusWeeks(1)
        val at = next.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        val pi = PendingIntent.getBroadcast(c, 7001, Intent(c, RecapReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        c.getSystemService(AlarmManager::class.java).setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }
    fun notify(c: Context) {
        val nm = c.getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Weekly recap", NotificationManager.IMPORTANCE_DEFAULT).apply { description = "Your week in money, every Sunday evening" })
        val open = PendingIntent.getActivity(c, 7002, Intent(c, MainActivity::class.java).putExtra("tab", "Recap").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        val n = NotificationCompat.Builder(c, CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(tr("Your weekly recap is ready")).setContentText(tr("See how your week went and where you can save"))
            .setContentIntent(open).setAutoCancel(true).build()
        runCatching { nm.notify(7003, n) }
    }
}

class RecapReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        Lang.load(context)
        WeeklyRecap.notify(context)
        WeeklyRecap.schedule(context)   // next Sunday
    }
}

private val dayMonth = DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH)
internal fun weekLabel(week: LocalDate): String = "${week.format(dayMonth)} – ${week.plusDays(6).format(dayMonth)}"

/** Card on Home while a recap is available. */
@Composable
internal fun RecapBanner(week: LocalDate, read: Boolean, onOpen: () -> Unit) {
    Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp))
        .background(Brush.linearGradient(listOf(Color(0xFFC5F26B), Color(0xFFB8B4FA))))
        .clickable(onClick = onOpen).padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
        Box(Modifier.size(42.dp).clip(CircleShape).background(Color(0xFF111111)), contentAlignment = Alignment.Center) {
            Icon(Icons.Default.AutoGraph, null, tint = Color(0xFFC5F26B)) }
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(tr("Your weekly recap"), fontWeight = FontWeight.Bold, fontSize = 16.sp, color = Color(0xFF111111))
            Text(weekLabel(week) + " · " + tr(if (read) "Available until tomorrow" else "Tap to see your week"), fontSize = 13.sp, color = Color(0xFF111111).copy(alpha = 0.7f))
        }
        Icon(Icons.Default.ChevronRight, null, tint = Color(0xFF111111))
    }
}

/** The recap itself: money in and out, deposits, cash, fees, goals and ways to save. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun RecapSheet(d: WeeklyRecap.Data, hidden: Boolean, cal: Cal, onClose: () -> Unit) {
    ModalBottomSheet(onDismissRequest = onClose, sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true), containerColor = bg) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp).padding(bottom = 32.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            Text(tr("Your week"), fontSize = 13.sp, color = muted, fontWeight = FontWeight.SemiBold)
            Text(weekLabel(d.weekStart), fontSize = 26.sp, fontWeight = FontWeight.Bold, color = ink)
            if (cal == Cal.ETHIOPIAN) Text(ethText(d.weekStart) + " – " + ethText(d.weekStart.plusDays(6)), fontSize = 13.sp, color = muted)

            // Headline
            val saved = d.net >= 0
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(if (saved) lime else lavender).padding(18.dp)) {
                Text(tr(if (saved) "You kept" else "You spent more than came in"), color = onLime.copy(alpha = 0.75f), fontSize = 14.sp)
                Text(etb(kotlin.math.abs(d.net), hidden), color = onLime, fontSize = 32.sp, fontWeight = FontWeight.Bold)
                if (d.lastWeekSpending > 0) {
                    val change = ((d.spending - d.lastWeekSpending) * 100 / d.lastWeekSpending).toInt()
                    Text(if (change <= 0) tr("Spending down %d%% from last week").format(-change) else tr("Spending up %d%% from last week").format(change),
                        color = onLime, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }

            // Tiles
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RecapTile(Modifier.weight(1f), Icons.Default.SouthWest, tr("Money in"), etb(d.income, hidden), tr("%d deposits").format(d.deposits), mint)
                RecapTile(Modifier.weight(1f), Icons.Default.NorthEast, tr("Money out"), etb(d.spending, hidden), null, peach)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                RecapTile(Modifier.weight(1f), Icons.Default.Payments, tr("Cash withdrawn"), etb(d.cash, hidden), null, sand)
                RecapTile(Modifier.weight(1f), Icons.Default.Percent, tr("Fees & VAT"), etb(d.fees, hidden), null, lilac)
            }

            if (d.top.isNotEmpty()) RecapPanel(tr("Where your money went")) {
                val max = d.top.first().second.coerceAtLeast(1)
                d.top.forEach { (name, amt) ->
                    Row { Text(tr(name), Modifier.weight(1f), color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis); Text(etb(amt, hidden), color = muted, fontSize = 13.sp) }
                    LinearProgressIndicator(progress = { amt.toFloat() / max }, Modifier.fillMaxWidth().height(6.dp).clip(CircleShape), color = lavender, trackColor = raised)
                }
                d.biggest?.let { b -> Text(tr("Biggest payment") + ": " + etb(b.amount, hidden) + (b.counterparty?.substringBefore(" · ")?.let { " · $it" } ?: ""), fontSize = 12.sp, color = muted) }
            }

            if (d.goals.isNotEmpty()) RecapPanel(tr("Goals")) {
                d.goals.forEach { g ->
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(g.title, Modifier.weight(1f), color = ink, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text("${g.percent}%", color = limeText, fontWeight = FontWeight.Bold)
                    }
                    LinearProgressIndicator(progress = { g.percent / 100f }, Modifier.fillMaxWidth().height(8.dp).clip(CircleShape), color = lime, trackColor = raised)
                    val added = g.addedThisWeek
                    if (added != null && added != 0.0) Text((if (added > 0) "+" else "") + etb((added * 100).toLong(), hidden) + " " + tr("this week"),
                        fontSize = 12.sp, color = if (added > 0) green else coral)
                }
            }

            if (d.tips.isNotEmpty()) RecapPanel(tr("How to save next week")) {
                d.tips.take(4).forEach { t ->
                    Row(verticalAlignment = Alignment.Top) {
                        Icon(Icons.Default.Lightbulb, null, tint = limeText, modifier = Modifier.size(18.dp).padding(top = 2.dp))
                        Column(Modifier.padding(start = 10.dp)) {
                            Text(if (hidden) t.title.replace(Regex("ETB [0-9,]+"), "ETB ••••") else t.title, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, color = ink)
                            Text(if (hidden) t.body.replace(Regex("ETB [0-9,]+"), "ETB ••••") else t.body, fontSize = 13.sp, color = muted)
                        }
                    }
                }
            }
            Text(tr("This recap disappears 24 hours after you open it. Next week starts counting on Monday."), fontSize = 12.sp, color = muted)
            Button(onClick = onClose, Modifier.fillMaxWidth().height(50.dp), colors = ButtonDefaults.buttonColors(containerColor = lime, contentColor = onLime)) {
                Text(tr("Done"), fontWeight = FontWeight.Bold) }
        }
    }
}

@Composable private fun RecapTile(modifier: Modifier, icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, sub: String?, tint: Color) {
    Column(modifier.clip(RoundedCornerShape(20.dp)).background(card).padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.size(32.dp).clip(CircleShape).background(tint), contentAlignment = Alignment.Center) { Icon(icon, null, tint = ink, modifier = Modifier.size(16.dp)) }
        Text(label, fontSize = 12.sp, color = muted)
        Text(value, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
        sub?.let { Text(it, fontSize = 11.sp, color = muted) }
    }
}

@Composable private fun RecapPanel(title: String, content: @Composable ColumnScope.() -> Unit) {
    Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(card).padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(title, fontSize = 16.sp, fontWeight = FontWeight.Bold, color = ink)
        content()
    }
}
