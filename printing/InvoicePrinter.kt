package ir.jluxe.admin.printing

import android.content.Context
import android.graphics.BitmapFactory
import android.print.PrintAttributes
import android.print.PrintManager
import android.util.Base64
import android.webkit.WebView
import android.webkit.WebViewClient
import ir.jluxe.admin.R
import ir.jluxe.admin.domain.OrderSummary
import ir.jluxe.admin.ui.UiFormatters
import java.io.ByteArrayOutputStream

/**
 * چاپ/ذخیره‌ی فاکتور سفارش با دیالوگ چاپ استاندارد اندروید - دقیقاً همون مسیر
 * printOrderLabels (PrintManager)، ولی به‌جای رندر دستی روی Canvas (مثل برچسب پستی)، از
 * WebView.createPrintDocumentAdapter() استفاده می‌شه: چون فاکتور یک جدول با تعداد ردیف
 * متغیره (بسته به تعداد اقلام سفارش)، چیدمانش با HTML/CSS ساده‌تر و مطمئن‌تر از محاسبه‌ی
 * دستی مختصات هر ردیف روی Canvas‌ه. کاربر تو همون دیالوگ چاپ می‌تونه «ذخیره به PDF» رو هم
 * به‌عنوان پرینتر انتخاب کنه - یعنی همین مسیر، خروجی PDF هم می‌ده، بدون نیاز به کتابخونه‌ی جدا.
 */
fun printOrderInvoice(context: Context, order: OrderSummary) {
    val printManager = context.getSystemService(Context.PRINT_SERVICE) as? PrintManager ?: return
    val webView = WebView(context)
    webView.webViewClient = object : WebViewClient() {
        override fun onPageFinished(view: WebView, url: String?) {
            val adapter = view.createPrintDocumentAdapter("فاکتور سفارش #${order.number}")
            val attributes = PrintAttributes.Builder()
                .setMediaSize(PrintAttributes.MediaSize.ISO_A4)
                .setResolution(PrintAttributes.Resolution("pdf", "pdf", 300, 300))
                .setMinMargins(PrintAttributes.Margins.NO_MARGINS)
                .build()
            printManager.print("فاکتور سفارش #${order.number}", adapter, attributes)
        }
    }
    webView.loadDataWithBaseURL(null, buildInvoiceHtml(context, order), "text/html", "UTF-8", null)
}

/** لوگوی واقعی فروشگاه (res/drawable/logo.png) رو به data URI تبدیل می‌کنه تا مستقیم توی HTML
 * فاکتور (بدون نیاز به baseURL/مسیر فایل جدا) قرار بگیره - قبلاً به‌جای لوگو فقط متن ساده‌ی
 * «JLuxe» بالای فاکتور نوشته می‌شد. */
private fun logoDataUri(context: Context): String? {
    val bitmap = runCatching { BitmapFactory.decodeResource(context.resources, R.drawable.logo) }.getOrNull() ?: return null
    val bytes = ByteArrayOutputStream().use { out ->
        bitmap.compress(android.graphics.Bitmap.CompressFormat.PNG, 100, out)
        out.toByteArray()
    }
    return "data:image/png;base64,${Base64.encodeToString(bytes, Base64.NO_WRAP)}"
}

