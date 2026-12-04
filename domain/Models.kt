package ir.jluxe.admin.domain

import androidx.compose.runtime.Immutable

/** زیر این تعداد موجودی، محصول به‌عنوان «موجودی کم» علامت‌گذاری می‌شه (نه ناموجود کامل). */
const val LOW_STOCK_THRESHOLD = 1

/**
 * یک عکس گالری محصول با شناسه‌ی رسانه‌اش (اگه از ووکامرس اومده باشه). نگه‌داشتن id (نه فقط
 * آدرس) لازمه چون موقع ذخیره‌ی مجدد محصول، فرستادن id به‌جای src به ووکامرس از دانلود دوباره‌ی
 * خودِ عکس (sideload) جلوگیری می‌کنه - مرحله‌ای که قبلاً *هر بار* ذخیره‌ی محصول (حتی بدون
 * تغییر عکس) برای همه‌ی عکس‌های موجود تکرار می‌شد و گاهی بی‌سروصدا شکست می‌خورد.
 */
data class ProductImageInfo(val id: Long?, val url: String)

// @Immutable عمداً - این کلاس فقط val داره و لیست‌هاش (images/variations/defaultAttributes)
// بعد از ساخته‌شدن هیچ‌جا mutate نمی‌شن (بررسی شد). بدون این annotation، Compose به‌خاطر
// List<T> بی‌قید (که خودِ اینترفیس تضمین immutability نمی‌ده) این کلاس رو "unstable" می‌دونه
// و برای تشخیص skip، به‌جای برابری ساختاری (equals - که برای data class درسته)، فقط برابری
// رفرنسی رو چک می‌کنه؛ چون هر emission از Room یک instance تازه می‌سازه (حتی برای محصول
// بدون تغییر)، این یعنی ProductCardItem هیچ‌وقت واقعاً skip نمی‌شد، حتی برای ردیف‌های
// دست‌نخورده. تایید شده با Compose Compiler Metrics (build/compose_reports).
@Immutable
data class ProductSummary(
    val id: Long,
    val name: String,
    val sku: String,
    val type: String,
    val regularPrice: String,
    val salePrice: String,
    val stockQuantity: Int?,
    val manageStock: Boolean,
    val featured: Boolean,
    val isSpecialSale: Boolean,
    val status: String,
    val shortDescription: String,
    val brand: String,
    val imageUrl: String?,
    val images: List<ProductImageInfo> = emptyList(),
    val variations: List<ProductVariationSummary> = emptyList(),
    val category: String = "",
    val createdAt: Long = 0L,
    val permalink: String = "",
    /**
     * شناسه‌ی رسانه‌ی اولین عکس - جدا از `images` نگه داشته می‌شه چون توی مسیر سبک (لیست
     * محصولات) `images` عمداً خالیه (نیازی به parse کردن imagesJson برای هر ردیف نیست)، ولی
     * کارت محصول برای lookup تصویر کوچیک‌شده (thumbnails) فقط همین یک id رو لازم داره.
     */
    val firstImageId: Long? = null,
    /**
     * قیمت/موجودی «مؤثر» برای نمایش - برای محصول ساده همون regularPrice/salePrice/
     * manageStock/stockQuantی هستن، برای محصول متغیر از روی ارزان‌ترین تنوع/مجموع موجودی
     * تنوع‌ها محاسبه و توی toEntity() یک‌بار ذخیره می‌شن (نه هر بار از variations خام).
     * عمداً از regularPrice/salePrice/manageStock/stockQuantity جدا نگه داشته می‌شن - اون‌ها
     * دقیقاً همون مقداریه که ووکامرس گزارش می‌ده و موقع ذخیره‌ی مجدد محصول باید بدون تغییر
     * فرستاده بشه؛ قاطی‌کردنشون با مقدار مؤثر می‌تونست موقع ذخیره یک محصول متغیر، قیمت
     * سطح-محصول اشتباه به ووکامرس بفرسته.
     */
    val displayRegularPrice: Double = 0.0,
    val displaySalePrice: Double? = null,
    val displayManageStock: Boolean = false,
    val displayStockQuantity: Int = 0,
    /**
     * مقدار پیش‌فرض فرم ووکامرس (default_attributes) - یک ورودی برای هر ویژگیِ محصول متغیر که
     * پیش‌فرض داره (مثلاً هم رنگ هم سایز)، نه فقط اولی. قبلاً فقط اولین ویژگی نگه داشته می‌شد
     * که هم توی UI مقدار پیش‌فرض بقیه‌ی ویژگی‌ها اصلاً دیده نمی‌شد، هم موقع ذخیره (چون ووکامرس
     * کل آرایه‌ی default_attributes رو جایگزین می‌کنه نه merge) پیش‌فرض بقیه‌ی ویژگی‌ها پاک می‌شد.
     */
    val defaultAttributes: List<ProductDefaultAttribute> = emptyList()
)

