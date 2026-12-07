package com.prankdom.sevendays

import android.Manifest
import android.app.AlarmManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager

internal class CountdownAlerts(private val context: Context) {
    companion object {
        const val CHANNEL = "seven_days_countdown"
        const val ACTION = "com.prankdom.sevendays.COUNTDOWN_ALERT"
        private const val NOTICE_ID = 2718
        private const val DEADLINE = "deadline"
        private const val NEXT = "next"
        private const val LAST = "last"
    }

    private val prefs = context.getSharedPreferences("countdown_alerts", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    fun enabled(): Boolean =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            notifications.areNotificationsEnabled() &&
            notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    fun sync(deadline: Long) {
        val now = System.currentTimeMillis()
        if (deadline <= now || deadline > now + CountdownAlertPlan.WEEK) {
            stop()
            return
        }
        if (deadline == prefs.getLong(DEADLINE, 0)) return
        cancelAlarm()
        prefs.edit().clear().putLong(DEADLINE, deadline).apply()
        restore()
    }

    // Called on open and after boot: keep a future appointment, never replay missed alerts.
    fun restore() {
        val now = System.currentTimeMillis()
        val deadline = prefs.getLong(DEADLINE, 0)
        if (deadline <= now) {
            stop()
            return
        }
        if (!enabled()) {
            cancelAlarm()
            prefs.edit().remove(NEXT).apply()
            return
        }
        val next = prefs.getLong(NEXT, 0)
        if (next > now && next < deadline) arm(next) else schedule(deadline, now)
    }

    fun permissionGranted() {
        val now = System.currentTimeMillis()
        val deadline = prefs.getLong(DEADLINE, 0)
        if (!enabled() || deadline <= now) return
        post("Countdown notifications are on. The clock is still running. Open the app for the gift option.")
        prefs.edit().putLong(LAST, now).apply()
        schedule(deadline, now)
    }

    fun deliver() {
        val now = System.currentTimeMillis()
        val deadline = prefs.getLong(DEADLINE, 0)
        val scheduled = prefs.getLong(NEXT, 0)
        if (deadline <= now) {
            stop()
            return
        }
        if (!enabled()) {
            restore()
            return
        }
        if (scheduled <= 0 || scheduled > now) return
        if (now - scheduled <= CountdownAlertPlan.MAX_DELAY) {
            post(CountdownAlertPlan.message(deadline, now, scheduled))
            prefs.edit().putLong(LAST, now).apply()
        }
        schedule(deadline, now)
    }

    private fun schedule(deadline: Long, now: Long) {
        val after = maxOf(now, prefs.getLong(LAST, 0) + CountdownAlertPlan.MIN_GAP)
        val next = CountdownAlertPlan.nextAfter(deadline, after)
        prefs.edit().putLong(NEXT, next).apply()
        if (next == 0L) cancelAlarm() else arm(next)
    }

    private fun alarmIntent(flags: Int): PendingIntent? = PendingIntent.getBroadcast(
        context, NOTICE_ID, Intent(context, BootReceiver::class.java).setAction(ACTION),
        flags or PendingIntent.FLAG_IMMUTABLE
    )

    private fun arm(at: Long) {
        alarmIntent(PendingIntent.FLAG_UPDATE_CURRENT)?.let {
            alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, it)
        }
    }

    private fun cancelAlarm() {
        alarmIntent(PendingIntent.FLAG_NO_CREATE)?.let {
            alarms.cancel(it)
            it.cancel()
        }
    }

    private fun stop() {
        cancelAlarm()
        prefs.edit().clear().apply()
        notifications.cancel(NOTICE_ID)
    }

    private fun post(text: String) {
        if (!enabled()) return
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "SevenDays countdown", NotificationManager.IMPORTANCE_DEFAULT)
        )
        val open = PendingIntent.getActivity(
            context, NOTICE_ID,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val alert = Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("SevenDays")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        notifications.notify(NOTICE_ID, alert)
    }
}
