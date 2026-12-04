package ir.jluxe.admin.ui

import ir.jluxe.admin.domain.OrderSummary
import ir.jluxe.admin.domain.SalesReport
import java.text.DecimalFormat
import java.text.DecimalFormatSymbols
import java.text.SimpleDateFormat
import java.util.*

/**
 * فرمت‌کننده‌های UI برای نمایش داده‌ها
 */
object UiFormatters {

    // فرمت‌های تاریخ
    // نکته‌ی مهم (باگ قبلی): SimpleDateFormat با Locale("fa","IR") فقط رقم‌ها/اسم ماه رو
    // فارسی می‌کنه، نظام تقویم رو (میلادی→شمسی) تبدیل نمی‌کنه - چون جاوا/اندروید به‌صورت
    // پیش‌فرض از GregorianCalendar استفاده می‌کنه مگر صریحاً یک تقویم دیگه ست بشه. یعنی
    // تاریخ‌های نمایش‌داده‌شده قبلاً همیشه سال/ماه/روز میلادی بودن (فقط با گلیف رقم فارسی)،
    // نه واقعاً شمسی. الان تبدیل واقعی میلادی→شمسی (toJalaliDate، الگوریتم Borkowski) انجام
    // می‌شه و فقط ساعت:دقیقه از SimpleDateFormat گرفته می‌شه (نظام تقویم روش اثر نداره).
    private val timeFormat = SimpleDateFormat("HH:mm", Locale("fa", "IR"))
    
    // فرمت‌های عددی
    private val persianSymbols = DecimalFormatSymbols(Locale("fa", "IR")).apply {
        groupingSeparator = '٬'
        decimalSeparator = '٫'
    }
    
    private val priceFormatter = DecimalFormat("#,##0", persianSymbols)
    private val decimalFormatter = DecimalFormat("#,##0.00", persianSymbols)

    /**
     * فرمت قیمت به تومان
     * @param price قیمت به تومان (فروشگاه jluxe.ir قیمت‌ها رو مستقیم به تومان توی ووکامرس ثبت می‌کنه،
     * نه ریال - قبلاً اینجا اشتباهاً تقسیم بر ۱۰ می‌شد و همه‌ی قیمت‌ها یک رقم کمتر از واقعی نمایش داده می‌شدن)
     * @return رشته فرمت شده مانند "۱۲۳٬۴۵۶ تومان"
     */
    fun formatPrice(price: Double): String {
        return "${priceFormatter.format(price).toPersianDigits()} تومان"
    }

    /**
     * فرمت قیمت کوتاه (برای نمایش در کارت)
     * @param price قیمت به تومان
     * @return رشته فرمت شده مانند "۱۲۳ هزار تومان"
     */
    fun formatPriceShort(price: Double): String {
        return when {
            price >= 1_000_000 -> "${decimalFormatter.format(price / 1_000_000).toPersianDigits()} میلیون"
            price >= 1_000 -> "${decimalFormatter.format(price / 1_000).toPersianDigits()} هزار"
            else -> "${priceFormatter.format(price).toPersianDigits()} تومان"
        }
    }

    /**
     * فرمت عدد با جداکننده هزارگان
     * @param number عدد ورودی
     * @return رشته فرمت شده مانند "۱۲۳٬۴۵۶"
     */
    fun formatNumber(number: Long): String {
        return priceFormatter.format(number).toPersianDigits()
    }

    /**
     * فرمت عدد اعشاری
     * @param number عدد اعشاری ورودی
     * @return رشته فرمت شده مانند "۱۲۳٬۴۵۶٫۷۸"
     */
    fun formatDecimal(number: Double): String {
        return decimalFormatter.format(number).toPersianDigits()
    }

