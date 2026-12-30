package com.yannottamm.listener

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class NominalParserTest {

    @Test
    fun parsesStandardIndonesianRpFormat() {
        assertEquals(18245L, NominalParser.parseRupiah("Pembayaran QRIS sebesar Rp 18.245 berhasil diterima"))
        assertEquals(18245L, NominalParser.parseRupiah("Terima Rp18.245 dari BUDI S."))
        assertEquals(250000L, NominalParser.parseRupiah("Pembayaran diterima Rp. 250.000"))
    }

    @Test
    fun parsesDecimalsAndIdrPrefix() {
        assertEquals(18245L, NominalParser.parseRupiah("Pembayaran diterima Rp 18.245,00"))
        assertEquals(18245L, NominalParser.parseRupiah("Payment received Rp18,245.00"))
        assertEquals(15000000L, NominalParser.parseRupiah("Transaksi IDR 15.000.000 berhasil"))
    }

    @Test
    fun parsesAmountsBelow1000AndAbove10Million() {
        assertEquals(500L, NominalParser.parseRupiah("Pembayaran QRIS Rp 500 diterima"))
        assertEquals(12500000L, NominalParser.parseRupiah("Pembayaran masuk Rp 12.500.000"))
        assertEquals(100L, NominalParser.parseRupiah("Pembayaran Rp100 diterima"))
    }

    @Test
    fun ignoresBalanceAfterPayment() {
        val text = "Pembayaran Rp 18.245 berhasil. Saldo Anda Rp 2.450.000"
        assertEquals(18245L, NominalParser.parseRupiah(text))
    }

    @Test
    fun ignoresBalanceBeforePayment() {
        val text = "Saldo Anda Rp 2.450.000. Pembayaran diterima Rp 18.245"
        assertEquals(18245L, NominalParser.parseRupiah(text))
    }

    @Test
    fun ignoresFeeAndDiscountAmountsBeforePayment() {
        val text = "Biaya MDR Rp 120, pembayaran QRIS diterima Rp 50.123"
        assertEquals(50123L, NominalParser.parseRupiah(text))
        val text2 = "Diskon Rp 5.000, bayar diterima Rp 25.000"
        assertEquals(25000L, NominalParser.parseRupiah(text2))
    }

    @Test
    fun ignoresRefIdAndYearTraps() {
        assertEquals(18245L, NominalParser.parseRupiah("Ref 9876543 pembayaran Rp 18.245"))
        assertNull(NominalParser.parseRupiah("Promo Akhir Tahun 2026 berlangsung hari ini"))
        assertNull(NominalParser.parseRupiah("Order ID 2026123456 telah diproses"))
    }

    @Test
    fun parsesImplicitThousandsOnlyWhenNoCurrencyPrefixAndNotReference() {
        assertEquals(18245L, NominalParser.parseRupiah("Kamu menerima pembayaran 18.245 dari pelanggan"))
        assertNull(NominalParser.parseRupiah("Ref 12.345 telah dibuat"))
        assertNull(NominalParser.parseRupiah("Saldo 1.500.000 tersedia"))
    }

    @Test
    fun buildEventHashUsesTimeBucketAndNormalization() {
        val t1 = 1_766_368_801_000L // bucket starts at 1_766_368_800_000
        val t2 = 1_766_368_845_000L // same 60s bucket
        val t3 = 1_766_368_870_000L // next 60s bucket

        val h1 = NominalParser.buildEventHash("com.gojek.gobiz", "Pembayaran  QRIS", "Rp 18.245", 18245L, t1)
        val h2 = NominalParser.buildEventHash("com.gojek.gobiz", "pembayaran qris", "rp 18.245", 18245L, t2)
        val h3 = NominalParser.buildEventHash("com.gojek.gobiz", "Pembayaran QRIS", "Rp 18.245", 18245L, t3)

        assertEquals(h1, h2)
        assertNotEquals(h1, h3)
    }
}
