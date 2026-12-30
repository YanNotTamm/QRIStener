package com.yannottamm.listener

import java.security.MessageDigest
import java.util.Locale

object NominalParser {
    private const val MIN_EXPLICIT_AMOUNT = 1L
    private const val MIN_IMPLICIT_AMOUNT = 100L
    private const val MAX_AMOUNT = 500_000_000L

    private val explicitCurrencyRegex = Regex(
        """(?:Rp\.?|IDR)\s*(\d{1,3}(?:[.,]\d{3})+|\d+)(?:[.,]00)?(?![\d.,])""",
        RegexOption.IGNORE_CASE
    )

    private val implicitThousandsRegex = Regex(
        """(?<![\d.,#A-Za-z])(\d{1,3}(?:[.,]\d{3})+)(?:[.,]00)?(?![\d.,])"""
    )

    private val excludedCurrencyContextRegex = Regex(
        """\b(?:saldo|balance|biaya|fee|mdr|admin|potongan|diskon|cashback|hemat|limit|maks(?:imal)?)\b[\s:.\-]*$""",
        RegexOption.IGNORE_CASE
    )

    private val excludedImplicitContextRegex = Regex(
        """\b(?:saldo|balance|biaya|fee|mdr|admin|potongan|diskon|cashback|ref(?:erensi)?|id|no\.?|nomor|kode|order|inv(?:oice)?|trx|va|rek(?:ening)?)\b[\s:.\-#]*$""",
        RegexOption.IGNORE_CASE
    )

    private val whitespaceRegex = Regex("""\s+""")

    /**
     * Mengekstrak nominal transaksi Rupiah dari teks notifikasi pembayaran.
     *
     * Prioritas 1: angka dengan prefix eksplisit Rp/IDR yang tidak didahului kata saldo/biaya/diskon.
     * Prioritas 2: angka berformat ribuan (titik/koma) jika tidak ada prefix mata uang dan bukan Ref/ID/saldo.
     */
    fun parseRupiah(text: String): Long? {
        if (text.isBlank()) return null

        val explicitMatches = explicitCurrencyRegex.findAll(text).toList()
        for (match in explicitMatches) {
            val value = parseDigits(match.groupValues[1]) ?: continue
            if (value !in MIN_EXPLICIT_AMOUNT..MAX_AMOUNT) continue

            val lookbackStart = (match.range.first - 32).coerceAtLeast(0)
            val prefix = text.substring(lookbackStart, match.range.first).trimEnd()
            if (excludedCurrencyContextRegex.containsMatchIn(prefix)) continue

            return value
        }

        val implicitMatches = implicitThousandsRegex.findAll(text).toList()
        for (match in implicitMatches) {
            val value = parseDigits(match.groupValues[1]) ?: continue
            if (value !in MIN_IMPLICIT_AMOUNT..MAX_AMOUNT) continue

            val lookbackStart = (match.range.first - 32).coerceAtLeast(0)
            val prefix = text.substring(lookbackStart, match.range.first).trimEnd()
            if (excludedImplicitContextRegex.containsMatchIn(prefix)) continue

            return value
        }

        return null
    }

    private fun parseDigits(raw: String): Long? {
        val digits = raw.filter { it.isDigit() }
        if (digits.isEmpty() || digits.length > 12) return null
        return digits.toLongOrNull()
    }

    fun normalizeText(input: String): String =
        input.trim().replace(whitespaceRegex, " ").lowercase(Locale.ROOT)

    fun buildEventHash(
        packageName: String,
        title: String,
        text: String,
        amount: Long?,
        postTimeMs: Long,
        bucketSeconds: Long = 60L
    ): String {
        val safeBucketMs = (bucketSeconds.coerceAtLeast(1L)) * 1000L
        val bucket = postTimeMs / safeBucketMs
        val normTitle = normalizeText(title)
        val normText = normalizeText(text)
        val canonicalContent = when {
            normTitle.isEmpty() -> normText
            normText.isEmpty() -> normTitle
            normText.startsWith(normTitle) -> normText
            else -> "$normTitle $normText"
        }
        return sha256Hex("${packageName.trim()}|${amount ?: 0L}|$canonicalContent|$bucket")
    }

    fun sha256Hex(input: String): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(input.toByteArray(Charsets.UTF_8))
        val sb = StringBuilder(digest.size * 2)
        for (b in digest) {
            sb.append(HEX_CHARS[(b.toInt() ushr 4) and 0x0F])
            sb.append(HEX_CHARS[b.toInt() and 0x0F])
        }
        return sb.toString()
    }

    private val HEX_CHARS = "0123456789abcdef".toCharArray()
}
