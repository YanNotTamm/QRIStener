package com.yannottamm.listener

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlValidatorAndApiClientTest {

    @Test
    fun validatesHttpsRequiredInRelease() {
        val ok = UrlValidator.validateWebhookUrl("https://api.example.com/", allowCleartext = false)
        assertTrue(ok.valid)
        assertEquals("https://api.example.com", ok.normalizedUrl)
        assertNull(ok.warning)

        val httpDenied = UrlValidator.validateWebhookUrl("http://api.example.com", allowCleartext = false)
        assertFalse(httpDenied.valid)
        assertNotNull(httpDenied.error)

        val httpDebug = UrlValidator.validateWebhookUrl("http://192.168.1.10:3000/", allowCleartext = true)
        assertTrue(httpDebug.valid)
        assertEquals("http://192.168.1.10:3000", httpDebug.normalizedUrl)
        assertNotNull(httpDebug.warning)
    }

    @Test
    fun rejectsInvalidUrls() {
        assertFalse(UrlValidator.validateWebhookUrl("", allowCleartext = true).valid)
        assertFalse(UrlValidator.validateWebhookUrl("ftp://example.com", allowCleartext = true).valid)
        assertFalse(UrlValidator.validateWebhookUrl("https://", allowCleartext = true).valid)
        assertFalse(UrlValidator.validateWebhookUrl("https://bad host.com", allowCleartext = true).valid)
    }

    @Test
    fun buildsCompleteDocumentedPayload() {
        val json = ApiClient.buildPaymentPayload(
            eventHash = "abc123",
            packageName = "com.gojek.gobiz",
            appName = "GoBiz",
            title = "Pembayaran QRIS diterima",
            text = "Rp 18.245",
            amount = 18245L,
            notificationTimeMs = 1766368800000L,
            receivedAtIso = "2026-12-22T02:00:00Z",
            isTest = false
        )

        assertEquals("abc123", json.getString("event_hash"))
        assertEquals("com.gojek.gobiz", json.getString("package_name"))
        assertEquals("GoBiz", json.getString("app_name"))
        assertEquals("Pembayaran QRIS diterima", json.getString("title"))
        assertEquals("Rp 18.245", json.getString("text"))
        assertEquals(18245L, json.getLong("amount"))
        assertEquals("IDR", json.getString("currency"))
        assertEquals(1766368800000L, json.getLong("notification_time"))
        assertEquals("2026-12-22T02:00:00Z", json.getString("received_at"))
        assertFalse(json.getBoolean("is_test"))
    }

    @Test
    fun computesKnownHmacSha256Vector() {
        // RFC 4231 Test Case 2: key = "Jefe", data = "what do ya want for nothing?"
        val expected = "5bdcc146bf60754e6a042426089575c75a003f089d2739839dec58b964ec3843"
        val actual = ApiClient.computeHmacSha256Hex("Jefe", "what do ya want for nothing?")
        assertEquals(expected, actual)
    }

    @Test
    fun classifiesRetryableHttpStatuses() {
        assertTrue(ApiClient.isRetryableStatus(429))
        assertTrue(ApiClient.isRetryableStatus(500))
        assertTrue(ApiClient.isRetryableStatus(502))
        assertTrue(ApiClient.isRetryableStatus(503))
        assertFalse(ApiClient.isRetryableStatus(200))
        assertFalse(ApiClient.isRetryableStatus(400))
        assertFalse(ApiClient.isRetryableStatus(401))
        assertFalse(ApiClient.isRetryableStatus(404))
    }

    @Test
    fun formatsIsoUtcTimestamp() {
        assertEquals("2025-12-22T02:00:00Z", ApiClient.formatIsoUtc(1766368800000L))
    }
}