    // پیاده‌سازی الگوریتم Borkowski (نسخه‌ی مبتنی بر جدول BREAKS چرخه‌های ۳۳ساله) - عیناً پورت‌شده
    // از کتابخانه‌ی معتبر و تست‌شده‌ی jalaali-js (github.com/jalaali/jalaali-js)، نه بازنویسی از
    // حافظه. نسخه‌ی اول این تابع (فرمول ساده‌ی «۲۸۲۰ سال/979 پایه») روی مرز سال ۱۴۰۳→۱۴۰۴ یک روز
    // اشتباه بود (نوروز ۱۴۰۴ رو ۲۱ اسفند به‌جای ۲۰ مارس محاسبه می‌کرد - تست
    // UiFormattersTest.«converts Gregorian to actual Jalali calendar» همین باگ رو گرفت)، چون آن
    // تقریب ساده برای هر سالی دقیقاً با چرخه‌ی واقعی ۳۳/۳۳/۳۳/.../۲۹ساله (که این جدول BREAKS
    // نمایندگیش می‌کنه) یکی نیست.
    private val JALAALI_BREAKS = intArrayOf(
        -61, 9, 38, 199, 426, 686, 756, 818, 1111, 1181,
        1210, 1635, 2060, 2097, 2192, 2262, 2324, 2394, 2456, 3178
    )

    private fun jDiv(a: Int, b: Int): Int = a / b
    private fun jMod(a: Int, b: Int): Int = a - jDiv(a, b) * b

    private class JalCalCore(val gy: Int, val march: Int, val jump: Int, val n: Int)

    private fun jalCalCore(jy: Int): JalCalCore {
        val gy = jy + 621
        var leapJ = -14
        var jp = JALAALI_BREAKS[0]
        var jm = 0
        var jump = 0
        for (i in 1 until JALAALI_BREAKS.size) {
            jm = JALAALI_BREAKS[i]
            jump = jm - jp
            if (jy < jm) break
            leapJ = leapJ + jDiv(jump, 33) * 8 + jDiv(jMod(jump, 33), 4)
            jp = jm
        }
        val n = jy - jp
        leapJ = leapJ + jDiv(n, 33) * 8 + jDiv(jMod(n, 33) + 3, 4)
        if (jMod(jump, 33) == 4 && jump - n == 4) leapJ += 1
        val leapG = jDiv(gy, 4) - jDiv((jDiv(gy, 100) + 1) * 3, 4) - 150
        val march = 20 + leapJ - leapG
        return JalCalCore(gy, march, jump, n)
    }

    private fun leapFromCycle(jump: Int, n: Int): Int {
        var adjusted = n
        if (jump - n < 6) {
            adjusted = n - jump + jDiv(jump + 4, 33) * 33
        }
        var leap = jMod(jMod(adjusted + 1, 33) - 1, 4)
        if (leap == -1) leap = 4
        return leap
    }

    private fun g2d(gy: Int, gm: Int, gd: Int): Int {
        var d = jDiv((gy + jDiv(gm - 8, 6) + 100100) * 1461, 4) +
            jDiv(153 * jMod(gm + 9, 12) + 2, 5) +
            gd - 34840408
        d -= jDiv(jDiv(gy + 100100 + jDiv(gm - 8, 6), 100) * 3, 4) - 752
        return d
    }

    private fun d2g(jdn: Int): IntArray {
        var j = 4 * jdn + 139361631
        j += jDiv(jDiv(4 * jdn + 183187720, 146097) * 3, 4) * 4 - 3908
        val i = jDiv(jMod(j, 1461), 4) * 5 + 308
        val gd = jDiv(jMod(i, 153), 5) + 1
        val gm = jMod(jDiv(i, 153), 12) + 1
        val gy = jDiv(j, 1461) - 100100 + jDiv(8 - gm, 6)
        return intArrayOf(gy, gm, gd)
    }

    private fun d2j(jdn: Int): IntArray {
        val gy = d2g(jdn)[0]
        var jy = gy - 621
        val core = jalCalCore(jy)
        val leap = leapFromCycle(core.jump, core.n)
        val jdn1f = g2d(core.gy, 3, core.march)
        var k = jdn - jdn1f
        if (k >= 0) {
            if (k <= 185) {
                return intArrayOf(jy, 1 + jDiv(k, 31), jMod(k, 31) + 1)
            }
            k -= 186
        } else {
            jy -= 1
            k += 179
            if (leap == 1) k += 1
        }
        return intArrayOf(jy, 7 + jDiv(k, 30), jMod(k, 30) + 1)
    }