/**
 * یک ورودی از default_attributes ووکامرس. id فقط برای ویژگی‌های سراسری/تاکسونومی پر می‌شه
 * (برای match کردن دقیق با ProductAttributeOption، چون name/option بسته به سراسری بودن یا
 * نبودن ویژگی می‌تونه اسلاگ یا اسم نمایشی باشه).
 */
data class ProductDefaultAttribute(
    val id: Long?,
    val name: String,
    val option: String
)

data class ProductDimensions(
    val length: String = "",
    val width: String = "",
    val height: String = ""
)

@Immutable
data class ProductVariationSummary(
    val id: Long,
    val parentId: Long,
    val name: String,
    val sku: String,
    val regularPrice: String,
    val salePrice: String,
    val stockQuantity: Int?,
    val manageStock: Boolean,
    val status: String,
    val weight: String = "",
    val dimensions: ProductDimensions = ProductDimensions(),
    val imageUrl: String? = null,
    /**
     * شناسه‌ی رسانه‌ی همین عکس روی ووکامرس، اگه شناخته‌شده باشه. موقع ذخیره باید همین id
     * فرستاده بشه نه src - وگرنه ووکامرس هر بار (حتی فقط با تغییر قیمت/موجودی همین تنوع)
     * دوباره عکس رو از روی آدرس خودش دانلود (sideload) و یک رسانه‌ی تکراری جدید می‌سازه.
     */
    val imageId: Long? = null,
    /** جفت (نام ویژگی، مقدار انتخاب‌شده) برای این تنوع، مثلاً "رنگ" به "قرمز". برای تعیین مقدار پیش‌فرض محصول متغیر استفاده می‌شه. */
    val attributes: List<Pair<String, String>> = emptyList()
)

// : java.io.Serializable اضافه شده تا AddProductScreen بتونه selectedAttribute رو با
// rememberSaveable نگه داره (وگرنه چرخش صفحه/تغییر پیکربندی وسط ساخت محصول متغیر، ویژگیِ
// انتخاب‌شده رو پاک می‌کرد).
@Immutable
data class ProductAttributeOption(
    val id: Long,
    val name: String,
    val slug: String,
    val options: List<String>,
    /**
     * اسلاگ هر ترم، دقیقاً هم‌ایندکس با options (یعنی optionSlugs[i] اسلاگ واقعی options[i]
     * توی ووکامرسه). فقط برای ویژگی‌های سراسری/تاکسونومی (که این کلاس اصلاً برای اونهاست،
     * چون از /products/attributes میان) پر می‌شه. لازمه چون ووکامرس برای default_attributes
     * مقدار option رو با اسلاگ ترم می‌خونه/می‌نویسه، نه اسم نمایشی - در حالی که خودِ
     * Variationها (WooVariation.attributes) اسم نمایشی رو برمی‌گردونن، نه اسلاگ. بدون این
     * نگاشت، مقدار پیش‌فرض هم درست نمایش داده نمی‌شه هم موقع تغییر توی ووکامرس ثبت نمی‌شه.
     */
    val optionSlugs: List<String> = emptyList()
) : java.io.Serializable

data class ProductCategoryOption(
    val id: Long,
    val name: String,
    val slug: String
)

data class ProductBrandOption(
    val id: Long,
    val name: String,
    val slug: String
)

data class ProductVariationDraft(
    val option: String,
    val regularPrice: String,
    val salePrice: String,
    val manageStock: Boolean = true,
    val stockQuantity: Int,
    /** ایندکس عکس این تنوع توی لیست تصاویر محصول (تصویر اصلی + گالری) که برای آپلود فرستاده
     * شده - null یعنی این تنوع عکس اختصاصی نداره (از عکس محصول والد استفاده می‌شه). */
    val imageIndex: Int? = null,
    /**
     * اسلاگ واقعی این مقدار (ترم) توی تاکسونومی ووکامرس - نه اسم نمایشی. ووکامرس برای
     * اتصال درست تنوع به مقدارش (مخصوصاً وقتی مقدار فارسی/غیرلاتینه) این رو با اسلاگ می‌خونه
     * نه اسم نمایشی؛ اگه اینجا اسم نمایشی فرستاده بشه، تنوع ساخته می‌شه (قیمت/موجودی/عکسش
     * درسته) ولی به‌درستی به مقدار متناظرش وصل نمی‌شه، پس روی فروشگاه اصلاً قابل‌انتخاب
     * نمی‌شه. مقدار null یعنی اسلاگ هنوز شناخته‌شده نیست (مثلاً موقع ساخت پیش‌نویس، قبل از
     * اینکه ویژگی/مقدار تازه واقعاً روی ووکامرس ساخته و اسلاگ واقعی‌اش مشخص بشه) - در این
     * حالت createProductFlow قبل از ارسال، این مقدار رو با اسلاگ واقعی پر می‌کنه.
     */
    val optionSlug: String? = null
)

