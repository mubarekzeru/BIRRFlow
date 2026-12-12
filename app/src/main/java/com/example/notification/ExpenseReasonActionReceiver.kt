package com.example.notification

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.RemoteInput
import com.example.CbeMoneyTrackerApp
import com.example.data.db.DefaultFinanceCatalog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * Handles inline notification actions (Confirm Suggestion & Quick Reply)
 * to save expense reasons directly into Room and Smart Reason Memory.
 */
class ExpenseReasonActionReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val txId = intent.getLongExtra(ExpenseNotificationManager.EXTRA_TX_ID, -1L)
        if (txId <= 0L) return

        val notificationId = intent.getIntExtra(
            ExpenseNotificationManager.EXTRA_NOTIFICATION_ID,
            ExpenseNotificationManager.notificationIdFor(txId)
        )

        val app = context.applicationContext as? CbeMoneyTrackerApp ?: return
        val pendingResult = goAsync()

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    ExpenseNotificationManager.ACTION_CONFIRM_REASON -> {
                        val catId = intent.getLongExtra(ExpenseNotificationManager.EXTRA_CATEGORY_ID, -1L)
                            .takeIf { it > 0L }
                        val subId = intent.getLongExtra(ExpenseNotificationManager.EXTRA_SUBCATEGORY_ID, -1L)
                            .takeIf { it > 0L }
                        val reasonText = intent.getStringExtra(ExpenseNotificationManager.EXTRA_REASON_TEXT).orEmpty()
                        if (catId != null || reasonText.isNotBlank()) {
                            app.repository.confirmTransactionReason(
                                transactionId = txId,
                                categoryId = catId,
                                subcategoryId = subId,
                                reasonText = reasonText
                            )
                            NotificationManagerCompat.from(context).cancel(notificationId)
                        }
                    }

                    ExpenseNotificationManager.ACTION_QUICK_REPLY -> {
                        val replyText = RemoteInput.getResultsFromIntent(intent)
                            ?.getCharSequence(ExpenseNotificationManager.KEY_QUICK_REASON_REPLY)
                            ?.toString()
                            ?.trim()
                            .orEmpty()

                        if (replyText.isNotEmpty()) {
                            val tx = app.repository.getTransactionById(txId)
                            if (tx != null) {
                                if (tx.type == com.example.data.db.TransactionType.INCOME) {
                                    val incomeCategories = app.repository.getAllIncomeCategoriesOnce()
                                    val matchedIncome = incomeCategories.firstOrNull {
                                        it.name.equals(replyText, ignoreCase = true)
                                    }
                                    app.repository.confirmTransactionReason(
                                        transactionId = txId,
                                        categoryId = matchedIncome?.id,
                                        subcategoryId = null,
                                        reasonText = replyText
                                    )
                                } else {
                                    val normalized = DefaultFinanceCatalog.normalizeExpenseCategoryName(replyText)
                                    val categories = app.repository.getAllExpenseCategoriesOnce()
                                    val subcategories = app.repository.getAllExpenseSubcategoriesOnce()

                                    val matchedCategory = categories.firstOrNull {
                                        it.name.equals(normalized, ignoreCase = true)
                                    }
                                    val matchedSub = if (matchedCategory == null) {
                                        subcategories.firstOrNull { it.name.equals(replyText, ignoreCase = true) }
                                    } else null

                                    app.repository.confirmTransactionReason(
                                        transactionId = txId,
                                        categoryId = matchedCategory?.id ?: matchedSub?.categoryId,
                                        subcategoryId = matchedSub?.id,
                                        reasonText = replyText
                                    )
                                }
                                NotificationManagerCompat.from(context).cancel(notificationId)
                            }
                        }
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
