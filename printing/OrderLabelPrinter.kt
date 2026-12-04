package ir.jluxe.admin.printing

import android.content.Context
import android.print.PrintAttributes
import android.print.PrintManager
import ir.jluxe.admin.domain.OrderSummary

/**
 * چاپ برچسب پستی یک یا چند سفارش رو با دیالوگ چاپ استاندارد اندروید شروع می‌کنه. کاربر
 * توی همون دیالوگ پرینتر شبکه/وای‌فای خودش (مثلاً HP LaserJet) رو انتخاب می‌کنه.
 * حاشیه‌ی چاپگر عمداً صفر گذاشته شده چون OrderLabelRenderer خودش حاشیه‌ی داخلی
 * (PAGE_MARGIN_MM) رو حساب می‌کنه - اگه هم OS و هم رندرر حاشیه بدن، حاشیه‌ی نهایی دو برابر
 * و چیدمان اشتباه می‌شه.
 */
fun printOrderLabel(context: Context, order: OrderSummary) = printOrderLabels(context, listOf(order))

/** چاپ گروهی - هر صفحه‌ی A5 حداکثر ۲ سفارش (بالا/پایین) رو جا می‌ده. */
fun printOrderLabels(context: Context, orders: List<OrderSummary>) {
    if (orders.isEmpty()) return
    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
    val adapter = OrderLabelPrintDocumentAdapter(context, orders)
    val attributes = PrintAttributes.Builder()
        .setMediaSize(PrintAttributes.MediaSize.ISO_A5.asLandscape())
        .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
        .setColorMode(PrintAttributes.COLOR_MODE_MONOCHROME)
        .build()
    val jobName = if (orders.size == 1) "برچسب سفارش #${orders.first().number}" else "برچسب ${orders.size} سفارش"
    printManager.print(jobName, adapter, attributes)
}
