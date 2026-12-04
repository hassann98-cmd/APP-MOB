package ir.jluxe.admin.data.repository

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.net.Uri
import android.util.Log
import androidx.exifinterface.media.ExifInterface
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import ir.jluxe.admin.BuildConfig
import ir.jluxe.admin.data.api.ApiClient
import ir.jluxe.admin.data.api.FcmTokenRequest
import ir.jluxe.admin.data.api.StoreLockRequest
import ir.jluxe.admin.data.api.WooAttribute
import ir.jluxe.admin.data.api.WooCreateAttributeRequest
import ir.jluxe.admin.data.api.WooCreateOrderNoteRequest
import ir.jluxe.admin.data.api.WooCreateRefundRequest
import ir.jluxe.admin.data.api.WooCreateTermRequest
import ir.jluxe.admin.data.api.WooDefaultAttribute
import ir.jluxe.admin.data.api.WooDimensions
import ir.jluxe.admin.data.api.WooImage
import ir.jluxe.admin.data.api.MediaUploadResponse
import ir.jluxe.admin.data.api.NotificationImageRequest
import ir.jluxe.admin.data.api.WooMetaData
import ir.jluxe.admin.data.api.WooBatchPriceUpdateRequest
import ir.jluxe.admin.data.api.WooOrderRequest
import ir.jluxe.admin.data.api.WooPriceUpdateItem
import ir.jluxe.admin.data.api.WooProduct
import ir.jluxe.admin.data.api.WooProductRequest
import ir.jluxe.admin.data.api.WooVariation
import ir.jluxe.admin.data.api.WooVariationRequest
import ir.jluxe.admin.data.local.AppDatabase
import ir.jluxe.admin.data.local.BrandEntity
import ir.jluxe.admin.data.local.CategoryEntity
import ir.jluxe.admin.data.local.CustomerCrmEntity
import ir.jluxe.admin.data.local.ImageThumbnailEntity
import ir.jluxe.admin.data.local.PackagingStateEntity
import ir.jluxe.admin.data.local.PendingOperationEntity
import ir.jluxe.admin.data.local.SavedBannerEntity
import ir.jluxe.admin.data.local.StoreSettingsEntity
import ir.jluxe.admin.data.local.SyncStateEntity
import ir.jluxe.admin.domain.BulkPriceProgress
import ir.jluxe.admin.domain.OrderNote
import ir.jluxe.admin.domain.OrderSummary
import ir.jluxe.admin.domain.ProductAttributeOption
import ir.jluxe.admin.domain.ProductBrandOption
import ir.jluxe.admin.domain.ProductCategoryOption
import ir.jluxe.admin.domain.ProductDraft
import ir.jluxe.admin.domain.ProductSummary
import ir.jluxe.admin.domain.ProductSyncStats
import ir.jluxe.admin.domain.SavedBanner
import ir.jluxe.admin.domain.ProductVariationSummary
import ir.jluxe.admin.domain.StoreSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaTypeOrNull
import okhttp3.MultipartBody
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.Buffer
import okio.BufferedSink
import okio.ForwardingSink
import okio.buffer
import retrofit2.HttpException
import java.io.ByteArrayOutputStream
import kotlin.math.roundToLong

private const val TAG = "AdminRepository"

/**
 * سفارشی که برای اطلاع‌رسانی «واقعاً قطعیه» - در انتظار تایید پرداخت دستی یا در حال پردازش
 * (یعنی پرداخت انجام شده/تاییدشده)، نه صرفاً «ساخته‌شده» (pending، که ممکنه مشتری هنوز پرداخت
 * رو کامل نکرده باشه و اصلاً خریدی انجام نشه).
 */
private val NOTIFIABLE_ORDER_STATUSES = setOf("processing", "on-hold")

/**
 * یک آیتم توی لیست ترتیبی عکس‌های محصول (توی صفحه‌ی ویرایش) - یا آدرسی که از قبل روی
 * ووکامرس هست، یا یک Uri محلی (دوربین/گالری) که هنوز آپلود نشده. ترتیب این لیست همون
 * ترتیب نهایی عکس‌های محصوله؛ اولین آیتم = تصویر اصلی، چه از نوع Existing باشه چه Local.
 */
sealed class ProductImageRef {
    /**
     * id: شناسه‌ی رسانه روی ووکامرس، اگه شناخته‌شده باشه. وقتی موجوده، موقع ذخیره باید همون id
     * فرستاده بشه نه src - چون فرستادن src باعث می‌شه ووکامرس دوباره خودِ عکس رو از روی سایت
     * دانلود (sideload) کنه، مرحله‌ای که گاهی بی‌سروصدا شکست می‌خوره و همون عکسِ از قبل موجود
     * از گالری محصول حذف می‌شه - حتی اگه کاربر اصلاً دست به عکس‌ها نزده باشه.
     */
    data class Existing(val url: String, val id: Long? = null) : ProductImageRef()
    data class Local(val uri: Uri) : ProductImageRef()
}

/**
 * تعداد درخواست‌های هم‌زمان مجاز برای گرفتن Variationها.
 * ۱ = ترتیبی (کند، امن) | خیلی زیاد = شبیه burst/DDoS از دید پلاگین‌های امنیتی هاست.
 * ۵ یک نقطه‌ی میانه‌ست؛ اگه بازم کند بود می‌شه بالا برد، اگه 429/بلاک دیدی بیارش پایین.
 */
private const val VARIATION_FETCH_CONCURRENCY = 5

/**
 * تعداد آیتم توی هر درخواست batch تغییر قیمت گروهی، و فاصله‌ی بین دسته‌ها. ووکامرس خودش
 * بازه‌ی ۱-۱۰۰ رو برای batch قبول می‌کنه؛ ۲۰ برای این‌که هم سریع باشه هم فشار لحظه‌ای زیاد
 * نیاره یه انتخاب میانه‌ست، مشابه VARIATION_FETCH_CONCURRENCY بالا.
 */
private const val BULK_PRICE_BATCH_SIZE = 20
private const val BULK_PRICE_BATCH_DELAY_MS = 400L
private val orderMetaGson = Gson()

/**
 * انواع عملیاتی که موقع قطعی اینترنت به‌جای شکست کامل، توی pending_operations صف می‌شن -
 * فقط عملیات‌های idempotent (نوشتن دوباره‌شون بی‌خطره). نگاه کن به سند طراحی «صف نوشتن آفلاین».
 */
enum class PendingOperationType { ORDER_STATUS, ORDER_META, PRODUCT_SIMPLE_UPDATE }

internal data class OrderStatusPayload(val status: String)
internal data class OrderMetaPayload(val key: String, val value: String)
internal data class ProductSimpleUpdatePayload(
    val name: String,
    val regularPrice: String,
    val salePrice: String,
    val manageStock: Boolean,
    val stockQuantity: Int?,
    val featured: Boolean,
    val status: String,
    val shortDescription: String,
    val isSpecialSale: Boolean
)

class AdminRepository(private val db: AppDatabase) {
    private val dao = db.dao()
    private val api = ApiClient.woo
    private val key = BuildConfig.WOO_KEY
    private val secret = BuildConfig.WOO_SECRET
    private val adminToken = BuildConfig.ADMIN_TOKEN

    // باگ واقعی گزارش‌شده: کاربر از داخل اپ فروشگاه رو می‌بست (setStoreClosed→POST)، ولی چند
    // لحظه بعد - وسط جابه‌جایی بین تب‌ها - دوباره «باز» نشون داده می‌شد درحالی‌که سایت واقعاً
    // همچنان بسته بود. علتش کش سرور نبود (هدرهای پاسخ GET این endpoint صریحاً no-store/
    // no-cache‌ان، تأیید شد) - یک race شرط بین دو نوشتنِ هم‌زمانِ بدون‌ترتیب روی همون ردیف
    // محلی بود: هر بار که StoreControlScreen باز می‌شه یا هر ۳ دقیقه (نگاه کن به
    // JLuxeAdminRoot)، refreshStoreLock (GET، فقط خوندن) صدا زده می‌شه؛ اگه این GET درست همون
    // لحظه‌ای شروع بشه که کاربر سوییچ رو زده (setStoreClosed، POST)، هیچ تضمینی نبود کدوم
    // زودتر جواب سرور رو می‌گیره و آخر سر روی Room می‌نویسه - اگه GET (با مقدار قدیمیِ قبل از
    // POST) دیرتر از POST بنویسه، مقدار درست تازه‌نوشته‌شده رو بی‌صدا با مقدار کهنه بازنویسی
    // می‌کرد. این Mutex این دو عملیات رو کاملاً سریالایز می‌کنه - هر کدوم زودتر شروع بشه، کامل
    // (شامل نوشتنش روی Room) تموم می‌شه، بعد اون یکی شروع می‌شه؛ چون POST همیشه قبل از برگردوندن
    // جواب سرور رو واقعاً آپدیت کرده، یک GET که *بعد* از تموم‌شدنِ کاملِ یک POST اجرا بشه (نه
    // هم‌زمانش) تضمینی مقدار درست و تازه رو می‌بینه.
    private val storeLockMutex = Mutex()

    // toDomainLight() عمداً - variations/images/defaultAttributes رو parse نمی‌کنه. چون Room
    // این Flow رو با هر نوشتن روی هر ردیف جدول products کامل دوباره اجرا می‌کنه (سطح‌بندی
    // invalidation در Room جدولیه نه ردیفی)، parse کامل سه ستون JSON برای همه‌ی محصولات با
    // هر ویرایش تکی هزینه‌ی واقعی داشت (اندازه‌گیری‌شده با ProductMappingBenchmarkTest). برای
    // یک محصول مشخص که جزئیات کامل لازمه (باز شدن برای ویرایش، یا سفارش)، از productDetail() پایین استفاده کن.
    val products = dao.observeProducts().map { list -> list.map { it.toDomainLight() } }
    // toDomainLight() عمداً - همون فیکس products، حالا برای orders (نگاه کن به بالا).
    val orders = dao.observeOrders().map { list -> list.map { it.toDomainLight() } }
    val storeSettings = dao.observeStoreSettings().map { it?.toDomain() ?: StoreSettings(false, "") }
    // قبلاً دسته‌بندی/برند فقط توی StateFlow حافظه‌ای ViewModel نگه داشته می‌شدن (نه Room)،
    // یعنی با کشته‌شدن پروسه‌ی اپ (نه فقط بستن UI) خالی می‌شدن. الان مثل محصولات/سفارشات از
    // Room میان، پس واقعاً بین اجراهای اپ پایدارن.
    val categories = dao.observeCategories().map { list -> list.map { ProductCategoryOption(id = it.id, name = it.name, slug = it.slug) } }
    val brands = dao.observeBrands().map { list -> list.map { ProductBrandOption(id = it.id, name = it.name, slug = it.slug) } }
    // قبلاً attributes اصلاً کش نمی‌شد و هر بار باز شدن اپ دوباره کامل از ووکامرس گرفته
    // می‌شد (لیست ویژگی‌ها + یک درخواست جدا برای مقادیر هر کدوم). الان مثل دسته‌بندی/برند از
    // Room میان؛ فقط با refreshAttributes() صریح (نه خودکار روی هر باز شدن اپ) به‌روز می‌شن.
    val attributes = dao.observeAttributes().map { list -> list.map { it.toDomain() } }
    // نگاشت شناسه‌ی رسانه‌ی وردپرس -> آدرس نسخه‌ی کوچیک‌شده‌ی عکس، برای لیست محصولات (نه
    // ProductSummary.imageUrl که همیشه سایز کامله). جدا از products نگه داشته می‌شه چون این
    // جدول فقط با سینک کامل/افزایشی به‌روز می‌شه، نه هر آپدیت تک‌محصولی.
    val thumbnails = dao.observeThumbnails().map { list -> list.associate { it.imageId to it.thumbnailUrl } }
    /** شناسه‌ی سفارش/محصولی که یک نوشتنِ صف‌شده (آفلاین) هنوز براش در انتظاره - برای نمایش
     * یک badge «در انتظار ارسال» روی همون سفارش/محصول. */
    val pendingOperationTargetIds = dao.observePendingOperations().map { list -> list.map { it.targetId }.toSet() }

    /**
     * فقط خطاهای واقعاً شبکه‌ای (بی‌اینترنتی/عدم دسترسی به سرور) - نه رد شدن واقعی درخواست
     * توسط سرور (401/403/422/...، که HttpException‌ه، نه IOException). فقط این دسته باید صف
     * بشن؛ رد شدن واقعی همیشه باید به کاربر نشون داده بشه، نه بی‌صدا صف بشه.
     */
    private fun isNetworkFailure(e: Throwable): Boolean = e is java.io.IOException && e !is HttpException

    private suspend fun queuePendingOperation(type: PendingOperationType, targetId: Long, payload: Any) {
        dao.insertPendingOperation(
            PendingOperationEntity(
                type = type.name,
                targetId = targetId,
                payloadJson = orderMetaGson.toJson(payload),
                createdAt = System.currentTimeMillis()
            )
        )
        Log.d(TAG, "[queuePendingOperation] queued type=$type targetId=$targetId")
    }

