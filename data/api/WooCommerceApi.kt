package ir.jluxe.admin.data.api

import okhttp3.MultipartBody
import retrofit2.http.Body
import retrofit2.http.DELETE
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.PUT
import retrofit2.http.POST
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query

/**
 * ووکامرس به‌صورت پیش‌فرض برای هر محصول/سفارش یک آبجکت خیلی پرحجم برمی‌گردونه (توضیحات کامل
 * HTML، لینک‌های محصولات مرتبط/upsell/cross-sell، ابعاد/وزن، امتیاز/نظرات، و ده‌ها فیلد دیگه
 * که این اپ اصلاً استفاده نمی‌کنه). با `_fields` فقط همون فیلدهایی که Mappers.kt واقعاً می‌خونه
 * درخواست می‌شه - برای یک کاتالوگ بزرگ این حجم دانلود/پارس JSON رو به‌شدت کم می‌کنه که مستقیماً
 * روی سرعت لود لیست محصولات اثر داره.
 */
private const val PRODUCT_FIELDS = "id,name,status,type,sku,featured,permalink,regular_price,sale_price,manage_stock,stock_quantity,short_description,date_created,date_modified,brands,categories,images,attributes,default_attributes,meta_data"
private const val VARIATION_FIELDS = "id,sku,status,regular_price,sale_price,manage_stock,stock_quantity,attributes,weight,dimensions,image"
private const val ORDER_FIELDS = "id,number,status,total,date_created,billing,shipping,payment_method_title,shipping_total,discount_total,customer_note,line_items,shipping_lines,meta_data"

interface WooCommerceApi {
    @GET("wp-json/wc/v3/products")
    suspend fun products(
        @Query("per_page") perPage: Int = 100,
        @Query("page") page: Int = 1,
        @Query("status") status: String = "any",
        @Query("orderby") orderBy: String = "date",
        @Query("order") order: String = "desc",
        @Query("brand") brand: Long? = null,
        /** فقط برای سینک افزایشی: محصولاتی که بعد از این زمان (ISO 8601) تغییر کردن. */
        @Query("modified_after") modifiedAfter: String? = null,
        @Query("_fields") fields: String = PRODUCT_FIELDS,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String
    ): List<WooProduct>

    /**
     * فقط شناسه‌ی محصولات (بدون بقیه‌ی فیلدها) - برای سینک افزایشی لازمه تا محصولات
     * حذف‌شده تشخیص داده بشن (modified_after فقط محصولات هنوز-موجود رو برمی‌گردونه، از
     * حذف خبر نمی‌ده)، بدون این‌که کل دیتای سنگین هر محصول دوباره دانلود بشه.
     */
    @GET("wp-json/wc/v3/products")
    suspend fun productIds(
        @Query("per_page") perPage: Int = 100,
        @Query("page") page: Int = 1,
        @Query("status") status: String = "any",
        @Query("_fields") fields: String = "id",
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String
    ): List<WooProductIdOnly>

    @GET("wp-json/wc/v3/products/attributes")
    suspend fun productAttributes(
        @Query("per_page") perPage: Int = 100,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String
    ): List<WooProductAttribute>

    @GET("wp-json/wc/v3/products/attributes/{id}/terms")
    suspend fun productAttributeTerms(
        @Path("id") id: Long,
        @Query("per_page") perPage: Int = 100,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String
    ): List<WooProductAttributeTerm>

    /** ساخت یک ویژگی سراسری تازه - برای وقتی محصول هیچ ویژگی‌ای نداره و کاربر می‌خواد بدون
     * رفتن به wp-admin، یک ویژگی جدید (مثلاً «جنس») مستقیم از داخل اپ بسازه. */
    @POST("wp-json/wc/v3/products/attributes")
    suspend fun createAttribute(
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String,
        @Body attribute: WooCreateAttributeRequest
    ): WooProductAttribute

    @POST("wp-json/wc/v3/products/attributes/{id}/terms")
    suspend fun createAttributeTerm(
        @Path("id") attributeId: Long,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String,
        @Body term: WooCreateTermRequest
    ): WooProductAttributeTerm

    @GET("wp-json/wc/v3/products/categories")
    suspend fun categories(
        @Query("per_page") perPage: Int = 100,
        @Query("page") page: Int = 1,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String
    ): List<WooCategory>

