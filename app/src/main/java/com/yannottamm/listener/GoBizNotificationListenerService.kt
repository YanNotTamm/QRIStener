package com.yannottamm.listener

import android.app.Notification
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class GoBizNotificationListenerService : NotificationListenerService() {

    private val executor = Executors.newSingleThreadExecutor()
    private val timeFmt = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        if (sbn == null) return
        if (!Prefs.isEnabled(applicationContext)) return

        val pkg = sbn.packageName ?: return
        val allowed = Prefs.getAllowedPackages(applicationContext)
        if (pkg !in allowed) return

        val extras = sbn.notification?.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()?.trim().orEmpty()
        val text = (
            extras.getCharSequence(Notification.EXTRA_BIG_TEXT)
                ?: extras.getCharSequence(Notification.EXTRA_TEXT)
            )?.toString()?.trim().orEmpty()

        if (title.isEmpty() && text.isEmpty()) return

        val combined = "$title $text"
        val amount = NominalParser.parseRupiah(combined)
        val eventHash = NominalParser.sha256Hex("$pkg|${sbn.postTime}|$title|$text|${amount ?: 0}")

        val apiUrl = Prefs.getApiUrl(applicationContext)
        val secret = Prefs.getSecret(applicationContext)
        if (apiUrl.isBlank() || secret.isBlank()) {
            Prefs.appendLog(applicationContext, "[${timeFmt.format(Date())}] Dilewati: URL/Secret belum diisi")
            return
        }

        executor.execute {
            try {
                val res = ApiClient.sendPaymentNotification(
                    baseUrl = apiUrl,
                    secret = secret,
                    packageName = pkg,
                    title = title,
                    text = text,
                    amount = amount,
                    eventHash = eventHash
                )
                val summary = try {
                    val json = JSONObject(res.body)
                    when {
                        json.optBoolean("auto_approved", false) ->
                            "AUTO-APPROVE ${json.optString("order_code")} (Rp${amount ?: 0})"
                        json.optBoolean("duplicate", false) ->
                            "Duplikat diabaikan"
                        else ->
                            json.optString("reason", "HTTP ${res.statusCode}")
                    }
                } catch (_: Exception) {
                    "HTTP ${res.statusCode}"
                }
                Prefs.appendLog(
                    applicationContext,
                    "[${timeFmt.format(Date())}] Rp${amount ?: 0} -> $summary"
                )
            } catch (e: Exception) {
                Prefs.appendLog(
                    applicationContext,
                    "[${timeFmt.format(Date())}] Gagal kirim: ${e.message}"
                )
            }
        }
    }
}
