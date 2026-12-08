package com.nexa.finance

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.util.SizeF
import android.widget.RemoteViews
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.util.Locale

/** What the home-screen widget shows. Worked out from the same data and rules as the app. */
data class WidgetData(
    val total: Long, val monthIn: Long, val monthOut: Long, val periodLabel: String,
    val latestTitle: String?, val latestAmount: String?, val latestIncoming: Boolean, val latestAccount: String?,
)

fun widgetData(accounts: List<Account>, records: List<Record>, today: LocalDate, cal: Cal, hide: Boolean): WidgetData {
    val balances = balancesOf(accounts, records)
    val total = accounts.filter { it.countInTotal }.sumOf { balances[it.name] ?: 0L }
    val month = Period.Month(0).range(today, cal)
    val s = summary(records.filter { localDate(it.date) in month })
    val latest = records.filter { it.kind != "REVIEW" }.maxByOrNull { it.date }
    val title = latest?.let { r ->
        val who = r.counterparty?.substringBefore(" · ")
        val incoming = r.kind == "INCOME" || r.kind == "LOAN" || (r.kind == "TRANSFER" && r.transferDirection == "IN")
        when {
            r.kind == "TRANSFER" -> "Own transfer"
            r.category == "Cash withdrawal" -> "Cash withdrawal"
            who != null -> (if (incoming) "From " else "To ") + who
            r.category != "Other" && r.category != "People" -> r.category
            incoming -> "Money received"
            else -> "Money sent"
        }
    }
    val incoming = latest != null && (latest.kind == "INCOME" || latest.kind == "LOAN" || (latest.kind == "TRANSFER" && latest.transferDirection == "IN"))
    val time = latest?.let { Instant.ofEpochMilli(it.date).atZone(ZoneId.systemDefault()) }
    val whenText = time?.let {
        if (it.toLocalDate() == today) it.format(DateTimeFormatter.ofPattern("h:mm a", Locale.ENGLISH))
        else it.format(DateTimeFormatter.ofPattern("MMM d", Locale.ENGLISH))
    }
    return WidgetData(
        total = total, monthIn = s.income, monthOut = s.spending,
        // Short month name for the in/out chips: "Dec", or "Tahsas" with the Ethiopian calendar
        periodLabel = if (cal == Cal.ETHIOPIAN) Ethiopic.monthName(Ethiopic.of(today).month)
            else today.month.getDisplayName(java.time.format.TextStyle.SHORT, Locale.ENGLISH),
        latestTitle = title?.let { "$it · $whenText" },
        latestAmount = latest?.let { (if (latest.kind == "TRANSFER") "" else if (incoming) "+" else "−") + etb(it.amount, hide) },
        latestIncoming = incoming, latestAccount = latest?.account,
    )
}

/**
 * Home-screen widget: total balance, this month in/out, latest transaction and a quick "+" to add one.
 * Amounts are masked unless "Show amounts on widget" is on (Settings → Privacy), since anyone can see a home screen.
 */
