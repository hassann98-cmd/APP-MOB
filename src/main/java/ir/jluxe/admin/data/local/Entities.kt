package ir.jluxe.admin.data.local

import androidx.room.Entity
import androidx.room.Index
import androidx.room.PrimaryKey

// ایندکس روی name چون observeProducts() همیشه ORDER BY name می‌زنه - بدون ایندکس این یک
// full table scan + sort سمت SQLite‌ه که با کاتالوگ بزرگ محسوس می‌شه.
@Entity(tableName = "products", indices = [Index("name")])
data class ProductEntity(
    @PrimaryKey val id: Long,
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
    val category: String = "",
    val createdAt: Long = 0L,
    val imageUrl: String?,
    val imagesJson: String = "[]",
    val variationsJson: String,
    val permalink: String = "",
    val defaultAttributesJson: String = "[]",
    // ستون‌های denormalize‌شده‌ی زیر عمداً محاسبه‌شده در toEntity() (زمان نوشتن) ذخیره می‌شن،
    // نه از variationsJson موقع خوندن - چون لیست محصولات (observeProducts) قرار نیست دیگه
    // variationsJson/imagesJson رو برای هر ردیف parse کنه (هزینه‌ی اندازه‌گیری‌شده که با هر
    // نوشتن تکی روی کل جدول تکرار می‌شد). مقدار خامِ regularPrice/salePrice/manageStock/
    // stockQuantity بالا عمداً دست‌نخورده می‌مونه (همون چیزی‌ست که ووکامرس برمی‌گردونه و موقع
    // ذخیره‌ی مجدد فرستاده می‌شه) - این‌ها فقط برای نمایش/فیلتر لیستن.
    val firstImageId: Long? = null,
    val displayRegularPrice: Double = 0.0,
    val displaySalePrice: Double? = null,
    val displayManageStock: Boolean = false,
    val displayStockQuantity: Int = 0
)

// مشابه بالا - observeOrders() همیشه ORDER BY dateCreated DESC می‌زنه.
@Entity(tableName = "orders", indices = [Index("dateCreated")])
data class OrderEntity(
    @PrimaryKey val id: Long,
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
    val itemsJson: String,
    val metaDataJson: String = "[]",
    // denormalize‌شده در toEntity() (زمان نوشتن) - مثل firstImageId/display* روی ProductEntity،
    // برای این‌که لیست سفارشات دیگه نیازی به parse کردن itemsJson برای هر ردیف نداشته باشه
    // فقط برای شمارش تعداد اقلام کارت لیست.
    val itemCount: Int = 0
)

@Entity(tableName = "store_settings")
data class StoreSettingsEntity(
    @PrimaryKey val id: Int = 1,
    val isClosed: Boolean,
    val notice: String
)

// دسته‌بندی/برند قبلاً فقط توی StateFlow حافظه‌ای MainViewModel نگه داشته می‌شدن (نه Room)،
// یعنی با کشته‌شدن پروسه‌ی اپ (نه فقط بستن UI) خالی می‌شدن و تا refresh بعدی دیده نمی‌شدن.
// الان مثل محصولات/سفارشات کش می‌شن تا واقعاً پایدار بمونن.
@Entity(tableName = "categories")
data class CategoryEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val slug: String
)

@Entity(tableName = "brands")
data class BrandEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val slug: String
)

/**
 * جدول جدا (نه بخشی از StoreSettingsEntity) عمداً - StoreSettingsEntity هر بار کامل
 * جایگزین (REPLACE) می‌شه، پس اگه lastProductSyncAt رو همونجا می‌ذاشتیم، هر ذخیره‌ی تنظیمات
 * قفل فروشگاه (که entity رو از صفر با مقادیر پیش‌فرض می‌سازه) این فیلد رو بی‌خبر پاک می‌کرد.
 */
@Entity(tableName = "sync_state")
data class SyncStateEntity(
    @PrimaryKey val id: Int = 1,
    val lastProductSyncAt: Long? = null
)

/**
 * ویژگی‌های سراسری ووکامرس (رنگ/سایز/...) + مقادیرشون - قبلاً اصلاً کش نمی‌شد و هر بار باز
 * شدن اپ دوباره از ووکامرس گرفته می‌شد (یک درخواست برای لیست ویژگی‌ها + یک درخواست جدا برای
 * مقادیر هر کدوم - برای چند ویژگی این می‌شه ۵-۱۰ درخواست هر بار، بدون نیاز واقعی). options/
 * optionSlugs به‌صورت JSON نگه داشته می‌شن، مثل الگوی variationsJson روی ProductEntity.
 */