    /**
     * صف نوشتن‌های آفلاین رو replay می‌کنه - از OfflineQueueFlushWorker (وقتی اینترنت وصل شد)
     * صدا زده می‌شه. هر عملیات با همون rawXxx (نه نسخه‌ی صف‌کننده) اجرا می‌شه تا اگه بازم شکست
     * خورد، دوباره خودش رو صف نکنه (بی‌نهایت تکرار). اگه بازم شکست شبکه‌ای بود، همون‌جا متوقف
     * می‌شه (بقیه‌ی صف دست‌نخورده می‌مونه، دفعه‌ی بعد Worker دوباره تلاش می‌کنه)؛ اگه رد واقعی
     * درخواست بود (نه شبکه)، طبق دامنه‌ی MVP آیتم حذف و فقط لاگ می‌شه - نه UI پیچیده برای حل
     * تعارض دستی، که بیرون از دامنه‌ی تاییدشده‌ست.
     */
    suspend fun flushPendingOperations(): Int {
        val ops = dao.pendingOperations()
        var flushed = 0
        for (op in ops) {
            try {
                when (PendingOperationType.valueOf(op.type)) {
                    PendingOperationType.ORDER_STATUS -> {
                        val payload = orderMetaGson.fromJson(op.payloadJson, OrderStatusPayload::class.java)
                        rawUpdateOrderStatus(op.targetId, payload.status)
                    }
                    PendingOperationType.ORDER_META -> {
                        val payload = orderMetaGson.fromJson(op.payloadJson, OrderMetaPayload::class.java)
                        rawUpdateOrderMeta(op.targetId, payload.key, payload.value)
                    }
                    PendingOperationType.PRODUCT_SIMPLE_UPDATE -> {
                        val payload = orderMetaGson.fromJson(op.payloadJson, ProductSimpleUpdatePayload::class.java)
                        rawUpdateProduct(
                            ProductSummary(
                                id = op.targetId,
                                name = payload.name,
                                sku = "",
                                type = "simple",
                                regularPrice = payload.regularPrice,
                                salePrice = payload.salePrice,
                                stockQuantity = payload.stockQuantity,
                                manageStock = payload.manageStock,
                                featured = payload.featured,
                                isSpecialSale = payload.isSpecialSale,
                                status = payload.status,
                                shortDescription = payload.shortDescription,
                                brand = "",
                                imageUrl = null
                            ),
                            null
                        )
                    }
                }
                dao.deletePendingOperation(op.id)
                flushed++
                Log.d(TAG, "[flushPendingOperations] flushed id=${op.id} type=${op.type}")
            } catch (e: Exception) {
                if (isNetworkFailure(e)) {
                    Log.d(TAG, "[flushPendingOperations] still offline, stopping this run at id=${op.id}")
                    break
                }
                Log.e(TAG, "[flushPendingOperations] giving up on id=${op.id} type=${op.type}: ${e.message}", e)
                dao.deletePendingOperation(op.id)
            }
        }
        return flushed
    }

    /**
     * لاگ استاندارد برای هر Exception شبکه‌ای. اگه HttpException باشه (401/403/404/500 و ...)
     * کد وضعیت و بدنه‌ی خطای واقعی سرور رو هم چاپ می‌کنه، نه فقط پیام عمومی.
     */
    private fun logError(operation: String, e: Throwable) {
        if (e is HttpException) {
            val errorBody = runCatching { e.response()?.errorBody()?.string() }.getOrNull()
            Log.e(TAG, "[$operation] HTTP ${e.code()} - ${e.message()} | body=$errorBody", e)
        } else {
            Log.e(TAG, "[$operation] Exception: ${e::class.simpleName} - ${e.message}", e)
        }
    }

    /**
     * جزئیات کامل یک محصول مشخص (variations/images/defaultAttributes واقعی) - برای وقتی
     * محصول برای ویرایش باز می‌شه (ProductDetailSheet) یا یک آیتم سفارش به تنوع مشخصی از این
     * محصول اشاره می‌کنه (OrderDetailScreen). لیست اصلی `products` عمداً این‌ها رو نداره
     * (toDomainLight) پس این تابع جداست.
     */
    suspend fun productDetail(id: Long): ProductSummary? = dao.product(id)?.toDomainFull()

    /** جزئیات کامل یک سفارش (items/metaData واقعی) - مثل productDetail بالا، برای وقتی سفارش
     * برای دیدن جزئیات باز می‌شه (OrderDetailScreen)؛ لیست اصلی `orders` عمداً این‌ها رو نداره. */
    suspend fun orderDetail(id: Long): OrderSummary? = dao.order(id)?.toDomainFull()

    /** ایندکس ردیف‌های order.items که کاربر به‌عنوان «بسته‌بندی‌شده» علامت زده - نگاه کن به
     * PackagingStateEntity. */
    suspend fun packagingState(orderId: Long): Set<Int> {
        val json = dao.packagingState(orderId)?.packedIndexesJson ?: return emptySet()
        val type = object : TypeToken<Set<Int>>() {}.type
        return runCatching { orderMetaGson.fromJson<Set<Int>>(json, type) }.getOrDefault(emptySet())
    }

    suspend fun savePackagingState(orderId: Long, packedIndexes: Set<Int>) {
        dao.savePackagingState(PackagingStateEntity(orderId = orderId, packedIndexesJson = orderMetaGson.toJson(packedIndexes)))
    }

    /** داده‌ی CRM خام هر مشتری (stage/tags/note) - تجمیع با سفارش‌ها برای ساخت CustomerProfile
     * کامل توی MainViewModel.customers انجام می‌شه (لایه‌ی UI، نه اینجا). */
    val customerCrmEntries = dao.observeCustomerCrm()

    suspend fun updateCustomerCrm(phone: String, stage: String? = null, tags: List<String>? = null, note: String? = null) {
        val existing = dao.customerCrm(phone)
        val existingTags = existing?.tagsJson?.let { json ->
            runCatching { orderMetaGson.fromJson<List<String>>(json, object : TypeToken<List<String>>() {}.type) }.getOrDefault(emptyList())
        }.orEmpty()
        dao.saveCustomerCrm(
            CustomerCrmEntity(
                phone = phone,
                stage = stage ?: existing?.stage ?: "new",
                tagsJson = orderMetaGson.toJson(tags ?: existingTags),
                note = note ?: existing?.note.orEmpty()
            )
        )
    }

    /**
     * نقطه‌ی ورود عمومی سینک محصولات - اگه سینک قبلی موفقی نداشتیم (نصب اول)، یک سینک کامل
     * انجام می‌شه؛ در غیر این صورت فقط محصولات تغییرکرده از زمان آخرین سینک موفق (سینک
     * افزایشی). این یعنی هیچ‌کدوم از جاهایی که قبلاً `refreshProducts()` رو صدا می‌زدن
     * (دکمه‌ی بروزرسانی، اولین اجرای اپ، Worker پس‌زمینه) نیازی به تغییر ندارن - رفتار هوشمند
     * داخل همینجا تصمیم‌گیری می‌شه.
     */
    suspend fun refreshProducts(): ProductSyncStats {
        val previousSyncAt = dao.syncState()?.lastProductSyncAt
        return if (previousSyncAt == null) fullProductSync() else incrementalProductSync(previousSyncAt)
    }

    private suspend fun fullProductSync(): ProductSyncStats {
        Log.d(TAG, "[fullProductSync] START key.length=${key.length} secret.length=${secret.length}")
        val startedAt = System.currentTimeMillis()
        try {
            val products = buildList {
                var page = 1
                while (true) {
                    Log.d(TAG, "[fullProductSync] GET products page=$page perPage=100")
                    val chunk = api.products(perPage = 100, page = page, key = key, secret = secret)
                    Log.d(TAG, "[fullProductSync] page=$page returned ${chunk.size} items")
                    addAll(chunk)
                    if (chunk.size < 100) break
                    page++
                }
            }
            Log.d(TAG, "[fullProductSync] total fetched = ${products.size}")

            // قبلاً هیچ محصولی توی Room ذخیره نمی‌شد (و در نتیجه توی UI دیده نمی‌شد) تا وقتی
            // Variationهای *همه‌ی* محصولات Variable هم گرفته بشن - برای کاتالوگ بزرگ این یعنی
            // صفحه‌ی محصولات چند ده ثانیه کاملاً خالی/لودینگ می‌موند. الان محصولات با یک ذخیره‌ی
            // فوری (بدون Variation) بلافاصله توی UI ظاهر می‌شن؛ Variationها به‌مرور در پس‌زمینه
            // گرفته و هر محصول جدا (به‌محض آماده شدنش) دوباره ذخیره می‌شه تا قیمت/موجودی محصول
            // Variable هم به‌تدریج کامل بشه، بدون این‌که کاربر منتظر کل کاتالوگ بمونه.
            val baseEntities = products.map { it.toEntity(emptyList()) }
            dao.saveProducts(baseEntities)
            Log.d(TAG, "[fullProductSync] base products saved (no variations yet), now loading variations progressively")
            syncThumbnails(products)

            val variableCount = products.count { it.type == "variable" }
            Log.d(TAG, "[fullProductSync] fetching variations for $variableCount variable products, concurrency=$VARIATION_FETCH_CONCURRENCY")

            // قبلاً اینجا یک .map ترتیبی بود که برای هر محصول Variable یکی‌یکی
            // منتظر loadVariations می‌موند (~۱۵۰ درخواست پشت‌سرهم، هرکدوم ۱-۲ ثانیه).
            // الان با Semaphore حداکثر VARIATION_FETCH_CONCURRENCY تا هم‌زمان اجرا می‌شن.
            // loadVariations() از قبل خطا رو داخلی می‌گیره (runCatching + getOrNull)، پس شکست
            // یک محصول باعث کنسل‌شدن بقیه نمی‌شه. اگه شکست بخوره null برمی‌گردونه؛ در این حالت
            // ذخیره‌ی این محصول رد می‌شه (همون حالت پایه‌ی بدون Variation که چند خط بالاتر
            // ذخیره شده باقی می‌مونه، نه یک بازنویسی اشتباه) - سینک بعدی دوباره تلاش می‌کنه.
            val variationFetchSemaphore = Semaphore(VARIATION_FETCH_CONCURRENCY)
            coroutineScope {
                products.filter { it.type == "variable" }.map { product ->
                    async {
                        val variations = variationFetchSemaphore.withPermit { loadVariations(product.id) }
                        if (variations != null) {
                            dao.saveProduct(product.toEntity(variations))
                        } else {
                            Log.w(TAG, "[fullProductSync] variation fetch failed for productId=${product.id}, leaving base entity as-is")
                        }
                    }
                }.awaitAll()
            }

            // زمان جدید سینک از روی جدیدترین date_modified واقعیِ سرور محاسبه می‌شه، نه ساعت
            // خودِ گوشی - تا اختلاف ساعت گوشی/سرور باعث نشه سینک افزایشی بعدی یک تغییر رو جا بندازه.
            val newSyncAt = products.mapNotNull { parseWooDateOrZero(it.dateModified).takeIf { ms -> ms > 0 } }.maxOrNull()
                ?: System.currentTimeMillis()
            dao.saveSyncState(SyncStateEntity(lastProductSyncAt = newSyncAt))
            Log.d(TAG, "[fullProductSync] SUCCESS all variation fetches complete and saved, newSyncAt=$newSyncAt")
            return ProductSyncStats(
                newCount = products.size,
                updatedCount = 0,
                deletedCount = 0,
                skippedCount = 0,
                durationMs = System.currentTimeMillis() - startedAt,
                wasIncremental = false
            )
        } catch (e: Exception) {
            logError("fullProductSync", e)
            throw e
        }
    }

    private suspend fun incrementalProductSync(previousSyncAt: Long): ProductSyncStats {
        val modifiedAfter = formatWooDate(previousSyncAt)
        Log.d(TAG, "[incrementalProductSync] START modifiedAfter=$modifiedAfter")
        val startedAt = System.currentTimeMillis()
        try {
            val changed = buildList {
                var page = 1
                while (true) {
                    val chunk = api.products(perPage = 100, page = page, modifiedAfter = modifiedAfter, key = key, secret = secret)
                    Log.d(TAG, "[incrementalProductSync] changed page=$page returned ${chunk.size} items")
                    addAll(chunk)
                    if (chunk.size < 100) break
                    page++
                }
            }

            // modified_after فقط محصولات هنوز-موجود رو برمی‌گردونه، از حذف خبر نمی‌ده - برای
            // همین جدا، فقط شناسه‌ی *همه‌ی* محصولات فعلی سرور گرفته می‌شه (سبک، فقط id) و با
            // چیزی که قبلاً توی Room بود مقایسه می‌شه تا حذف‌شده‌ها هم پیدا بشن.
            val remoteIds = buildList {
                var page = 1
                while (true) {
                    val chunk = api.productIds(perPage = 100, page = page, key = key, secret = secret)
                    addAll(chunk)
                    if (chunk.size < 100) break
                    page++
                }
            }.map { it.id }.toSet()
            val previousLocalIds = dao.allProductIds().toSet()
            val deletedIds = previousLocalIds - remoteIds
            if (deletedIds.isNotEmpty()) {
                dao.deleteProducts(deletedIds.toList())
                Log.d(TAG, "[incrementalProductSync] deleted ${deletedIds.size} products no longer on server")
            }

            val newCount = changed.count { it.id !in previousLocalIds }
            val updatedCount = changed.size - newCount

            if (changed.isNotEmpty()) {
                // قبلاً همه‌ی محصولات تغییریافته (Variable و ساده) بلافاصله با variations=emptyList
                // ذخیره می‌شدن و بعد فقط Variableها دوباره با Variation واقعی بازنویسی می‌شدن. اگه
                // گرفتن Variation یک محصول Variable شکست می‌خورد، همون ذخیره‌ی اول (خالی) دست‌نخورده
                // می‌موند - یعنی کش قبلاً درستِ آن محصول (قیمت/موجودی واقعی) با «نامحدود»/صفر
                // جایگزین می‌شد، حتی برای یک محصولی که فقط مثلاً نامش عوض شده بود. حالا محصولات
                // Variable از این ذخیره‌ی فوری کنار گذاشته می‌شن و فقط بعد از گرفتن موفق Variation
                // ذخیره می‌شن؛ در صورت شکست، کش قبلی (که هنوز درسته) دست‌نخورده باقی می‌مونه.
                val (variableChanged, simpleChanged) = changed.partition { it.type == "variable" }
                if (simpleChanged.isNotEmpty()) {
                    dao.saveProducts(simpleChanged.map { it.toEntity(emptyList()) })
                }
                syncThumbnails(changed)
                Log.d(TAG, "[incrementalProductSync] ${changed.size} changed (${variableChanged.size} variable), fetching their variations")
                val variationFetchSemaphore = Semaphore(VARIATION_FETCH_CONCURRENCY)
                coroutineScope {
                    variableChanged.map { product ->
                        async {
                            val variations = variationFetchSemaphore.withPermit { loadVariations(product.id) }
                            if (variations != null) {
                                dao.saveProduct(product.toEntity(variations))
                            } else {
                                Log.w(TAG, "[incrementalProductSync] variation fetch failed for productId=${product.id}, keeping previously cached data")
                            }
                        }
                    }.awaitAll()
                }
            }

            // اگه چیزی تغییر نکرده بود، زمان سینک عمداً جلو کشیده نمی‌شه (همون منطق fullProductSync -
            // فقط بر اساس date_modified واقعی سرور، نه ساعت گوشی).
            val newSyncAt = changed.mapNotNull { parseWooDateOrZero(it.dateModified).takeIf { ms -> ms > 0 } }.maxOrNull()
                ?: previousSyncAt
            dao.saveSyncState(SyncStateEntity(lastProductSyncAt = newSyncAt))

            val skippedCount = (remoteIds.size - changed.size).coerceAtLeast(0)
            val stats = ProductSyncStats(
                newCount = newCount,
                updatedCount = updatedCount,
                deletedCount = deletedIds.size,
                skippedCount = skippedCount,
                durationMs = System.currentTimeMillis() - startedAt,
                wasIncremental = true
            )
            Log.d(TAG, "[incrementalProductSync] SUCCESS $stats")
            return stats
        } catch (e: Exception) {
            logError("incrementalProductSync", e)
            throw e
        }
    }

