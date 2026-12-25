package com.smartwardrobe.app.data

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
import com.smartwardrobe.app.R
import com.smartwardrobe.app.ui.MainActivity
import java.util.Calendar

/**
 * 每日穿搭提醒：固定每天早上提醒一次，点通知打开今日推荐。
 * 使用非精确重复闹钟，不需要额外闹钟权限；重启后由 BootReceiver 恢复。
 */
object DailyReminder {

    private const val HOUR = 8
    private const val MINUTE = 30
    private const val CHANNEL = "daily_outfit"
    private const val REQUEST_ALARM = 1201
    private const val REQUEST_CONTENT = 1202
    private const val NOTIFY_ID = 1203

    fun setEnabled(context: Context, enabled: Boolean) {
        Prefs(context).dailyReminder = enabled
        if (enabled) {
            ensureChannel(context)
            schedule(context)
        } else {
            context.getSystemService(AlarmManager::class.java)
                ?.cancel(alarmIntent(context))
        }
    }

    fun schedule(context: Context) {
        val manager = context.getSystemService(AlarmManager::class.java) ?: return
        manager.setInexactRepeating(
            AlarmManager.RTC_WAKEUP,
            nextTrigger(),
            AlarmManager.INTERVAL_DAY,
            alarmIntent(context)
        )
    }

    fun notifyNow(context: Context) {
        ensureChannel(context)
        val content = PendingIntent.getActivity(
            context,
            REQUEST_CONTENT,
            Intent(context, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, CHANNEL)
            .setSmallIcon(R.drawable.ic_sparkle)
            .setContentTitle(context.getString(R.string.reminder_title))
            .setContentText(context.getString(R.string.reminder_text))
            .setStyle(
                NotificationCompat.BigTextStyle()
                    .bigText(context.getString(R.string.reminder_text))
            )
            .setAutoCancel(true)
            .setContentIntent(content)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .build()
        runCatching {
            NotificationManagerCompat.from(context).notify(NOTIFY_ID, notification)
        }
    }

    private fun alarmIntent(context: Context): PendingIntent {
        val intent = Intent(context, ReminderReceiver::class.java)
        return PendingIntent.getBroadcast(
            context,
            REQUEST_ALARM,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    private fun nextTrigger(): Long {
        val calendar = Calendar.getInstance().apply {
            set(Calendar.HOUR_OF_DAY, HOUR)
            set(Calendar.MINUTE, MINUTE)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (timeInMillis <= System.currentTimeMillis()) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return calendar.timeInMillis
    }

    private fun ensureChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val manager = context.getSystemService(NotificationManager::class.java) ?: return
        if (manager.getNotificationChannel(CHANNEL) != null) return
        manager.createNotificationChannel(
            NotificationChannel(
                CHANNEL,
                context.getString(R.string.reminder_channel),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.reminder_channel_desc)
            }
        )
    }
}

class ReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (!Prefs(context).dailyReminder) return
        DailyReminder.notifyNow(context)
        // 部分系统会清理重复闹钟，这里补一次
        DailyReminder.schedule(context)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED && Prefs(context).dailyReminder) {
            DailyReminder.schedule(context)
        }
    }
}