    /** ساخت دسته‌بندی تازه، مستقیم از داخل اپ - بدون نیاز به wp-admin برای این کار روزمره. */
    @POST("wp-json/wc/v3/products/categories")
    suspend fun createCategory(
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String,
        @Body category: WooCreateTermRequest
    ): WooCategory

    @GET("wp-json/wc/v3/products/brands")
    suspend fun brands(
        @Query("per_page") perPage: Int = 100,
        @Query("page") page: Int = 1,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String
    ): List<WooBrand>

    /** مشابه createCategory ولی برای برند. */
    @POST("wp-json/wc/v3/products/brands")
    suspend fun createBrand(
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String,
        @Body brand: WooCreateTermRequest
    ): WooBrand

    @GET("wp-json/wc/v3/products/{id}/variations")
    suspend fun variations(
        @Path("id") productId: Long,
        @Query("per_page") perPage: Int = 100,
        @Query("page") page: Int = 1,
        @Query("_fields") fields: String = VARIATION_FIELDS,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String
    ): List<WooVariation>

    @POST("wp-json/wc/v3/products")
    suspend fun createProduct(
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String,
        @Body product: WooProductRequest
    ): WooProduct

    @PUT("wp-json/wc/v3/products/{id}")
    suspend fun updateProduct(
        @Path("id") id: Long,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String,
        @Body product: WooProductRequest
    ): WooProduct

    /**
     * پیش‌فرض force=false یعنی محصول فقط به سطل زباله‌ی ووکامرس منتقل می‌شه (قابل بازیابی از
     * wp-admin)، نه حذف قطعی - برای یک عملیات مخرب از داخل اپ موبایل، این گزینه‌ی امن‌تره.
     */
    @DELETE("wp-json/wc/v3/products/{id}")
    suspend fun deleteProduct(
        @Path("id") id: Long,
        @Query("force") force: Boolean = false,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String
    ): WooProduct

    @POST("wp-json/wc/v3/products/{productId}/variations")
    suspend fun createVariation(
        @Path("productId") productId: Long,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String,
        @Body variation: WooVariationRequest
    ): WooVariation

    @PUT("wp-json/wc/v3/products/{productId}/variations/{variationId}")
    suspend fun updateVariation(
        @Path("productId") productId: Long,
        @Path("variationId") variationId: Long,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String,
        @Body variation: WooVariationRequest
    ): WooVariation

    /** برخلاف محصول، تنوع سطل زباله (trash) نداره - باید همیشه force=true فرستاده بشه. */
    @DELETE("wp-json/wc/v3/products/{productId}/variations/{variationId}")
    suspend fun deleteVariation(
        @Path("productId") productId: Long,
        @Path("variationId") variationId: Long,
        @Query("force") force: Boolean = true,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String
    ): WooVariation

    @GET("wp-json/wc/v3/products/{id}")
    suspend fun product(
        @Path("id") id: Long,
        @Query("_fields") fields: String = PRODUCT_FIELDS,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String
    ): WooProduct

    @GET("wp-json/wc/v3/orders")
    suspend fun orders(
        @Query("per_page") perPage: Int = 100,
        @Query("page") page: Int = 1,
        @Query("orderby") orderBy: String = "date",
        @Query("order") order: String = "desc",
        @Query("_fields") fields: String = ORDER_FIELDS,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String
    ): List<WooOrder>

    @PUT("wp-json/wc/v3/orders/{id}")
    suspend fun updateOrder(
        @Path("id") id: Long,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String,
        @Body order: WooOrderRequest
    ): WooOrder

    /** یک سفارش رو جدا از لیست کامل می‌گیره - برای تازه‌کردن یک سفارش بعد از عملیاتی
     * (مثل بازپرداخت) که خودش شیء کامل سفارش رو برنمی‌گردونه. */
    @GET("wp-json/wc/v3/orders/{id}")
    suspend fun order(
        @Path("id") id: Long,
        @Query("_fields") fields: String = ORDER_FIELDS,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String
    ): WooOrder

    @GET("wp-json/wc/v3/orders/{orderId}/notes")
    suspend fun orderNotes(
        @Path("orderId") orderId: Long,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String
    ): List<WooOrderNote>

    @POST("wp-json/wc/v3/orders/{orderId}/notes")
    suspend fun createOrderNote(
        @Path("orderId") orderId: Long,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String,
        @Body note: WooCreateOrderNoteRequest
    ): WooOrderNote

