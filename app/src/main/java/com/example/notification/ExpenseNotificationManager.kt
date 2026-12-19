package com.example.notification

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
import androidx.core.app.RemoteInput
import androidx.core.content.ContextCompat
import com.example.MainActivity
import com.example.R
import com.example.data.db.ExpenseCategoryEntity
import com.example.data.db.IncomeCategoryEntity
import com.example.data.db.TransactionEntity
import com.example.data.db.TransactionSubtype
import com.example.data.repository.SuggestedReason
import com.example.domain.TransactionReasonSuggestion
import java.text.NumberFormat
import java.util.Locale

class ExpenseNotificationManager(private val context: Context) {

    fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

            val expenseChannel = NotificationChannel(
                CHANNEL_EXPENSE_REASON,
                context.getString(R.string.channel_expense_reason_name),
                NotificationManager.IMPORTANCE_HIGH
            ).apply {
                description = context.getString(R.string.channel_expense_reason_desc)
                enableVibration(true)
            }

            val rentChannel = NotificationChannel(
                CHANNEL_RENT_ALERTS,
                context.getString(R.string.channel_rent_alerts_name),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = context.getString(R.string.channel_rent_alerts_desc)
            }

            manager.createNotificationChannel(expenseChannel)
            manager.createNotificationChannel(rentChannel)
        }
    }

    fun hasNotificationPermission(): Boolean {
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
        } else {
            true
        }
    }

    /**
     * Shows an interactive Smart Expense Reason notification for an outgoing CBE transfer.
     * Dismissing this notification never removes the transaction; it remains PENDING_REASON in Room.
     */
    fun showOutgoingExpenseNotification(
        transaction: TransactionEntity,
        topSuggestion: SuggestedReason?,
        defaultCategories: List<ExpenseCategoryEntity>
    ) {
        if (!hasNotificationPermission()) return
        createNotificationChannels()

        val displayTotal = if (transaction.totalAmount > 0.0) transaction.totalAmount else transaction.amount
        val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        val amountFormatted = formatter.format(displayTotal)

        val notificationId = notificationIdFor(transaction.id)

        // Tap / "Change Reason" opens detailed reason selection screen inside MainActivity
        val openReasonIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_PENDING_TX_ID, transaction.id)
        }
        val openReasonPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openReasonIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val totalFees = transaction.serviceCharge + transaction.vatAmount + transaction.disasterRecoveryCharge
        val hasRecipient = transaction.counterpartyName.isNotBlank()
        val isDebitWithoutRecipient = !hasRecipient && transaction.transactionSubtype == TransactionSubtype.DEBIT
        val displayLabel = transaction.displayCounterpartyName
        val bankLabel = transaction.bankName.ifBlank { "Bank" }
        val currency = transaction.currency.ifBlank { "ETB" }

        val title = if (isDebitWithoutRecipient) {
            "$bankLabel Debit: $amountFormatted $currency"
        } else {
            "$bankLabel Outgoing: $amountFormatted $currency"
        }
        val bodyText = buildString {
            if (hasRecipient) {
                append("To: ${transaction.counterpartyName}")
            } else {
                append(displayLabel)
            }
            if (totalFees > 0.0) {
                append(" (Total: $amountFormatted $currency incl. ${formatter.format(totalFees)} $currency fees)")
            }
            if (topSuggestion != null) {
                append("\nSuggested reason: ${topSuggestion.categoryName}")
                if (topSuggestion.subcategoryName.isNotBlank()) {
                    append(" (${topSuggestion.subcategoryName})")
                }
            } else {
                append("\nTap to select an expense category and reason")
            }
        }

        val contentSummary = when {
            topSuggestion != null -> "$displayLabel • Suggested: ${topSuggestion.categoryName}"
            hasRecipient -> "To ${transaction.counterpartyName} — Tap to choose reason"
            else -> "$displayLabel — Tap to choose category & reason"
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_EXPENSE_REASON)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(contentSummary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(openReasonPendingIntent)
            .setAutoCancel(true)

        // Action 1: Confirm Suggested Reason (or confirm top default category if no history yet)
        if (topSuggestion != null) {
            val confirmIntent = Intent(context, ExpenseReasonActionReceiver::class.java).apply {
                action = ACTION_CONFIRM_REASON
                putExtra(EXTRA_TX_ID, transaction.id)
                putExtra(EXTRA_CATEGORY_ID, topSuggestion.categoryId)
                putExtra(EXTRA_SUBCATEGORY_ID, topSuggestion.subcategoryId ?: -1L)
                putExtra(EXTRA_REASON_TEXT, topSuggestion.reasonText.ifBlank { topSuggestion.categoryName })
                putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            }
            val confirmPi = PendingIntent.getBroadcast(
                context,
                notificationId + 1,
                confirmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Confirm: ${topSuggestion.categoryName}", confirmPi)
        } else {
            val foodCat = defaultCategories.firstOrNull()
            if (foodCat != null) {
                val quickCatIntent = Intent(context, ExpenseReasonActionReceiver::class.java).apply {
                    action = ACTION_CONFIRM_REASON
                    putExtra(EXTRA_TX_ID, transaction.id)
                    putExtra(EXTRA_CATEGORY_ID, foodCat.id)
                    putExtra(EXTRA_SUBCATEGORY_ID, -1L)
                    putExtra(EXTRA_REASON_TEXT, foodCat.name)
                    putExtra(EXTRA_NOTIFICATION_ID, notificationId)
                }
                val quickPi = PendingIntent.getBroadcast(
                    context,
                    notificationId + 1,
                    quickCatIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(0, foodCat.name, quickPi)
            }
        }

        // Action 2: Quick inline RemoteInput reason reply
        val remoteInput = RemoteInput.Builder(KEY_QUICK_REASON_REPLY)
            .setLabel("Type reason or category (e.g. የምግብ)")
            .setChoices(defaultCategories.take(6).map { it.name }.toTypedArray())
            .build()

        val replyIntent = Intent(context, ExpenseReasonActionReceiver::class.java).apply {
            action = ACTION_QUICK_REPLY
            putExtra(EXTRA_TX_ID, transaction.id)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        val replyFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val replyPi = PendingIntent.getBroadcast(
            context,
            notificationId + 2,
            replyIntent,
            replyFlags
        )
        val replyAction = NotificationCompat.Action.Builder(0, "Quick Reason", replyPi)
            .addRemoteInput(remoteInput)
            .build()
        builder.addAction(replyAction)

        // Action 3: Change Reason (opens full category/subcategory picker screen)
        builder.addAction(0, "Change Reason", openReasonPendingIntent)

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked mid-flight; pending transaction remains safely stored in Room
        }
    }

    /**
     * Shows an interactive Incoming Transaction Reason notification clearly distinguished from
     * outgoing expenses ("Incoming: +amount", "From: sender"). Never saves an unconfirmed suggestion.
     */
    fun showIncomingTransactionNotification(
        transaction: TransactionEntity,
        topSuggestion: TransactionReasonSuggestion?,
        defaultIncomeCategories: List<IncomeCategoryEntity>
    ) {
        if (!hasNotificationPermission()) return
        createNotificationChannels()

        val formatter = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }
        val amountFormatted = formatter.format(transaction.amount)
        val notificationId = notificationIdFor(transaction.id)

        val openReasonIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_PENDING_TX_ID, transaction.id)
        }
        val openReasonPendingIntent = PendingIntent.getActivity(
            context,
            notificationId,
            openReasonIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val hasSender = transaction.counterpartyName.isNotBlank()
        val displayLabel = transaction.displayCounterpartyName
        val bankLabel = transaction.bankName.ifBlank { "Bank" }
        val currency = transaction.currency.ifBlank { "ETB" }

        val title = "$bankLabel Incoming: +$amountFormatted $currency"
        val bodyText = buildString {
            if (hasSender) {
                append("From: ${transaction.counterpartyName}")
            } else {
                append(displayLabel)
            }
            if (topSuggestion != null) {
                append("\nSuggested category: ${topSuggestion.categoryName} (${topSuggestion.badgeLabel})")
            } else {
                append("\nTap to select an income category or enter a custom reason")
            }
        }
        val contentSummary = when {
            topSuggestion != null -> "From $displayLabel • Suggested: ${topSuggestion.categoryName}"
            hasSender -> "From ${transaction.counterpartyName} — Tap to categorize income"
            else -> "$displayLabel — Tap to categorize income"
        }

        val builder = NotificationCompat.Builder(context, CHANNEL_EXPENSE_REASON)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle(title)
            .setContentText(contentSummary)
            .setStyle(NotificationCompat.BigTextStyle().bigText(bodyText))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_MESSAGE)
            .setContentIntent(openReasonPendingIntent)
            .setAutoCancel(true)

        if (topSuggestion != null) {
            val confirmIntent = Intent(context, ExpenseReasonActionReceiver::class.java).apply {
                action = ACTION_CONFIRM_REASON
                putExtra(EXTRA_TX_ID, transaction.id)
                putExtra(EXTRA_CATEGORY_ID, topSuggestion.categoryId)
                putExtra(EXTRA_SUBCATEGORY_ID, -1L)
                putExtra(EXTRA_REASON_TEXT, topSuggestion.suggestedReasonText.ifBlank { topSuggestion.categoryName })
                putExtra(EXTRA_NOTIFICATION_ID, notificationId)
            }
            val confirmPi = PendingIntent.getBroadcast(
                context,
                notificationId + 1,
                confirmIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            builder.addAction(0, "Confirm: ${topSuggestion.categoryName}", confirmPi)
        } else {
            val firstIncomeCat = defaultIncomeCategories.firstOrNull()
            if (firstIncomeCat != null) {
                val quickCatIntent = Intent(context, ExpenseReasonActionReceiver::class.java).apply {
                    action = ACTION_CONFIRM_REASON
                    putExtra(EXTRA_TX_ID, transaction.id)
                    putExtra(EXTRA_CATEGORY_ID, firstIncomeCat.id)
                    putExtra(EXTRA_SUBCATEGORY_ID, -1L)
                    putExtra(EXTRA_REASON_TEXT, firstIncomeCat.name)
                    putExtra(EXTRA_NOTIFICATION_ID, notificationId)
                }
                val quickPi = PendingIntent.getBroadcast(
                    context,
                    notificationId + 1,
                    quickCatIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(0, firstIncomeCat.name, quickPi)
            }
        }

        val remoteInput = RemoteInput.Builder(KEY_QUICK_REASON_REPLY)
            .setLabel("Type income reason or category")
            .setChoices(defaultIncomeCategories.take(6).map { it.name }.toTypedArray())
            .build()

        val replyIntent = Intent(context, ExpenseReasonActionReceiver::class.java).apply {
            action = ACTION_QUICK_REPLY
            putExtra(EXTRA_TX_ID, transaction.id)
            putExtra(EXTRA_NOTIFICATION_ID, notificationId)
        }
        val replyFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_MUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val replyPi = PendingIntent.getBroadcast(
            context,
            notificationId + 2,
            replyIntent,
            replyFlags
        )
        val replyAction = NotificationCompat.Action.Builder(0, "Quick Reason", replyPi)
            .addRemoteInput(remoteInput)
            .build()
        builder.addAction(replyAction)
        builder.addAction(0, "Select Reason", openReasonPendingIntent)

        try {
            NotificationManagerCompat.from(context).notify(notificationId, builder.build())
        } catch (_: SecurityException) {
            // Permission revoked mid-flight; pending transaction remains safely stored in Room
        }
    }

    /**
     * Single calm summary notification for multiple pending historical/uncategorized transactions
     * so BirrFlow never floods the notification shade.
     */
    fun showPendingQueueSummaryNotification(
        pendingCount: Int,
        outgoingCount: Int,
        incomingCount: Int
    ) {
        if (!hasNotificationPermission() || pendingCount <= 0) return
        createNotificationChannels()

        val openQueueIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, "pending_reasons")
        }
        val pi = PendingIntent.getActivity(
            context,
            PENDING_QUEUE_SUMMARY_ID,
            openQueueIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val detail = buildString {
            append("$pendingCount transaction(s) waiting for a reason")
            val parts = mutableListOf<String>()
            if (outgoingCount > 0) parts.add("$outgoingCount outgoing")
            if (incomingCount > 0) parts.add("$incomingCount incoming")
            if (parts.isNotEmpty()) append(" (${parts.joinToString(", ")})")
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_RENT_ALERTS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("BirrFlow • Categorize Pending Transactions")
            .setContentText(detail)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(PENDING_QUEUE_SUMMARY_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    fun showOverdueRentNotification(overdueCount: Int, totalOutstandingEtb: Double) {
        if (!hasNotificationPermission() || overdueCount <= 0) return
        createNotificationChannels()

        val formatted = NumberFormat.getNumberInstance(Locale.US).apply {
            minimumFractionDigits = 2
            maximumFractionDigits = 2
        }.format(totalOutstandingEtb)

        val openIntent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_OPEN_TAB, "rentals")
        }
        val pi = PendingIntent.getActivity(
            context,
            RENT_NOTIFICATION_ID,
            openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val notification = NotificationCompat.Builder(context, CHANNEL_RENT_ALERTS)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Rental Payment Reminder")
            .setContentText("$overdueCount overdue/unpaid rent record(s) • $formatted ETB outstanding")
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pi)
            .setAutoCancel(true)
            .build()

        try {
            NotificationManagerCompat.from(context).notify(RENT_NOTIFICATION_ID, notification)
        } catch (_: SecurityException) {
        }
    }

    fun cancelTransactionNotification(transactionId: Long) {
        NotificationManagerCompat.from(context).cancel(notificationIdFor(transactionId))
    }

    fun cancelAllTransactionNotifications() {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as? NotificationManager
        val compat = NotificationManagerCompat.from(context)
        compat.cancel(PENDING_QUEUE_SUMMARY_ID)
        manager?.activeNotifications?.forEach { sbn ->
            if (sbn.id != RENT_NOTIFICATION_ID) {
                compat.cancel(sbn.id)
            }
        }
    }

    companion object {
        const val CHANNEL_EXPENSE_REASON = "cbe_expense_reasons"
        const val CHANNEL_RENT_ALERTS = "cbe_rent_alerts"
        const val ACTION_CONFIRM_REASON = "com.example.action.CONFIRM_REASON"
        const val ACTION_QUICK_REPLY = "com.example.action.QUICK_REPLY"
        const val EXTRA_TX_ID = "extra_tx_id"
        const val EXTRA_PENDING_TX_ID = "extra_pending_tx_id"
        const val EXTRA_OPEN_TAB = "extra_open_tab"
        const val EXTRA_CATEGORY_ID = "extra_category_id"
        const val EXTRA_SUBCATEGORY_ID = "extra_subcategory_id"
        const val EXTRA_REASON_TEXT = "extra_reason_text"
        const val EXTRA_NOTIFICATION_ID = "extra_notification_id"
        const val KEY_QUICK_REASON_REPLY = "key_quick_reason_reply"
        private const val RENT_NOTIFICATION_ID = 90501
        private const val PENDING_QUEUE_SUMMARY_ID = 90502

        fun notificationIdFor(txId: Long): Int = 20000 + (txId % 50000).toInt()
    }
}
