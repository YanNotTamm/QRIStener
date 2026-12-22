package com.yannottamm.listener

import org.json.JSONObject
import java.io.OutputStreamWriter
import java.net.HttpURLConnection
import java.net.URL

data class ApiResponse(
    val statusCode: Int,
    val body: String,
    val ok: Boolean
)

object ApiClient {
    fun ping(baseUrl: String, secret: String): ApiResponse {
        val conn = (URL("${baseUrl.trimEnd('/')}/api/listener/ping").openConnection() as HttpURLConnection).apply {
            requestMethod = "GET"
            connectTimeout = 8000
            readTimeout = 8000
            setRequestProperty("X-Listener-Secret", secret)
            setRequestProperty("Accept", "application/json")
        }
        return readResponse(conn)
    }

    fun sendPaymentNotification(
        baseUrl: String,
        secret: String,
        packageName: String,
        title: String,
        text: String,
        amount: Long?,
        eventHash: String
    ): ApiResponse {
        val payload = JSONObject().apply {
            put("package_name", packageName)
            put("title", title)
            put("text", text)
            if (amount != null) put("amount", amount)
            put("event_hash", eventHash)
        }
        val conn = (URL("${baseUrl.trimEnd('/')}/api/listener/payment-notification").openConnection() as HttpURLConnection).apply {
            requestMethod = "POST"
            doOutput = true
            connectTimeout = 10000
            readTimeout = 10000
            setRequestProperty("Content-Type", "application/json; charset=utf-8")
            setRequestProperty("X-Listener-Secret", secret)
            setRequestProperty("Accept", "application/json")
        }
        OutputStreamWriter(conn.outputStream, Charsets.UTF_8).use { writer ->
            writer.write(payload.toString())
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
}
