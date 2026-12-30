package com.yannottamm.listener

data class ExtractedPayment(
    val title: String,
    val text: String,
    val amount: Long
)

data class ExtractionResult(
    val payments: List<ExtractedPayment>,
    val skipReason: String? = null
)

object NotificationExtractor {
    fun extract(
        title: String,
        bigText: String?,
        normalText: String?,
        textLines: List<String>,
        isGroupSummary: Boolean,
        isOngoing: Boolean,
        strictPaymentOnly: Boolean = true
    ): ExtractionResult {
        if (isOngoing) {
            return ExtractionResult(emptyList(), "Notifikasi ongoing diabaikan")
        }

        val cleanTitle = title.trim()
        val cleanLines = textLines.map { it.trim() }.filter { it.isNotEmpty() }

        if (isGroupSummary) {
            if (cleanLines.isEmpty()) {
                return ExtractionResult(emptyList(), "Group summary diabaikan")
            }
            val matched = extractFromLines(cleanTitle, cleanLines, strictPaymentOnly)
            return if (matched.isNotEmpty()) {
                ExtractionResult(matched)
            } else {
                ExtractionResult(emptyList(), "Group summary tanpa pembayaran valid")
            }
        }

        val primaryText = when {
            !bigText.isNullOrBlank() -> bigText.trim()
            !normalText.isNullOrBlank() -> normalText.trim()
            else -> ""
        }

        val primaryDecision = NotificationFilter.evaluate(
            title = cleanTitle,
            text = primaryText,
            isGroupSummary = false,
            isOngoing = false,
            strictPaymentOnly = strictPaymentOnly
        )
        if (primaryDecision.accepted && primaryDecision.amount != null) {
            return ExtractionResult(
                listOf(ExtractedPayment(cleanTitle, primaryText, primaryDecision.amount))
            )
        }

        if (cleanLines.isNotEmpty()) {
            val matched = extractFromLines(cleanTitle, cleanLines, strictPaymentOnly)
            if (matched.isNotEmpty()) {
                return ExtractionResult(matched)
            }
        }

        return ExtractionResult(emptyList(), primaryDecision.reason)
    }

    private fun extractFromLines(
        title: String,
        lines: List<String>,
        strictPaymentOnly: Boolean
    ): List<ExtractedPayment> {
        val results = mutableListOf<ExtractedPayment>()
        for (line in lines) {
            val solo = NotificationFilter.evaluate(
                title = "",
                text = line,
                isGroupSummary = false,
                isOngoing = false,
                strictPaymentOnly = strictPaymentOnly
            )
            if (solo.accepted && solo.amount != null) {
                results.add(ExtractedPayment("", line, solo.amount))
                continue
            }

            if (title.isNotEmpty()) {
                val withTitle = NotificationFilter.evaluate(
                    title = title,
                    text = line,
                    isGroupSummary = false,
                    isOngoing = false,
                    strictPaymentOnly = strictPaymentOnly
                )
                if (withTitle.accepted && withTitle.amount != null) {
                    results.add(ExtractedPayment(title, line, withTitle.amount))
                }
            }
        }
        return results
    }
}
