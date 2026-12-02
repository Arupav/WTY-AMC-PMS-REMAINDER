package com.example.pmsreminder.worker

import android.content.Context
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import java.time.Duration
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

object ReminderScheduler {
    private const val UNIQUE_WORK_NAME = "daily_pms_7day_check"

    fun scheduleDailyAt9AM(context: Context) {
        val now = LocalDateTime.now()
        var nextRun = now.with(LocalTime.of(9, 0))
        if (!nextRun.isAfter(now)) {
            nextRun = nextRun.plusDays(1)
        }
        val initialDelayMinutes = Duration.between(now, nextRun).toMinutes()

        val periodicWork = PeriodicWorkRequestBuilder<PmsReminderWorker>(24, TimeUnit.HOURS)
            .setInitialDelay(initialDelayMinutes, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            UNIQUE_WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            periodicWork
        )
    }

    fun runImmediateCheck(context: Context) {
        val immediateWork = OneTimeWorkRequestBuilder<PmsReminderWorker>().build()
        WorkManager.getInstance(context).enqueue(immediateWork)
    }
}
