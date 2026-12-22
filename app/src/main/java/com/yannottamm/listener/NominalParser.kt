package com.yannottamm.listener

import java.security.MessageDigest

object NominalParser {
    private val rupiahRegex = Regex("""(?:Rp\.?\s*)?(\d{1,3}(?:[.,]\d{3})+|\d{4,8})""", RegexOption.IGNORE_CASE)

    /**
     * Mengekstrak nominal Rupiah terbesar yang valid (100..10_000_000) dari teks notifikasi GoBiz.
     * Contoh: "Pembayaran QRIS sebesar Rp 18.245 berhasil diterima" -> 18245
     */
    fun parseRupiah(text: String): Long? {
        var best: Long? = null
        for (match in rupiahRegex.findAll(text)) {
            val digits = match.groupValues[1].filter { it.isDigit() }
            val value = digits.toLongOrNull() ?: continue
            if (value in 100L..10_000_000L) {
                if (best == null || value > best) {
                    best = value
                }
            }
        }
        return best
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}
