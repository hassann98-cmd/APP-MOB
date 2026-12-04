package ir.jluxe.admin.data.api

import com.google.gson.annotations.SerializedName

/** پاسخ سبک _fields=id برای سینک افزایشی - فقط برای تشخیص محصولات حذف‌شده لازمه. */
data class WooProductIdOnly(val id: Long)

/**
 * پاسخ endpoint اصلی وردپرس (wp/v2/media، نه ووکامرس) - برای گرفتن آدرس نسخه‌ی کوچیک‌شده‌ی
 * (thumbnail/medium) هر عکس محصول. ووکامرس توی images.src همیشه فایل با سایز کامل آپلود رو
 * برمی‌گردونه، نه هیچ نسخه‌ی کوچیک‌تری - برای لیست محصولات (که ده‌ها عکس هم‌زمان لود می‌شه)
 * این باعث دانلود/decode غیرضروری حجم زیاد می‌شه.
 */
data class WooMediaItem(
    val id: Long,
    @SerializedName("media_details") val mediaDetails: WooMediaDetails? = null
)

data class WooMediaDetails(
    val sizes: Map<String, WooMediaSize>? = null
)

data class WooMediaSize(
    @SerializedName("source_url") val sourceUrl: String? = null
)

data class WooImage(
    val id: Long? = null,
    val src: String? = null
)

data class WooDimensions(
    val length: String? = null,
    val width: String? = null,
    val height: String? = null
)

data class WooMetaData(
    val id: Long? = null,
    val key: String? = null,
    val value: Any? = null,
    // ووکامرس این دو تا رو مخصوص نمایش به کاربر می‌سازه (مثلاً key خام ممکنه "attribute_رنگ"
    // باشه ولی display_key همون "رنگ" تمیزه) - برای نمایش اسم/مقدار ویژگی انتخابی سفارش
    // (رنگ/سایز/...) این دو تا رو باید ترجیح داد، نه key/value خام رو.
    @SerializedName("display_key") val displayKey: String? = null,
    @SerializedName("display_value") val displayValue: Any? = null
)

data class WooAttribute(
    val id: Long? = null,
    val name: String? = null,
    val slug: String? = null,
    val option: String? = null,
    val options: List<String>? = null,
    val variation: Boolean? = null,
    val visible: Boolean? = null
)

data class WooProductAttribute(
    val id: Long,
    val name: String,
    val slug: String
)

data class WooProductAttributeTerm(
    val id: Long,
    val name: String,
    val slug: String
)

/** ساخت یک ویژگی سراسری تازه‌ی ووکامرس (Products → Attributes) - type=select یعنی همون
 * حالت پیش‌فرض/معمول (نه رنگ/تصویر خاص). */
data class WooCreateAttributeRequest(
    val name: String,
    val type: String = "select",
    @SerializedName("order_by") val orderBy: String = "menu_order",
    @SerializedName("has_archives") val hasArchives: Boolean = false
)

data class WooCreateTermRequest(val name: String)

data class WooCategory(
    val id: Long,
    val name: String,
    val slug: String,
    val count: Int = 0
)

data class WooBrand(
    val id: Long,
    val name: String,
    val slug: String,
    val count: Int = 0
)

/** برای ارسال id دسته‌بندی/برند در بدنه‌ی درخواست ساخت/ویرایش محصول: {"id": 123} */
data class WooIdRef(val id: Long)

/** مقدار پیش‌فرض یک ویژگی محصول متغیر، مثلاً {"name": "رنگ", "option": "قرمز"}. */
data class WooDefaultAttribute(
    val id: Long? = null,
    val name: String? = null,
    val option: String? = null
)

