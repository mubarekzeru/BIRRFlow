package com.example.sms

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.example.CbeMoneyTrackerApp
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

/**
 * BroadcastReceiver that automatically detects incoming CBE transaction SMS alerts
 * when the user grants RECEIVE_SMS permission and has auto-detection enabled.
 */
class CbeSmsReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return
        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
        if (messages.isNullOrEmpty()) return

        // Group multipart SMS messages by originating address
        val grouped = linkedMapOf<String, Pair<StringBuilder, Long>>()
        for (sms in messages) {
            val sender = sms.displayOriginatingAddress ?: sms.originatingAddress ?: continue
            val body = sms.displayMessageBody ?: sms.messageBody ?: continue
            val ts = sms.timestampMillis.takeIf { it > 0L } ?: System.currentTimeMillis()
            val entry = grouped.getOrPut(sender) { StringBuilder() to ts }
            entry.first.append(body)
        }

        val pendingResult = goAsync()
        val app = context.applicationContext as? CbeMoneyTrackerApp
        if (app == null) {
            pendingResult.finish()
            return
        }

        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            try {
                val prefs = app.repository.getPreferencesOnce()
                if (!prefs.smsAutoDetectEnabled) return@launch

                for ((sender, content) in grouped) {
                    val fullBody = content.first.toString()
                    val ts = content.second
                    if (CbeSmsParser.isLikelyCbeSender(sender) || CbeSmsParser.containsCbeBankIdentifier(fullBody)) {
                        app.smsProcessor.processIncomingSms(
                            sender = sender,
                            body = fullBody,
                            receivedTimestampMillis = ts,
                            requireCbeSender = true,
                            showNotificationForOutgoing = true
                        )
                    }
                }
            } finally {
                pendingResult.finish()
            }
        }
    }
}