    /**
     * برای هر محصول، اگه عکس اصلیش (اولین آیتم images) هنوز thumbnail کش‌شده نداره، آدرس
     * نسخه‌ی کوچیک‌شده‌ش رو دسته‌ای (تا ۱۰۰ تا در هر درخواست) از endpoint اصلی وردپرس می‌گیره
     * و کش می‌کنه. عمداً runCatching سرتاسری - اگه سایت این endpoint رو مسدود کرده باشه یا
     * شکست بخوره، نباید کل سینک محصولات (که چیز مهم‌تریه) رو خراب کنه؛ UI در این حالت به‌سادگی
     * روی همون عکس با سایز کامل fallback می‌کنه، دقیقاً رفتار قبل از این تغییر.
     */
    private suspend fun syncThumbnails(products: List<WooProduct>) {
        val imageIds = products.mapNotNull { it.images.firstOrNull()?.id }.distinct()
        if (imageIds.isEmpty()) return
        runCatching {
            val alreadyCached = dao.thumbnailImageIds().toSet()
            val missingIds = imageIds.filterNot { it in alreadyCached }
            if (missingIds.isEmpty()) return@runCatching
            Log.d(TAG, "[syncThumbnails] fetching ${missingIds.size} missing thumbnails")
            val entities = missingIds.chunked(100).flatMap { chunk ->
                api.mediaBatch(include = chunk.joinToString(","), perPage = chunk.size)
            }.mapNotNull { item ->
                val sizes = item.mediaDetails?.sizes
                val url = sizes?.get("medium")?.sourceUrl
                    ?: sizes?.get("woocommerce_thumbnail")?.sourceUrl
                    ?: sizes?.get("thumbnail")?.sourceUrl
                url?.let { ImageThumbnailEntity(imageId = item.id, thumbnailUrl = it) }
            }
            if (entities.isNotEmpty()) dao.saveThumbnails(entities)
            Log.d(TAG, "[syncThumbnails] SUCCESS cached ${entities.size}/${missingIds.size}")
        }.onFailure { e -> logError("syncThumbnails", e) }
    }

    suspend fun refreshOrders(): List<Long> {
        Log.d(TAG, "[refreshOrders] START")
        try {
            // وضعیت قبلیِ هر سفارش (قبل از این رفرش) - برای تشخیص «همین الان وارد وضعیت قطعی
            // شده» به‌جای فقط «شناسه‌اش از قبلی‌ها بزرگ‌تره» (که با تغییر وضعیت یک سفارش
            // موجود، بدون شناسه‌ی جدید، اصلاً trigger نمی‌شد).
            val previousStatuses = dao.orderStatuses()
            Log.d(TAG, "[refreshOrders] previousStatuses.size=${previousStatuses.size}")
            val remote = buildList {
                var page = 1
                while (true) {
                    Log.d(TAG, "[refreshOrders] GET orders page=$page perPage=100")
                    val chunk = api.orders(perPage = 100, page = page, key = key, secret = secret)
                    Log.d(TAG, "[refreshOrders] page=$page returned ${chunk.size} items")
                    addAll(chunk)
                    if (chunk.size < 100) break
                    page++
                }
            }
            dao.saveOrders(remote.map { it.toEntity() })
            // اولین همگام‌سازی (کش کاملاً خالی) نباید کل تاریخچه‌ی سفارش‌های قطعی رو یکجا
            // به‌عنوان «سفارش جدید» نوتیف کنه.
            val newlyNotifiable = if (previousStatuses.isEmpty()) {
                emptyList()
            } else {
                remote.filter { order ->
                    order.status in NOTIFIABLE_ORDER_STATUSES && previousStatuses[order.id] !in NOTIFIABLE_ORDER_STATUSES
                }
            }
            val notifiableIds = newlyNotifiable.map { it.id }
            Log.d(TAG, "[refreshOrders] SUCCESS total=${remote.size} newlyNotifiable=$notifiableIds")
            return notifiableIds
        } catch (e: Exception) {
            logError("refreshOrders", e)
            throw e
        }
    }

    /**
     * ویژگی‌های سراسری ووکامرس رو از سرور می‌گیره و توی Room ذخیره می‌کنه (مثل refreshCategories/
     * refreshBrands) - برخلاف قبل که هر بار مستقیم برمی‌گشت و هیچ‌جا کش نمی‌شد. عمداً خودکار
     * روی هر باز شدن اپ صدا زده نمی‌شه (فقط وقتی کش خالیه، یا کاربر صریحاً از داخل UI
     * درخواست بروزرسانی بده) تا برای هر ویژگی + مقادیرش (چند درخواست جدا) به ووکامرس فشار
     * غیرضروری نیاد.
     */
    suspend fun refreshAttributes() {
        Log.d(TAG, "[refreshAttributes] START")
        runCatching {
            val attrs = api.productAttributes(key = key, secret = secret)
            Log.d(TAG, "[refreshAttributes] fetched ${attrs.size} attributes")
            val options = attrs.map { attribute ->
                val terms = api.productAttributeTerms(attribute.id, key = key, secret = secret)
                Log.d(TAG, "[refreshAttributes] attribute=${attribute.name} terms=${terms.size}")
                ProductAttributeOption(
                    id = attribute.id,
                    name = attribute.name.wooDecoded(),
                    slug = attribute.slug,
                    options = terms.map { it.name.wooDecoded() },
                    optionSlugs = terms.map { it.slug }
                )
            }
            dao.replaceAttributes(options.map { it.toEntity() })
            Log.d(TAG, "[refreshAttributes] SUCCESS count=${options.size}")
        }.onFailure { e ->
            logError("refreshAttributes", e)
        }
    }

    /**
     * یک مقدار (ترم) تازه به یک ویژگی سراسری *موجود* اضافه می‌کنه - برای وقتی که کاربر توی
     * افزودن محصول، ویژگی‌ای مثل «رنگ» رو از قبل انتخاب کرده ولی مقدار موردنظرش (مثلاً یک
     * رنگ تازه) هنوز بین مقادیر موجودش نیست. برخلاف createAttributeWithTerms (که خودِ ویژگی
     * رو هم می‌سازه)، این فقط یک ترم به ویژگیِ از‌قبل‌موجود اضافه می‌کنه.
     */
    suspend fun addAttributeTerm(attributeId: Long, termName: String) {
        Log.d(TAG, "[addAttributeTerm] START attributeId=$attributeId term=$termName")
        try {
            api.createAttributeTerm(attributeId = attributeId, key = key, secret = secret, term = WooCreateTermRequest(name = termName))
            refreshAttributes()
            Log.d(TAG, "[addAttributeTerm] SUCCESS attributeId=$attributeId")
        } catch (e: Exception) {
            logError("addAttributeTerm attributeId=$attributeId term=$termName", e)
            throw e
        }
    }

    /**
     * یک ویژگی سراسری تازه‌ی ووکامرس با مقادیرش می‌سازه - برای محصولاتی که هیچ ویژگی‌ای
     * ندارن و کاربر می‌خواد بدون رفتن به wp-admin، مستقیم از داخل اپ یک ویژگی جدید (طبق روال
     * واقعی ووکامرس - Products → Attributes) تعریف کنه. بعد از ساخت، کل لیست ویژگی‌ها از نو
     * از سرور گرفته می‌شه (ساخت ویژگی کار نادریه، پس این هزینه‌ی اضافه مهم نیست) تا هم Room
     * هم پاسخ برگشتی، هردو قطعاً با سرور هم‌خون باشن.
     */
    suspend fun createAttributeWithTerms(name: String, terms: List<String>): ProductAttributeOption {
        Log.d(TAG, "[createAttributeWithTerms] START name=$name terms=$terms")
        try {
            val created = api.createAttribute(key = key, secret = secret, attribute = WooCreateAttributeRequest(name = name))
            val createdTerms = terms.map { termName ->
                api.createAttributeTerm(attributeId = created.id, key = key, secret = secret, term = WooCreateTermRequest(name = termName))
            }
            val option = ProductAttributeOption(
                id = created.id,
                name = created.name.wooDecoded(),
                slug = created.slug,
                options = createdTerms.map { it.name.wooDecoded() },
                optionSlugs = createdTerms.map { it.slug }
            )
            refreshAttributes()
            Log.d(TAG, "[createAttributeWithTerms] SUCCESS id=${created.id}")
            return option
        } catch (e: Exception) {
            logError("createAttributeWithTerms name=$name", e)
            throw e
        }
    }

    /** ساخت دسته‌بندی تازه مستقیم از داخل اپ - بدون نیاز به wp-admin. بعد از ساخت، کل لیست
     * دسته‌بندی‌ها از نو گرفته می‌شه (مثل createAttributeWithTerms) تا Room هم پاسخ برگشتی،
     * هردو قطعاً با سرور هم‌خون بمونن. */
    suspend fun createCategory(name: String): ProductCategoryOption {
        Log.d(TAG, "[createCategory] START name=$name")
        try {
            val created = api.createCategory(key = key, secret = secret, category = WooCreateTermRequest(name = name))
            refreshCategories()
            Log.d(TAG, "[createCategory] SUCCESS id=${created.id}")
            return ProductCategoryOption(id = created.id, name = created.name.wooDecoded(), slug = created.slug)
        } catch (e: Exception) {
            logError("createCategory name=$name", e)
            throw e
        }
    }

    /** مشابه createCategory ولی برای برند. */
    suspend fun createBrand(name: String): ProductBrandOption {
        Log.d(TAG, "[createBrand] START name=$name")
        try {
            val created = api.createBrand(key = key, secret = secret, brand = WooCreateTermRequest(name = name))
            refreshBrands()
            Log.d(TAG, "[createBrand] SUCCESS id=${created.id}")
            return ProductBrandOption(id = created.id, name = created.name.wooDecoded(), slug = created.slug)
        } catch (e: Exception) {
            logError("createBrand name=$name", e)
            throw e
        }
    }

    /** دسته‌بندی‌ها رو از ووکامرس می‌گیره و توی Room ذخیره می‌کنه؛ UI از `categories` (بالا) که Flow روی Room هست به‌روز می‌شه. */
    suspend fun refreshCategories() {
        Log.d(TAG, "[refreshCategories] START")
        runCatching {
            val fetched = buildList {
                var page = 1
                while (true) {
                    val chunk = api.categories(perPage = 100, page = page, key = key, secret = secret)
                    addAll(chunk)
                    if (chunk.size < 100) break
                    page++
                }
            }
            dao.replaceCategories(fetched.map { CategoryEntity(id = it.id, name = it.name.wooDecoded(), slug = it.slug) })
            Log.d(TAG, "[refreshCategories] SUCCESS count=${fetched.size}")
        }.onFailure { e ->
            logError("refreshCategories", e)
        }
    }

    /** مشابه refreshCategories ولی برای برند. */
    suspend fun refreshBrands() {
        Log.d(TAG, "[refreshBrands] START")
        runCatching {
            val fetched = buildList {
                var page = 1
                while (true) {
                    val chunk = api.brands(perPage = 100, page = page, key = key, secret = secret)
                    addAll(chunk)
                    if (chunk.size < 100) break
                    page++
                }
            }
            dao.replaceBrands(fetched.map { BrandEntity(id = it.id, name = it.name.wooDecoded(), slug = it.slug) })
            Log.d(TAG, "[refreshBrands] SUCCESS count=${fetched.size}")
        }.onFailure { e ->
            logError("refreshBrands", e)
        }
    }

