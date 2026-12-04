package ir.jluxe.admin.printing

import android.content.Context
import android.os.Bundle
import android.os.CancellationSignal
import android.os.ParcelFileDescriptor
import android.print.PageRange
import android.print.PrintAttributes
import android.print.PrintDocumentAdapter
import android.print.PrintDocumentInfo
import android.print.pdf.PrintedPdfDocument
import ir.jluxe.admin.domain.OrderSummary
import java.io.FileOutputStream
import java.io.IOException
import kotlin.math.ceil

/**
 * چاپ برچسب پستی سفارش(ها) روی کاغذ A5 افقی، هر صفحه حداکثر ۲ سفارش (بالا/پایین). چون
 * پرینتر هدف یک پرینتر معمولی شبکه/وای‌فای (نه پرینتر برچسب اختصاصی) هست، از چارچوب چاپ
 * استاندارد اندروید (PrintManager/PrintDocumentAdapter) استفاده می‌شه - کاربر توی دیالوگ
 * چاپ سیستم، پرینتر خودش رو انتخاب می‌کنه، بدون نیاز به هیچ SDK یا درایور اختصاصی.
 */
class OrderLabelPrintDocumentAdapter(
    private val context: Context,
    private val orders: List<OrderSummary>
) : PrintDocumentAdapter() {

    private var pdfDocument: PrintedPdfDocument? = null
    private var attributes: PrintAttributes? = null
    private val pageCount = ceil(orders.size / 2.0).toInt().coerceAtLeast(1)

    override fun onLayout(
        oldAttributes: PrintAttributes?,
        newAttributes: PrintAttributes,
        cancellationSignal: CancellationSignal?,
        callback: LayoutResultCallback,
        extras: Bundle?
    ) {
        // اگه کاربر توی دیالوگ چاپ سیستم چیزی رو عوض کنه (سایز کاغذ، حالت رنگی و ...)،
        // اندروید دوباره onLayout رو صدا می‌زنه - قبلاً pdfDocument قبلی بدون close() شدن
        // بی‌صدا overwrite می‌شد (نشتی منابع بومی/فایل موقت). الان قبل از ساخت نسخه‌ی تازه،
        // نسخه‌ی قبلی (در صورت وجود) درست بسته می‌شه.
        pdfDocument?.close()
        pdfDocument = PrintedPdfDocument(context, newAttributes)
        attributes = newAttributes
        if (cancellationSignal?.isCanceled == true) {
            callback.onLayoutCancelled()
            return
        }
        val info = PrintDocumentInfo.Builder("brchasb-post.pdf")
            .setContentType(PrintDocumentInfo.CONTENT_TYPE_DOCUMENT)
            .setPageCount(pageCount)
            .build()
        callback.onLayoutFinished(info, true)
    }

    override fun onWrite(
        pages: Array<out PageRange>?,
        destination: ParcelFileDescriptor,
        cancellationSignal: CancellationSignal?,
        callback: WriteResultCallback
    ) {
        val document = pdfDocument
        val printAttributes = attributes
        if (document == null || printAttributes == null) {
            callback.onWriteFailed("سند چاپ آماده نشد")
            return
        }
        try {
            // نکته‌ی مهم: PrintedPdfDocument.startPage() از قبل Canvas رو به اندازه‌ی
            // حاشیه‌های چاپگر (minMargins) جابه‌جا می‌کنه، یعنی مبدأ (0,0) از همون‌جا شروع
            // می‌شه، نه گوشه‌ی واقعی کاغذ. برای همین اینجا باید عرض/ارتفاع «قابل‌چاپ» (بعد
            // از کم‌کردن حاشیه‌ها) رو حساب کنیم، نه page.info.pageWidth/pageHeight خام - وگرنه
            // چیدمان بر اساس کل کاغذ حساب می‌شه ولی Canvas عملاً کوچیک‌تره و محتوا از پایین/
            // راست کاغذ بیرون می‌زنه (قطع می‌شه).
            val margins = printAttributes.minMargins
            val milsToPoints = 72f / 1000f
            val marginLeftMils = margins?.leftMils ?: 0
            val marginRightMils = margins?.rightMils ?: 0
            val marginTopMils = margins?.topMils ?: 0
            val marginBottomMils = margins?.bottomMils ?: 0
            val contentWidth = (printAttributes.mediaSize?.widthMils ?: 0) * milsToPoints -
                (marginLeftMils + marginRightMils) * milsToPoints
            val contentHeight = (printAttributes.mediaSize?.heightMils ?: 0) * milsToPoints -
                (marginTopMils + marginBottomMils) * milsToPoints

            // لوگو/فونت‌ها یک‌بار برای کل کار بارگذاری می‌شن، نه یک‌بار به‌ازای هر صفحه - برای
            // چاپ گروهی چندصفحه‌ای (چند سفارش با هم) دیگه لازم نیست همون لوگوی کوچیک بارها
            // decode بشه.
            val assets = OrderLabelRenderer.loadAssets(context)
            try {
                for (pageIndex in 0 until pageCount) {
                    if (cancellationSignal?.isCanceled == true) {
                        callback.onWriteCancelled()
                        document.close()
                        pdfDocument = null
                        return
                    }
                    val page = document.startPage(pageIndex)
                    val ordersForPage = orders.drop(pageIndex * 2).take(2)
                    OrderLabelRenderer.drawPage(
                        canvas = page.canvas,
                        pageWidth = contentWidth,
                        pageHeight = contentHeight,
                        orders = ordersForPage,
                        assets = assets
                    )
                    document.finishPage(page)
                }
            } finally {
                assets.recycle()
            }
            document.writeTo(FileOutputStream(destination.fileDescriptor))
            callback.onWriteFinished(arrayOf(PageRange.ALL_PAGES))
        } catch (e: IOException) {
            callback.onWriteFailed(e.message)
        } finally {
            document.close()
            pdfDocument = null
        }
    }

    // اگه کاربر از همون دیالوگ چاپ سیستم، بعد از onLayout ولی قبل از رسیدن به onWrite
    // (مثلاً همون لحظه‌ی اول، قبل از انتخاب پرینتر) کل کار چاپ رو لغو کنه، اندروید فقط
    // onFinish رو صدا می‌زنه - نه onWrite. قبلاً اینجا هیچ override‌ای نبود، یعنی
    // pdfDocument ساخته‌شده توی onLayout در این حالت هیچ‌وقت close() نمی‌شد.
    override fun onFinish() {
        pdfDocument?.close()
        pdfDocument = null
    }
}
