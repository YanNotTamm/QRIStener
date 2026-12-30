package com.yannottamm.listener

import java.net.URI
import java.util.Locale

data class ValidationResult(
    val valid: Boolean,
    val normalizedUrl: String = "",
    val error: String? = null,
    val warning: String? = null
)

object UrlValidator {
    fun validateWebhookUrl(rawUrl: String, allowCleartext: Boolean): ValidationResult {
        val trimmed = rawUrl.trim().trimEnd('/')
        if (trimmed.isEmpty()) {
            return ValidationResult(
                valid = false,
                error = "URL server webhook wajib diisi."
            )
        }
        if (trimmed.contains(" ") || trimmed.contains("\n") || trimmed.contains("\r")) {
            return ValidationResult(
                valid = false,
                error = "URL tidak boleh mengandung spasi atau baris baru."
            )
        }

        val uri = try {
            URI(trimmed)
        } catch (_: Exception) {
            return ValidationResult(
                valid = false,
                error = "Format URL tidak valid. Contoh: https://api.domain-anda.com"
            )
        }

        val scheme = uri.scheme?.lowercase(Locale.ROOT)
        val host = uri.host
        if (scheme == null || (scheme != "https" && scheme != "http")) {
            return ValidationResult(
                valid = false,
                error = "URL harus diawali https:// (atau http:// khusus mode debug)."
            )
        }
        if (host.isNullOrBlank()) {
            return ValidationResult(
                valid = false,
                error = "Hostname pada URL tidak valid. Contoh: https://api.domain-anda.com"
            )
        }
        if (scheme == "http" && !allowCleartext) {
            return ValidationResult(
                valid = false,
                error = "Gunakan HTTPS (https://...) agar secret dan data transaksi terenkripsi."
            )
        }

        val warning = if (scheme == "http") {
            "Peringatan: HTTP tidak terenkripsi hanya diizinkan pada build debug."
        } else {
            null
        }
        return ValidationResult(
            valid = true,
            normalizedUrl = trimmed,
            warning = warning
        )
    }
}
