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
        post("Countdown notifications are on. We’ll check in again soon.")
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

internal class CustomTimerAlerts(private val context: Context) {
    companion object {
        const val CHANNEL = "seven_days_timer"
        const val ACTION = "com.prankdom.sevendays.CUSTOM_TIMER_ALERT"
        private const val NOTICE_ID = 2719
        private const val MAX_DURATION = 100L * 24 * 60 * 60 * 1000
        private const val DEADLINE = "deadline"
        private const val RARE = "rare"
        private const val DELIVERED = "delivered"
    }

    private val prefs = context.getSharedPreferences("custom_timer_alert", Context.MODE_PRIVATE)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val notifications = context.getSystemService(NotificationManager::class.java)

    fun enabled(): Boolean =
        context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED &&
            notifications.areNotificationsEnabled() &&
            notifications.getNotificationChannel(CHANNEL)?.importance != NotificationManager.IMPORTANCE_NONE

    @Synchronized
    fun sync(phase: String, deadline: Long, rare: Boolean?) {
        cancelAlarm()
        notifications.cancel(NOTICE_ID)
        val now = System.currentTimeMillis()
        if (phase == "running" && rare != null && deadline > now && deadline <= now + MAX_DURATION) {
            prefs.edit().clear()
                .putLong(DEADLINE, deadline)
                .putBoolean(RARE, rare)
                .putBoolean(DELIVERED, false)
                .apply()
            arm(deadline)
        } else {
            prefs.edit().clear().apply()
        }
    }

    // Called on open and after boot: keep a future appointment, or deliver once if it passed.
    @Synchronized
    fun restore() {
        val deadline = prefs.getLong(DEADLINE, 0)
        if (deadline <= 0) return
        if (prefs.getBoolean(DELIVERED, false)) {
            cancelAlarm()
            return
        }
        val now = System.currentTimeMillis()
        if (deadline <= now) deliver() else arm(deadline)
    }

    @Synchronized
    fun permissionGranted() {
        restore()
    }

    @Synchronized
    fun deliver() {
        val deadline = prefs.getLong(DEADLINE, 0)
        if (deadline <= 0) return
        val now = System.currentTimeMillis()
        if (now < deadline) {
            arm(deadline)
            return
        }
        cancelAlarm()
        if (prefs.getBoolean(DELIVERED, false)) return
        if (post(prefs.getBoolean(RARE, false))) {
            prefs.edit().putBoolean(DELIVERED, true).apply()
        } else {
            prefs.edit().clear().apply()
        }
    }

    @Synchronized
    fun complete(deadline: Long, rare: Boolean): Boolean {
        cancelAlarm()
        val same = deadline > 0 && prefs.getLong(DEADLINE, 0) == deadline
        val delivered = same && prefs.getBoolean(DELIVERED, false)
        prefs.edit().clear().apply()
        if (delivered) return true
        return post(rare)
    }

    private fun alarmIntent(flags: Int): PendingIntent? = PendingIntent.getBroadcast(
        context, NOTICE_ID, Intent(context, BootReceiver::class.java).setAction(ACTION),
        flags or PendingIntent.FLAG_IMMUTABLE
    )

    private fun arm(at: Long) {
        alarmIntent(PendingIntent.FLAG_UPDATE_CURRENT)?.let { pending ->
            try {
                if (alarms.canScheduleExactAlarms()) {
                    alarms.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
                } else {
                    alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
                }
            } catch (_: SecurityException) {
                alarms.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, at, pending)
            }
        }
    }

    private fun cancelAlarm() {
        alarmIntent(PendingIntent.FLAG_NO_CREATE)?.let {
            alarms.cancel(it)
            it.cancel()
        }
    }

    private fun post(rare: Boolean): Boolean {
        if (!enabled()) return false
        notifications.createNotificationChannel(
            NotificationChannel(CHANNEL, "SevenDays timer", NotificationManager.IMPORTANCE_HIGH)
        )
        val open = PendingIntent.getActivity(
            context, NOTICE_ID,
            Intent(context, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        val ending = if (rare) "YOU DIED" else "YOU SURVIVED"
        val text = "$ending — timer complete."
        val alert = Notification.Builder(context, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("SevenDays Timer")
            .setContentText(text)
            .setStyle(Notification.BigTextStyle().bigText(text))
            .setCategory(Notification.CATEGORY_ALARM)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        notifications.notify(NOTICE_ID, alert)
        return true
    }
}
