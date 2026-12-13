package com.vchess.app.daily

import android.Manifest
import android.app.AlarmManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import com.vchess.app.R
import com.vchess.app.data.Daily
import java.util.Calendar

/** Daily reminder: one inexact alarm a day; the notification is skipped if you already played today. */
object Reminders {
    private const val CHANNEL = "daily"

    fun schedule(context: Context) {
        val am = context.getSystemService(AlarmManager::class.java) ?: return
        val pi = alarmIntent(context)
        am.cancel(pi)
        if (!Daily.reminder) return
        val cal = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, Daily.reminderHour); set(Calendar.MINUTE, 0); set(Calendar.SECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) add(Calendar.DAY_OF_YEAR, 1)
        }
        am.setInexactRepeating(AlarmManager.RTC_WAKEUP, cal.timeInMillis, AlarmManager.INTERVAL_DAY, pi)
    }

    private fun alarmIntent(context: Context) = PendingIntent.getBroadcast(context, 11,
        Intent(context, ReminderReceiver::class.java), PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)

    fun canNotify(context: Context) = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    fun notifyNow(context: Context) {
        if (!canNotify(context)) return
        val nm = context.getSystemService(NotificationManager::class.java) ?: return
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Daily puzzle", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "A daily reminder to solve the puzzle of the day"
        })
        val streak = Daily.currentStreak
        val n = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_stat_vchess)
            .setContentTitle("Your daily puzzle is ready ♞")
            .setContentText(if (streak > 0) "Keep your $streak-day streak alive." else "Solve today's puzzle to start a streak.")
            .setContentIntent(DailyWidget.openIntent(context, 12))
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify(21, n) }
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED, Intent.ACTION_MY_PACKAGE_REPLACED -> Reminders.schedule(context)
            else -> {
                DailyWidget.refresh(context)   // a new day: new puzzle on the widget
                if (Daily.reminder && !Daily.activeToday) Reminders.notifyNow(context)
            }
        }
    }
}
