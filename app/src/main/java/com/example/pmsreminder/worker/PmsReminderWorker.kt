package com.example.pmsreminder.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.pmsreminder.MainActivity
import com.example.pmsreminder.data.PmsStorage
import java.time.LocalDate

class PmsReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val today = LocalDate.now()
        val dueInSevenDays = PmsStorage.getByReminderDate(applicationContext, today.toString())
        if (dueInSevenDays.isEmpty()) return Result.success()

        val sharePayload = dueInSevenDays.mapIndexed { index, item -> "${index + 1}. ${item.formattedForWhatsApp()}" }.joinToString("\n")
        showNotification(dueInSevenDays.size, sharePayload)
        return Result.success()
    }

    private fun showNotification(count: Int, sharePayload: String) {
        val channelId = "pms_7day_reminders"
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

        val channel = NotificationChannel(
            channelId,
            "PMS 7-Day Reminders",
            NotificationManager.IMPORTANCE_HIGH
        ).apply {
            description = "Notifies 7 days prior to scheduled AMC PMS dates"
        }
        manager.createNotificationChannel(channel)

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val openIntent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_REMINDER_TEXT, sharePayload)
        }

        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            1001,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(applicationContext, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("$count PMS Due in 7 Days")
            .setContentText("Tap to view and share on WhatsApp")
            .setStyle(NotificationCompat.BigTextStyle().bigText(sharePayload))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()

        NotificationManagerCompat.from(applicationContext).notify(2001, notification)
    }

    companion object {
        const val EXTRA_REMINDER_TEXT = "extra_reminder_text"
    }
}
