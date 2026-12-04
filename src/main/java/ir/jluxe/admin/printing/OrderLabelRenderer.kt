package ir.jluxe.admin.printing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.DashPathEffect
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Typeface
import android.text.Layout
import android.text.Spannable
import android.text.SpannableString
import android.text.StaticLayout
import android.text.TextPaint
import android.text.style.ForegroundColorSpan
import androidx.core.content.res.ResourcesCompat
import ir.jluxe.admin.R
import ir.jluxe.admin.domain.OrderSummary

/**
 * رسم برچسب پستی سفارش روی Canvas (برای چاپ استاندارد اندروید - PrintManager). واحدها همه
 * point هستن (۱/۷۲ اینچ)، چون PrintedPdfDocument صفحه رو با همین واحد می‌سازه.
 *
 * چیدمان هر برچسب طبق درخواست:
 * - کادر دور با گوشه‌ی گرد.
 * - بخش بالا (فرستنده): لوگوی فروشگاه سمت راست، یک خط عمودی جداکننده، و سمت چپش
 *   (هرکدام یک خط): شماره سفارش، آدرس فروشگاه، کد پستی فروشگاه، شماره تماس فروشگاه.
 * - بخش پایین (گیرنده): یک کادر کپسولی (کاملاً گرد از دو طرف) با عنوان «اطلاعات گیرنده»
 *   و زیرش نام/آدرس/کدپستی/تلفن گیرنده، و اگر یادداشت مشتری داشت زیرش.
 *
 * روی یک صفحه‌ی A5 افقی، دو برچسب کنار هم (ستونی، نه روی هم) جا می‌گیرن، با یک خط‌چین
 * عمودی وسط برای برش.
 */
object OrderLabelRenderer {

    private const val PAGE_MARGIN_MM = 5f
    private const val LABEL_GAP_MM = 4f
    private const val LABEL_PADDING_MM = 3f
    private const val LABEL_CORNER_RADIUS_MM = 4f
    private const val LOGO_SIZE_MM = 25f
    private const val SECTION_GAP_MM = 2.5f
    private const val TOP_SECTION_RATIO = 0.32f
    private const val MAX_CAPSULE_RADIUS_MM = 20f
    private const val CUT_LINE_DASH_MM = 2f
    private const val CUT_LINE_GAP_MM = 1.5f

    /** فاصله‌ی بین خط‌ها (به نسبت اندازه‌ی فونت همون خط) - روی چاپ واقعی خط‌ها به‌هم چسبیده
     * دیده می‌شدن؛ از ۰.۹ به ۱.۳ افزایش پیدا کرد. طبق محاسبه بر اساس ابعاد ثابت فعلی برچسب
     * (بدون تغییر هیچ‌کدوم از حاشیه‌ها/اندازه‌ها بالا)، هم بخش فرستنده هم گیرنده جای خالی کافی
     * برای این فاصله‌ی بیشتر دارن، بدون این‌که هیچ خطی از قلم بیفته. */
    private const val LINE_SPACING_FACTOR = 1.3f

    private fun mm(value: Float): Float = value * POINTS_PER_MM
    private const val POINTS_PER_MM = 72f / 25.4f

    /**
     * لوگو + فونت‌ها رو یک بار بارگذاری می‌کنه. قبلاً drawPage خودش هر بار (یعنی برای هر
     * صفحه‌ی چاپ) دوباره لوگو رو decode و فونت‌ها رو می‌گرفت - برای یک چاپ گروهی چندصفحه‌ای
     * (مثلاً ۱۰ سفارش = ۵ صفحه) یعنی همون بیت‌مپ کوچیک ۵ بار جدا decode می‌شد. الان
     * `OrderLabelPrintDocumentAdapter` این‌ها رو یک‌بار قبل از حلقه‌ی صفحات می‌گیره و به
     * drawPage پاس می‌ده؛ recycle هم فقط یک‌بار بعد از تموم‌شدن کل کار انجام می‌شه.
     */
    fun loadAssets(context: Context): LabelAssets = LabelAssets(
        logo = runCatching { BitmapFactory.decodeResource(context.resources, R.drawable.logo) }.getOrNull(),
        fonts = LabelFonts(
            regular = ResourcesCompat.getFont(context, R.font.iranyekan_mobile_regular),
            medium = ResourcesCompat.getFont(context, R.font.iranyekan_mobile_medium),
            bold = ResourcesCompat.getFont(context, R.font.iranyekan_mobile_bold)
        )
    )