data class WooProduct(
    val id: Long,
    val name: String,
    val status: String = "publish",
    val type: String = "simple",
    val sku: String? = null,
    val featured: Boolean = false,
    val permalink: String? = null,
    @SerializedName("regular_price") val regularPrice: String? = null,
    @SerializedName("sale_price") val salePrice: String? = null,
    @SerializedName("manage_stock") val manageStock: Boolean = false,
    @SerializedName("stock_quantity") val stockQuantity: Int? = null,
    @SerializedName("short_description") val shortDescription: String? = null,
    @SerializedName("date_created") val dateCreated: String? = null,
    @SerializedName("date_modified") val dateModified: String? = null,
    val brands: List<WooProductAttributeTerm> = emptyList(),
    val categories: List<WooProductAttributeTerm> = emptyList(),
    val images: List<WooImage> = emptyList(),
    val attributes: List<WooAttribute> = emptyList(),
    @SerializedName("default_attributes") val defaultAttributes: List<WooDefaultAttribute> = emptyList(),
    @SerializedName("meta_data") val metaData: List<WooMetaData> = emptyList()
)

data class WooVariation(
    val id: Long,
    val sku: String? = null,
    val status: String = "publish",
    @SerializedName("regular_price") val regularPrice: String? = null,
    @SerializedName("sale_price") val salePrice: String? = null,
    @SerializedName("manage_stock") val manageStock: Boolean = false,
    @SerializedName("stock_quantity") val stockQuantity: Int? = null,
    val attributes: List<WooAttribute> = emptyList(),
    val weight: String? = null,
    val dimensions: WooDimensions? = null,
    val image: WooImage? = null
)

data class WooProductRequest(
    val name: String? = null,
    val slug: String? = null,
    val sku: String? = null,
    val type: String? = "simple",
    val status: String? = null,
    val featured: Boolean? = null,
    @SerializedName("regular_price") val regularPrice: String? = null,
    @SerializedName("sale_price") val salePrice: String? = null,
    @SerializedName("manage_stock") val manageStock: Boolean? = null,
    @SerializedName("stock_quantity") val stockQuantity: Int? = null,
    @SerializedName("short_description") val shortDescription: String? = null,
    val description: String? = null,
    val images: List<WooImage>? = null,
    val attributes: List<WooAttribute>? = null,
    val categories: List<WooIdRef>? = null,
    val brands: List<WooIdRef>? = null,
    @SerializedName("default_attributes") val defaultAttributes: List<WooDefaultAttribute>? = null,
    @SerializedName("meta_data") val metaData: List<WooMetaData>? = null
)

data class WooVariationRequest(
    val status: String? = null,
    @SerializedName("regular_price") val regularPrice: String? = null,
    @SerializedName("sale_price") val salePrice: String? = null,
    @SerializedName("manage_stock") val manageStock: Boolean? = null,
    @SerializedName("stock_quantity") val stockQuantity: Int? = null,
    val attributes: List<WooAttribute>? = null,
    val weight: String? = null,
    val dimensions: WooDimensions? = null,
    val image: WooImage? = null
)

data class WooOrder(
    val id: Long,
    val number: String,
    val status: String,
    val total: String,
    @SerializedName("date_created") val dateCreated: String,
    val billing: WooAddress,
    val shipping: WooAddress,
    @SerializedName("payment_method_title") val paymentMethodTitle: String? = null,
    @SerializedName("shipping_total") val shippingTotal: String? = null,
    @SerializedName("discount_total") val discountTotal: String? = null,
    @SerializedName("customer_note") val customerNote: String? = null,
    @SerializedName("line_items") val lineItems: List<WooLineItem>,
    @SerializedName("shipping_lines") val shippingLines: List<WooShippingLine> = emptyList(),
    @SerializedName("meta_data") val metaData: List<WooMetaData> = emptyList()
)

data class WooOrderRequest(
    val status: String? = null,
    @SerializedName("meta_data") val metaData: List<WooMetaData>? = null
)

data class WooOrderNote(
    val id: Long,
    val author: String? = null,
    @SerializedName("date_created") val dateCreated: String? = null,
    val note: String,
    @SerializedName("customer_note") val customerNote: Boolean = false
)

/** customer_note=false یعنی این یادداشت فقط داخلی/خصوصیه، برای مشتری ایمیل نمی‌شه - یادداشت
 * داخلی همون چیزیه که این اپ لازم داره (مثلاً دلیل تاخیر یا هماهنگی با انبار). */