    @POST("wp-json/wc/v3/orders/{orderId}/refunds")
    suspend fun createRefund(
        @Path("orderId") orderId: Long,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String,
        @Body refund: WooCreateRefundRequest
    ): WooRefund

    @Multipart
    @POST("wp-json/jluxe-admin/v1/media")
    suspend fun uploadMedia(
        @Header("X-JLuxe-Token") token: String,
        @Part file: MultipartBody.Part
    ): MediaUploadResponse

    @POST("wp-json/jluxe-admin/v1/store-lock")
    suspend fun setStoreLock(
        @Header("X-JLuxe-Token") token: String,
        @Body request: StoreLockRequest
    ): StoreLockResponse

    /** همون store-lock بالا، ولی GET - برای خوندن وضعیت واقعیِ فعلیِ سرور، نه تغییرش. باگ واقعی
     * که این رو لازم کرد: اپ فقط وقتی وضعیت رو محلی ذخیره می‌کرد که خودِ همین اپ setStoreLock
     * (POST) رو صدا بزنه؛ اگه فروشگاه از یه مسیر دیگه (مثلاً دستگاه دیگه، یا مستقیم روی سرور)
     * بسته/باز می‌شد، این اپ هیچ‌وقت متوجه نمی‌شد و همیشه آخرین مقدار محلیِ خودش (که می‌تونست
     * کاملاً منسوخ باشه) رو به‌عنوان واقعیت نشون می‌داد.
     */
    @GET("wp-json/jluxe-admin/v1/store-lock")
    suspend fun getStoreLock(
        @Header("X-JLuxe-Token") token: String
    ): StoreLockResponse

    /** تصویر اطلاعیه‌ی بالای سایت (custom_theme_options[notification_image]) - نگاه کن به
     * کامنت NotificationImageRequest. endpoint جدید سمت وردپرس لازم داره (نگاه کن به
     * AdminRepository.updateNotificationImage). */
    @POST("wp-json/jluxe-admin/v1/notification-image")
    suspend fun setNotificationImage(
        @Header("X-JLuxe-Token") token: String,
        @Body request: NotificationImageRequest
    ): NotificationImageResponse

    /** توکن FCM دستگاه رو به وردپرس می‌فرسته تا سرور بتونه موقع سفارش جدید پوش واقعی بزنه. */
    @POST("wp-json/jluxe-admin/v1/register-token")
    suspend fun registerFcmToken(
        @Header("X-JLuxe-Token") token: String,
        @Body request: FcmTokenRequest
    ): FcmTokenResponse

    /**
     * endpoint استاندارد batch ووکامرس - تا ۱۰۰ آیتم رو توی یک درخواست HTTP آپدیت می‌کنه.
     * برای تغییر قیمت گروهی استفاده می‌شه تا به‌جای یک PUT جدا برای هر محصول (که برای یک
     * برند با صدها محصول فشار زیادی به سرور میاره)، چند محصول با هم توی یک درخواست برن.
     */
    @POST("wp-json/wc/v3/products/batch")
    suspend fun batchUpdateProductPrices(
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String,
        @Body request: WooBatchPriceUpdateRequest
    ): WooBatchPriceUpdateResponse

    /** مشابه بالا ولی برای Variationهای یک محصول متغیر مشخص. */
    @POST("wp-json/wc/v3/products/{productId}/variations/batch")
    suspend fun batchUpdateVariationPrices(
        @Path("productId") productId: Long,
        @Query("consumer_key") key: String,
        @Query("consumer_secret") secret: String,
        @Body request: WooBatchPriceUpdateRequest
    ): WooBatchVariationPriceUpdateResponse

    /**
     * endpoint اصلی وردپرس (نه ووکامرس، پس بدون consumer_key/secret) - برای گرفتن نسخه‌ی
     * کوچیک‌شده‌ی چند عکس با هم (تا ۱۰۰ تا در یک درخواست). رسانه‌ی متصل به محتوای منتشرشده
     * به‌صورت پیش‌فرض عمومیه، پس نیازی به احراز هویت نداره.
     */
    @GET("wp-json/wp/v2/media")
    suspend fun mediaBatch(
        @Query("include") include: String,
        @Query("per_page") perPage: Int = 100,
        @Query("_fields") fields: String = "id,media_details"
    ): List<WooMediaItem>
}
