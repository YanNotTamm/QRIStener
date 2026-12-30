package com.yannottamm.listener

import android.content.Context
import androidx.work.Worker
import androidx.work.WorkerParameters
import org.json.JSONObject
import java.io.IOException
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class PaymentUploadWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : Worker(appContext, workerParams) {

    override fun doWork(): Result {
        val eventHash = inputData.getString(KEY_EVENT_HASH).orEmpty()
        val packageName = inputData.getString(KEY_PACKAGE_NAME).orEmpty()
        val appName = inputData.getString(KEY_APP_NAME).orEmpty()
        val title = inputData.getString(KEY_TITLE).orEmpty()
        val text = inputData.getString(KEY_TEXT).orEmpty()
        val amount = inputData.getLong(KEY_AMOUNT, 0L)
        val notificationTimeMs = inputData.getLong(KEY_NOTIFICATION_TIME, System.currentTimeMillis())
        val receivedAtIso = inputData.getString(KEY_RECEIVED_AT)
            ?: ApiClient.formatIsoUtc(System.currentTimeMillis())
        val isTest = inputData.getBoolean(KEY_IS_TEST, false)

        if (eventHash.isEmpty() || packageName.isEmpty() || amount <= 0L) {
            log("Payload tidak lengkap, dibatalkan")
            return Result.failure()
        }

        val apiUrl = Prefs.getApiUrl(applicationContext)
        val secret = Prefs.getSecret(applicationContext)
        if (apiUrl.isBlank() || secret.isBlank()) {
            log("Rp$amount dilewati: URL/Secret belum diisi")
            return Result.failure()
        }

        val urlCheck = UrlValidator.validateWebhookUrl(apiUrl, BuildConfig.DEBUG)
        if (!urlCheck.valid) {
            log("Rp$amount dilewati: ${urlCheck.error}")
            return Result.failure()
        }

        return try {
            val res = ApiClient.sendPaymentNotification(
                baseUrl = urlCheck.normalizedUrl,
                secret = secret,
                packageName = packageName,
                appName = appName,
                title = title,
                text = text,
                amount = amount,
                eventHash = eventHash,
                notificationTimeMs = notificationTimeMs,
                receivedAtIso = receivedAtIso,
                isTest = isTest,
                allowCleartext = BuildConfig.DEBUG
            )

            when {
                res.ok -> {
                    val summary = parseSuccessSummary(res.body, res.statusCode, amount)
                    log("Rp$amount ($appName) -> $summary")
                    Result.success()
                }
                ApiClient.isRetryableStatus(res.statusCode) && runAttemptCount < MAX_RETRY_ATTEMPTS -> {
                    log("Rp$amount -> HTTP ${res.statusCode}, retry #${runAttemptCount + 1}")
                    Result.retry()
                }
                res.statusCode == 401 || res.statusCode == 403 -> {
                    log("Rp$amount -> Secret ditolak server (HTTP ${res.statusCode})")
                    Result.failure()
                }
                res.statusCode == 400 -> {
                    log("Rp$amount -> Payload ditolak server (HTTP 400)")
                    Result.failure()
                }
                else -> {
                    log("Rp$amount -> Gagal permanen (HTTP ${res.statusCode})")
                    Result.failure()
                }
            }
        } catch (e: IOException) {
            if (runAttemptCount < MAX_RETRY_ATTEMPTS) {
                log("Rp$amount -> Gangguan jaringan, retry #${runAttemptCount + 1}")
                Result.retry()
            } else {
                log("Rp$amount -> Gagal kirim setelah $MAX_RETRY_ATTEMPTS percobaan: ${e.message}")
                Result.failure()
            }
        } catch (e: Exception) {
            log("Rp$amount -> Error kirim: ${e.message}")
            Result.failure()
        }
    }

    private fun parseSuccessSummary(body: String, statusCode: Int, amount: Long): String {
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

    private fun log(message: String) {
        val ts = timeFmt.get()!!.format(Date())
        Prefs.appendLog(applicationContext, "[$ts] $message")
    }

    companion object {
        const val KEY_EVENT_HASH = "event_hash"
        const val KEY_PACKAGE_NAME = "package_name"
        const val KEY_APP_NAME = "app_name"
        const val KEY_TITLE = "title"
        const val KEY_TEXT = "text"
        const val KEY_AMOUNT = "amount"
        const val KEY_NOTIFICATION_TIME = "notification_time"
        const val KEY_RECEIVED_AT = "received_at"
        const val KEY_IS_TEST = "is_test"
        private const val MAX_RETRY_ATTEMPTS = 8

        private val timeFmt = object : ThreadLocal<SimpleDateFormat>() {
            override fun initialValue(): SimpleDateFormat =
                SimpleDateFormat("HH:mm:ss", Locale.getDefault())
        }
    }
}
