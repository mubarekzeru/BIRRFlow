package com.example.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.example.CbeMoneyTrackerApp
import com.example.calendar.EthiopianCalendar
import com.example.data.db.RentalStatus

/**
 * Lightweight periodic offline worker that inspects tenant rental records
 * for the current/previous Ethiopian months and flags overdue rent safely.
 */
class RentReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? CbeMoneyTrackerApp ?: return Result.success()
        val prefs = app.repository.getPreferencesOnce()
        if (!prefs.notificationsEnabled) return Result.success()

        val tenants = app.repository.getAllTenantsOnce().filter { it.isActive }
        if (tenants.isEmpty()) return Result.success()

        val payments = app.repository.getAllRentalPaymentsOnce()
        val todayEth = EthiopianCalendar.todayEthiopic()

        var overdueCount = 0
        var outstandingTotal = 0.0

        for (tenant in tenants) {
            val currentMonthPayment = payments.firstOrNull {
                it.tenantId == tenant.id &&
                    it.ethiopianYear == todayEth.year &&
                    it.ethiopianMonth == todayEth.month
            }
            val expected = currentMonthPayment?.expectedAmount ?: tenant.expectedMonthlyRent
            val paid = currentMonthPayment?.paidAmount ?: 0.0
            val owed = (expected - paid).coerceAtLeast(0.0)
            if (owed > 0.0 && (todayEth.day >= 10 || currentMonthPayment?.status == RentalStatus.OVERDUE)) {
                overdueCount++
                outstandingTotal += owed
            }
        }

        if (overdueCount > 0) {
            app.notificationManager.showOverdueRentNotification(overdueCount, outstandingTotal)
        }
        return Result.success()
    }
}
