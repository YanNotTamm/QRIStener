package com.yannottamm.listener

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationExtractorTest {

    @Test
    fun extractsDanaPaymentFromGroupedSummaryTextLines() {
        val result = NotificationExtractor.extract(
            title = "DANA",
            bigText = null,
            normalText = null,
            textLines = listOf(
                "Pembayaran Masuk Rp1 diterima di ENVIROMETRO LESTARI INDON, Service.",
                "Yay, QRIS toko sudah jadi! Sekarang kamu bisa cetak dan bagikan kodenya untuk te..."
            ),
            isGroupSummary = true,
            isOngoing = false,
            strictPaymentOnly = true
        )

        assertEquals(1, result.payments.size)
        assertEquals(1L, result.payments[0].amount)
        assertEquals(
            "Pembayaran Masuk Rp1 diterima di ENVIROMETRO LESTARI INDON, Service.",
            result.payments[0].text
        )
    }

    @Test
    fun siblingPromoLineDoesNotBlockValidPaymentLine() {
        val result = NotificationExtractor.extract(
            title = "DANA",
            bigText = null,
            normalText = null,
            textLines = listOf(
                "Promo cashback Rp 50.000 hari ini",
                "Pembayaran Masuk Rp1 diterima di ENVIROMETRO LESTARI INDON, Service."
            ),
            isGroupSummary = true,
            isOngoing = false,
            strictPaymentOnly = true
        )

        assertEquals(1, result.payments.size)
        assertEquals(1L, result.payments[0].amount)
    }

    @Test
    fun childAndSummaryLineProduceIdenticalEventHash() {
        val postTime = 1_766_368_810_000L
        val childHash = NominalParser.buildEventHash(
            packageName = "id.dana",
            title = "Pembayaran Masuk",
            text = "Rp1 diterima di ENVIROMETRO LESTARI INDON, Service.",
            amount = 1L,
            postTimeMs = postTime
        )
        val summaryHash = NominalParser.buildEventHash(
            packageName = "id.dana",
            title = "",
            text = "Pembayaran Masuk Rp1 diterima di ENVIROMETRO LESTARI INDON, Service.",
            amount = 1L,
            postTimeMs = postTime + 5_000L
        )
        assertEquals(childHash, summaryHash)
    }

    @Test
    fun skipsEmptyGroupSummaryAndOngoing() {
        val emptySummary = NotificationExtractor.extract(
            title = "DANA",
            bigText = null,
            normalText = null,
            textLines = emptyList(),
            isGroupSummary = true,
            isOngoing = false
        )
        assertTrue(emptySummary.payments.isEmpty())
        assertNotNull(emptySummary.skipReason)

        val ongoing = NotificationExtractor.extract(
            title = "Pembayaran Masuk",
            bigText = "Rp 18.245 diterima",
            normalText = null,
            textLines = emptyList(),
            isGroupSummary = false,
            isOngoing = true
        )
        assertTrue(ongoing.payments.isEmpty())
        assertNotNull(ongoing.skipReason)
    }
}
