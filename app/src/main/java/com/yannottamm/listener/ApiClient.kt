package com.yannottamm.listener

import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

data class ApiResponse(
    val statusCode: Int,
    val body: String,
    val ok: Boolean
)

object ApiClient {
    private const val CONNECT_TIMEOUT_MS = 10_000
    private const val READ_TIMEOUT_MS = 15_000

    private val isoUtcFormat = object : ThreadLocal<SimpleDateFormat>() {
        override fun initialValue(): SimpleDateFormat {
            return SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
        }
    }

    fun formatIsoUtc(epochMs: Long): String =
        isoUtcFormat.get()!!.format(Date(epochMs))

    fun isRetryableStatus(statusCode: Int): Boolean =
        statusCode == 429 || statusCode in 500..599

    fun computeHmacSha256Hex(secret: String, data: String): String {
        val mac = Mac.getInstance("HmacSHA256")
        val keySpec = SecretKeySpec(secret.toByteArray(Charsets.UTF_8), "HmacSHA256")
        mac.init(keySpec)
        val raw = mac.doFinal(data.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(raw.size * 2)
        for (b in raw) {
            sb.append(HEX_CHARS[(b.toInt() ushr 4) and 0x0F])
            sb.append(HEX_CHARS[b.toInt() and 0x0F])
        }
        return sb.toString()
    }

    fun buildPaymentPayload(
        eventHash: String,
        packageName: String,
        appName: String,
        title: String,
        text: String,
        amount: Long,
        notificationTimeMs: Long,
        receivedAtIso: String,
        isTest: Boolean = false
    ): JSONObject {
        return JSONObject().apply {
            put("event_hash", eventHash)
            put("package_name", packageName)
            put("app_name", appName)
            put("title", title)
            put("text", text)
            put("amount", amount)
            put("currency", "IDR")
            put("notification_time", notificationTimeMs)
            put("received_at", receivedAtIso)
            put("is_test", isTest)
        }
    }

    fun ping(baseUrl: String, secret: String, allowCleartext: Boolean): ApiResponse {
        val check = UrlValidator.validateWebhookUrl(baseUrl, allowCleartext)
        require(check.valid) { check.error ?: "URL webhook tidak valid." }

        val timestampSec = (System.currentTimeMillis() / 1000L).toString()
        val signature = computeHmacSha256Hex(secret, "$timestampSec.GET./api/listener/ping")

        val conn = (URL("${check.normalizedUrl}/api/listener/ping").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = false
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Listener-Secret", secret)
            setRequestProperty("X-Listener-Timestamp", timestampSec)
            setRequestProperty("X-Listener-Signature", signature)
        }
        return readResponse(conn)
    }

    fun sendPaymentNotification(
        baseUrl: String,
        secret: String,
        packageName: String,
        appName: String,
        title: String,
        text: String,
        amount: Long,
        eventHash: String,
        notificationTimeMs: Long,
        receivedAtIso: String,
        isTest: Boolean = false,
        allowCleartext: Boolean = false
    ): ApiResponse {
        val check = UrlValidator.validateWebhookUrl(baseUrl, allowCleartext)
        require(check.valid) { check.error ?: "URL webhook tidak valid." }

        val payload = buildPaymentPayload(
            eventHash = eventHash,
            packageName = packageName,
            appName = appName,
            title = title,
            text = text,
            amount = amount,
            notificationTimeMs = notificationTimeMs,
            receivedAtIso = receivedAtIso,
            isTest = isTest
        )
        val rawBody = payload.toString()
        val timestampSec = (System.currentTimeMillis() / 1000L).toString()
        val signature = computeHmacSha256Hex(secret, "$timestampSec.$rawBody")

        val conn = (URL("${check.normalizedUrl}/api/listener/payment-notification").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = CONNECT_TIMEOUT_MS
            readTimeout = READ_TIMEOUT_MS
            instanceFollowRedirects = false
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("Accept", "application/json")
            setRequestProperty("X-Listener-Secret", secret)
            setRequestProperty("X-Listener-Timestamp", timestampSec)
            setRequestProperty("X-Listener-Signature", signature)
        }
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
            writer.write(rawBody)
            writer.flush()
        }
        return readResponse(conn)
    }

    private fun readResponse(conn: HttpURLConnection): ApiResponse {
        return try {
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val body = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            ApiResponse(statusCode = code, body = body, ok = code in 200..299)
        } finally {
            conn.disconnect()
        }
    }

    private val HEX_CHARS = "0123456789abcdef".toCharArray()
}
