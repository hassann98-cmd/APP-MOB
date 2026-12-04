package ir.jluxe.admin.domain

import org.junit.Assert.assertEquals
import org.junit.Test

class TrackingCodeExtractorTest {

    @Test
    fun `blank input returns blank`() {
        assertEquals("", TrackingCodeExtractor.extract(""))
        assertEquals("", TrackingCodeExtractor.extract("   "))
    }

    @Test
    fun `recognizes standard UPU S10 postal tracking code`() {
        val ocrNoise = "رسید پستی\nکد رهگیری: RA123456789IR\nتاریخ ارسال 1403/04/01"
        assertEquals("RA123456789IR", TrackingCodeExtractor.extract(ocrNoise))
    }

    @Test
    fun `UPU code is matched even when split across whitespace`() {
        val ocrNoise = "RA 123456789 IR"
        assertEquals("RA123456789IR", TrackingCodeExtractor.extract(ocrNoise))
    }

    @Test
    fun `falls back to longest alphanumeric token with digits when no UPU code present`() {
        val ocrNoise = "بسته شماره ABC1234567 وزن 2kg"
        assertEquals("ABC1234567", TrackingCodeExtractor.extract(ocrNoise))
    }

    @Test
    fun `falls back to longest token overall when no token has digits`() {
        val ocrNoise = "hello world thisislong"
        assertEquals("thisislong", TrackingCodeExtractor.extract(ocrNoise))
    }

    @Test
    fun `falls back to raw trimmed text when no usable token found`() {
        assertEquals("ab cd", TrackingCodeExtractor.extract("  ab cd  "))
    }
}