@Immutable
data class OrderSummary(
    val id: Long,
    val number: String,
    val status: String,
    val total: String,
    val dateCreated: String,
    val customerName: String,
    val phone: String,
    val email: String,
    val address: String,
    val postcode: String,
    val paymentMethod: String,
    val shippingMethod: String,
    val shippingTotal: String,
    val discountTotal: String,
    val customerNote: String,
    val items: List<OrderItem>,
    val metaData: List<Pair<String, String>> = emptyList(),
    /** توی مسیر سبک (لیست سفارشات) items خالیه - این عدد از قبل (toEntity) محاسبه‌شده رو
     * برای نمایش «N قلم» بدون نیاز به parse کردن itemsJson می‌ده. */
    val itemCount: Int = 0
)

/** یادداشت سفارش (داخلی، نه ایمیل به مشتری) - برای هماهنگی/گزارش، مستقیم از داخل اپ. */
data class OrderNote(
    val id: Long,
    val author: String,
    val note: String,
    val dateCreated: String
)

@Immutable
data class OrderItem(
    val name: String,
    val quantity: Int,
    val total: String,
    val sku: String = "",
    val price: String = "",
    val productId: Long? = null,
    val variationId: Long? = null,
    /** جفت (نام ویژگی، مقدار انتخاب‌شده) مثل "رنگ" به "قرمز" - از meta_data خودِ سفارش سمت ووکامرس. */
    val attributes: List<Pair<String, String>> = emptyList()
)

/**
 * پروفایل مشتری برای CRM - کاملاً از روی سفارش‌های همون شماره‌تلفن محاسبه می‌شه (نه یک
 * موجودیت جدا تو ووکامرس، که اصلاً چنین مفهومی نداره)، به‌علاوه‌ی stage/tags/note که محلی و
 * فقط این اپ نگه می‌داره. نگاه کن به MainViewModel.customers برای نحوه‌ی محاسبه.
 */
@Immutable
data class CustomerProfile(
    val phone: String,
    val name: String,
    val email: String,
    val orderCount: Int,
    val totalSpent: Double,
    val firstPurchaseAt: String,
    val lastPurchaseAt: String,
    val stage: String = "new",
    val tags: List<String> = emptyList(),
    val note: String = ""
)

/** یک بنر اطلاعیه‌ی قبلاً تنظیم‌شده (متنی یا عکس آپلودی) - برای استفاده‌ی مجدد/حذف از تاریخچه‌ی محلی. */
@Immutable
data class SavedBanner(
    val id: Long,
    val imageUrl: String,
    val label: String,
    val createdAt: Long
)

data class StoreSettings(
    val isClosed: Boolean,
    val notice: String
)

data class ProductDraft(
    val name: String,
    val slug: String = "",
    val sku: String,
    val type: String,
    val regularPrice: String,
    val salePrice: String,
    val manageStock: Boolean = true,
    val stockQuantity: Int,
    val shortDescription: String,
    val description: String = "",
    val status: String,
    val featured: Boolean,
    val isSpecialSale: Boolean,
    val imageUrls: List<String>,
    val attributeId: Long?,
    val attributeName: String,
    val attributeOptions: List<String>,
    val variations: List<ProductVariationDraft>,
    val categoryId: Long? = null,
    val brandId: Long? = null
)

/** پیشرفت عملیات تغییر قیمت گروهی (تعداد آیتم پردازش‌شده از کل، برای نمایش نوار پیشرفت). */
data class BulkPriceProgress(val processed: Int, val total: Int)

/** نتیجه‌ی یک سینک محصولات (کامل یا افزایشی) - برای نمایش آمار به کاربر بعد از رفرش. */
data class ProductSyncStats(
    val newCount: Int,
    val updatedCount: Int,
    val deletedCount: Int,
    val skippedCount: Int,
    val durationMs: Long,
    val wasIncremental: Boolean
)

data class SalesReport(
    val todayOrders: Int = 0,
    val todayTotal: Long = 0,
    val weekOrders: Int = 0,
    val weekTotal: Long = 0,
    val monthOrders: Int = 0,
    val monthTotal: Long = 0,
    val allOrders: Int = 0,
    val allTotal: Long = 0
)
