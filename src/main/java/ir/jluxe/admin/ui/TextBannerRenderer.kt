package ir.jluxe.admin.ui

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Typeface
import android.net.Uri
import android.text.Layout
import android.text.StaticLayout
import android.text.TextDirectionHeuristics
import android.text.TextPaint
import androidx.core.content.FileProvider
import androidx.core.content.res.ResourcesCompat
import ir.jluxe.admin.R
import java.io.File
import java.io.FileOutputStream

// طبق تجربه‌ی واقعی خودِ کاربر (بنرهایی که قبلاً دستی با فتوشاپ/کانوا می‌ساخت و رو هر دو حالت
// موبایل/دسکتاپ خوب نشون داده می‌شدن): نسبت ۲۸۰۰x۱۰۰ (۲۸:۱، خیلی عریض/باریک). این‌ها ابعاد
// «منطقی»ان - چیزی که UI (اسلایدر اندازه‌ی متن و ...) باهاش کار می‌کنه.
private const val BANNER_WIDTH = 2800
private const val BANNER_HEIGHT = 100
private const val BANNER_PADDING = 24
const val BANNER_TEXT_SIZE_MIN = 14f
const val BANNER_TEXT_SIZE_MAX = 64f
const val BANNER_TEXT_SIZE_DEFAULT = 36f

// مشکل واقعی «تار شدن متن» ربطی به طرح/تناسب نداشت - چون خروجی یه عکس با پیکسل ثابته و سایت
// می‌تونه رو مانیتورهای عریض دسکتاپ همین عکس رو تا عرض واقعی صفحه (که می‌تونه از ۲۸۰۰px هم
// بیشتر باشه) بزرگ‌نمایی کنه، و بزرگ‌نمایی یه عکس کم‌پیکسل همیشه تار می‌شه (برخلاف
// کوچیک‌نمایی که همیشه تمیزه). راه‌حل: کل بنر با ۲ برابر پیکسل بیشتر رندر می‌شه (طرح/تناسب
// دقیقاً همون می‌مونه، فقط چگالی پیکسل بیشتره) تا حتی رو صفحه‌های خیلی عریض هم عکس اصلی
// همیشه بزرگ‌تر از سایز نمایش باشه و کوچیک بشه، نه برعکس.
private const val RESOLUTION_SCALE = 2
private const val RENDER_WIDTH = BANNER_WIDTH * RESOLUTION_SCALE
private const val RENDER_HEIGHT = BANNER_HEIGHT * RESOLUTION_SCALE
private const val RENDER_PADDING = BANNER_PADDING * RESOLUTION_SCALE

/**
 * از یه متن فارسی، یه عکس بنر (پس‌زمینه‌ی رنگی + متن وسط‌چین راست‌به‌چپ) می‌سازه - برای وقتی
 * کاربر می‌خواد اطلاعیه‌ی بالای سایت رو با نوشتن متن (نه انتخاب عکس آماده) تنظیم کنه. سایت
 * (custom_theme_options[notification_image]) فقط عکس قبول می‌کنه، متن خام قبول نمی‌کنه - این
 * تابع دقیقاً همون تبدیل رو انجام می‌ده تا خروجیش از همون مسیر آپلود عکس معمولی رد بشه.
 *
 * قبلاً اندازه‌ی متن کاملاً خودکار (auto-shrink) بود - چون این یه عکس ثابته که سایت رو
 * موبایل/دسکتاپ با نسبت‌های متفاوتی نشون می‌ده (که از اینجا قابل‌کنترل نیست)، هیچ اندازه‌ی
 * ثابتی هم‌زمان برای هر دو خوب نبود (رو یکی درشت، رو یکی ریز). به‌جاش الان baseTextSize رو
 * کاربر با یه اسلایدر تنظیم می‌کنه (خودش رو سایت واقعی چک می‌کنه)؛ کوچیک‌شدن خودکار فقط
 * به‌عنوان محافظ نهایی می‌مونه، برای وقتی متن طولانی با همون اندازه‌ی انتخابی جا نمی‌شه.
 */
fun renderTextBanner(
    context: Context,
    text: String,
    backgroundColor: Int,
    textColor: Int = Color.WHITE,
    baseTextSize: Float = BANNER_TEXT_SIZE_DEFAULT
): Bitmap {
    val bitmap = Bitmap.createBitmap(RENDER_WIDTH, RENDER_HEIGHT, Bitmap.Config.ARGB_8888)
    val canvas = Canvas(bitmap)
    canvas.drawColor(backgroundColor)

    val typeface = ResourcesCompat.getFont(context, R.font.iranyekan_mobile_bold) ?: Typeface.DEFAULT_BOLD
    val layoutWidth = (RENDER_WIDTH - RENDER_PADDING * 2).coerceAtLeast(1)
    val availableHeight = (RENDER_HEIGHT - RENDER_PADDING).coerceAtLeast(1)

    val paint = TextPaint().apply {
        isAntiAlias = true
        color = textColor
        this.typeface = typeface
    }

    fun buildLayout(size: Float): StaticLayout {
        paint.textSize = size
        // TextDirectionHeuristics.RTL + ALIGN_CENTER لازمه وگرنه StaticLayout متن فارسی رو
        // چپ‌چین یا با ترتیب کاراکترهای اشتباه می‌کشه (پیش‌فرضش برای متن لاتینه).
        return StaticLayout.Builder
            .obtain(text, 0, text.length, paint, layoutWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setTextDirection(TextDirectionHeuristics.RTL)
            .setLineSpacing(1.15f, 1.15f)
            .build()
    }

    // baseTextSize یه مقدار «منطقی» (روی مقیاس ۲۸۰۰x۱۰۰) ئه که از اسلایدر UI میاد؛ اینجا با
    // همون ضریب رزولوشن بزرگ می‌شه تا با بوم واقعی (RENDER_WIDTH/HEIGHT) هم‌مقیاس باشه.
    val minRenderSize = BANNER_TEXT_SIZE_MIN * RESOLUTION_SCALE
    val maxRenderSize = BANNER_TEXT_SIZE_MAX * RESOLUTION_SCALE
    var textSize = (baseTextSize * RESOLUTION_SCALE).coerceIn(minRenderSize, maxRenderSize)
    var staticLayout = buildLayout(textSize)
    while (staticLayout.height > availableHeight && textSize > minRenderSize) {
        textSize -= 2f * RESOLUTION_SCALE
        staticLayout = buildLayout(textSize)
    }

    val textHeight = staticLayout.height
    canvas.save()
    canvas.translate(RENDER_PADDING.toFloat(), ((RENDER_HEIGHT - textHeight) / 2f).coerceAtLeast(0f))
    staticLayout.draw(canvas)
    canvas.restore()

    return bitmap
}

/** بنر ساخته‌شده رو تو کش ذخیره و یک content:// امن (برای آپلود، عیناً مثل عکس‌های دیگه) برمی‌گردونه. */
fun saveBannerAndGetUri(context: Context, bitmap: Bitmap): Uri {
    val dir = File(context.cacheDir, "notification_banners").apply { mkdirs() }
    val file = File(dir, "banner_${System.currentTimeMillis()}.png")
    FileOutputStream(file).use { out -> bitmap.compress(Bitmap.CompressFormat.PNG, 100, out) }
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
