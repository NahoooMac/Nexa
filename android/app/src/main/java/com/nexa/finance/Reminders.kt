package com.nexa.finance

import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import org.json.JSONArray
import org.json.JSONObject
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

/**
 * Phone notifications for reminders (synced from Nexa web or added here). Upcoming reminders are kept
 * in local storage so they still fire after a restart and without opening the app.
 */
object ReminderAlarms {
    private const val PREFS = "reminder_alarms"
    const val CHANNEL = "reminders"
    private const val DEFAULT_TIME = "09:00"

    fun dueAt(dueDate: String, dueTime: String?): Long? = runCatching {
        val t = LocalTime.parse((dueTime ?: DEFAULT_TIME).take(5))
        LocalDate.parse(dueDate.take(10)).atTime(t).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
    }.getOrNull()

    /** Replaces all scheduled alarms with the given active reminders. */
    fun sync(context: Context, reminders: List<Reminder>) {
        val items = JSONArray()
        reminders.filter { !it.dismissed }.forEach { r ->
            val at = dueAt(r.dueDate, r.dueTime) ?: return@forEach
            items.put(JSONObject().put("id", r.id).put("title", r.title).put("body", r.description).put("at", at).put("repeat", r.repeat))
        }
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        JSONArray(prefs.getString("items", "[]")).let { old -> for (i in 0 until old.length()) cancel(context, old.getJSONObject(i).getString("id")) }
        prefs.edit().putString("items", items.toString()).apply()
        reschedule(context)
    }

    /** Schedules everything saved locally (also used after reboot). */
    fun reschedule(context: Context) {
        val items = JSONArray(context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("items", "[]"))
        val now = System.currentTimeMillis()
        for (i in 0 until items.length()) {
            val o = items.getJSONObject(i)
            var at = o.getLong("at")
            val step = when (o.optString("repeat")) { "daily" -> 86_400_000L; "weekly" -> 7 * 86_400_000L; else -> 0L }
            if (at <= now) {
                if (step == 0L) { if (at < now - 60_000) continue }
                else while (at <= now) at += step
            }
            schedule(context, o.getString("id"), o.optString("title"), o.optString("body"), at, o.optString("repeat"))
        }
    }

    private fun pending(context: Context, id: String, extras: Intent.() -> Unit = {}): PendingIntent =
        PendingIntent.getBroadcast(context, id.hashCode(), Intent(context, ReminderReceiver::class.java).setAction("com.nexa.finance.REMIND.$id").apply(extras),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    private fun schedule(context: Context, id: String, title: String, body: String, at: Long, repeat: String) {
        val am = context.getSystemService(AlarmManager::class.java)
        val pi = pending(context, id) { putExtra("id", id); putExtra("title", title); putExtra("body", body); putExtra("repeat", repeat) }
        if (Build.VERSION.SDK_INT < 31 || am.canScheduleExactAlarms()) am.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
        else am.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pi)
    }

    private fun cancel(context: Context, id: String) { context.getSystemService(AlarmManager::class.java).cancel(pending(context, id)) }

    fun channel(context: Context) {
        context.getSystemService(NotificationManager::class.java)
            .createNotificationChannel(NotificationChannel(CHANNEL, "Reminders", NotificationManager.IMPORTANCE_HIGH).apply { description = "Your Nexa reminders" })
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val id = intent.getStringExtra("id") ?: return
        val repeat = intent.getStringExtra("repeat").orEmpty()
        if (intent.getBooleanExtra("done", false)) {
            NotificationManagerCompat.from(context).cancel(id, 7)
            val result = goAsync()
            runCatching { CloudStore.dismissReminder(context, id, repeat) }
            result.finish()
            return
        }
        ReminderAlarms.channel(context)
        val open = PendingIntent.getActivity(context, id.hashCode(), Intent(context, MainActivity::class.java).putExtra("tab", "Reminders")
            .addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val done = PendingIntent.getBroadcast(context, id.hashCode() + 1, Intent(context, ReminderReceiver::class.java).setAction("com.nexa.finance.DONE.$id")
            .putExtra("id", id).putExtra("repeat", repeat).putExtra("done", true), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
        val n = NotificationCompat.Builder(context, ReminderAlarms.CHANNEL).setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(intent.getStringExtra("title").orEmpty().ifBlank { "Reminder" })
            .setContentText(intent.getStringExtra("body").orEmpty().ifBlank { "Tap to open Nexa" })
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).setContentIntent(open)
            .addAction(0, "Done", done).build()
        runCatching { NotificationManagerCompat.from(context).notify(id, 7, n) }
        // Repeating reminders: queue the next one even if the app isn't opened.
        if (repeat == "daily" || repeat == "weekly") ReminderAlarms.reschedule(context)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) { ReminderAlarms.reschedule(context); WeeklyRecap.schedule(context) }
}