data class WooCreateOrderNoteRequest(
    val note: String,
    @SerializedName("customer_note") val customerNote: Boolean = false
)

data class WooRefund(
    val id: Long,
    val amount: String? = null,
    val reason: String? = null
)

/**
 * api_refund=false چون این فروشگاه از درگاهی که از طریق API ووکامرس قابل استرداد خودکار
 * باشه استفاده نمی‌کنه (شتاب/کارت‌به‌کارت دستیه) - این درخواست فقط بازپرداخت رو توی ووکامرس
 * *ثبت* می‌کنه (برای گزارش/حسابداری و تغییر وضعیت سفارش)، مبلغ واقعی باید جدا و دستی به
 * حساب مشتری برگرده.
 */
data class WooCreateRefundRequest(
    val amount: String,
    val reason: String? = null,
    @SerializedName("api_refund") val apiRefund: Boolean = false
)

data class WooAddress(
    @SerializedName("first_name") val firstName: String? = null,
    @SerializedName("last_name") val lastName: String? = null,
    val address_1: String? = null,
    val address_2: String? = null,
    val city: String? = null,
    val state: String? = null,
    val postcode: String? = null,
    val phone: String? = null,
    val email: String? = null
) {
    fun fullName(): String = listOfNotNull(firstName, lastName).joinToString(" ").ifBlank { "بدون نام" }
    fun fullAddress(): String = listOfNotNull(state, city, address_1, address_2, postcode)
        .filter { it.isNotBlank() }
        .joinToString("، ")
}

data class WooLineItem(
    val name: String,
    val quantity: Int,
    val total: String,
    val sku: String? = null,
    val price: Double? = null,
    @SerializedName("product_id") val productId: Long? = null,
    @SerializedName("variation_id") val variationId: Long? = null,
    @SerializedName("meta_data") val metaData: List<WooMetaData> = emptyList()
)

data class WooShippingLine(
    @SerializedName("method_title") val methodTitle: String? = null,
    val total: String? = null
)

data class WooSettingOption(
    val id: String,
    val label: String? = null,
    val value: String? = null
)

data class WooSettingUpdate(
    val value: String
)

data class MediaUploadResponse(
    val id: Long? = null,
    @SerializedName("source_url") val sourceUrl: String? = null,
    val url: String? = null
)

data class StoreLockRequest(
    val closed: Boolean,
    val message: String
)

data class StoreLockResponse(
    val closed: Boolean,
    val message: String
)

/**
 * تصویر اطلاعیه‌ی بالای سایت - جدا از StoreLockRequest بالا (اون پیام متنی «فروشگاه
 * بسته/باز»ه، این یه فیلد کاملاً جدا و بی‌ربط تو تنظیمات قالبه: custom_theme_options
 * [notification_image] که سایت (Boom SPA) به‌عنوان بنر بالای صفحه نمایش می‌ده. تایید شده
 * مستقیم از کد HTML صفحه‌ی تنظیمات قالب (نه حدس).
 */
data class NotificationImageRequest(@SerializedName("image_url") val imageUrl: String)
data class NotificationImageResponse(val success: Boolean = false, @SerializedName("notification_image") val notificationImage: String? = null)

data class FcmTokenRequest(val token: String)

data class FcmTokenResponse(val registered: Boolean = false)

/** یک آیتم توی درخواست batch قیمت - فقط id + قیمت‌های جدید، بقیه‌ی فیلدهای محصول دست‌نخورده می‌مونن. */
data class WooPriceUpdateItem(
    val id: Long,
    @SerializedName("regular_price") val regularPrice: String? = null,
    @SerializedName("sale_price") val salePrice: String? = null
)

data class WooBatchPriceUpdateRequest(val update: List<WooPriceUpdateItem>)

data class WooBatchPriceUpdateResponse(val update: List<WooProduct> = emptyList())

data class WooBatchVariationPriceUpdateResponse(val update: List<WooVariation> = emptyList())
