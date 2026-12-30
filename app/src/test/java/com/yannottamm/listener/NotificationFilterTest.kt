package com.yannottamm.listener

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class NotificationFilterTest {

    @Test
    fun acceptsValidQrisPayments() {
        val d1 = NotificationFilter.evaluate(
            title = "Pembayaran QRIS diterima",
            text = "Kamu menerima pembayaran sebesar Rp 18.245 dari BUDI S.",
            isGroupSummary = false,
            isOngoing = false
        )
        assertTrue(d1.accepted)
        assertEquals(18245L, d1.amount)

        val d2 = NotificationFilter.evaluate(
            title = "DANA Bisnis",
            text = "Dana masuk Rp 75.312 via QRIS",
            isGroupSummary = false,
            isOngoing = false
        )
        assertTrue(d2.accepted)
        assertEquals(75312L, d2.amount)

        val d3 = NotificationFilter.evaluate(
            title = "Payment Received",
            text = "You received IDR 120.500",
            isGroupSummary = false,
            isOngoing = false
        )
        assertTrue(d3.accepted)
        assertEquals(120500L, d3.amount)
    }

    @Test
    fun rejectsGroupSummaryAndOngoingAndEmpty() {
        assertFalse(
            NotificationFilter.evaluate("Pembayaran Rp 18.245", "diterima", isGroupSummary = true, isOngoing = false).accepted
        )
        assertFalse(
            NotificationFilter.evaluate("Pembayaran Rp 18.245", "diterima", isGroupSummary = false, isOngoing = true).accepted
        )
        assertFalse(
            NotificationFilter.evaluate("   ", "", isGroupSummary = false, isOngoing = false).accepted
        )
    }

    @Test
    fun rejectsRefundCancelFailedWithdrawPromoAndOtp() {
        val samples = listOf(
            "Refund berhasil" to "Pengembalian Rp 18.245 ke pelanggan",
            "Transaksi dibatalkan" to "Pembayaran Rp 25.000 batal",
            "Pembayaran gagal" to "QRIS Rp 50.000 gagal diproses",
            "Pencairan dana" to "Pencairan Rp 500.000 berhasil ke rekening",
            "Settlement selesai" to "Settlement harian Rp 1.200.000 berhasil",
            "Promo merchant" to "Cashback hingga Rp 50.000 untuk transaksi QRIS",
            "Kode OTP" to "Jangan bagikan kode verifikasi 123456. Rp 1.000"
        )
        for ((title, text) in samples) {
            val decision = NotificationFilter.evaluate(title, text, isGroupSummary = false, isOngoing = false)
            assertFalse("Expected rejected for: $title / $text", decision.accepted)
        }
    }

    @Test
    fun strictModeRequiresIncomingPaymentKeyword() {
        val strict = NotificationFilter.evaluate(
            title = "Info Tagihan",
            text = "Tagihan internet bulan ini Rp 350.000",
            isGroupSummary = false,
            isOngoing = false,
            strictPaymentOnly = true
        )
        assertFalse(strict.accepted)

        val relaxed = NotificationFilter.evaluate(
            title = "Info Tagihan",
            text = "Tagihan internet bulan ini Rp 350.000",
            isGroupSummary = false,
            isOngoing = false,
            strictPaymentOnly = false
        )
        assertTrue(relaxed.accepted)
        assertEquals(350000L, relaxed.amount)
    }
}
