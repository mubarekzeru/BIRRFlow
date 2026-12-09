package com.example

import android.app.Application
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import com.example.data.db.AppDatabase
import com.example.data.repository.FinanceRepository
import com.example.notification.ExpenseNotificationManager
import com.example.sms.CbeSmsProcessor
import com.example.worker.RentReminderWorker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import java.util.concurrent.TimeUnit

class CbeMoneyTrackerApp : Application() {

    lateinit var database: AppDatabase
        private set

    lateinit var repository: FinanceRepository
        private set

    lateinit var notificationManager: ExpenseNotificationManager
        private set

    lateinit var smsProcessor: CbeSmsProcessor
        private set

    private val appScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    override fun onCreate() {
        super.onCreate()
        database = AppDatabase.getInstance(this)
        repository = FinanceRepository(database)
        notificationManager = ExpenseNotificationManager(this)
        smsProcessor = CbeSmsProcessor(this, repository, notificationManager)

        notificationManager.createNotificationChannels()

        appScope.launch {
            repository.ensureDefaultsSeeded()
        }

        schedulePeriodicRentCheck()
    }

    private fun schedulePeriodicRentCheck() {
        try {
            val request = PeriodicWorkRequestBuilder<RentReminderWorker>(24, TimeUnit.HOURS)
                .build()
            WorkManager.getInstance(this).enqueueUniquePeriodicWork(
                "cbe_rent_reminder_daily",
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        } catch (_: Exception) {
            // Safe fallback in Robolectric / test environments without WorkManager init
        }
    }
}