    data class LabelAssets(val logo: Bitmap?, val fonts: LabelFonts) {
        fun recycle() {
            logo?.recycle()
        }
    }

    data class LabelFonts(val regular: Typeface?, val medium: Typeface?, val bold: Typeface?)

    /** روی یک صفحه، حداکثر ۲ سفارش کنار هم (ستونی) چاپ می‌کنه، با یک خط‌چین برش وسط. */
    fun drawPage(canvas: Canvas, pageWidth: Float, pageHeight: Float, orders: List<OrderSummary>, assets: LabelAssets) {
        val margin = mm(PAGE_MARGIN_MM)
        val gap = mm(LABEL_GAP_MM)
        val labelHeight = pageHeight - margin * 2
        val labelWidth = (pageWidth - margin * 2 - gap) / 2f

        val ordersToPrint = orders.take(2)
        ordersToPrint.forEachIndexed { index, order ->
            val left = margin + index * (labelWidth + gap)
            val bounds = RectF(left, margin, left + labelWidth, margin + labelHeight)
            drawLabel(canvas, bounds, order, assets.logo, assets.fonts)
        }

        // خط‌چین برش وسط - فقط وقتی واقعاً دو برچسب کنار هم چاپ شده (نه موقع چاپ تک‌سفارشی).
        if (ordersToPrint.size > 1) {
            val cutX = margin + labelWidth + gap / 2f
            val cutPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                style = Paint.Style.STROKE
                strokeWidth = 1f
                color = Color.GRAY
                pathEffect = DashPathEffect(floatArrayOf(mm(CUT_LINE_DASH_MM), mm(CUT_LINE_GAP_MM)), 0f)
            }
            canvas.drawLine(cutX, margin * 0.3f, cutX, pageHeight - margin * 0.3f, cutPaint)
        }
    }

    private fun drawLabel(canvas: Canvas, bounds: RectF, order: OrderSummary, logo: Bitmap?, fonts: LabelFonts) {
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.6f
            color = Color.BLACK
        }
        val cornerRadius = mm(LABEL_CORNER_RADIUS_MM)
        canvas.drawRoundRect(bounds, cornerRadius, cornerRadius, borderPaint)

        val padding = mm(LABEL_PADDING_MM)
        val contentLeft = bounds.left + padding
        val contentRight = bounds.right - padding
        val contentTop = bounds.top + padding
        val contentBottom = bounds.bottom - padding
        val sectionGap = mm(SECTION_GAP_MM)

        val topHeight = (contentBottom - contentTop - sectionGap) * TOP_SECTION_RATIO
        val topRect = RectF(contentLeft, contentTop, contentRight, contentTop + topHeight)
        val bottomRect = RectF(contentLeft, contentTop + topHeight + sectionGap, contentRight, contentBottom)

        drawSenderSection(canvas, topRect, order, logo, fonts)
        drawRecipientCapsule(canvas, bottomRect, order, fonts)
    }

    /** بخش بالا: لوگو سمت راست + خط جداکننده‌ی عمودی + شماره سفارش/آدرس/کدپستی/تلفن فروشگاه سمت چپش. */
    private fun drawSenderSection(canvas: Canvas, rect: RectF, order: OrderSummary, logo: Bitmap?, fonts: LabelFonts) {
        val logoSize = mm(LOGO_SIZE_MM).coerceAtMost(rect.height())
        val logoTop = rect.top + (rect.height() - logoSize) / 2f
        val logoRect = RectF(rect.right - logoSize, logoTop, rect.right, logoTop + logoSize)
        if (logo != null) {
            val src = Rect(0, 0, logo.width, logo.height)
            val dst = Rect(logoRect.left.toInt(), logoRect.top.toInt(), logoRect.right.toInt(), logoRect.bottom.toInt())
            canvas.drawBitmap(logo, src, dst, Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG))
        }

        val dividerX = logoRect.left - mm(3f)
        val dividerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.2f
            color = Color.DKGRAY
        }
        canvas.drawLine(dividerX, rect.top, dividerX, rect.bottom, dividerPaint)

        val textRight = dividerX - mm(3f)
        val lines = listOf(
            LabelLine("سفارش #${order.number}", fonts.bold, 13f),
            LabelLine("آدرس: ${StoreLabelInfo.ADDRESS}", fonts.regular, 10f),
            LabelLine("کد پستی: ${StoreLabelInfo.POSTCODE}", fonts.regular, 10f),
            LabelLine("شماره تماس: ${StoreLabelInfo.PHONE}", fonts.regular, 10f)
        )
        drawLines(canvas, lines, left = rect.left, right = textRight, top = rect.top, maxHeight = rect.height())
    }

    /** بخش پایین: کادر کاملاً گرد (کپسولی، فقط خط دور - سفید) با «اطلاعات گیرنده» + نام/آدرس/کدپستی/تلفن + یادداشت مشتری. */
    private fun drawRecipientCapsule(canvas: Canvas, rect: RectF, order: OrderSummary, fonts: LabelFonts) {
        // قبلاً شعاع همیشه دقیقاً نصف ارتفاع بود (کپسول واقعی)؛ حالا که برچسب‌ها کنار هم
        // (نه روی هم) چیده می‌شن و هر کدوم بلندترن، بدون این سقف، شعاع خیلی بزرگ می‌شد و
        // شکل کپسول به‌جای یک قرص کشیده، تقریباً به یک بیضی/دایره‌ی بی‌شکل تبدیل می‌شد.
        val capsuleRadius = (rect.height() / 2f).coerceAtMost(mm(MAX_CAPSULE_RADIUS_MM))
        val borderPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.STROKE
            strokeWidth = 1.4f
            color = Color.BLACK
        }
        canvas.drawRoundRect(rect, capsuleRadius, capsuleRadius, borderPaint)

        // پدینگ افقی داخل کپسول بیشتر از شعاعشه تا متن زیر قسمت گرد دو سر گم نشه.
        val innerPadding = capsuleRadius.coerceAtLeast(mm(6f))
        val left = rect.left + innerPadding
        val right = rect.right - innerPadding
        var top = rect.top + mm(5f)

        // فقط خودِ عنوان «اطلاعات گیرنده» (نه کل کادر) داخل یک کادر کپسولی کوچیک مشکی با
        // متن سفید رسم می‌شه - صرفاً جهت زیبایی، طبق درخواست کاربر.
        top = drawPillTitle(canvas, "اطلاعات گیرنده", fonts.bold, right = right, top = top)

        val noteLine = order.customerNote.takeIf { it.isNotBlank() }?.let { "یادداشت: $it" }
        val lines = buildList {
            add(LabelLine(order.customerName.ifBlank { "نام ثبت نشده" }, fonts.bold, 10f))
            add(LabelLine(order.address.ifBlank { "آدرس ثبت نشده" }, fonts.regular, 10f))
            add(LabelLine("کد پستی: ${order.postcode.ifBlank { "-" }}", fonts.regular, 10f))
            add(LabelLine("شماره تماس: ${order.phone.ifBlank { "-" }}", fonts.regular, 10f))
            noteLine?.let { add(LabelLine(it, fonts.regular, 9f)) }
        }
        drawLines(canvas, lines, left = left, right = right, top = top, maxHeight = rect.bottom - mm(3f) - top)
    }

    /**
     * فقط خودِ متن عنوان رو (نه کل بخش) داخل یک کادر کپسولی مشکی کوچک با متن سفید رسم
     * می‌کنه - اندازه‌ی کادر دقیقاً بر اساس عرض/ارتفاع واقعی متن حساب می‌شه، نه یک عدد ثابت.
     * top مختصات پایینِ همین کادر رو برمی‌گردونه تا خط‌های بعدی زیرش شروع بشن.
     */
    private fun drawPillTitle(canvas: Canvas, text: String, font: Typeface?, right: Float, top: Float): Float {
        val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = font
            textSize = 13f
            color = Color.WHITE
        }
        val textWidth = kotlin.math.ceil(paint.measureText(text)).toInt().coerceAtLeast(1)
        val layout = StaticLayout.Builder
            .obtain(text, 0, text.length, paint, textWidth)
            .setAlignment(Layout.Alignment.ALIGN_NORMAL)
            .setTextDirection(android.text.TextDirectionHeuristics.RTL)
            .setIncludePad(false)
            .build()

        val paddingH = mm(3f)
        val paddingV = mm(1.2f)
        val pillRect = RectF(right - textWidth - paddingH * 2, top, right, top + layout.height + paddingV * 2)
        val pillPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            style = Paint.Style.FILL
            color = Color.BLACK
        }
        canvas.drawRoundRect(pillRect, pillRect.height() / 2f, pillRect.height() / 2f, pillPaint)

        canvas.save()
        canvas.translate(pillRect.left + paddingH, pillRect.top + paddingV)
        layout.draw(canvas)
        canvas.restore()

        return pillRect.bottom + mm(2f)
    }

    private data class LabelLine(val text: String, val font: Typeface?, val sizePt: Float)

    /**
     * اگه متن به فرم «برچسب: مقدار» باشه (مثلاً «کد پستی: ۶۷۴۱۸...»)، بخش برچسب رو خاکستری
     * تیره و مقدار رو با رنگ اصلی متن رسم می‌کنه - فقط یک تغییر رنگ (نه اندازه/فونت)، پس روی
     * ارتفاع خط یا هیچ‌کدوم از ابعاد برچسب اثر نمی‌ذاره. صرفاً برای خوانایی بهتر (تفکیک بصری
     * برچسب از مقدار)، طبق درخواست کاربر برای زیباتر شدن ظاهر.
     */
    private fun styledLine(text: String, valueColor: Int): CharSequence {
        val separatorIndex = text.indexOf(": ")
        if (separatorIndex <= 0) return text
        val labelEnd = separatorIndex + 1
        return SpannableString(text).apply {
            setSpan(ForegroundColorSpan(Color.DKGRAY), 0, labelEnd, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
            setSpan(ForegroundColorSpan(valueColor), labelEnd, text.length, Spannable.SPAN_EXCLUSIVE_EXCLUSIVE)
        }
    }

    /**
     * چند خط متن رو (هرکدوم می‌تونه با StaticLayout به چند خط بصری بشکنه) پشت‌سرهم از بالا به
     * پایین می‌چینه، راست‌به‌چپ (متن فارسی). اگه از maxHeight بگذره، بقیه‌ی خط‌ها رسم نمی‌شن
     * (به‌جای اورلپ کردن روی بخش‌های دیگه‌ی برچسب).
     */
    private fun drawLines(canvas: Canvas, lines: List<LabelLine>, left: Float, right: Float, top: Float, maxHeight: Float, textColor: Int = Color.BLACK) {
        val width = (right - left).toInt().coerceAtLeast(1)
        var cursorY = top
        val bottomLimit = top + maxHeight
        for (line in lines) {
            val paint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
                typeface = line.font
                textSize = line.sizePt
                color = textColor
            }
            val content = styledLine(line.text, textColor)
            val layout = StaticLayout.Builder
                .obtain(content, 0, content.length, paint, width)
                .setAlignment(Layout.Alignment.ALIGN_NORMAL)
                .setTextDirection(android.text.TextDirectionHeuristics.RTL)
                .setLineSpacing(0f, 1f)
                .setIncludePad(false)
                .build()

            if (cursorY + layout.height > bottomLimit) break

            canvas.save()
            canvas.translate(left, cursorY)
            layout.draw(canvas)
            canvas.restore()

            cursorY += layout.height + line.sizePt * LINE_SPACING_FACTOR
        }
    }
}
