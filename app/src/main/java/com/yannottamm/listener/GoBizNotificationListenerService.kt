package com.yannottamm.listener

import android.app.Notification
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit

class GoBizNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        ListenerState.setConnected(true)
        appendLog("Service listener terhubung")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        ListenerState.setConnected(false)
        appendLog("Service listener terputus, mencoba hubungkan ulang...")
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            try {
                requestRebind(ComponentName(this, GoBizNotificationListenerService::class.java))
            } catch (_: Exception) {
                // Ignore if system refuses rebind while disabled
            }
        }
    }

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (!Prefs.isEnabled(applicationContext)) return

        val pkg = sbn.packageName ?: return
        val allowed = Prefs.getAllowedPackages(applicationContext)
        if (pkg !in allowed) return

        val notification = sbn.notification ?: return
        val extras = notification.extras ?: return
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val isOngoing = sbn.isOngoing

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim() }
            ?.filter { it.isNotEmpty() }
            ?.joinToString(" | ")
            ?.takeIf { it.isNotEmpty() }

        val text = when {
            !bigText.isNullOrEmpty() -> bigText
            !normalText.isNullOrEmpty() -> normalText
            !textLines.isNullOrEmpty() -> textLines
            else -> ""
        }

        val strictMode = Prefs.isStrictFilterEnabled(applicationContext)
        val decision = NotificationFilter.evaluate(
            title = title,
            text = text,
            isGroupSummary = isGroupSummary,
            isOngoing = isOngoing,
            strictPaymentOnly = strictMode
        )

        if (!decision.accepted || decision.amount == null) {
            if (!isGroupSummary && !isOngoing && (title.isNotEmpty() || text.isNotEmpty())) {
                appendLog("Diabaikan ($pkg): ${decision.reason}")
            }
            return
        }

        val amount = decision.amount
        val postTimeMs = if (sbn.postTime > 0L) sbn.postTime else System.currentTimeMillis()
        val eventHash = NominalParser.buildEventHash(
            packageName = pkg,
            title = title,
            text = text,
            amount = amount,
            postTimeMs = postTimeMs,
            bucketSeconds = 60L
        )

        if (!Prefs.markHashSeenIfNew(applicationContext, eventHash)) {
            appendLog("Duplikat lokal diabaikan (Rp$amount)")
            return
        }

        val apiUrl = Prefs.getApiUrl(applicationContext)
        val secret = Prefs.getSecret(applicationContext)
        if (apiUrl.isBlank() || secret.isBlank()) {
            appendLog("Dilewati: URL/Secret belum diisi (Rp$amount)")
            return
        }

        val appName = resolveAppLabel(pkg)
        val receivedAtIso = ApiClient.formatIsoUtc(System.currentTimeMillis())

        val input = Data.Builder()
            .putString(PaymentUploadWorker.KEY_EVENT_HASH, eventHash)
            .putString(PaymentUploadWorker.KEY_PACKAGE_NAME, pkg)
            .putString(PaymentUploadWorker.KEY_APP_NAME, appName)
            .putString(PaymentUploadWorker.KEY_TITLE, title)
            .putString(PaymentUploadWorker.KEY_TEXT, text)
            .putLong(PaymentUploadWorker.KEY_AMOUNT, amount)
            .putLong(PaymentUploadWorker.KEY_NOTIFICATION_TIME, postTimeMs)
            .putString(PaymentUploadWorker.KEY_RECEIVED_AT, receivedAtIso)
            .putBoolean(PaymentUploadWorker.KEY_IS_TEST, false)
            .build()

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<PaymentUploadWorker>()
            .setInputData(input)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
            .build()

        WorkManager.getInstance(applicationContext).enqueueUniqueWork(
            "pay_$eventHash",
            ExistingWorkPolicy.KEEP,
            request
        )
        appendLog("Antre kirim Rp$amount ($appName)")
    }

    private fun resolveAppLabel(pkg: String): String {
        return try {
            val pm = applicationContext.packageManager
            val info = pm.getApplicationInfo(pkg, 0)
            pm.getApplicationLabel(info).toString().ifBlank { pkg }
        } catch (_: PackageManager.NameNotFoundException) {
            pkg
        } catch (_: Exception) {
            pkg
        }
    }

    private fun appendLog(message: String) {
        val ts = timeFmt.get()!!.format(Date())
        Prefs.appendLog(applicationContext, "[$ts] $message")
    }

    companion object {
        private val timeFmt = object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat =
                SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        }
    }
}
