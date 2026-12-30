package com.yannottamm.listener

import android.app.Notification
import android.content.ComponentName
import android.content.pm.PackageManager
import android.os.Build
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class GoBizNotificationListenerService : NotificationListenerService() {

    override fun onListenerConnected() {
        super.onListenerConnected()
        ListenerState.attachService(this)
        ListenerState.setConnected(true)
        appendLog("Service listener terhubung")
    }

    override fun onListenerDisconnected() {
        super.onListenerDisconnected()
        ListenerState.detachService(this)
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
        processNotification(sbn, fromManualScan = false)
    }

    fun scanActiveNotifications(): String {
        val active = try {
            activeNotifications
        } catch (e: Exception) {
            val msg = "Gagal membaca notifikasi aktif: ${e.message}"
            appendLog(msg)
            return msg
        }

        if (active == null || active.isEmpty()) {
            val msg = "Scan aktif: tidak ada notifikasi di status bar."
            appendLog(msg)
            return msg
        }

        val allowed = Prefs.getAllowedPackages(applicationContext)
        val distinctPackages = active.mapNotNull { it?.packageName }.distinct()
        var matchedPkgCount = 0
        var dispatched = 0

        for (sbn in active) {
            if (sbn == null) continue
            if (sbn.packageName in allowed) {
                matchedPkgCount++
                dispatched += processNotification(sbn, fromManualScan = true)
            }
        }

        val pkgsLabel = if (distinctPackages.isEmpty()) "-" else distinctPackages.joinToString(", ")
        val summary = "Scan aktif: ${active.size} notif ($pkgsLabel), cocok whitelist: $matchedPkgCount, diproses: $dispatched"
        appendLog(summary)
        return summary
    }

    private fun processNotification(sbn: StatusBarNotification, fromManualScan: Boolean): Int {
        if (!Prefs.isEnabled(applicationContext)) return 0

        val pkg = sbn.packageName ?: return 0
        val allowed = Prefs.getAllowedPackages(applicationContext)
        if (pkg !in allowed) return 0

        val notification = sbn.notification ?: return 0
        val extras = notification.extras ?: return 0
        val isGroupSummary = (notification.flags and Notification.FLAG_GROUP_SUMMARY) != 0
        val isOngoing = sbn.isOngoing

        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val bigText = extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()?.trim()
        val normalText = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()?.trim()
        val textLines = extras.getCharSequenceArray(Notification.EXTRA_TEXT_LINES)
            ?.mapNotNull { it?.toString()?.trim() }
            ?.filter { it.isNotEmpty() }
            .orEmpty()

        val strictMode = Prefs.isStrictFilterEnabled(applicationContext)
        val extraction = NotificationExtractor.extract(
            title = title,
            bigText = bigText,
            normalText = normalText,
            textLines = textLines,
            isGroupSummary = isGroupSummary,
            isOngoing = isOngoing,
            strictPaymentOnly = strictMode
        )

        if (extraction.payments.isEmpty()) {
            val isSilentSummary = isGroupSummary && textLines.isEmpty()
            if (!isSilentSummary && !isOngoing && (fromManualScan || title.isNotEmpty() || !normalText.isNullOrEmpty() || !bigText.isNullOrEmpty())) {
                appendLog("Diabaikan ($pkg): ${extraction.skipReason ?: "tidak cocok"}")
            }
            return 0
        }

        val apiUrl = Prefs.getApiUrl(applicationContext)
        val secret = Prefs.getSecret(applicationContext)
        if (apiUrl.isBlank() || secret.isBlank()) {
            appendLog("Dilewati ($pkg): URL/Secret belum diisi")
            return 0
        }

        val appName = resolveAppLabel(pkg)
        val postTimeMs = if (sbn.postTime > 0L) sbn.postTime else System.currentTimeMillis()
        var count = 0

        for (payment in extraction.payments) {
            val eventHash = NominalParser.buildEventHash(
                packageName = pkg,
                title = payment.title,
                text = payment.text,
                amount = payment.amount,
                postTimeMs = postTimeMs,
                bucketSeconds = 60L
            )

            if (!Prefs.markHashSeenIfNew(applicationContext, eventHash)) {
                if (fromManualScan) {
                    appendLog("Duplikat lokal diabaikan (Rp${payment.amount}, $appName)")
                } else {
                    appendLog("Duplikat lokal diabaikan (Rp${payment.amount})")
                }
                continue
            }

            val event = PaymentEvent(
                eventHash = eventHash,
                packageName = pkg,
                appName = appName,
                title = payment.title,
                text = payment.text,
                amount = payment.amount,
                notificationTimeMs = postTimeMs,
                receivedAtIso = ApiClient.formatIsoUtc(System.currentTimeMillis()),
                isTest = false
            )
            PaymentDispatcher.dispatchDirectWithFallback(applicationContext, event)
            count++
        }

        return count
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