    private fun gregorianToJalali(gYear: Int, gMonth: Int, gDay: Int): IntArray =
        d2j(g2d(gYear, gMonth, gDay))

    private fun toJalaliParts(timestamp: Long): IntArray {
        val cal = Calendar.getInstance().apply { timeInMillis = timestamp }
        return gregorianToJalali(cal.get(Calendar.YEAR), cal.get(Calendar.MONTH) + 1, cal.get(Calendar.DAY_OF_MONTH))
    }

    /**
     * فرمت تاریخ شمسی
     * @param timestamp زمان به میلی‌ثانیه
     * @return رشته فرمت شده مانند "۱۴۰۳/۰۴/۱۲"
     */
    fun formatDate(timestamp: Long): String {
        val (jy, jm, jd) = toJalaliParts(timestamp)
        return "%04d/%02d/%02d".format(jy, jm, jd).toPersianDigits()
    }

    /**
     * فرمت تاریخ و زمان شمسی
     * @param timestamp زمان به میلی‌ثانیه
     * @return رشته فرمت شده مانند "۱۴۰۳/۰۴/۱۲ - ۱۴:۳۰"
     */
    fun formatDateTime(timestamp: Long): String {
        val (jy, jm, jd) = toJalaliParts(timestamp)
        val time = timeFormat.format(Date(timestamp))
        return "%04d/%02d/%02d - %s".format(jy, jm, jd, time).toPersianDigits()
    }

    /**
     * فرمت زمان
     * @param timestamp زمان به میلی‌ثانیه
     * @return رشته فرمت شده مانند "۱۴:۳۰"
     */
    fun formatTime(timestamp: Long): String {
        return timeFormat.format(Date(timestamp)).toPersianDigits()
    }

    /**
     * فرمت تاریخ نسبی (امروز، دیروز، ...)
     * @param timestamp زمان به میلی‌ثانیه
     * @return رشته فرمت شده مانند "امروز ۱۴:۳۰" یا "۲ روز پیش"
     */
    fun formatRelativeDate(timestamp: Long): String {
        val now = System.currentTimeMillis()
        val diff = now - timestamp
        
        val seconds = diff / 1000
        val minutes = seconds / 60
        val hours = minutes / 60
        val days = hours / 24
        
        return when {
            days == 0L -> "امروز ${formatTime(timestamp)}"
            days == 1L -> "دیروز ${formatTime(timestamp)}"
            days < 7 -> "${days.toString().toPersianDigits()} روز پیش"
            days < 30 -> "${(days / 7).toString().toPersianDigits()} هفته پیش"
            days < 365 -> "${(days / 30).toString().toPersianDigits()} ماه پیش"
            else -> formatDate(timestamp)
        }
    }

    /**
     * فرمت درصد
     * @param value مقدار درصد
     * @return رشته فرمت شده مانند "۲۵٪"
     */
    fun formatPercentage(value: Double): String {
        return "${decimalFormatter.format(value).toPersianDigits()}٪"
    }

    /**
     * فرمت درصد تخفیف
     * @param regularPrice قیمت اصلی
     * @param salePrice قیمت تخفیف‌خورده
     * @return رشته فرمت شده مانند "۲۵٪ تخفیف"
     */
    fun formatDiscount(regularPrice: Double, salePrice: Double): String {
        if (regularPrice <= 0 || salePrice >= regularPrice) return ""
        val discount = ((regularPrice - salePrice) / regularPrice) * 100
        return "${decimalFormatter.format(discount).toPersianDigits()}٪ تخفیف"
    }

    /**
     * فرمت وضعیت سفارش به فارسی
     * @param status وضعیت سفارش (pending, processing, completed, ...)
     * @return نام فارسی وضعیت
     */
    fun formatOrderStatus(status: String): String {
        return when (status.lowercase()) {
            // در انتظار تایید رسید واریز شتابی (پیش از این اشتباهاً به "در انتظار پرداخت" نگاشت می‌شد)
            "shetab-approval" -> "در انتظار دریافت تایید"
            "processing" -> "در حال انجام"
            "completed" -> "تکمیل شده"
            "bslm-wait-vendor" -> "در انتظار تایید غرفه‌دار (باسلام)"
            "cancelled" -> "لغو"
            "pending" -> "در انتظار"
            "on-hold" -> "معلق"
            "refunded" -> "بازگشت داده شده"
            "failed" -> "ناموفق"
            else -> status
        }
    }