    /**
     * تغییر قیمت گروهی: قیمت اصلی (و قیمت ویژه‌ی فعال، به همون نسبت) همه‌ی محصولات یک برند
     * رو با درصد `percent` تغییر می‌ده (مثبت = افزایش، منفی = کاهش) - هم محصول ساده، هم
     * تک‌تک Variationهای محصول متغیر. برای این‌که به سرور فشار نیاد (یک برند می‌تونه صدها
     * محصول داشته باشه)، از endpoint استاندارد batch ووکامرس استفاده می‌شه (حداکثر
     * BULK_PRICE_BATCH_SIZE آیتم توی هر درخواست HTTP) و بین دسته‌ها یک مکث کوتاه گذاشته
     * می‌شه؛ یعنی به‌جای صدها PUT جدا، چند تا POST دسته‌ای با فاصله می‌ره.
     */
    suspend fun bulkAdjustBrandPrices(brandId: Long, percent: Double, onProgress: (processed: Int, total: Int) -> Unit): Int {
        Log.d(TAG, "[bulkAdjustBrandPrices] START brandId=$brandId percent=$percent")
        try {
            val products = buildList {
                var page = 1
                while (true) {
                    val chunk = api.products(perPage = 100, page = page, brand = brandId, key = key, secret = secret)
                    addAll(chunk)
                    if (chunk.size < 100) break
                    page++
                }
            }
            Log.d(TAG, "[bulkAdjustBrandPrices] found ${products.size} products for brandId=$brandId")

            val simpleUpdates = products.filter { it.type != "variable" }
                .mapNotNull { priceUpdateItem(it.id, it.regularPrice, it.salePrice, percent) }

            // قبلاً اینجا Variationها یکی‌یکی (ترتیبی) گرفته می‌شدن؛ برای برندی با چندین محصول
            // Variable این خیلی کند بود. الان مثل refreshProducts با Semaphore هم‌زمان می‌ره.
            val variationFetchSemaphore = Semaphore(VARIATION_FETCH_CONCURRENCY)
            val variableUpdates = coroutineScope {
                products.filter { it.type == "variable" }.map { product ->
                    async {
                        val items = variationFetchSemaphore.withPermit { loadVariations(product.id) }
                            .orEmpty()
                            .mapNotNull { v -> priceUpdateItem(v.id, v.regularPrice, v.salePrice, percent) }
                        product.id to items
                    }
                }.awaitAll()
            }.filter { it.second.isNotEmpty() }

            val total = simpleUpdates.size + variableUpdates.sumOf { it.second.size }
            var processed = 0
            var succeeded = 0
            Log.d(TAG, "[bulkAdjustBrandPrices] total items to update=$total (simple=${simpleUpdates.size}, variations=${total - simpleUpdates.size})")

            // قبلاً یک batch شکست‌خورده فقط لاگ می‌شد (runCatching + onFailure ساده) و
            // processed/total همیشه انگار همه‌چیز موفق بوده افزایش پیدا می‌کرد - یعنی کاربر
            // پیام «قیمت N آیتم بروزرسانی شد» رو می‌دید حتی وقتی بعضی/همه‌ی batchها واقعاً
            // شکست خورده بودن. الان هر batch با چیزی که فرستاده شده مقایسه می‌شه (endpoint
            // batch ووکامرس حتی با HTTP 200 می‌تونه بعضی آیتم‌ها رو silently رد کنه) و فقط
            // آیتم‌های واقعاً تأییدشده به‌عنوان موفق شمرده می‌شن.
            simpleUpdates.chunked(BULK_PRICE_BATCH_SIZE).forEach { chunk ->
                val response = runCatching {
                    api.batchUpdateProductPrices(key = key, secret = secret, request = WooBatchPriceUpdateRequest(chunk))
                }.onFailure { e -> logError("bulkAdjustBrandPrices simple chunk", e) }.getOrNull()
                // قبلاً فقط regularPrice مقایسه می‌شد - یعنی اگه قیمت اصلی درست ذخیره می‌شد ولی
                // قیمت ویژه (sale_price) به هر دلیلی (مثلاً رد شدن silently توسط ووکامرس) ذخیره
                // نمی‌شد، همین آیتم به‌اشتباه «تأییدشده» شمرده می‌شد.
                val confirmed = response?.update.orEmpty().count { updatedProduct ->
                    chunk.any {
                        it.id == updatedProduct.id &&
                            it.regularPrice == updatedProduct.regularPrice.orEmpty() &&
                            (it.salePrice == null || it.salePrice == updatedProduct.salePrice.orEmpty())
                    }
                }
                if (confirmed != chunk.size) {
                    Log.e(TAG, "[bulkAdjustBrandPrices] simple chunk PARTIAL/FAILED confirmed=$confirmed of ${chunk.size}")
                }
                succeeded += confirmed
                processed += chunk.size
                onProgress(processed, total)
                delay(BULK_PRICE_BATCH_DELAY_MS)
            }

            for ((productId, items) in variableUpdates) {
                items.chunked(BULK_PRICE_BATCH_SIZE).forEach { chunk ->
                    val response = runCatching {
                        api.batchUpdateVariationPrices(productId = productId, key = key, secret = secret, request = WooBatchPriceUpdateRequest(chunk))
                    }.onFailure { e -> logError("bulkAdjustBrandPrices variation chunk productId=$productId", e) }.getOrNull()
                    val confirmed = response?.update.orEmpty().count { updatedVariation ->
                        chunk.any {
                            it.id == updatedVariation.id &&
                                it.regularPrice == updatedVariation.regularPrice.orEmpty() &&
                                (it.salePrice == null || it.salePrice == updatedVariation.salePrice.orEmpty())
                        }
                    }
                    if (confirmed != chunk.size) {
                        Log.e(TAG, "[bulkAdjustBrandPrices] variation chunk PARTIAL/FAILED productId=$productId confirmed=$confirmed of ${chunk.size}")
                    }
                    succeeded += confirmed
                    processed += chunk.size
                    onProgress(processed, total)
                    delay(BULK_PRICE_BATCH_DELAY_MS)
                }
            }

            Log.d(TAG, "[bulkAdjustBrandPrices] DONE succeeded=$succeeded of total=$total, refreshing local cache")
            refreshProducts()
            if (succeeded < total) {
                // هشدار عمدی: دوباره اجرای همین عملیات روی کل برند، درصد رو دوباره روی
                // آیتم‌هایی که بار اول موفق شدن هم اعمال می‌کنه (تجمعی/غلط) - چون این تابع
                // فقط brandId+percent می‌گیره، نه لیست آیتم‌های شکست‌خورده، امکان retry امن
                // خودکار روی همین سطح نیست؛ کاربر باید قیمت محصولات این برند رو در wp-admin
                // بررسی و اصلاح دستی کنه.
                throw IllegalStateException(
                    "فقط $succeeded مورد از $total مورد واقعاً روی ووکامرس ذخیره شد؛ بقیه رد شدن (احتمالاً خطای موقت " +
                        "سرور). دوباره اجرا نکن (قیمتِ مواردی که موفق شدن رو دوباره تغییر می‌ده) - قیمت محصولات این " +
                        "برند رو در wp-admin بررسی و مواردی که عوض نشدن رو دستی اصلاح کن."
                )
            }
            return succeeded
        } catch (e: Exception) {
            logError("bulkAdjustBrandPrices brandId=$brandId", e)
            throw e
        }
    }

    /** حذف محصول - پیش‌فرض به سطل زباله‌ی ووکامرس منتقل می‌شه (نه حذف قطعی)، بعد از موفقیت از کش محلی هم پاک می‌شه. */
    suspend fun deleteProduct(productId: Long) {
        Log.d(TAG, "[deleteProduct] START id=$productId")
        try {
            api.deleteProduct(id = productId, force = false, key = key, secret = secret)
            dao.deleteProduct(productId)
            Log.d(TAG, "[deleteProduct] SUCCESS id=$productId")
        } catch (e: Exception) {
            logError("deleteProduct id=$productId", e)
            throw e
        }
    }

    private fun priceUpdateItem(id: Long, regularPrice: String?, salePrice: String?, percent: Double): WooPriceUpdateItem? {
        val oldRegular = regularPrice?.toDoubleOrNull()?.takeIf { it > 0 } ?: return null
        val factor = 1 + percent / 100.0
        val newRegular = (oldRegular * factor).roundToLong().coerceAtLeast(0)
        val oldSale = salePrice?.toDoubleOrNull()?.takeIf { it > 0 }
        val newSale = oldSale?.let { (it * factor).roundToLong().coerceAtLeast(0) }
        return WooPriceUpdateItem(id = id, regularPrice = newRegular.toString(), salePrice = newSale?.toString())
    }

    /**
     * نسخه‌ی خام - همیشه یا موفق می‌شه یا throw می‌کنه، هیچ صف‌کردنی نداره. هم مسیر عادی
     * (updateProduct پایین) هم replay صف آفلاین (flushPendingOperations) از همین استفاده
     * می‌کنن تا منطق verify-after-write یک‌جا بمونه، نه دوبار نوشته بشه.
     */
    private suspend fun rawUpdateProduct(product: ProductSummary, images: List<WooImage>? = null) {
        Log.d(TAG, "[updateProduct] START id=${product.id} name=${product.name}")
        try {
            val request = WooProductRequest(
                name = product.name,
                type = null,
                featured = product.featured,
                regularPrice = product.regularPrice,
                salePrice = product.salePrice,
                manageStock = product.manageStock,
                stockQuantity = product.stockQuantity,
                status = product.status,
                shortDescription = product.shortDescription,
                images = images,
                metaData = specialSaleMeta(product.isSpecialSale)
            )
            val updated = api.updateProduct(id = product.id, key = key, secret = secret, product = request)
            // مثل safety-net خودِ updateDefaultVariation: به‌جای اعتماد کورکورانه به 200 OK،
            // تعداد عکسی که سرور واقعاً ذخیره کرده با تعداد ارسالی مقایسه می‌شه. اگه ووکامرس
            // یکی رو (مثلاً به‌خاطر شکست sideload یک عکس قدیمی که هنوز id نداشت) بی‌صدا انداخته
            // باشه، خطای واضح پرتاب می‌شه و کش محلی (که هنوز کامل و درسته) دست‌نخورده می‌مونه -
            // به‌جای این‌که اپ فکر کنه ذخیره کامل موفق بوده.
            if (images != null && updated.images.size != images.size) {
                Log.e(TAG, "[updateProduct] IMAGE COUNT MISMATCH id=${product.id} sent=${images.size} got=${updated.images.size}")
                throw IllegalStateException(
                    "همه‌ی عکس‌ها روی ووکامرس ذخیره نشدن (ارسالی: ${images.size}, ذخیره‌شده: ${updated.images.size}). دوباره تلاش کن."
                )
            }
            // همون safety-net: برای محصول ساده (که واقعاً قیمت/موجودی روی خودشه، نه روی
            // تنوع‌ها)، پاسخ سرور با چیزی که فرستادیم مقایسه می‌شه - وگرنه یک 200 OK بی‌محتوا
            // (مثل باگ نوع محصول که قبلاً پیدا شد) می‌تونه بی‌صدا قبول بشه.
            if (product.type != "variable") {
                val mismatches = buildList {
                    if (updated.regularPrice.orEmpty() != product.regularPrice) add("قیمت اصلی")
                    if (updated.salePrice.orEmpty() != product.salePrice) add("قیمت ویژه")
                    if (updated.manageStock != product.manageStock) add("مدیریت موجودی")
                    if (product.manageStock && updated.stockQuantity != product.stockQuantity) add("موجودی")
                }
                if (mismatches.isNotEmpty()) {
                    Log.e(TAG, "[updateProduct] FIELD MISMATCH id=${product.id} fields=$mismatches")
                    throw IllegalStateException(
                        "ووکامرس این مقادیر رو ذخیره نکرد: ${mismatches.joinToString("، ")}. دوباره تلاش کن."
                    )
                }
            }
            if (updated.status != product.status) {
                Log.e(TAG, "[updateProduct] STATUS MISMATCH id=${product.id} sent=${product.status} got=${updated.status}")
                throw IllegalStateException("وضعیت انتشار محصول درست ذخیره نشد. دوباره تلاش کن.")
            }
            // اگه گرفتن Variationِ تازه شکست بخوره، به‌جای ذخیره‌ی خالی (که قیمت/موجودی رو
            // صفر/نامحدود نشون می‌ده)، همون Variationهای قبلاً کش‌شده نگه داشته می‌شن - فیلدهای
            // پایه‌ی محصول (که بالاتر verify شدن) هنوز به‌روز ذخیره می‌شن.
            val variations = if (updated.type == "variable") {
                loadVariations(updated.id) ?: product.variations.map { it.toWooVariation() }
            } else {
                product.variations.map { it.toWooVariation() }
            }
            dao.saveProduct(updated.toEntity(variations))
            Log.d(TAG, "[updateProduct] SUCCESS id=${product.id}")
        } catch (e: Exception) {
            logError("updateProduct id=${product.id}", e)
            throw e
        }
    }

    /**
     * ویرایش محصول ساده (بدون تغییر عکس) - برای محصول Variable یا وقتی عکس هم عوض شده،
     * مستقیم rawUpdateProduct صدا زده می‌شه (نگاه کن به updateProductWithImages)، چون فقط
     * ویرایش قیمت/موجودی محصول ساده جزو MVP صف آفلاینه (idempotent و بدون وابستگی به Uri
     * محلی). خروجی: true = همین الان روی ووکامرس ذخیره شد، false = بی‌اینترنت بود و صف شد
     * (محلی هم اعمال شد تا UI فوری مقدار جدید رو نشون بده).
     */
    suspend fun updateProduct(product: ProductSummary): Boolean {
        if (product.type == "variable") {
            rawUpdateProduct(product, null)
            return true
        }
        return try {
            rawUpdateProduct(product, null)
            true
        } catch (e: Exception) {
            if (!isNetworkFailure(e)) throw e
            Log.d(TAG, "[updateProduct] network failure, queueing id=${product.id}")
            dao.product(product.id)?.let { existing ->
                dao.saveProduct(
                    existing.copy(
                        name = product.name,
                        regularPrice = product.regularPrice,
                        salePrice = product.salePrice,
                        manageStock = product.manageStock,
                        stockQuantity = product.stockQuantity,
                        featured = product.featured,
                        status = product.status,
                        shortDescription = product.shortDescription,
                        isSpecialSale = product.isSpecialSale,
                        displayRegularPrice = product.regularPrice.toDoubleOrNull() ?: 0.0,
                        displaySalePrice = product.salePrice.toDoubleOrNull(),
                        displayManageStock = product.manageStock,
                        displayStockQuantity = product.stockQuantity ?: 0
                    )
                )
            }
            queuePendingOperation(
                PendingOperationType.PRODUCT_SIMPLE_UPDATE,
                product.id,
                ProductSimpleUpdatePayload(
                    name = product.name,
                    regularPrice = product.regularPrice,
                    salePrice = product.salePrice,
                    manageStock = product.manageStock,
                    stockQuantity = product.stockQuantity,
                    featured = product.featured,
                    status = product.status,
                    shortDescription = product.shortDescription,
                    isSpecialSale = product.isSpecialSale
                )
            )
            false
        }
    }

