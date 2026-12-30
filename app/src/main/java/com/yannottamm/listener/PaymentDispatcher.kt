package com.yannottamm.listener

import android.content.Context
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

data class PaymentEvent(
    val eventHash: String,
    val packageName: String,
    val appName: String,
    val title: String,
    val text: String,
    val amount: Long,
    val notificationTimeMs: Long,
    val receivedAtIso: String,
    val isTest: Boolean = false
)

/**
 * Mengirim pembayaran secara instan di thread langsung (ala Tasker) agar tidak tertunda
 * oleh throttling JobScheduler/WorkManager saat Huawei EMUI atau low storage, lalu
 * fallback otomatis ke WorkManager jika jaringan sedang putus atau server mengembalikan 429/5xx.
 */
object PaymentDispatcher {
    private val directExecutor = Executors.newFixedThreadPool(2) { runnable ->
        Thread(runnable, "qristener-direct-dispatch").apply {
            isDaemon = true
        }
    }

    private val timeFmt = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat =
            SimpleDateFormat("HH:mm:ss", Locale.getDefault())
    }

    fun dispatchDirectWithFallback(context: Context, event: PaymentEvent) {
        val appCtx = context.applicationContext
        val apiUrl = Prefs.getApiUrl(appCtx)
        val secret = Prefs.getSecret(appCtx)
        if (apiUrl.isBlank() || secret.isBlank()) {
            log(appCtx, "Rp${event.amount} dilewati: URL/Secret belum diisi")
            return
        }

        val urlCheck = UrlValidator.validateWebhookUrl(apiUrl, BuildConfig.DEBUG)
        if (!urlCheck.valid) {
            log(appCtx, "Rp${event.amount} dilewati: ${urlCheck.error}")
            return
        }

        log(appCtx, "Mengirim langsung Rp${event.amount} (${event.appName})...")

        directExecutor.execute {
            try {
                val res = ApiClient.sendPaymentNotification(
                    baseUrl = urlCheck.normalizedUrl,
                    secret = secret,
                    packageName = event.packageName,
                    appName = event.appName,
                    title = event.title,
                    text = event.text,
                    amount = event.amount,
                    eventHash = event.eventHash,
                    notificationTimeMs = event.notificationTimeMs,
                    receivedAtIso = event.receivedAtIso,
                    isTest = event.isTest,
                    allowCleartext = BuildConfig.DEBUG
                )

                when {
                    res.ok -> {
                        val summary = parseSuccessSummary(res.body, res.statusCode, event.amount)
                        log(appCtx, "Rp${event.amount} (${event.appName}) -> $summary")
                    }
                    ApiClient.isRetryableStatus(res.statusCode) -> {
                        log(appCtx, "Rp${event.amount} -> HTTP ${res.statusCode}, antrekan retry WorkManager...")
                        enqueueRetry(appCtx, event)
                    }
                    res.statusCode == 401 || res.statusCode == 403 -> {
                        log(appCtx, "Rp${event.amount} -> Secret ditolak server (HTTP ${res.statusCode})")
                    }
                    res.statusCode == 400 -> {
                        log(appCtx, "Rp${event.amount} -> Payload ditolak server (HTTP 400)")
                    }
                    else -> {
                        log(appCtx, "Rp${event.amount} -> Gagal permanen (HTTP ${res.statusCode})")
                    }
                }
            } catch (e: IOException) {
                log(appCtx, "Rp${event.amount} -> Gangguan jaringan (${e.message}), antrekan retry WorkManager...")
                enqueueRetry(appCtx, event)
            } catch (e: Exception) {
                log(appCtx, "Rp${event.amount} -> Error kirim: ${e.message}")
            }
        }
    }

    fun enqueueRetry(context: Context, event: PaymentEvent) {
        val input = Data.Builder()
            .putString(PaymentUploadWorker.KEY_EVENT_HASH, event.eventHash)
            .putString(PaymentUploadWorker.KEY_PACKAGE_NAME, event.packageName)
            .putString(PaymentUploadWorker.KEY_APP_NAME, event.appName)
            .putString(PaymentUploadWorker.KEY_TITLE, event.title)
            .putString(PaymentUploadWorker.KEY_TEXT, event.text)
            .putLong(PaymentUploadWorker.KEY_AMOUNT, event.amount)
            .putLong(PaymentUploadWorker.KEY_NOTIFICATION_TIME, event.notificationTimeMs)
            .putString(PaymentUploadWorker.KEY_RECEIVED_AT, event.receivedAtIso)
            .putBoolean(PaymentUploadWorker.KEY_IS_TEST, event.isTest)
            .build()

        val constraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()

        val request = OneTimeWorkRequestBuilder<PaymentUploadWorker>()
            .setInputData(input)
            .setConstraints(constraints)
            .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15L, TimeUnit.SECONDS)
            .build()

        try {
            WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
                "pay_${event.eventHash}",
                ExistingWorkPolicy.KEEP,
                request
            )
        } catch (e: Exception) {
            log(context.applicationContext, "Rp${event.amount} -> Gagal antre WorkManager: ${e.message}")
        }
    }

    fun parseSuccessSummary(body: String, statusCode: Int, amount: Long): String {
        return try {
            val json = JSONObject(body)
            when {
                json.optBoolean("auto_approved", false) -> {
                    val code = json.optString("order_code").ifBlank { "-" }
                    "AUTO-APPROVE $code (Rp$amount)"
                }
                json.optBoolean("duplicate", false) -> "Duplikat diabaikan"
                json.has("reason") -> json.optString("reason").ifBlank { "HTTP $statusCode" }
                else -> "Terkirim (HTTP $statusCode)"
            }
        } catch (_: Exception) {
            "Terkirim (HTTP $statusCode)"
        }
    }

    private fun log(context: Context, message: String) {
        val ts = timeFmt.get()!!.format(Date())
        Prefs.appendLog(context, "[$ts] $message")
    }
}