    /**
     * فرمت وضعیت محصول به فارسی
     * @param status وضعیت محصول (publish, draft, ...)
     * @return نام فارسی وضعیت
     */
    fun formatProductStatus(status: String): String {
        return when (status.lowercase()) {
            "publish" -> "منتشر شده"
            "draft" -> "پیش‌نویس"
            "private" -> "خصوصی"
            "pending" -> "در انتظار بررسی"
            else -> status
        }
    }

    /**
     * فرمت موجودی انبار
     * @param stock موجودی
     * @param manageStock آیا موجودی مدیریت می‌شود؟
     * @return رشته فرمت شده مانند "۱۲ عدد" یا "نامحدود"
     */
    fun formatStock(stock: Int?, manageStock: Boolean): String {
        return when {
            !manageStock -> "نامحدود"
            stock == null || stock <= 0 -> "ناموجود"
            stock < 5 -> "${stock.toString().toPersianDigits()} عدد (کم)"
            else -> "${stock.toString().toPersianDigits()} عدد"
        }
    }

    /**
     * فرمت وزن
     * @param weight وزن به گرم
     * @return رشته فرمت شده مانند "۱٫۵ کیلوگرم"
     */
    fun formatWeight(weight: Double?): String {
        if (weight == null || weight <= 0) return "وزن تعریف نشده"
        
        return when {
            weight >= 1000 -> "${decimalFormatter.format(weight / 1000).toPersianDigits()} کیلوگرم"
            else -> "${decimalFormatter.format(weight).toPersianDigits()} گرم"
        }
    }

    /**
     * فرمت ابعاد
     * @param length طول
     * @param width عرض
     * @param height ارتفاع
     * @return رشته فرمت شده مانند "۱۰ × ۲۰ × ۳۰ سانتی‌متر"
     */
    fun formatDimensions(length: Double?, width: Double?, height: Double?): String {
        if (length == null || width == null || height == null) return "ابعاد تعریف نشده"
        
        val l = decimalFormatter.format(length).toPersianDigits()
        val w = decimalFormatter.format(width).toPersianDigits()
        val h = decimalFormatter.format(height).toPersianDigits()
        
        return "$l × $w × $h سانتی‌متر"
    }

    /**
     * فرمت تعداد محصول
     * @param count تعداد
     * @return رشته فرمت شده مانند "۱۲ محصول"
     */
    fun formatProductCount(count: Int): String {
        return "${count.toString().toPersianDigits()} محصول"
    }

    /**
     * فرمت تعداد سفارش
     * @param count تعداد
     * @return رشته فرمت شده مانند "۱۲ سفارش"
     */
    fun formatOrderCount(count: Int): String {
        return "${count.toString().toPersianDigits()} سفارش"
    }

    /**
     * تبدیل اعداد انگلیسی به فارسی
     */
    private fun String.toPersianDigits(): String {
        val persianDigits = arrayOf('۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹')
        var result = this
        for (i in 0..9) {
            result = result.replace(i.toString()[0], persianDigits[i])
        }
        return result
    }

    /**
     * فرمت خلاصه متن
     * @param text متن ورودی
     * @param maxLength حداکثر طول
     * @return متن خلاصه شده
     */
    fun truncateText(text: String, maxLength: Int = 100): String {
        if (text.length <= maxLength) return text
        return "${text.take(maxLength)}..."
    }

    /**
     * فرمت نام کاربری یا نام کامل
     * @param firstName نام
     * @param lastName نام خانوادگی
     * @param username نام کاربری
     * @return نام فرمت شده
     */
    fun formatUserName(firstName: String?, lastName: String?, username: String): String {
        return when {
            !firstName.isNullOrBlank() && !lastName.isNullOrBlank() -> "$firstName $lastName"
            !firstName.isNullOrBlank() -> firstName
            else -> username
        }
    }