    /**
     * مثل updateProduct، ولی قبلش عکس‌های محلی جدید (از دوربین/گالری، انتخاب‌شده توی صفحه‌ی
     * ویرایش محصول) رو آپلود می‌کنه. ترتیب `images` دقیقاً همون ترتیب نهایی عکس‌های محصوله -
     * اولین آیتم = تصویر اصلی، چه از قبل روی سایت بوده باشه چه یک عکس محلی تازه‌آپلودشده،
     * تا کاربر بتونه هر عکسی رو به‌عنوان تصویر اصلی انتخاب کنه.
     */
    suspend fun updateProductWithImages(
        context: Context,
        product: ProductSummary,
        images: List<ProductImageRef>,
        onProgress: ((Uri, Float) -> Unit)? = null
    ) {
        Log.d(TAG, "[updateProductWithImages] START id=${product.id} count=${images.size}")
        try {
            // همیشه id فرستاده می‌شه (چه عکس از قبل موجود بوده - id از دیتای محصول - چه
            // تازه آپلود شده)، نه src=آدرس؛ فقط اگه واقعاً id نداشتیم (محصول قدیمی که هنوز
            // id عکسش کش نشده) به src برمی‌گردیم. چون ووکامرس هنگام دریافت src یک URL، اون رو
            // دوباره از روی خودِ سایت دانلود (sideload) می‌کنه - این مرحله‌ی اضافه گاهی
            // بی‌سروصدا شکست می‌خوره (فایروال/تایم‌اوت روی درخواست به خودِ دامنه) و عکس حذف
            // می‌شه. قبلاً این مرحله برای *همه‌ی* عکس‌های موجود، روی *هر* ذخیره‌ی محصول (حتی
            // بدون تغییر عکس) تکرار می‌شد - یعنی احتمال از دست رفتن یک عکس تصادفی روی هر Save
            // وجود داشت، نه فقط موقع افزودن عکس جدید.
            val finalImages = images.map { ref ->
                when (ref) {
                    is ProductImageRef.Existing -> if (ref.id != null) WooImage(id = ref.id) else WooImage(src = ref.url)
                    is ProductImageRef.Local -> {
                        val uploaded = uploadMedia(context, ref.uri) { p -> onProgress?.invoke(ref.uri, p) }
                        WooImage(id = uploaded.id)
                    }
                }
            }
            // عمداً rawUpdateProduct (نه نسخه‌ی صف‌کننده) - آپلود عکس اصلاً جزو MVP صف آفلاین
            // نیست (نگاه کن به سند طراحی: Uri محلی ممکنه بعد از بستن اپ دیگه معتبر نباشه).
            rawUpdateProduct(product, finalImages)
            Log.d(TAG, "[updateProductWithImages] SUCCESS id=${product.id}")
        } catch (e: Exception) {
            logError("updateProductWithImages id=${product.id}", e)
            throw e
        }
    }

    /**
     * مقدار پیش‌فرض یک محصول متغیر (default_attributes) رو تنظیم می‌کنه، بدون دست‌زدن به بقیه‌ی
     * فیلدهای محصول (بقیه‌ی فیلدهای WooProductRequest نال هستن و Gson به‌صورت پیش‌فرض فیلدهای
     * نال رو توی JSON نمی‌فرسته).
     *
     * نکته‌ی مهم (باگ قبلی): ووکامرس هنگام PUT، آرایه‌ی default_attributes رو کامل جایگزین
     * می‌کنه، نه merge - یعنی اگه محصول چند ویژگی داشته باشه (مثلاً رنگ + سایز) و اینجا فقط
     * پیش‌فرض یکیشون فرستاده بشه، پیش‌فرض بقیه‌ی ویژگی‌ها توی خودِ ووکامرس پاک می‌شه. برای همین
     * `defaults` باید همیشه شامل مقدار پیش‌فرض *همه‌ی* ویژگی‌هایی باشه که مقدار پیش‌فرض دارن
     * (مسئولیت جمع کردن این لیست کامل با UI - DefaultVariationPicker - است)، نه فقط ویژگی‌ای
     * که کاربر همین الان تغییرش داد. برای ویژگی‌های سراسری/تاکسونومی، ووکامرس فیلد name رو هم
     * به‌همون فرم اسلاگ تاکسونومی (مثلاً "pa_color") می‌خواد نه اسم نمایشی ("رنگ").
     */
    suspend fun updateDefaultVariation(productId: Long, defaults: List<WooDefaultAttribute>) {
        Log.d(TAG, "[updateDefaultVariation] START productId=$productId newDefaults=$defaults")
        try {
            val request = WooProductRequest(type = null, defaultAttributes = defaults)
            val updated = api.updateProduct(id = productId, key = key, secret = secret, product = request)
            Log.d(TAG, "[updateDefaultVariation] API response default_attributes=${updated.defaultAttributes}")
            // ووکامرس گاهی (مثلاً برای ویژگی‌های سراسری با اسلاگ غیرلاتین/فارسی، مثل "pa_مدل")
            // درخواست رو با 200 OK قبول می‌کنه ولی خودِ default_attributes رو خالی برمی‌گردونه -
            // یعنی در واقع چیزی ذخیره نشده، ولی اپ قبلاً این حالت رو موفقیت در نظر می‌گرفت و
            // مقدار خالی رو روی کش محلی هم می‌نوشت (که باعث می‌شد داخل اپ هم «بدون پیش‌فرض»
            // نشون داده بشه، انگار خودِ اپ پاکش کرده). الان قبل از ذخیره روی Room، پاسخ سرور با
            // چیزی که فرستادیم مقایسه می‌شه؛ اگه یکی نبود، خطا پرتاب می‌شه و کش محلی (قدیمی و
            // درست) دست‌نخورده می‌مونه تا کاربر متوجه‌ی شکست واقعی ذخیره بشه.
            if (!defaultsMatch(defaults, updated.defaultAttributes)) {
                Log.e(TAG, "[updateDefaultVariation] MISMATCH productId=$productId sent=$defaults got=${updated.defaultAttributes}")
                throw IllegalStateException(
                    "ووکامرس مقدار پیش‌فرض رو ذخیره نکرد (احتمالاً به‌خاطر اسلاگ غیرلاتین ویژگی). دوباره تلاش کن یا اسلاگ ویژگی رو در ووکامرس بررسی کن."
                )
            }
            // مثل rawUpdateProduct: اگه گرفتن Variationِ تازه شکست بخوره، Variationهای قبلاً
            // کش‌شده جای خالی رو پر می‌کنن تا قیمت/موجودی محصول صفر/نامحدود نشون داده نشه.
            val variations = if (updated.type == "variable") {
                loadVariations(updated.id) ?: dao.product(productId)?.toDomainFull()?.variations?.map { it.toWooVariation() }.orEmpty()
            } else {
                emptyList()
            }
            dao.saveProduct(updated.toEntity(variations))
            Log.d(TAG, "[updateDefaultVariation] SUCCESS productId=$productId")
        } catch (e: Exception) {
            logError("updateDefaultVariation productId=$productId", e)
            throw e
        }
    }

    /**
     * محصول ساده (یک قیمت) رو به محصول متغیر تبدیل می‌کنه: یک ویژگی (سراسری یا سفارشی/محلی)
     * با مقادیرش روی محصول ست می‌شه (variation=true) و برای هر مقدار یک Variation با قیمت
     * جداگونه ساخته می‌شه. قبلاً هیچ راهی برای این تبدیل از داخل اپ نبود - فقط موقع ساخت اولیه
     * می‌شد محصول متغیر تعریف کرد.
     */
    suspend fun convertToVariable(
        productId: Long,
        attributeId: Long?,
        attributeName: String,
        options: List<String>,
        optionPrices: Map<String, String>
    ) {
        Log.d(TAG, "[convertToVariable] START productId=$productId attribute=$attributeName options=$options")
        try {
            // ووکامرس هنگام PUT، آرایه‌ی attributes رو کامل جایگزین می‌کنه نه merge (همون رفتار
            // replace-not-merge که قبلاً برای default_attributes باگ داشت) - پس اگه محصول از
            // قبل ویژگی نمایشی دیگه‌ای داشته باشه (مثلاً "جنس: کتان" که تنوع نداره)، فرستادن فقط
            // ویژگیِ متغیرِ جدید به‌عنوان کل آرایه، بقیه‌ی ویژگی‌ها رو بی‌صدا پاک می‌کنه. برای همین
            // اول ویژگی‌های فعلی محصول از سرور گرفته می‌شه و با ویژگی جدید ادغام می‌شه.
            val existingAttributes = api.product(id = productId, key = key, secret = secret).attributes
            val newAttribute = WooAttribute(id = attributeId, name = attributeName, options = options, variation = true, visible = true)
            val mergedAttributes = existingAttributes.filter { existing ->
                if (attributeId != null) existing.id != attributeId else existing.name != attributeName
            } + newAttribute
            val convertRequest = WooProductRequest(type = "variable", attributes = mergedAttributes)
            api.updateProduct(id = productId, key = key, secret = secret, product = convertRequest)

            val typeNow = ensureProductIsVariable(
                productId = productId,
                currentType = api.product(id = productId, key = key, secret = secret).type,
                retryRequest = convertRequest
            )
            if (typeNow != "variable") {
                throw IllegalStateException(
                    "ووکامرس نوع محصول رو به «متغیر» تغییر نداد (بعد از دو تلاش) - این یه رفتار " +
                        "شناخته‌شده و ناپایدار سمت خودِ ووکامرسه (نه این اپ). چند لحظه صبر کن و دوباره تلاش کن."
                )
            }
            // بالا فقط type=variable شدنش verify می‌شه، نه خودِ mergedAttributes (که شامل
            // ویژگی‌های نمایشیِ از قبل موجود هم می‌شه، مثل «جنس»). چون این دقیقاً همون درخواست
            // ترکیبیِ type+attributes است که کامنت بالای فایل درباره‌ی رفتار bug-like ووکامرس در
            // موردش هشدار می‌ده، اینجا هم مثل بقیه‌ی نوشتن‌های حساس این فایل، بعد از موفقیت
            // دوباره از سرور خونده و با چیزی که فرستاده شده مقایسه می‌شه.
            val attributesAfter = api.product(id = productId, key = key, secret = secret).attributes
            if (!attributesMatch(mergedAttributes, attributesAfter)) {
                Log.e(TAG, "[convertToVariable] ATTRIBUTES MISMATCH productId=$productId sent=$mergedAttributes got=$attributesAfter")
                throw IllegalStateException(
                    "ووکامرس همه‌ی ویژگی‌های محصول رو درست ذخیره نکرد (ممکنه ویژگی‌های نمایشیِ قبلی حذف شده باشن). دوباره تلاش کن."
                )
            }

            options.forEach { option ->
                api.createVariation(
                    productId = productId,
                    key = key,
                    secret = secret,
                    variation = WooVariationRequest(
                        regularPrice = optionPrices[option].orEmpty(),
                        manageStock = true,
                        stockQuantity = 0,
                        attributes = listOf(WooAttribute(id = attributeId, name = attributeName, option = option))
                    )
                )
            }
            refreshSingleProduct(productId)
            Log.d(TAG, "[convertToVariable] SUCCESS productId=$productId")
        } catch (e: Exception) {
            logError("convertToVariable productId=$productId", e)
            throw e
        }
    }

    /**
     * یک تنوع جدید (یک مقدار تازه از ویژگیِ محصول متغیر - مثلاً سایز جدید "XXL") به محصولی که
     * از قبل ساخته شده اضافه می‌کنه. قبلاً بعد از ساخت محصول، هیچ راهی برای اضافه‌کردن تنوع
     * جدید از داخل اپ نبود.
     */
    suspend fun addVariation(productId: Long, status: String, attributeId: Long?, attributeName: String, option: String, regularPrice: String) {
        Log.d(TAG, "[addVariation] START productId=$productId attribute=$attributeName option=$option")
        try {
            api.createVariation(
                productId = productId,
                key = key,
                secret = secret,
                variation = WooVariationRequest(
                    status = status,
                    regularPrice = regularPrice.ifBlank { "0" },
                    manageStock = true,
                    stockQuantity = 0,
                    attributes = listOf(WooAttribute(id = attributeId, name = attributeName, option = option))
                )
            )
            refreshSingleProduct(productId)
            Log.d(TAG, "[addVariation] SUCCESS productId=$productId")
        } catch (e: Exception) {
            logError("addVariation productId=$productId option=$option", e)
            throw e
        }
    }

    /** تنوع سطل زباله نداره - همیشه قطعیه، برخلاف حذف محصول که فقط به سطل زباله منتقل می‌شه. */
    suspend fun removeVariation(productId: Long, variationId: Long) {
        Log.d(TAG, "[removeVariation] START productId=$productId variationId=$variationId")
        try {
            api.deleteVariation(productId = productId, variationId = variationId, force = true, key = key, secret = secret)
            refreshSingleProduct(productId)
            Log.d(TAG, "[removeVariation] SUCCESS productId=$productId variationId=$variationId")
        } catch (e: Exception) {
            logError("removeVariation productId=$productId variationId=$variationId", e)
            throw e
        }
    }

    /** محصول + Variationهاش رو دوباره از ووکامرس می‌گیره و توی Room به‌روز می‌کنه - سبک‌تر از
     * refreshProducts() کامل، چون فقط همین یک محصول رو می‌گیره، نه کل کاتالوگ رو.
     * این تابع همیشه بعد از یک نوشتنِ موفق (updateVariation/addVariation/removeVariation/
     * convertToVariable) صدا زده می‌شه، دقیقاً برای این‌که Variationِ تازه رو بخونه. اگه همین
     * خوندن شکست بخوره، به‌جای ذخیره‌ی خالی/قدیمی به‌عنوانِ موفقیت، خطا پرتاب می‌شه تا کاربر
     * بفهمه نتیجه هنوز تایید نشده و دوباره تلاش کنه - مثل بقیه‌ی verify-after-write این فایل. */
    private suspend fun refreshSingleProduct(productId: Long) {
        val fresh = api.product(id = productId, key = key, secret = secret)
        if (fresh.type == "variable") {
            val variations = loadVariations(fresh.id)
                ?: throw IllegalStateException("تغییرات ذخیره شد ولی خوندن Variationهای تازه شکست خورد. دوباره تلاش کن.")
            dao.saveProduct(fresh.toEntity(variations))
        } else {
            dao.saveProduct(fresh.toEntity(emptyList()))
        }
    }

    /** id=null (ویژگی محلی) و id=0 (که بعضی جواب‌های ووکامرس برمی‌گردونن) معادل هم هستن. */
    private fun defaultsMatch(requested: List<WooDefaultAttribute>, actual: List<WooDefaultAttribute>): Boolean {
        if (requested.size != actual.size) return false
        fun normalizedId(id: Long?) = id ?: 0L
        return requested.all { req ->
            actual.any { act -> normalizedId(act.id) == normalizedId(req.id) && act.option == req.option }
        }
    }

