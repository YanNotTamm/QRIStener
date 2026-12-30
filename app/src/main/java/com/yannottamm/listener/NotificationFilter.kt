package com.yannottamm.listener

import java.util.Locale

data class FilterDecision(
    val accepted: Boolean,
    val reason: String,
    val amount: Long?
)

object NotificationFilter {
    private val negativeKeywords = listOf(
        "kode verifikasi",
        "tarik dana",
        "pengembalian",
        "dibatalkan",
        "kadaluarsa",
        "settlement",
        "pencairan",
        "cashback",
        "password",
        "withdraw",
        "voucher",
        "expired",
        "refund",
        "cancel",
        "failed",
        "diskon",
        "batal",
        "gagal",
        "promo",
        "otp"
    )

    private val positiveKeywords = listOf(
        "dana masuk",
        "pembayaran",
        "transaksi",
        "diterima",
        "berhasil",
        "received",
        "credited",
        "transfer",
        "payment",
        "sukses",
        "terima",
        "bayar",
        "masuk",
        "lunas",
        "qris",
        "paid"
    )

    private val negativeRegexes = negativeKeywords.map { kw ->
        kw to Regex("""\b${Regex.escape(kw)}\b""", RegexOption.IGNORE_CASE)
    }

    private val positiveRegexes = positiveKeywords.map { kw ->
        kw to Regex("""\b${Regex.escape(kw)}\b""", RegexOption.IGNORE_CASE)
    }

    fun evaluate(
        title: String,
        text: String,
        isGroupSummary: Boolean,
        isOngoing: Boolean,
        strictPaymentOnly: Boolean = true
    ): FilterDecision {
        if (isGroupSummary) {
            return FilterDecision(false, "Group summary diabaikan", null)
        }
        if (isOngoing) {
            return FilterDecision(false, "Notifikasi ongoing diabaikan", null)
        }
        val cleanTitle = title.trim()
        val cleanText = text.trim()
        if (cleanTitle.isEmpty() && cleanText.isEmpty()) {
            return FilterDecision(false, "Teks kosong", null)
        }

        val combined = "$cleanTitle $cleanText"
        val normalized = combined.lowercase(Locale.ROOT)

        for ((kw, regex) in negativeRegexes) {
            if (regex.containsMatchIn(normalized)) {
                return FilterDecision(false, "Ditolak (kata kunci: $kw)", null)
            }
        }

        val amount = NominalParser.parseRupiah(combined)
        if (amount == null || amount <= 0L) {
            return FilterDecision(false, "Nominal transaksi tidak ditemukan", null)
        }

        if (strictPaymentOnly) {
            val hasPositive = positiveRegexes.any { (_, regex) -> regex.containsMatchIn(normalized) }
            if (!hasPositive) {
                return FilterDecision(false, "Bukan notifikasi pembayaran masuk", amount)
            }
        }

        return FilterDecision(true, "Valid", amount)
    }
}