    /**
     * فرمت شماره تلفن
     * @param phone شماره تلفن
     * @return شماره فرمت شده مانند "۰۹۱۲-۳۴۵-۶۷۸۹"
     */
    fun formatPhoneNumber(phone: String): String {
        val cleaned = phone.replace(Regex("[^0-9]"), "")
        return when (cleaned.length) {
            11 -> "${cleaned.substring(0, 4)}-${cleaned.substring(4, 7)}-${cleaned.substring(7)}"
            10 -> "${cleaned.substring(0, 3)}-${cleaned.substring(3, 6)}-${cleaned.substring(6)}"
            else -> phone
        }.toPersianDigits()
    }

    /**
     * فرمت شناسه سفارش
     * @param orderId شناسه سفارش
     * @return شناسه فرمت شده مانند "#۱۲۳۴"
     */
    fun formatOrderId(orderId: Long): String {
        return "#${orderId.toString().toPersianDigits()}"
    }

    /**
     * فرمت SKU
     * @param sku شناسه SKU
     * @return SKU فرمت شده
     */
    fun formatSKU(sku: String?): String {
        return sku?.uppercase() ?: "بدون SKU"
    }

    // فرمت تاریخی که ووکامرس برای date_created برمی‌گردونه (بدون timezone)
    private val wooDateFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)

    /**
     * تبدیل dateCreated (String از OrderSummary) به timestamp میلی‌ثانیه.
     * اگر پارس نشد، زمان فعلی رو برمی‌گردونه تا حداقل کرش نکنه.
     */
    fun parseWooDate(dateCreated: String): Long {
        return runCatching { wooDateFormat.parse(dateCreated)?.time }
            .getOrNull() ?: System.currentTimeMillis()
    }

    /** آیا این سفارش امروز ثبت شده؟ (همون منطق سال+روز سال که salesReport برای todayOrders استفاده می‌کنه) */
    fun isToday(dateCreated: String): Boolean {
        val now = Calendar.getInstance()
        val cal = Calendar.getInstance().apply { timeInMillis = parseWooDate(dateCreated) }
        return cal.get(Calendar.YEAR) == now.get(Calendar.YEAR) &&
            cal.get(Calendar.DAY_OF_YEAR) == now.get(Calendar.DAY_OF_YEAR)
    }

    /**
     * ساخت گزارش فروش از روی لیست سفارشات، مطابق SalesReport واقعی پروژه
     * (todayOrders/todayTotal/weekOrders/weekTotal/monthOrders/monthTotal/allOrders/allTotal).
     */
    fun salesReport(orders: List<OrderSummary>): SalesReport {
        val now = Calendar.getInstance()
        val todayYear = now.get(Calendar.YEAR)
        val todayDay = now.get(Calendar.DAY_OF_YEAR)
        val todayWeek = now.get(Calendar.WEEK_OF_YEAR)
        val todayMonth = now.get(Calendar.MONTH)

        var todayOrders = 0
        var todayTotal = 0L
        var weekOrders = 0
        var weekTotal = 0L
        var monthOrders = 0
        var monthTotal = 0L
        var allOrders = 0
        var allTotal = 0L

        orders.forEach { order ->
            val amount = (order.total.toDoubleOrNull() ?: 0.0).toLong()
            val cal = Calendar.getInstance().apply { timeInMillis = parseWooDate(order.dateCreated) }
            val sameYear = cal.get(Calendar.YEAR) == todayYear

            allOrders++
            allTotal += amount

            if (sameYear && cal.get(Calendar.DAY_OF_YEAR) == todayDay) {
                todayOrders++
                todayTotal += amount
            }
            if (sameYear && cal.get(Calendar.WEEK_OF_YEAR) == todayWeek) {
                weekOrders++
                weekTotal += amount
            }
            if (sameYear && cal.get(Calendar.MONTH) == todayMonth) {
                monthOrders++
                monthTotal += amount
            }
        }

        return SalesReport(
            todayOrders = todayOrders,
            todayTotal = todayTotal,
            weekOrders = weekOrders,
            weekTotal = weekTotal,
            monthOrders = monthOrders,
            monthTotal = monthTotal,
            allOrders = allOrders,
            allTotal = allTotal
        )
    }
}