    /** id=null/0 معادل هم (مثل defaultsMatch) - ویژگی‌های سفارشی/محلی id ندارن. */
    private fun attributesMatch(requested: List<WooAttribute>, actual: List<WooAttribute>): Boolean {
        if (requested.size != actual.size) return false
        fun normalizedId(id: Long?) = id ?: 0L
        return requested.all { req ->
            actual.any { act ->
                normalizedId(act.id) == normalizedId(req.id) &&
                    act.name == req.name &&
                    act.options.orEmpty().toSet() == req.options.orEmpty().toSet()
            }
        }
    }

    suspend fun updateVariation(variation: ProductVariationSummary) {
        Log.d(TAG, "[updateVariation] START parentId=${variation.parentId} id=${variation.id}")
        try {
            val updated = api.updateVariation(
                productId = variation.parentId,
                variationId = variation.id,
                key = key,
                secret = secret,
                variation = WooVariationRequest(
                    status = variation.status,
                    regularPrice = variation.regularPrice,
                    salePrice = variation.salePrice,
                    manageStock = variation.manageStock,
                    stockQuantity = variation.stockQuantity,
                    weight = variation.weight.ifBlank { null },
                    dimensions = WooDimensions(
                        length = variation.dimensions.length.ifBlank { null },
                        width = variation.dimensions.width.ifBlank { null },
                        height = variation.dimensions.height.ifBlank { null }
                    ),
                    // نکته‌ی مهم (باگ واقعی که کاربر گزارش کرد): قبلاً همیشه با src=آدرس
                    // فرستاده می‌شد، یعنی *هر بار* که یک تنوع ذخیره می‌شد (حتی فقط تغییر
                    // قیمت/موجودی، بدون دست‌زدن به عکس)، ووکامرس عکسِ همون تنوع رو دوباره از
                    // روی آدرس خودش دانلود (sideload) می‌کرد و یک رسانه‌ی تکراری تازه روی
                    // هاست می‌ساخت. الان id (که از قبل کش شده) فرستاده می‌شه، نه آدرس.
                    image = when {
                        variation.imageId != null -> WooImage(id = variation.imageId)
                        variation.imageUrl != null -> WooImage(src = variation.imageUrl)
                        else -> null
                    }
                )
            )
            // همون safety-net که برای محصول ساده و نوع محصول اضافه شد - پاسخ سرور با چیزی
            // که فرستادیم مقایسه می‌شه تا یک 200 OK بی‌محتوا بی‌صدا قبول نشه.
            val mismatches = buildList {
                if (updated.regularPrice.orEmpty() != variation.regularPrice) add("قیمت اصلی")
                if (updated.salePrice.orEmpty() != variation.salePrice) add("قیمت ویژه")
                if (updated.manageStock != variation.manageStock) add("مدیریت موجودی")
                if (variation.manageStock && updated.stockQuantity != variation.stockQuantity) add("موجودی")
                if (updated.status != variation.status) add("وضعیت")
            }
            if (mismatches.isNotEmpty()) {
                Log.e(TAG, "[updateVariation] FIELD MISMATCH id=${variation.id} fields=$mismatches")
                throw IllegalStateException(
                    "ووکامرس این مقادیر تنوع رو ذخیره نکرد: ${mismatches.joinToString("، ")}. دوباره تلاش کن."
                )
            }
            Log.d(TAG, "[updateVariation] SUCCESS id=${variation.id}, refreshing just this product")
            // قبلاً اینجا refreshProducts() صدا زده می‌شد - یعنی ذخیره‌ی *یک* تنوع، کل
            // کاتالوگ رو (سینک افزایشی/کامل، بسته به وضعیت) دوباره می‌گرفت. برای ذخیره‌ی
            // یک تنوع فقط لازمه همین یک محصول و Variationهاش تازه بشن.
            refreshSingleProduct(variation.parentId)
        } catch (e: Exception) {
            logError("updateVariation id=${variation.id}", e)
            throw e
        }
    }

    /**
     * meta_data سفارش رو در ووکامرس آپدیت می‌کنه (مثلاً کد رهگیری پستی که از
     * اسکن بارکد/OCR استخراج شده). meta_data فعلی سفارش رو نگه می‌داره و فقط
     * مقدار همون key رو جایگزین/اضافه می‌کنه تا بقیه‌ی meta_dataهای پلاگین‌های
     * دیگه پاک نشن.
     */
    private suspend fun rawUpdateOrderMeta(orderId: Long, metaKey: String, value: String) {
        Log.d(TAG, "[updateOrderMeta] START orderId=$orderId key=$metaKey")
        try {
            val metaType = object : TypeToken<List<WooMetaData>>() {}.type
            val cached = dao.order(orderId)
            val existing = cached?.let {
                runCatching { orderMetaGson.fromJson<List<WooMetaData>>(it.metaDataJson, metaType) }.getOrDefault(emptyList())
            }.orEmpty()
            val merged = existing.filter { it.key != metaKey } + WooMetaData(key = metaKey, value = value)
            val updated = api.updateOrder(
                id = orderId,
                key = key,
                secret = secret,
                order = WooOrderRequest(metaData = merged)
            )
            // مثل بقیه‌ی safety-netها: چون کد رهگیری پستی برای کاربر حیاتیه، پاسخ سرور با
            // چیزی که فرستادیم مقایسه می‌شه تا یک 200 OK بی‌محتوا (که meta_data رو واقعاً
            // ذخیره نکرده) بی‌صدا قبول نشه.
            val savedValue = updated.metaData.firstOrNull { it.key == metaKey }?.value?.toString()
            if (savedValue != value) {
                Log.e(TAG, "[updateOrderMeta] MISMATCH orderId=$orderId key=$metaKey sent=$value got=$savedValue")
                throw IllegalStateException("ووکامرس این مقدار رو ذخیره نکرد. دوباره تلاش کن.")
            }
            dao.saveOrder(updated.toEntity())
            Log.d(TAG, "[updateOrderMeta] SUCCESS orderId=$orderId")
        } catch (e: Exception) {
            logError("updateOrderMeta orderId=$orderId", e)
            throw e
        }
    }

    /**
     * برای meta_data سفارش (مثلاً کد رهگیری پستی). فقط اگه شکست واقعاً شبکه‌ای باشه صف می‌شه؛
     * محلی هم فوری اعمال می‌شه (merge با meta_data موجود، دقیقاً همون منطق rawUpdateOrderMeta)
     * تا UI بلافاصله مقدار تازه رو نشون بده. خروجی: true = همین الان ذخیره شد، false = صف شد.
     */
    suspend fun updateOrderMeta(orderId: Long, metaKey: String, value: String): Boolean = try {
        rawUpdateOrderMeta(orderId, metaKey, value)
        true
    } catch (e: Exception) {
        if (!isNetworkFailure(e)) throw e
        Log.d(TAG, "[updateOrderMeta] network failure, queueing orderId=$orderId")
        dao.order(orderId)?.let { existing ->
            val metaType = object : TypeToken<List<WooMetaData>>() {}.type
            val currentMeta = runCatching { orderMetaGson.fromJson<List<WooMetaData>>(existing.metaDataJson, metaType) }.getOrDefault(emptyList())
            val merged = currentMeta.filter { it.key != metaKey } + WooMetaData(key = metaKey, value = value)
            dao.saveOrder(existing.copy(metaDataJson = orderMetaGson.toJson(merged)))
        }
        queuePendingOperation(PendingOperationType.ORDER_META, orderId, OrderMetaPayload(key = metaKey, value = value))
        false
    }

    private suspend fun rawUpdateOrderStatus(orderId: Long, status: String) {
        Log.d(TAG, "[updateOrderStatus] START orderId=$orderId status=$status")
        try {
            val updated = api.updateOrder(
                id = orderId,
                key = key,
                secret = secret,
                order = WooOrderRequest(status = status)
            )
            if (updated.status != status) {
                Log.e(TAG, "[updateOrderStatus] MISMATCH orderId=$orderId sent=$status got=${updated.status}")
                throw IllegalStateException("وضعیت سفارش روی ووکامرس ذخیره نشد. دوباره تلاش کن.")
            }
            dao.saveOrder(updated.toEntity())
            Log.d(TAG, "[updateOrderStatus] SUCCESS orderId=$orderId")
        } catch (e: Exception) {
            logError("updateOrderStatus orderId=$orderId", e)
            throw e
        }
    }

    /** وضعیت سفارش (pending/processing/on-hold/completed/cancelled/...) رو مستقیم توی ووکامرس
     * تغییر می‌ده. اگه شکست شبکه‌ای باشه (نه رد واقعی درخواست)، به‌جای throw کردن، محلی اعمال
     * و صف می‌شه - idempotent‌ه (ست‌کردن وضعیت روی همون مقدار دوبار بی‌خطره). خروجی: true =
     * همین الان ذخیره شد، false = بی‌اینترنت بود و صف شد. */
    suspend fun updateOrderStatus(orderId: Long, status: String): Boolean = try {
        rawUpdateOrderStatus(orderId, status)
        true
    } catch (e: Exception) {
        if (!isNetworkFailure(e)) throw e
        Log.d(TAG, "[updateOrderStatus] network failure, queueing orderId=$orderId")
        dao.order(orderId)?.let { dao.saveOrder(it.copy(status = status)) }
        queuePendingOperation(PendingOperationType.ORDER_STATUS, orderId, OrderStatusPayload(status))
        false
    }

    /**
     * تغییر وضعیت چند سفارش انتخاب‌شده با هم - از همون updateOrderStatus تکی استفاده می‌کنه
     * (نه یک مسیر جدا)، پس verify-after-write و صف آفلاین همون یکی به‌صورت خودکار براش هم
     * اعمال می‌شه. ترتیبی (نه هم‌زمان با Semaphore مثل bulkAdjustBrandPrices) عمداً - این یک
     * PUT سبک روی چند ده سفارشِ دستی‌انتخاب‌شده‌ست، نه صدها Variation.
     */
    suspend fun bulkUpdateOrderStatus(orderIds: List<Long>, status: String, onProgress: (processed: Int, total: Int) -> Unit): Int {
        Log.d(TAG, "[bulkUpdateOrderStatus] START count=${orderIds.size} status=$status")
        var succeeded = 0
        orderIds.forEachIndexed { index, orderId ->
            runCatching { updateOrderStatus(orderId, status) }
                .onSuccess { succeeded++ }
                .onFailure { e -> logError("bulkUpdateOrderStatus orderId=$orderId", e) }
            onProgress(index + 1, orderIds.size)
        }
        Log.d(TAG, "[bulkUpdateOrderStatus] DONE succeeded=$succeeded/${orderIds.size}")
        return succeeded
    }

    /** یادداشت‌های داخلی سفارش رو از ووکامرس می‌گیره (جدیدترین اول). */
    suspend fun orderNotes(orderId: Long): List<OrderNote> {
        Log.d(TAG, "[orderNotes] START orderId=$orderId")
        try {
            val notes = api.orderNotes(orderId = orderId, key = key, secret = secret)
            Log.d(TAG, "[orderNotes] SUCCESS orderId=$orderId count=${notes.size}")
            return notes.map {
                OrderNote(id = it.id, author = it.author.orEmpty(), note = it.note.wooDecoded(), dateCreated = it.dateCreated.orEmpty())
            }.sortedByDescending { it.dateCreated }
        } catch (e: Exception) {
            logError("orderNotes orderId=$orderId", e)
            throw e
        }
    }

    /** یادداشت داخلی جدید روی سفارش ثبت می‌کنه - customer_note=false یعنی برای مشتری ایمیل
     * نمی‌شه، فقط برای هماهنگی/گزارش داخلیه. */
    suspend fun addOrderNote(orderId: Long, note: String): OrderNote {
        Log.d(TAG, "[addOrderNote] START orderId=$orderId")
        try {
            val created = api.createOrderNote(
                orderId = orderId,
                key = key,
                secret = secret,
                note = WooCreateOrderNoteRequest(note = note, customerNote = false)
            )
            Log.d(TAG, "[addOrderNote] SUCCESS orderId=$orderId noteId=${created.id}")
            return OrderNote(id = created.id, author = created.author.orEmpty(), note = created.note.wooDecoded(), dateCreated = created.dateCreated.orEmpty())
        } catch (e: Exception) {
            logError("addOrderNote orderId=$orderId", e)
            throw e
        }
    }

    /**
     * بازپرداخت سفارش رو در ووکامرس ثبت می‌کنه. api_refund=false چون این فروشگاه از درگاهی
     * که از طریق API قابل استرداد خودکار باشه استفاده نمی‌کنه (شتاب/کارت‌به‌کارت دستیه) - این
     * فقط بازپرداخت رو *ثبت* می‌کنه (برای گزارش/حسابداری و به‌روزشدن وضعیت سفارش)؛ مبلغ واقعی
     * باید جدا و دستی به حساب مشتری برگرده. endpoint بازپرداخت خودِ سفارش آپدیت‌شده رو
     * برنمی‌گردونه، پس بعد از ثبت، سفارش جدا دوباره گرفته و کش می‌شه.
     */
    suspend fun refundOrder(orderId: Long, amount: String, reason: String) {
        Log.d(TAG, "[refundOrder] START orderId=$orderId amount=$amount")
        try {
            val created = api.createRefund(
                orderId = orderId,
                key = key,
                secret = secret,
                refund = WooCreateRefundRequest(amount = amount, reason = reason.ifBlank { null })
            )
            // چون این مبلغِ واقعیه (نه فقط یه فیلد نمایشی)، پاسخ سرور با چیزی که فرستادیم
            // مقایسه می‌شه - یک بازپرداخت با شناسه‌ی نامعتبر یا مبلغ متفاوت یعنی روی ووکامرس
            // درست ثبت نشده، حتی اگه HTTP 200 برگشته باشه.
            if (created.id <= 0 || created.amount?.toDoubleOrNull() != amount.toDoubleOrNull()) {
                Log.e(TAG, "[refundOrder] MISMATCH orderId=$orderId sentAmount=$amount got=$created")
                throw IllegalStateException("بازپرداخت روی ووکامرس درست ثبت نشد. دوباره تلاش کن.")
            }
            refreshSingleOrder(orderId)
            Log.d(TAG, "[refundOrder] SUCCESS orderId=$orderId")
        } catch (e: Exception) {
            logError("refundOrder orderId=$orderId", e)
            throw e
        }
    }

    private suspend fun refreshSingleOrder(orderId: Long) {
        val fresh = api.order(id = orderId, key = key, secret = secret)
        dao.saveOrder(fresh.toEntity())
    }