class NexaWidget : AppWidgetProvider() {
    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        val pending = goAsync()
        scope.launch { try { push(context, ids) } finally { pending.finish() } }
    }
    override fun onAppWidgetOptionsChanged(context: Context, manager: AppWidgetManager, id: Int, options: Bundle) {
        val pending = goAsync()
        scope.launch { try { push(context, intArrayOf(id)) } finally { pending.finish() } }
    }

    companion object {
        private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

        fun showAmounts(c: Context) = c.getSharedPreferences("privacy", Context.MODE_PRIVATE).getBoolean("widgetAmounts", false)
        fun setShowAmounts(c: Context, on: Boolean) {
            c.getSharedPreferences("privacy", Context.MODE_PRIVATE).edit().putBoolean("widgetAmounts", on).apply(); refresh(c)
        }

        /** Call after data changes (new SMS, edits, settings). Cheap when no widget is placed. */
        fun refresh(context: Context) {
            val app = context.applicationContext
            val ids = AppWidgetManager.getInstance(app).getAppWidgetIds(ComponentName(app, NexaWidget::class.java))
            if (ids.isEmpty()) return
            scope.launch { runCatching { push(app, ids) } }
        }

        /** Same as [refresh] but waits until the widget is drawn (for receivers that must finish first). */
        suspend fun refreshNow(context: Context) {
            val app = context.applicationContext
            val ids = AppWidgetManager.getInstance(app).getAppWidgetIds(ComponentName(app, NexaWidget::class.java))
            if (ids.isNotEmpty()) runCatching { push(app, ids) }
        }

        private suspend fun push(context: Context, ids: IntArray) {
            val prefs = context.getSharedPreferences("privacy", Context.MODE_PRIVATE)
            val cal = if (prefs.getString("calendar", "G") == "E") Cal.ETHIOPIAN else Cal.GREGORIAN
            val hide = !showAmounts(context)
            val dao = FinanceDb.get(context).dao()
            val data = widgetData(dao.accountList(), dao.snapshot(), LocalDate.now(), cal, hide)
            val manager = AppWidgetManager.getInstance(context)
            for (id in ids) {
                val views = if (Build.VERSION.SDK_INT >= 31) {
                    // Small: balance. Medium: + money in/out. Large: + latest transaction.
                    RemoteViews(mapOf(SizeF(110f, 40f) to small(context, data, hide), SizeF(220f, 130f) to medium(context, data, hide, false),
                        SizeF(220f, 165f) to medium(context, data, hide, true)))
                } else {
                    val o = manager.getAppWidgetOptions(id)
                    val h = o.getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT, 140)
                    if (h < 125) small(context, data, hide) else medium(context, data, hide, h >= 150)
                }
                manager.updateAppWidget(id, views)
            }
        }

        private fun open(context: Context, tab: String, code: Int): PendingIntent =
            PendingIntent.getActivity(context, code, Intent(context, MainActivity::class.java).putExtra("tab", tab)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

        private fun small(c: Context, d: WidgetData, hide: Boolean) = RemoteViews(c.packageName, R.layout.widget_small).apply {
            setTextViewText(R.id.w_balance, etb(d.total, hide))
            setTextViewText(R.id.w_out, "↑ Out in ${d.periodLabel}  " + etb(d.monthOut, hide))
            setOnClickPendingIntent(R.id.w_root, open(c, "Home", 1))
        }

        private fun medium(c: Context, d: WidgetData, hide: Boolean, showLatest: Boolean) = RemoteViews(c.packageName, R.layout.widget_medium).apply {
            setTextViewText(R.id.w_balance, etb(d.total, hide))
            setTextViewText(R.id.w_in, "↓ ${d.periodLabel}  " + etb(d.monthIn, hide))
            setTextViewText(R.id.w_out, "↑ ${d.periodLabel}  " + etb(d.monthOut, hide))
            setViewVisibility(R.id.w_latest_row, if (showLatest) android.view.View.VISIBLE else android.view.View.GONE)
            setTextViewText(R.id.w_latest, d.latestTitle ?: "No transactions yet")
            setTextViewText(R.id.w_latest_amount, d.latestAmount ?: "")
            setTextColor(R.id.w_latest_amount, if (d.latestIncoming) 0xFF34D399.toInt() else 0xFFFFFFFF.toInt())
            val logo = d.latestAccount?.let { bankLogoKey(it) }?.let { c.resources.getIdentifier("bank_$it", "drawable", c.packageName) } ?: 0
            if (logo != 0) setImageViewResource(R.id.w_logo, logo) else setImageViewResource(R.id.w_logo, R.drawable.ic_notification)
            setOnClickPendingIntent(R.id.w_root, open(c, "Home", 2))
            setOnClickPendingIntent(R.id.w_latest_row, open(c, "Money", 3))
            setOnClickPendingIntent(R.id.w_add, open(c, "add", 4))
        }
    }
}