private fun buildInvoiceHtml(context: Context, order: OrderSummary): String {
    val logoUri = logoDataUri(context)
    val itemRows = order.items.joinToString("") { item ->
        val unitPrice = item.price.toDoubleOrNull() ?: (item.total.toDoubleOrNull()?.let { it / item.quantity.coerceAtLeast(1) } ?: 0.0)
        val lineTotal = item.total.toDoubleOrNull() ?: 0.0
        """
        <tr>
            <td>${item.name.htmlEscaped()}${if (item.sku.isNotBlank()) "<br><span class='muted'>SKU: ${item.sku.htmlEscaped()}</span>" else ""}</td>
            <td class="num">${item.quantity}</td>
            <td class="num">${UiFormatters.formatPrice(unitPrice)}</td>
            <td class="num">${UiFormatters.formatPrice(lineTotal)}</td>
        </tr>
        """.trimIndent()
    }
    val shippingTotal = order.shippingTotal.toDoubleOrNull() ?: 0.0
    val discountTotal = order.discountTotal.toDoubleOrNull() ?: 0.0
    val grandTotal = order.total.toDoubleOrNull() ?: 0.0
    val dateText = UiFormatters.formatDate(UiFormatters.parseWooDate(order.dateCreated))

    return """
    <!DOCTYPE html>
    <html dir="rtl" lang="fa">
    <head>
    <meta charset="UTF-8">
    <style>
        body { font-family: Tahoma, sans-serif; padding: 28px; color: #1b1f23; font-size: 13px; }
        .header { display: flex; justify-content: space-between; align-items: flex-start; border-bottom: 2px solid #3B4FE0; padding-bottom: 14px; margin-bottom: 18px; }
        .store-logo { height: 48px; max-width: 180px; object-fit: contain; margin-bottom: 6px; }
        .store-name { font-size: 22px; font-weight: bold; color: #3B4FE0; margin: 0; }
        .store-info { color: #555; font-size: 12px; margin-top: 4px; line-height: 1.6; }
        .invoice-title { text-align: left; }
        .invoice-title h2 { margin: 0; font-size: 18px; }
        .invoice-title .num { color: #3B4FE0; font-weight: bold; }
        .section { margin-bottom: 16px; }
        .grid { display: flex; justify-content: space-between; gap: 20px; margin-bottom: 18px; }
        .box { flex: 1; background: #F3F4FD; border-radius: 10px; padding: 12px 14px; }
        .box h3 { margin: 0 0 6px; font-size: 13px; color: #3B4FE0; }
        .box p { margin: 2px 0; }
        table { width: 100%; border-collapse: collapse; margin-bottom: 14px; }
        th { background: #3B4FE0; color: white; padding: 8px 10px; text-align: right; font-size: 12px; }
        td { padding: 8px 10px; border-bottom: 1px solid #e5e7eb; font-size: 12.5px; }
        td.num, th.num { text-align: left; }
        .muted { color: #888; font-size: 11px; }
        .totals { width: 280px; margin-right: auto; }
        .totals div { display: flex; justify-content: space-between; padding: 4px 0; }
        .totals .grand { font-weight: bold; font-size: 15px; border-top: 2px solid #3B4FE0; padding-top: 8px; margin-top: 6px; color: #3B4FE0; }
        .footer { margin-top: 24px; text-align: center; color: #999; font-size: 11px; }
    </style>
    </head>
    <body>
        <div class="header">
            <div>
                ${if (logoUri != null) "<img class='store-logo' src='$logoUri' alt='${StoreLabelInfo.NAME}'>" else "<p class=\"store-name\">${StoreLabelInfo.NAME}</p>"}
                <div class="store-info">
                    ${StoreLabelInfo.ADDRESS}<br>
                    کدپستی: ${StoreLabelInfo.POSTCODE} &nbsp;|&nbsp; تلفن: ${StoreLabelInfo.PHONE}
                </div>
            </div>
            <div class="invoice-title">
                <h2>فاکتور فروش</h2>
                <div class="num">سفارش #${order.number}</div>
                <div class="muted">${dateText} &nbsp;|&nbsp; ${UiFormatters.formatOrderStatus(order.status)}</div>
            </div>
        </div>

        <div class="grid">
            <div class="box">
                <h3>مشخصات خریدار</h3>
                <p>${order.customerName.htmlEscaped()}</p>
                <p>${order.phone.htmlEscaped()}</p>
                ${if (order.email.isNotBlank()) "<p>${order.email.htmlEscaped()}</p>" else ""}
                <p>${order.address.htmlEscaped()}</p>
            </div>
            <div class="box">
                <h3>پرداخت و ارسال</h3>
                <p>روش پرداخت: ${order.paymentMethod.htmlEscaped()}</p>
                <p>روش ارسال: ${order.shippingMethod.htmlEscaped()}</p>
            </div>
        </div>

        <table>
            <tr>
                <th>محصول</th>
                <th class="num">تعداد</th>
                <th class="num">قیمت واحد</th>
                <th class="num">جمع</th>
            </tr>
            $itemRows
        </table>

        <div class="totals">
            <div><span>جمع اقلام</span><span>${UiFormatters.formatPrice(order.items.sumOf { it.total.toDoubleOrNull() ?: 0.0 })} تومان</span></div>
            ${if (shippingTotal > 0) "<div><span>هزینه ارسال</span><span>${UiFormatters.formatPrice(shippingTotal)} تومان</span></div>" else ""}
            ${if (discountTotal > 0) "<div><span>تخفیف</span><span>-${UiFormatters.formatPrice(discountTotal)} تومان</span></div>" else ""}
            <div class="grand"><span>مبلغ نهایی</span><span>${UiFormatters.formatPrice(grandTotal)} تومان</span></div>
        </div>

        ${if (order.customerNote.isNotBlank()) "<div class='section'><b>یادداشت مشتری:</b> ${order.customerNote.htmlEscaped()}</div>" else ""}

        <div class="footer">این فاکتور به‌صورت خودکار از اپ مدیریت ${StoreLabelInfo.NAME} تولید شده است.</div>
    </body>
    </html>
    """.trimIndent()
}

private fun String.htmlEscaped(): String =
    replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;").replace("\"", "&quot;")