    /**
     * محدودیت شناخته‌شده‌ی خودِ ووکامرس (نه این اپ): گاهی همون درخواستی که type رو به
     * "variable" تغییر می‌ده، فقط attributes رو اعمال می‌کنه و خودِ فیلد type بی‌صدا
     * "simple" می‌مونه - چندین گزارش روی ریپوی ووکامرس (از جمله issue #15927 و #12955)
     * دقیقاً همین رفتار رو دارن؛ #12955 مشاهده کرده که فرستادن دوباره‌ی همون درخواست جواب
     * می‌ده. این تابع نوع فعلی رو می‌گیره، اگه هنوز variable نشده retryRequest رو یک‌بار
     * دیگه می‌فرسته، و نوع نهایی (بعد از تلاش دوم، در صورت نیاز) رو برمی‌گردونه - صدا زننده
     * باید خودش بررسی کنه که واقعاً "variable" شده یا نه.
     */
    private suspend fun ensureProductIsVariable(productId: Long, currentType: String, retryRequest: WooProductRequest): String {
        if (currentType == "variable") return currentType
        Log.d(TAG, "[ensureProductIsVariable] type still '$currentType' for productId=$productId, retrying once (known WooCommerce quirk)")
        api.updateProduct(id = productId, key = key, secret = secret, product = retryRequest)
        return api.product(id = productId, key = key, secret = secret).type
    }

    suspend fun createProduct(draft: ProductDraft) {
        Log.d(TAG, "[createProduct] START name=${draft.name} type=${draft.type}")
        var createdId: Long? = null
        try {
            var created = api.createProduct(key = key, secret = secret, product = draft.toRequest())
            createdId = created.id
            Log.d(TAG, "[createProduct] created id=${created.id} type=${created.type}")
            if (draft.type == "variable") {
                val finalType = ensureProductIsVariable(created.id, created.type, WooProductRequest(type = "variable"))
                if (finalType != "variable") {
                    throw IllegalStateException("ووکامرس نوع محصول رو به «متغیر» تنظیم نکرد (بعد از دو تلاش) - دوباره تلاش کن.")
                }
                created = created.copy(type = finalType)
                createDraftVariations(created.id, draft)
            }
            // اگه محصول+Variationها واقعاً روی سرور ساخته شدن ولی فقط همین خوندنِ نهایی (برای
            // ذخیره‌ی محلی) شکست بخوره، نباید throw بشه - چون catch پایین با دیدن استثنا کل
            // محصول رو rollback/حذف می‌کنه، در حالی که چیزی خراب نیست، فقط کش محلی هنوز
            // به‌روز نشده. به‌جاش ذخیره‌ی محلی فقط در صورت موفقیت انجام می‌شه؛ سینک بعدی محصول
            // رو با Variationِ درست میاره.
            if (draft.type == "variable") {
                val variations = loadVariations(created.id)
                if (variations != null) {
                    dao.saveProduct(created.toEntity(variations))
                } else {
                    Log.w(TAG, "[createProduct] created OK but variation read-back failed id=${created.id}, will pick up on next sync")
                }
            } else {
                dao.saveProduct(created.toEntity(emptyList()))
            }
            Log.d(TAG, "[createProduct] SUCCESS id=${created.id}")
        } catch (e: Exception) {
            // برای محصول متغیر، اگه ساخت تنوع‌ها (که تنها جایی‌ان که واقعاً قیمت/موجودی
            // دارن) شکست بخوره، محصول والدِ تازه‌ساخته‌شده (بدون قیمت/موجودی خودش) رو هم پاک
            // می‌کنیم - وگرنه یک محصول ناقص و بی‌قیمت روی فروشگاه زنده می‌مونه بدون این‌که
            // کاربر (که پیام خطا دیده و فکر می‌کنه چیزی ثبت نشده) خبر داشته باشه.
            if (createdId != null) rollbackOrphanedProduct(createdId)
            logError("createProduct name=${draft.name}", e)
            throw e
        }
    }

    suspend fun createProduct(
        context: Context,
        draft: ProductDraft,
        imageUris: List<Uri>,
        onProgress: ((Uri, Float) -> Unit)? = null
    ) {
        Log.d(TAG, "[createProduct+images] START name=${draft.name} images=${imageUris.size}")
        var createdId: Long? = null
        try {
            // مثل updateProductWithImages: id رسانه‌ی تازه‌آپلودشده مستقیم فرستاده می‌شه، نه
            // src=آدرس (که باعث دانلود دوباره‌ی خودِ عکس توسط ووکامرس و شکست بی‌صدای احتمالی می‌شد).
            val uploadedImages = imageUris.map { uri ->
                val uploaded = uploadMedia(context, uri) { p -> onProgress?.invoke(uri, p) }
                WooImage(id = uploaded.id)
            }
            Log.d(TAG, "[createProduct+images] uploaded ${uploadedImages.size} images")
            val existingImages = draft.imageUrls.filter { it.isNotBlank() }.map { WooImage(src = it) }
            var created = api.createProduct(key = key, secret = secret, product = draft.toRequest(uploadedImages + existingImages))
            createdId = created.id
            Log.d(TAG, "[createProduct+images] created id=${created.id} type=${created.type} savedImages=${created.images.size}")
            val expectedImageCount = uploadedImages.size + existingImages.size
            if (created.images.size != expectedImageCount) {
                Log.e(TAG, "[createProduct+images] IMAGE COUNT MISMATCH expected=$expectedImageCount got=${created.images.size}")
                throw IllegalStateException(
                    "همه‌ی عکس‌ها موقع ساخت محصول ذخیره نشدن (ارسالی: $expectedImageCount, ذخیره‌شده: ${created.images.size})."
                )
            }
            if (draft.type == "variable") {
                val finalType = ensureProductIsVariable(created.id, created.type, WooProductRequest(type = "variable"))
                if (finalType != "variable") {
                    throw IllegalStateException("ووکامرس نوع محصول رو به «متغیر» تنظیم نکرد (بعد از دو تلاش) - دوباره تلاش کن.")
                }
                created = created.copy(type = finalType)
                // uploadedImages دقیقاً هم‌ترتیب با imageUris ورودیه - همون لیستی که UI (imageIndex
                // هر تنوع) روش شماره‌گذاری کرده، پس مستقیم به createDraftVariations پاس داده می‌شه.
                createDraftVariations(created.id, draft, uploadedImages)
            }
            // همون منطق createProduct بدون عکس: اگه فقط خوندنِ نهاییِ Variation شکست بخوره،
            // throw نشه - وگرنه catch پایین محصولی که واقعاً درست ساخته شده رو rollback می‌کنه.
            if (draft.type == "variable") {
                val variations = loadVariations(created.id)
                if (variations != null) {
                    dao.saveProduct(created.toEntity(variations))
                } else {
                    Log.w(TAG, "[createProduct+images] created OK but variation read-back failed id=${created.id}, will pick up on next sync")
                }
            } else {
                dao.saveProduct(created.toEntity(emptyList()))
            }
            Log.d(TAG, "[createProduct+images] SUCCESS id=${created.id}")
        } catch (e: Exception) {
            // همون rollback بالا (createProduct بدون عکس) - چه شکست به‌خاطر عکس ناقص باشه چه
            // تنوع‌های ناقص، محصول نیمه‌کاره‌ی والد نباید روی فروشگاه زنده بمونه.
            if (createdId != null) rollbackOrphanedProduct(createdId)
            logError("createProduct+images name=${draft.name}", e)
            throw e
        }
    }

    suspend fun setStoreClosed(closed: Boolean) = storeLockMutex.withLock {
        Log.d(TAG, "[setStoreClosed] START closed=$closed")
        val notice = if (closed) "فروشگاه موقتاً غیرفعال است. لطفاً بعداً مراجعه کنید." else ""
        val response = runCatching {
            api.setStoreLock(adminToken, StoreLockRequest(closed = closed, message = notice))
        }.onFailure { e ->
            logError("setStoreClosed", e)
        }.getOrNull()
        Log.d(TAG, "[setStoreClosed] server response=$response (null means request failed, falling back to local value)")
        dao.saveStoreSettings(StoreSettingsEntity(isClosed = response?.closed ?: closed, notice = response?.message ?: notice))
    }

    /**
     * وضعیت واقعیِ فعلیِ قفل فروشگاه رو از سرور می‌خونه و کش محلی رو باهاش هماهنگ می‌کنه.
     *
     * باگ واقعی (گزارش‌شده): قبلاً تنها راهی که وضعیت محلی (isStoreClosed) نوشته می‌شد،
     * setStoreClosed بود - یعنی فقط وقتی خودِ همین اپ فروشگاه رو باز/بسته می‌کرد. اگه فروشگاه
     * از یه مسیر دیگه (اسنیپت #45 روی خودِ سایت، دستگاه دیگه، یا هر چیز دیگه‌ای که همین
     * endpoint رو صدا بزنه) بسته می‌شد، این اپ هیچ‌وقت نمی‌فهمید و همیشه آخرین مقدار محلیِ
     * ذخیره‌شده (که می‌تونست کاملاً منسوخ باشه، مثلاً «باز» درحالی‌که فروشگاه واقعاً بسته و
     * غیرقابل‌خرید بود) رو نشون می‌داد. الان این تابع از refreshAll و از باز شدن خودِ
     * StoreControlScreen صدا زده می‌شه تا وضعیت واقعی همیشه از سرور verify بشه.
     */
    suspend fun refreshStoreLock() = storeLockMutex.withLock {
        Log.d(TAG, "[refreshStoreLock] START")
        try {
            val response = api.getStoreLock(adminToken)
            dao.saveStoreSettings(StoreSettingsEntity(isClosed = response.closed, notice = response.message))
            Log.d(TAG, "[refreshStoreLock] SUCCESS closed=${response.closed}")
        } catch (e: Exception) {
            // اگه سرور در دسترس نبود، کش محلی (هرچی که هست) دست‌نخورده می‌مونه - بهتر از این‌که
            // خطای شبکه رو با یک پیش‌فرض اشتباه (مثلاً «باز») جایگزین کنیم.
            logError("refreshStoreLock", e)
        }
    }

    /**
     * تصویر اطلاعیه‌ی بالای سایت رو عوض می‌کنه - اول عکس محلی انتخاب‌شده رو با همون مسیر
     * آپلود محصولات (uploadMedia) به کتابخانه‌ی رسانه‌ی وردپرس می‌فرسته، بعد آدرس نتیجه رو با
     * endpoint تازه‌ی notification-image توی custom_theme_options[notification_image] ذخیره
     * می‌کنه. این کاملاً جدا از setStoreClosed/updateStoreNotice بالاست - آن‌ها پیام متنی
     * «فروشگاه بسته»ان، این یک تصویر بی‌ربط تو تنظیمات قالب سایته.
     */
    suspend fun updateNotificationImage(context: Context, uri: Uri): String {
        Log.d(TAG, "[updateNotificationImage] START uri=$uri")
        try {
            val uploaded = uploadBannerMedia(context, uri)
            val imageUrl = uploaded.sourceUrl ?: uploaded.url
                ?: throw IllegalStateException("آپلود عکس آدرسی برنگردوند.")
            val response = api.setNotificationImage(adminToken, NotificationImageRequest(imageUrl))
            if (!response.success) {
                throw IllegalStateException("سرور تصویر اطلاعیه رو ذخیره نکرد.")
            }
            Log.d(TAG, "[updateNotificationImage] SUCCESS url=${response.notificationImage}")
            return response.notificationImage ?: imageUrl
        } catch (e: Exception) {
            logError("updateNotificationImage", e)
            throw e
        }
    }

    /** فقط یک آدرس عکس از قبل شناخته‌شده (مثلاً از تاریخچه‌ی بنرها) رو دوباره به‌عنوان تصویر
     * اطلاعیه ست می‌کنه - بدون آپلود دوباره، برای استفاده‌ی مجدد سریع. */
    suspend fun reapplyNotificationImage(imageUrl: String): String {
        Log.d(TAG, "[reapplyNotificationImage] START url=$imageUrl")
        try {
            val response = api.setNotificationImage(adminToken, NotificationImageRequest(imageUrl))
            if (!response.success) {
                throw IllegalStateException("سرور تصویر اطلاعیه رو ذخیره نکرد.")
            }
            Log.d(TAG, "[reapplyNotificationImage] SUCCESS")
            return response.notificationImage ?: imageUrl
        } catch (e: Exception) {
            logError("reapplyNotificationImage", e)
            throw e
        }
    }

    /** تاریخچه‌ی بنرهایی که این اپ تا حالا برای اطلاعیه‌ی بالای سایت تنظیم کرده - برای استفاده‌ی
     * مجدد/حذف. کاملاً محلی، نگاه کن به SavedBannerEntity. */
    val savedBanners = dao.observeSavedBanners().map { list ->
        list.map { SavedBanner(id = it.id, imageUrl = it.imageUrl, label = it.label, createdAt = it.createdAt) }
    }

    suspend fun saveBannerToLibrary(imageUrl: String, label: String) {
        dao.insertSavedBanner(SavedBannerEntity(imageUrl = imageUrl, label = label, createdAt = System.currentTimeMillis()))
    }

    suspend fun deleteSavedBanner(id: Long) = dao.deleteSavedBanner(id)

    /** توکن FCM این دستگاه رو به وردپرس اطلاع می‌ده تا سرور بتونه موقع ثبت سفارش جدید پوش واقعی بزنه. */
    /** قبلاً خطا رو داخلی می‌بلعید (runCatching بدون throw)، یعنی RegisterFcmTokenWorker همیشه
     * Result.success() می‌دید و بلوک retry() ش هرگز اجرا نمی‌شد - یک شکست موقت شبکه باعث می‌شد
     * توکن هیچ‌وقت دوباره ارسال نشه و پوش سفارش جدید بی‌صدا و برای همیشه غیرفعال بمونه. حالا
     * خطا throw می‌شه تا همون retry موجود توی Worker واقعاً کار کنه. */
    suspend fun registerFcmToken(fcmToken: String) {
        Log.d(TAG, "[registerFcmToken] START")
        try {
            api.registerFcmToken(adminToken, FcmTokenRequest(token = fcmToken))
        } catch (e: Exception) {
            logError("registerFcmToken", e)
            throw e
        }
    }