@Entity(tableName = "attributes")
data class AttributeEntity(
    @PrimaryKey val id: Long,
    val name: String,
    val slug: String,
    val optionsJson: String = "[]",
    val optionSlugsJson: String = "[]"
)

/**
 * آدرس نسخه‌ی کوچیک‌شده (thumbnail/medium) هر عکسِ محصول، جدا از ProductEntity - عمداً یک
 * جدول مستقل، نه یک ستون روی products، تا آپدیت‌های تک‌محصولی (ذخیره/ایجاد/تبدیل به متغیر و
 * ...) که thumbnail رو دوباره نمی‌گیرن، مقدار کش‌شده‌ی قبلی رو با REPLACE بی‌خبر پاک نکنن؛
 * فقط سینک کامل/افزایشی این جدول رو به‌روز می‌کنه. کلید = شناسه‌ی رسانه‌ی وردپرس (همون id
 * روی WooImage)، نه شناسه‌ی محصول.
 */
@Entity(tableName = "image_thumbnails")
data class ImageThumbnailEntity(
    @PrimaryKey val imageId: Long,
    val thumbnailUrl: String
)

/**
 * داده‌ی CRM هر مشتری که ووکامرس اصلاً مفهومی براش نداره (مرحله‌ی پیگیری/برچسب/یادداشت) -
 * کاملاً محلی، هیچ‌وقت به ووکامرس فرستاده نمی‌شه. کلید = شماره‌تلفن (چون ووکامرس شناسه‌ی
 * «مشتری» یکتا و پایدار برای سفارش‌های مهمان هم نداره؛ تلفن قابل‌اعتمادترین شناسه‌ی مشترکه).
 * بقیه‌ی اطلاعات پروفایل مشتری (نام/تعداد خرید/مجموع خرید/...) کاملاً از روی جدول orders
 * محاسبه می‌شه (نگاه کن به MainViewModel.customers)، نیازی به کش جدا نداره.
 */
@Entity(tableName = "customer_crm")
data class CustomerCrmEntity(
    @PrimaryKey val phone: String,
    val stage: String = "new",
    val tagsJson: String = "[]",
    val note: String = ""
)

/**
 * تاریخچه‌ی بنرهای اطلاعیه‌ی بالای سایت که این اپ تنظیم کرده - برای این‌که کاربر بتونه یک
 * بنر قبلی رو دوباره (بدون از نو ساختن/آپلود) فعال کنه یا از لیست پاک کنه. کاملاً محلیه؛
 * پاک‌کردن یک ردیف فقط از لیست این اپ حذفش می‌کنه، فایل رو از رسانه‌ی وردپرس پاک نمی‌کنه
 * (عمداً - ممکنه همون عکس جای دیگه‌ای هم استفاده شده باشه).
 */
@Entity(tableName = "saved_banners")
data class SavedBannerEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val imageUrl: String,
    val label: String,
    val createdAt: Long
)

/**
 * وضعیت چک‌لیست بسته‌بندی یک سفارش - کدوم ردیف‌های order.items عمداً به‌عنوان «بسته‌بندی‌شده»
 * علامت خوردن. کلید هر ردیف، ایندکسش توی لیست آیتم‌های همون سفارشه (لیست آیتم‌های یک سفارش
 * بعد از ثبت دیگه تغییر نمی‌کنه، پس ایندکس پایداره). جدا نگه داشته می‌شه (نه بخشی از
 * OrderEntity) چون این کاملاً محلی/داخلی اپه - هیچ‌وقت به ووکامرس فرستاده نمی‌شه.
 */
@Entity(tableName = "packaging_state")
data class PackagingStateEntity(
    @PrimaryKey val orderId: Long,
    val packedIndexesJson: String
)

/**
 * صف نوشتن‌های آفلاین - فقط برای عملیات‌های idempotent که نوشتن دوباره‌شون (اگه یکی موفق ولی
 * جواب گم شده باشه و یکی واقعاً retry باشه) بی‌خطره: تغییر وضعیت سفارش، meta سفارش (کد
 * رهگیری)، ویرایش قیمت/موجودی محصول ساده. عملیات‌های غیر-idempotent یا پرریسک (بازپرداخت،
 * آپلود عکس، تغییر قیمت گروهی) عمداً اینجا صف نمی‌شن - نگاه کن به سند طراحی.
 */
@Entity(tableName = "pending_operations")
data class PendingOperationEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    /** نام [ir.jluxe.admin.data.repository.PendingOperationType] */
    val type: String,
    /** orderId یا productId، بسته به type */
    val targetId: Long,
    val payloadJson: String,
    val createdAt: Long
)
