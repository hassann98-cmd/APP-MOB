package ir.jluxe.admin.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UiFormattersTest {

    @Test
    fun `formatPrice keeps the toman amount as-is and adds persian digits`() {
        // فروشگاه قیمت رو مستقیم به تومان توی ووکامرس ثبت می‌کنه؛ نباید تقسیم بشه
        val result = UiFormatters.formatPrice(123_456.0)
        assertTrue(result.endsWith("تومان"))
        assertTrue(result.contains("۱۲۳٬۴۵۶"))
    }

    @Test
    fun `formatPriceShort abbreviates millions and thousands`() {
        assertTrue(UiFormatters.formatPriceShort(5_000_000.0).contains("میلیون"))
        assertTrue(UiFormatters.formatPriceShort(50_000.0).contains("هزار"))
    }

    @Test
    fun `formatDiscount computes percentage only when sale price is lower`() {
        val discounted = UiFormatters.formatDiscount(regularPrice = 100.0, salePrice = 75.0)
        assertTrue(discounted.contains("۲۵"))

        assertEquals("", UiFormatters.formatDiscount(regularPrice = 100.0, salePrice = 100.0))
        assertEquals("", UiFormatters.formatDiscount(regularPrice = 0.0, salePrice = 0.0))
    }

    @Test
    fun `formatStock reflects managed vs unmanaged inventory`() {
        assertEquals("نامحدود", UiFormatters.formatStock(stock = null, manageStock = false))
        assertEquals("ناموجود", UiFormatters.formatStock(stock = 0, manageStock = true))
        assertTrue(UiFormatters.formatStock(stock = 3, manageStock = true).contains("کم"))
    }

    @Test
    fun `formatOrderStatus maps known woo statuses to persian labels`() {
        assertEquals("در انتظار", UiFormatters.formatOrderStatus("pending"))
        assertEquals("تکمیل شده", UiFormatters.formatOrderStatus("completed"))
        // وضعیت ناشناخته رو دست‌نخورده برمی‌گردونه، کرش نمی‌کنه
        assertEquals("some-custom-status", UiFormatters.formatOrderStatus("some-custom-status"))
    }

    @Test
    fun `parseWooDate parses woo date format without crashing on bad input`() {
        val parsed = UiFormatters.parseWooDate("2024-05-10T14:30:00")
        assertTrue(parsed > 0)
        // ورودی خراب نباید کرش کنه، باید یه زمان معتبر (fallback) برگردونه
        assertTrue(UiFormatters.parseWooDate("not-a-date") > 0)
    }

    @Test
    fun `formatPhoneNumber groups 11-digit iranian mobile numbers`() {
        val formatted = UiFormatters.formatPhoneNumber("09123456789")
        assertEquals(3, formatted.count { it == '-' } + 1) // سه بخش با دو خط تیره
    }

    // باگ قبلی: SimpleDateFormat با Locale("fa","IR") فقط رقم‌ها رو فارسی می‌کرد ولی سال/ماه/روز
    // همچنان میلادی بود (تقویم واقعاً تبدیل نمی‌شد). این تست‌ها تبدیل واقعی میلادی→شمسی رو روی
    // چند تاریخ نوروز (لنگرهای شناخته‌شده و عمومی) verify می‌کنن.
    @Test
    fun `formatDate converts Gregorian to actual Jalali calendar, not just Persian digits`() {
        fun gregorianTimestamp(year: Int, month: Int, day: Int): Long =
            java.util.Calendar.getInstance().apply {
                set(year, month - 1, day, 12, 0, 0)
                set(java.util.Calendar.MILLISECOND, 0)
            }.timeInMillis

        // نوروز ۱۴۰۳: ۲۰ مارس ۲۰۲۴
        assertEquals("۱۴۰۳/۰۱/۰۱", UiFormatters.formatDate(gregorianTimestamp(2024, 3, 20)))
        // نوروز ۱۴۰۲: ۲۱ مارس ۲۰۲۳
        assertEquals("۱۴۰۲/۰۱/۰۱", UiFormatters.formatDate(gregorianTimestamp(2023, 3, 21)))
        // ۱۴۰۳ کبیسه است (اسفندش ۳۰ روزه) - نوروز ۱۴۰۴ در نتیجه ۲۱ مارس ۲۰۲۵ می‌شه، نه ۲۰ مارس
        assertEquals("۱۴۰۳/۱۲/۳۰", UiFormatters.formatDate(gregorianTimestamp(2025, 3, 20)))
        assertEquals("۱۴۰۴/۰۱/۰۱", UiFormatters.formatDate(gregorianTimestamp(2025, 3, 21)))
        // یک تاریخ میانه‌ی سال برای اطمینان از محاسبه‌ی ماه/روز، نه فقط ۱ فروردین:
        // ۱۰ می ۲۰۲۴ = ۲۱ اردیبهشت ۱۴۰۳
        assertEquals("۱۴۰۳/۰۲/۲۱", UiFormatters.formatDate(gregorianTimestamp(2024, 5, 10)))
    }
}