    /**
     * variationImages: لیست عکس‌های آپلودشده‌ی محصول والد (به همون ترتیب imageUris فرستاده‌شده
     * به createProduct) - برای این‌که هر تنوع بتونه یکی از همین عکس‌های گالری محصول رو به
     * خودش اختصاص بده (imageIndex)، بدون نیاز به آپلود جدا. خالی یعنی هیچ عکسی برای محصول
     * فرستاده نشده (پس هیچ تنوعی هم عکس اختصاصی نمی‌گیره).
     */
    private suspend fun createDraftVariations(productId: Long, draft: ProductDraft, variationImages: List<WooImage> = emptyList()) {
        Log.d(TAG, "[createDraftVariations] productId=$productId count=${draft.variations.size}")
        draft.variations.forEach { variation ->
            try {
                api.createVariation(
                    productId = productId,
                    key = key,
                    secret = secret,
                    variation = WooVariationRequest(
                        status = draft.status,
                        regularPrice = variation.regularPrice,
                        salePrice = variation.salePrice.ifBlank { null },
                        // قبلاً همیشه manageStock=true فرستاده می‌شد و کاربر نمی‌تونست موجودی
                        // این تنوع رو «مدیریت‌نشده» (همیشه قابل‌خرید) بذاره؛ الان دقیقاً از
                        // سوییچ per-variation کاربر پیروی می‌کنه.
                        manageStock = variation.manageStock,
                        stockQuantity = variation.stockQuantity.takeIf { variation.manageStock },
                        image = variation.imageIndex?.let { index -> variationImages.getOrNull(index) },
                        // اسلاگ واقعی مقدار (نه اسم نمایشی فارسی) - وگرنه ووکامرس تنوع رو
                        // می‌سازه ولی به مقدار متناظرش وصل نمی‌شه (توضیح کامل روی
                        // ProductVariationDraft.optionSlug). اگه به هر دلیلی اسلاگ ناشناخته
                        // بود (نباید پیش بیاد، چون createProductFlow قبل از این‌جا پرش می‌کنه)،
                        // به‌عنوان fallback از اسم نمایشی استفاده می‌شه.
                        attributes = listOf(WooAttribute(id = draft.attributeId, name = draft.attributeName, option = variation.optionSlug ?: variation.option))
                    )
                )
                Log.d(TAG, "[createDraftVariations] created variation option=${variation.option}")
            } catch (e: Exception) {
                logError("createDraftVariations productId=$productId option=${variation.option}", e)
                throw e
            }
        }
    }

    /**
     * محصول متغیر تازه‌ساخته‌شده (که خودش هیچ قیمت/موجودی‌ای نداره - این‌ها روی تنوع‌هاست) رو
     * پاک می‌کنه، فقط وقتی ساخت تنوع‌ها شکست خورده. بدون این rollback، اگه حتی یکی از
     * تنوع‌ها (مثلاً به‌خاطر کد محصول تکراری یا خطای شبکه) شکست می‌خورد، محصول والدِ ناقص
     * (بدون هیچ تنوعی، پس عملاً بدون قیمت/موجودی) روی خودِ فروشگاه زنده می‌موند و کاربر
     * فکر می‌کرد کل عملیات لغو شده - این همون علت گزارش «محصول بدون قیمت/موجودی ثبت می‌شه» بود.
     */
    private suspend fun rollbackOrphanedProduct(productId: Long) {
        runCatching { api.deleteProduct(id = productId, force = false, key = key, secret = secret) }
            .onFailure { e -> logError("rollbackOrphanedProduct id=$productId", e) }
    }

    /**
     * null یعنی گرفتن Variationها شکست خورد (نه این‌که محصول واقعاً صفر Variation داره) -
     * قبلاً این تابع در صورت شکست emptyList برمی‌گردوند که از «واقعاً صفر Variation» قابل
     * تشخیص نبود؛ همه‌ی صداکننده‌ها هم بی‌قید‌وشرط نتیجه رو روی Room ذخیره می‌کردن، یعنی یک
     * قطعی موقت شبکه می‌تونست کش درست و قبلی یک محصول Variable رو با قیمت/موجودی خالی
     * (نمایش داده‌شده به‌صورت «نامحدود») جایگزین کنه. حالا هر صداکننده خودش تصمیم می‌گیره:
     * کش قبلی رو نگه داره، خطا بده، یا ذخیره رو موقتاً رد کنه.
     */
    private suspend fun loadVariations(productId: Long): List<WooVariation>? {
        Log.d(TAG, "[loadVariations] productId=$productId")
        return runCatching {
            buildList {
                var page = 1
                while (true) {
                    val chunk = api.variations(productId = productId, perPage = 100, page = page, key = key, secret = secret)
                    Log.d(TAG, "[loadVariations] productId=$productId page=$page returned ${chunk.size}")
                    addAll(chunk)
                    if (chunk.size < 100) break
                    page++
                }
            }
        }.onFailure { e ->
            logError("loadVariations productId=$productId", e)
        }.getOrNull()
    }

    private fun ProductVariationSummary.toWooVariation() = WooVariation(
        id = id,
        sku = sku,
        status = status,
        regularPrice = regularPrice,
        salePrice = salePrice,
        manageStock = manageStock,
        stockQuantity = stockQuantity
    )

    /**
     * عکس‌های خام دوربین/گالری (اغلب ۵ تا ۱۵ مگابایت، بعضاً بیشتر) قبل از آپلود کوچیک/فشرده
     * می‌شن (حداکثر ضلع ۱۶۰۰px، JPEG کیفیت ۸۲) - آپلود فایل خام روی اینترنت موبایل ضعیف
     * دقیقاً همون چیزیه که باعث می‌شد آپلود گاهی تایم‌اوت/قطع بشه و از دید کاربر «شانسی» به
     * نظر برسه؛ فایل کوچیک‌تر هم سریع‌تره هم قابل‌اعتمادتر. علاوه بر این، اگه با وجود کوچیک‌سازی
     * باز هم آپلود به‌خاطر یک قطعی لحظه‌ای شبکه شکست بخوره، تا ۲ بار دیگه (با کمی مکث) دوباره
     * تلاش می‌شه قبل از این‌که واقعاً به کاربر خطا نشون داده بشه.
     */
    private suspend fun uploadMedia(context: Context, uri: Uri, onProgress: ((Float) -> Unit)? = null): MediaUploadResponse {
        Log.d(TAG, "[uploadMedia] START uri=$uri")
        val bytes = try {
            withContext(Dispatchers.Default) { compressImageForUpload(context, uri) }
        } catch (e: Exception) {
            logError("uploadMedia compress uri=$uri", e)
            throw e
        }
        Log.d(TAG, "[uploadMedia] compressed to ${bytes.size} bytes")

        var lastError: Exception? = null
        repeat(UPLOAD_MAX_ATTEMPTS) { attempt ->
            try {
                var body: RequestBody = bytes.toRequestBody("image/jpeg".toMediaTypeOrNull())
                if (onProgress != null) body = ProgressRequestBody(body, onProgress)
                val file = MultipartBody.Part.createFormData("file", "jluxe-${System.currentTimeMillis()}.jpg", body)
                val response = api.uploadMedia(adminToken, file)
                Log.d(TAG, "[uploadMedia] SUCCESS attempt=${attempt + 1} response=$response")
                if (response.id == null) error("شناسه‌ی رسانه از سایت دریافت نشد")
                onProgress?.invoke(1f)
                return response
            } catch (e: Exception) {
                lastError = e
                logError("uploadMedia uri=$uri attempt=${attempt + 1}", e)
                if (attempt < UPLOAD_MAX_ATTEMPTS - 1) {
                    onProgress?.invoke(0f)
                    delay(1200L * (attempt + 1))
                }
            }
        }
        throw lastError ?: IllegalStateException("آپلود عکس ناموفق بود")
    }

    /**
     * برخلاف uploadMedia (که برای عکس واقعی دوربین/گالریه و عمداً کوچیک/JPEG می‌کنه)، بنر یه
     * تصویر تولیدشده از متنه - همون کوچیک‌سازی به ۱۶۰۰px و فشرده‌سازی JPEG کیفیت ۸۲ دقیقاً
     * چیزیه که لبه‌های تیز متن رو محو می‌کنه. اینجا بایت‌های PNG بدون‌تلفاتِ خروجی
     * renderTextBanner عیناً (بدون resize/recompress) فرستاده می‌شه.
     *
     * پسوند "-noopt" هم لازمه: افزونه‌ی سمت سایت «JLuxe Image Optimizer» هر عکس آپلودی رو
     * خودکار Resize (حداکثر ~۱۲۰۰px) + تبدیل به WebP با فشرده‌سازی خیلی زیاد می‌کنه - که همین
     * دو مرحله (نه رزولوشن اپ) علت واقعی تار شدن متن بنر روی سایت بود؛ طبق کد خودِ افزونه
     * (jluxe-image-optimizer/includes/class-image-processor.php, process_file) اگه نام فایل
     * شامل "-noopt" باشه، افزونه کلاً از پردازش این فایل صرف‌نظر می‌کنه و عکس عیناً سرو می‌شه.
     */
    private suspend fun uploadBannerMedia(context: Context, uri: Uri): MediaUploadResponse {
        Log.d(TAG, "[uploadBannerMedia] START uri=$uri")
        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
            ?: error("فایل بنر قابل خواندن نیست")
        Log.d(TAG, "[uploadBannerMedia] read ${bytes.size} bytes")

        var lastError: Exception? = null
        repeat(UPLOAD_MAX_ATTEMPTS) { attempt ->
            try {
                val body: RequestBody = bytes.toRequestBody("image/png".toMediaTypeOrNull())
                val file = MultipartBody.Part.createFormData(
                    "file",
                    "jluxe-banner-${System.currentTimeMillis()}-noopt.png",
                    body
                )
                val response = api.uploadMedia(adminToken, file)
                Log.d(TAG, "[uploadBannerMedia] SUCCESS attempt=${attempt + 1} response=$response")
                if (response.id == null) error("شناسه‌ی رسانه از سایت دریافت نشد")
                return response
            } catch (e: Exception) {
                lastError = e
                logError("uploadBannerMedia uri=$uri attempt=${attempt + 1}", e)
                if (attempt < UPLOAD_MAX_ATTEMPTS - 1) delay(1200L * (attempt + 1))
            }
        }
        throw lastError ?: IllegalStateException("آپلود بنر ناموفق بود")
    }
}

private const val UPLOAD_MAX_ATTEMPTS = 3
private const val MAX_IMAGE_DIMENSION = 1600
private const val JPEG_QUALITY = 82

/**
 * دیکد+کوچیک‌سازی+چرخش‌درست (بر اساس EXIF) عکس محلی و خروجی JPEG فشرده. دیکد در دو مرحله
 * (اول فقط ابعاد، بعد با inSampleSize مناسب) انجام می‌شه تا روی عکس‌های خیلی بزرگ OutOfMemory
 * نده.
 */
private fun compressImageForUpload(context: Context, uri: Uri): ByteArray {
    val resolver = context.contentResolver
    val orientation = resolver.openInputStream(uri)?.use { stream ->
        ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
    } ?: ExifInterface.ORIENTATION_NORMAL

    // نکته: BitmapFactory.decodeStream همیشه null برمی‌گردونه وقتی inJustDecodeBounds=true -
    // این رفتار عمدی/مستنده (ابعاد توی bounds.outWidth/outHeight پر می‌شه، نه توی مقدار
    // برگشتی)، پس نباید مثل «فایل نامعتبر» باهاش رفتار بشه؛ فقط باز شدن خودِ استریم چک می‌شه.
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    val boundsStream = resolver.openInputStream(uri) ?: error("فایل عکس قابل خواندن نیست")
    boundsStream.use { BitmapFactory.decodeStream(it, null, bounds) }

    var sampleSize = 1
    while (bounds.outWidth / sampleSize > MAX_IMAGE_DIMENSION * 2 || bounds.outHeight / sampleSize > MAX_IMAGE_DIMENSION * 2) {
        sampleSize *= 2
    }
    val decoded = resolver.openInputStream(uri)?.use {
        BitmapFactory.decodeStream(it, null, BitmapFactory.Options().apply { inSampleSize = sampleSize })
    } ?: error("فایل عکس قابل خواندن نیست")

    val rotated = applyExifRotation(decoded, orientation)

    val longestSide = maxOf(rotated.width, rotated.height)
    val scale = MAX_IMAGE_DIMENSION.toFloat() / longestSide
    val resized = if (scale < 1f) {
        Bitmap.createScaledBitmap(rotated, (rotated.width * scale).toInt().coerceAtLeast(1), (rotated.height * scale).toInt().coerceAtLeast(1), true)
    } else {
        rotated
    }

    val output = ByteArrayOutputStream()
    resized.compress(Bitmap.CompressFormat.JPEG, JPEG_QUALITY, output)
    if (resized !== rotated) rotated.recycle()
    if (rotated !== decoded) decoded.recycle()
    resized.recycle()
    return output.toByteArray()
}

private fun applyExifRotation(bitmap: Bitmap, orientation: Int): Bitmap {
    val matrix = Matrix()
    when (orientation) {
        ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
        ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
        ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
        ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
        ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
        else -> return bitmap
    }
    return Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
}

/**
 * RequestBody wrapper که موقع نوشتن بایت‌ها روی سیم، پیشرفت واقعی آپلود (نه فقط نمایشی/نامعین)
 * رو از طریق onProgress (۰ تا ۱) گزارش می‌ده - برای نوار پیشرفت آپلود عکس روی UI.
 */
private class ProgressRequestBody(
    private val delegate: RequestBody,
    private val onProgress: (Float) -> Unit
) : RequestBody() {
    override fun contentType() = delegate.contentType()
    override fun contentLength() = delegate.contentLength()
    override fun writeTo(sink: BufferedSink) {
        val total = contentLength()
        var written = 0L
        val countingSink = object : ForwardingSink(sink) {
            override fun write(source: Buffer, byteCount: Long) {
                super.write(source, byteCount)
                written += byteCount
                if (total > 0) onProgress((written.toFloat() / total).coerceIn(0f, 1f))
            }
        }
        val bufferedSink = countingSink.buffer()
        delegate.writeTo(bufferedSink)
        bufferedSink.flush()
    }
}
