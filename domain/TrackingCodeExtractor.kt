package ir.jluxe.admin.domain

/**
 * از متن خام خروجی OCR (وقتی بارکد پیدا نشده) بهترین کاندید کد رهگیری رو در میاره.
 * منطق خالص Kotlin و بدون وابستگی به اندروید تا مستقیم قابل تست باشه.
 */
object TrackingCodeExtractor {

    // فرمت استاندارد UPU S10 که شرکت ملی پست ایران (و بیشتر پست‌های دنیا) برای
    // کد رهگیری استفاده می‌کنن: ۲ حرف + ۹ رقم + ۲ حرف، مثل RA123456789IR
    private val upuTrackingRegex = Regex("[A-Za-z]{2}[0-9]{9}[A-Za-z]{2}")
    private val alphanumericTokenRegex = Regex("[A-Za-z0-9]{6,}")

    fun extract(rawText: String): String {
        if (rawText.isBlank()) return ""
        val compact = rawText.replace(Regex("\\s+"), "")
        upuTrackingRegex.find(compact)?.let { return it.value.uppercase() }

        val tokens = alphanumericTokenRegex.findAll(rawText).map { it.value }.toList()
        if (tokens.isEmpty()) return rawText.trim()
        val withDigits = tokens.filter { token -> token.any(Char::isDigit) }
        return (withDigits.ifEmpty { tokens }).maxByOrNull { it.length } ?: rawText.trim()
    }
}
