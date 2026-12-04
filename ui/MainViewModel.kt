package ir.jluxe.admin.ui

import android.content.Context
import android.net.Uri
import android.util.Log
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import ir.jluxe.admin.data.api.WooDefaultAttribute
import ir.jluxe.admin.data.repository.AdminRepository
import ir.jluxe.admin.data.repository.ProductImageRef
import ir.jluxe.admin.domain.BulkPriceProgress
import ir.jluxe.admin.domain.CustomerProfile
import ir.jluxe.admin.domain.OrderSummary
import ir.jluxe.admin.domain.ProductAttributeOption
import ir.jluxe.admin.domain.ProductBrandOption
import ir.jluxe.admin.domain.ProductCategoryOption
import ir.jluxe.admin.domain.ProductDraft
import ir.jluxe.admin.domain.ProductSummary
import ir.jluxe.admin.domain.ProductSyncStats
import ir.jluxe.admin.domain.ProductVariationSummary
import ir.jluxe.admin.domain.SavedBanner
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private const val TAG = "MainViewModel"

/**
 * کلید meta_data سفارش که کد رهگیری توش ذخیره می‌شه. این دقیقاً همون کلیدی‌ست که متاباکس
 * «شماره پیگیری مرسوله» توی صفحه‌ی سفارش وردپرس ازش استفاده می‌کنه (فیلد name="tracking_number")
 * - نه یک کلید اختصاصی جدید - تا کدی که از قبل توی ووکامرس ثبت شده همینجا دیده بشه و برعکس.
 */
const val ORDER_TRACKING_META_KEY = "tracking_number"

/** وقتی repository به‌جای ذخیره‌ی فوری، بی‌اینترنتی رو تشخیص داده و محلی صف کرده - نگاه کن به
 * سند طراحی «صف نوشتن آفلاین» و AdminRepository.flushPendingOperations. */
private const val OFFLINE_QUEUED_MESSAGE = "بدون اینترنت - ذخیره شد و به‌محض اتصال ارسال می‌شه"

class MainViewModel(private val repository: AdminRepository) : ViewModel() {
    // قبلاً یک Boolean واحد بود که همه‌ی عملیات‌های busy (ذخیره‌ی محصول، رفرش سفارشات، رفرش
    // ویژگی‌ها تو پس‌زمینه‌ی init و ...) رو یک‌جا نشون می‌داد؛ چون هر صفحه‌ی PullToRefreshBox
    // مستقیم همین یکی رو می‌خوند، spinner یه صفحه با busy شدن یه عملیات کاملاً بی‌ربط (مثلاً
    // ذخیره‌ی یه محصول تو صفحه‌ی محصولات، وقتی کاربر تو صفحه‌ی سفارشاته) می‌چرخید و انگار
    // «همیشه در حال لود» به‌نظر می‌رسید. الان اسم هر عملیات (همون رشته‌ی operation) نگه داشته
    // می‌شه تا هر صفحه فقط برای عملیات مربوط به خودش spinner نشون بده.
    private val busyOperations = MutableStateFlow<Set<String>>(emptySet())
    private val message = MutableStateFlow<String?>(null)
    private val isError = MutableStateFlow(false)
    // برخلاف message/isError (که بعد از نمایش Snackbar پاک می‌شن)، این تا سینک موفق بعدی
    // پایدار می‌مونه - برای تفکیک «واقعاً هیچ محصولی/سفارشی نیست» از «سینک شکست خورد و لیست
    // فقط به همین خاطر خالیه» تو ProductsScreen/OrdersScreen.
    private val _lastSyncFailed = MutableStateFlow(false)

    // جدا از AdminUiState نگه داشته می‌شه (نه از طریق combine اصلی) چون فقط زمان اجرای
    // تغییر قیمت گروهی معنی داره و نیازی نیست بقیه‌ی صفحات هر بار بابتش recompose بشن.
    private val _bulkPriceProgress = MutableStateFlow<BulkPriceProgress?>(null)
    val bulkPriceProgress: StateFlow<BulkPriceProgress?> = _bulkPriceProgress

    // پیشرفت آپلود هر عکسِ محلی (کلید = Uri عکس) موقع ذخیره/ساخت محصول: ۰..۱ = درصد آپلود،
    // ۱ = تمام‌شده، -۱ = خطا. UI (ProductImageManagerRow / AddProductScreen) روی خودِ thumbnail
    // این عکس یک نوار/آیکون بر همین اساس نشون می‌ده - قبلاً هیچ بازخوردی نبود و کاربر متوجه
    // نمی‌شد آپلود واقعاً انجام شده یا نه.
    private val _imageUploadProgress = MutableStateFlow<Map<Uri, Float>>(emptyMap())
    val imageUploadProgress: StateFlow<Map<Uri, Float>> = _imageUploadProgress

    // نگاشت شناسه‌ی رسانه -> آدرس نسخه‌ی کوچیک‌شده‌ی عکس، برای لیست محصولات - جدا از uiState
    // اصلی نگه داشته می‌شه (مثل bulkPriceProgress/imageUploadProgress بالا) چون فقط
    // ProductCardItem بهش نیاز داره و نباید بقیه‌ی صفحات هر بار recompose بشن.
    val thumbnails: StateFlow<Map<Long, String>> =
        repository.thumbnails.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyMap())

    /** شناسه‌ی سفارش/محصولی که یک نوشتنِ آفلاین هنوز براش در صفه - برای badge «در انتظار
     * ارسال». جدا از uiState اصلی نگه داشته می‌شه، مثل thumbnails بالا. */
    val pendingOperationTargetIds: StateFlow<Set<Long>> =
        repository.pendingOperationTargetIds.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptySet())

    /**
     * پروفایل هر مشتری از روی سفارش‌های همون شماره‌تلفن تجمیع می‌شه - ووکامرس اصلاً موجودیت
     * «مشتری» یکتایی برای سفارش‌های مهمان نداره، پس تلفن قابل‌اعتمادترین کلید مشترکه. جدا از
     * uiState اصلی نگه داشته می‌شه (مثل thumbnails بالا) چون فقط صفحه‌ی مشتریان بهش نیاز داره.
     */
    val customers: StateFlow<List<CustomerProfile>> = combine(repository.orders, repository.customerCrmEntries) { orders, crmEntries ->
        val crmByPhone = crmEntries.associateBy { it.phone }
        orders.filter { it.phone.isNotBlank() }
            .groupBy { it.phone.trim() }
            .map { (phone, customerOrders) ->
                val sortedByDate = customerOrders.sortedBy { UiFormatters.parseWooDate(it.dateCreated) }
                val latest = sortedByDate.last()
                val crm = crmByPhone[phone]
                val tags = crm?.tagsJson?.let { json ->
                    runCatching { Gson().fromJson<List<String>>(json, object : TypeToken<List<String>>() {}.type) }.getOrDefault(emptyList())
                }.orEmpty()
                CustomerProfile(
                    phone = phone,
                    name = latest.customerName,
                    email = latest.email,
                    orderCount = customerOrders.size,
                    totalSpent = customerOrders.sumOf { it.total.toDoubleOrNull() ?: 0.0 },
                    firstPurchaseAt = sortedByDate.first().dateCreated,
                    lastPurchaseAt = latest.dateCreated,
                    stage = crm?.stage ?: "new",
                    tags = tags,
                    note = crm?.note.orEmpty()
                )
            }
            .sortedByDescending { it.totalSpent }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun updateCustomerCrm(phone: String, stage: String? = null, tags: List<String>? = null, note: String? = null) =
        viewModelScope.launch { repository.updateCustomerCrm(phone, stage, tags, note) }

    private data class CatalogOptions(
        val attributes: List<ProductAttributeOption>,
        val categories: List<ProductCategoryOption>,
        val brands: List<ProductBrandOption>
    )

    private data class CoreData(
        val products: List<ProductSummary>,
        val orders: List<OrderSummary>,
        val isStoreClosed: Boolean,
        val storeNotice: String,
        val catalog: CatalogOptions
    )

    private data class Feedback(
        val message: String?,
        val isError: Boolean
    )

    // combine() نسخه‌ی typed فقط تا ۵ فلو رو پشتیبانی می‌کنه؛ برای اینکه coreData به ۶ فلو
    // نرسه، attributes/categories/brands اول توی یک فلو واسط (catalogOptions) جمع می‌شن.
    // هر سه حالا از repository (Room) میان، نه یک StateFlow محلی.
    private val catalogOptions = combine(repository.attributes, repository.categories, repository.brands) { attrs, cats, brandList ->
        CatalogOptions(attributes = attrs, categories = cats, brands = brandList)
    }

    private val coreData = combine(
        repository.products,
        repository.orders,
        repository.storeSettings,
        catalogOptions
    ) { products, orders, settings, catalog ->
        Log.d(TAG, "[coreData] products=${products.size} orders=${orders.size} isStoreClosed=${settings.isClosed}")
        CoreData(
            products = products,
            orders = orders,
            isStoreClosed = settings.isClosed,
            storeNotice = settings.notice,
            catalog = catalog
        )
    }

    private val feedback = combine(message, isError) { currentMessage, currentIsError ->
        Feedback(message = currentMessage, isError = currentIsError)
    }

    val uiState: StateFlow<AdminUiState> = combine(
        coreData,
        busyOperations,
        feedback,
        _lastSyncFailed
    ) { core, currentBusyOps, currentFeedback, syncFailed ->
        Log.d(TAG, "[uiState] busyOps=$currentBusyOps products=${core.products.size} orders=${core.orders.size} isError=${currentFeedback.isError} message=${currentFeedback.message}")
        AdminUiState(
            products = core.products,
            orders = core.orders,
            attributes = core.catalog.attributes,
            categories = core.catalog.categories,
            brands = core.catalog.brands,
            salesReport = UiFormatters.salesReport(core.orders),
            isStoreClosed = core.isStoreClosed,
            storeNotice = core.storeNotice,
            isBusy = currentBusyOps.isNotEmpty(),
            message = currentFeedback.message,
            isError = currentFeedback.isError,
            lastSyncFailed = syncFailed
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), AdminUiState())

    /** برای PullToRefreshBox هر صفحه - فقط وقتی spinner نشون بده که عملیات مربوط به *همون*
     * صفحه در حال اجراست، نه هر عملیات busy دیگه‌ای تو کل اپ (نگاه کن به کامنت busyOperations). */
    private fun isRefreshingFor(vararg operations: String): StateFlow<Boolean> =
        busyOperations.map { ops -> operations.any { it in ops } }
            .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), false)

    val isRefreshingProducts: StateFlow<Boolean> = isRefreshingFor("refreshProducts", "refreshAll")
    val isRefreshingOrders: StateFlow<Boolean> = isRefreshingFor("refreshOrders", "refreshAll")
    val isRefreshingDashboard: StateFlow<Boolean> = isRefreshingFor("refreshAll", "refreshProducts", "refreshOrders")
    val isRefreshingAttributes: StateFlow<Boolean> = isRefreshingFor("refreshAttributes")

    init {
        // قبلاً هر بار اپ باز می‌شد، بدون قید و شرط یک refreshAll() کامل (همه‌ی صفحات محصولات +
        // Variationهای هر محصول Variable) اجرا می‌شد که با کاتالوگ بزرگ خیلی کند بود. الان:
        // اگه از قبل دیتای کش‌شده توی Room هست، همون فوری نمایش داده می‌شه و منتظر شبکه نمی‌مونیم؛
        // فقط اگه کش کاملاً خالیه (نصب اول) یک بار خودکار refresh می‌کنیم. بروزرسانی‌های بعدی
        // فقط با دکمه‌ی «بروزرسانی» دستیه.
        // وضعیت قفل فروشگاه (باز/بسته) برخلاف بقیه‌ی دیتا، همیشه (چه کش خالی باشه چه نه) و
        // مستقل از refreshAll روی هر باز شدن اپ تازه می‌شه - چون فقط یک درخواست سبک GET‌ه (نه
        // کاتالوگ سنگین محصولات)، و باگ واقعی گزارش‌شده دقیقاً همین بود: فروشگاه از یه مسیر
        // دیگه بسته شده بود ولی اپ (چون دیتای کش‌شده داشت و refreshAll کامل صدا زده نمی‌شد)
        // تا وقتی کسی دستی «بروزرسانی» نمی‌زد، همچنان «فروشگاه باز است» نشون می‌داد.
        refreshStoreLock()

        viewModelScope.launch {
            val hasCachedData = repository.products.first().isNotEmpty() || repository.orders.first().isNotEmpty()
            val hasCachedAttributes = repository.attributes.first().isNotEmpty()
            Log.d(TAG, "[init] hasCachedData=$hasCachedData hasCachedAttributes=$hasCachedAttributes")
            if (!hasCachedData) {
                // refreshAll() خودش دسته‌بندی/برند رو هم می‌گیره، پس اینجا دوباره لازم نیست.
                refreshAll()
            } else {
                // دسته‌بندی/برند الان توی Room کش می‌شن (مثل محصولات/سفارشات) پس فوری از کش
                // نمایش داده می‌شن؛ اینجا فقط یک fetch تازه در پس‌زمینه می‌زنیم تا اگه چیزی
                // سمت ووکامرس عوض شده (برند/دسته‌بندی جدید و ...) به‌روز بشه.
                refreshCatalogOptions()
            }
            // ویژگی‌ها (attributes) هم الان کش می‌شن؛ برخلاف دسته‌بندی/برند، عمداً روی هر باز
            // شدن اپ خودکار رفرش نمی‌شن (برای هر ویژگی یک درخواست جدا لازمه که فشار بی‌مورد
            // به ووکامرسه) - فقط اگه کش کاملاً خالیه (اولین بار) یک بار گرفته می‌شن؛ بعدش
            // فقط با درخواست صریح کاربر (دکمه‌ی بروزرسانی توی خودِ انتخابگر ویژگی).
            if (!hasCachedAttributes) {
                refreshAttributes()
            }
        }
    }

    fun refreshCatalogOptions() = launchBusy("refreshCatalogOptions", null) {
        coroutineScope {
            launch { repository.refreshCategories() }
            launch { repository.refreshBrands() }
        }
    }

    /** فقط با درخواست صریح کاربر صدا زده بشه (نه خودکار) - هر بار برای *هر* ویژگی یک
     * درخواست جدا به ووکامرس می‌زنه (مقادیرش)، پس نباید بی‌جهت تکرار بشه. */
    fun refreshAttributes() = launchBusy("refreshAttributes", "ویژگی‌ها بروزرسانی شد") {
        repository.refreshAttributes()
    }

    fun refreshAll() = launchBusy("refreshAll", "اطلاعات بروزرسانی شد") {
        // قبلاً این پنج تا پشت‌سرهم (ترتیبی) اجرا می‌شدن - یعنی سفارشات و دسته‌بندی/برند حتی
        // شروع به لود شدن نمی‌کردن تا کل محصولات (که خودش کندترینه) تموم بشه. الان مستقل از هم
        // و هم‌زمان اجرا می‌شن؛ محصولات هم خودش (توی refreshProducts) به‌تدریج ظاهر می‌شه.
        // attributes اینجا نیست چون init جدا (فقط وقتی کش خالیه) صداش می‌زنه.
        try {
            coroutineScope {
                launch { repository.refreshProducts() }
                launch { repository.refreshOrders() }
                launch { repository.refreshCategories() }
                launch { repository.refreshBrands() }
                launch { repository.refreshStoreLock() }
            }
            _lastSyncFailed.value = false
        } catch (e: Exception) {
            // برای تفکیک «سینک شکست خورد» از «واقعاً هیچ محصولی/سفارشی نیست» تو
            // ProductsScreen/OrdersScreen - مخصوصاً نصب اول بدون کش قبلی + بی‌اینترنتی.
            _lastSyncFailed.value = true
            throw e
        }
    }

    fun refreshProducts() = launchBusyWithMessage("refreshProducts") {
        // دکمه‌ی «بروزرسانی» توی تب محصولات قبلاً فقط خودِ محصولات رو رفرش می‌کرد - یعنی اگه
        // برند/دسته‌بندی‌ای سمت ووکامرس اضافه/تغییر می‌کرد، تا ری‌استارت کامل اپ دیده نمی‌شد.
        // الان دسته‌بندی/برند رو هم با هم می‌گیره چون این‌ها مستقیماً روی همین صفحه (فیلترها)
        // اثر می‌ذارن.
        var stats: ProductSyncStats? = null
        try {
            coroutineScope {
                launch { stats = repository.refreshProducts() }
                launch { repository.refreshCategories() }
                launch { repository.refreshBrands() }
            }
            _lastSyncFailed.value = false
        } catch (e: Exception) {
            _lastSyncFailed.value = true
            throw e
        }
        stats?.let { formatSyncMessage(it) } ?: "محصولات بروزرسانی شد"
    }

    /** پیام قابل‌نمایش آمار سینک (جدید/به‌روزشده/حذف‌شده/مدت) - طبق درخواست کاربر برای دیدن
     * نتیجه‌ی واقعی سینک افزایشی، نه فقط یک پیام کلی «بروزرسانی شد». */
    private fun formatSyncMessage(stats: ProductSyncStats): String {
        val durationText = "%.1f".format(stats.durationMs / 1000f)
        if (!stats.wasIncremental) {
            return "همگام‌سازی کامل: ${stats.newCount} محصول (${durationText} ثانیه)"
        }
        if (stats.newCount == 0 && stats.updatedCount == 0 && stats.deletedCount == 0) {
            return "محصولات به‌روز بودن (${durationText} ثانیه)"
        }
        return "همگام‌سازی: ${stats.newCount} جدید، ${stats.updatedCount} به‌روزشده، ${stats.deletedCount} حذف‌شده (${durationText} ثانیه)"
    }

    fun refreshOrders() = launchBusy("refreshOrders", "سفارشات بروزرسانی شد") {
        try {
            repository.refreshOrders()
            _lastSyncFailed.value = false
        } catch (e: Exception) {
            _lastSyncFailed.value = true
            throw e
        }
    }

    // launchBusyWithMessage (نه launchBusy با پیام ثابت) عمداً - repository.updateProduct
    // ممکنه به‌خاطر بی‌اینترنتی به‌جای ذخیره‌ی فوری، محلی صف کنه (نگاه کن به سند طراحی «صف
    // نوشتن آفلاین»)؛ کاربر باید این دو حالت رو با پیام متفاوت ببینه، نه یکی.
    fun saveProduct(product: ProductSummary) = launchBusyWithMessage("saveProduct") {
        if (repository.updateProduct(product)) "محصول ذخیره شد" else OFFLINE_QUEUED_MESSAGE
    }

    fun saveProductWithImages(
        context: Context,
        product: ProductSummary,
        images: List<ProductImageRef>
    ) = launchBusy("saveProductWithImages", "محصول ذخیره شد") {
        val localUris = images.filterIsInstance<ProductImageRef.Local>().map { it.uri }
        _imageUploadProgress.value = localUris.associateWith { 0f }
        try {
            repository.updateProductWithImages(context, product, images) { uri, progress ->
                _imageUploadProgress.value = _imageUploadProgress.value + (uri to progress)
            }
        } catch (e: Exception) {
            // آپلودهایی که هنوز کامل نشده بودن (یعنی همونی که خطا داده یا اصلا شروع نشده) با
            // -1 علامت‌گذاری می‌شن تا UI روی همون عکس مشخص خطا نشون بده، نه یک پیام کلی که
            // معلوم نیست کدوم عکس بوده.
            _imageUploadProgress.value = _imageUploadProgress.value.mapValues { (_, p) -> if (p < 1f) -1f else p }
            throw e
        }
        _imageUploadProgress.value = emptyMap()
    }

    fun deleteProduct(product: ProductSummary) = launchBusy("deleteProduct", "محصول «${product.name}» حذف شد") {
        repository.deleteProduct(product.id)
    }

    fun bulkAdjustBrandPrices(brandId: Long, brandName: String, percent: Double) {
        Log.d(TAG, "[bulkAdjustBrandPrices] launch requested brandId=$brandId percent=$percent")
        viewModelScope.launch {
            busyOperations.update { it + "bulkAdjustBrandPrices" }
            message.value = null
            isError.value = false
            _bulkPriceProgress.value = BulkPriceProgress(0, 0)
            runCatching {
                repository.bulkAdjustBrandPrices(brandId, percent) { processed, total ->
                    _bulkPriceProgress.value = BulkPriceProgress(processed, total)
                }
            }.onSuccess { updatedCount ->
                // قبلاً همیشه پیام موفقیت نشون داده می‌شد حتی وقتی هیچ آیتمی واقعاً آپدیت
                // نشده بود (مثلاً برند خالی یا همه‌ی قیمت‌ها نامعتبر/صفر) - گمراه‌کننده بود.
                message.value = if (updatedCount > 0) {
                    "قیمت $updatedCount آیتم از برند «$brandName» بروزرسانی شد"
                } else {
                    "هیچ محصولی با قیمت معتبر برای برند «$brandName» پیدا نشد"
                }
                isError.value = false
            }.onFailure {
                Log.e(TAG, "[bulkAdjustBrandPrices] FAILURE: ${it::class.simpleName} - ${it.message}", it)
                message.value = friendlyErrorMessage(it)
                isError.value = true
            }
            _bulkPriceProgress.value = null
            busyOperations.update { it - "bulkAdjustBrandPrices" }
        }
    }

    fun saveVariation(variation: ProductVariationSummary) = launchBusy("saveVariation", "متغیر محصول ذخیره شد") {
        repository.updateVariation(variation)
    }

    fun updateDefaultVariation(productId: Long, defaults: List<WooDefaultAttribute>) =
        launchBusy("updateDefaultVariation", "مقدار پیش‌فرض ذخیره شد") {
            repository.updateDefaultVariation(productId, defaults)
        }

    fun addVariation(productId: Long, status: String, attributeId: Long?, attributeName: String, option: String, regularPrice: String) =
        launchBusy("addVariation", "تنوع جدید اضافه شد") {
            repository.addVariation(productId, status, attributeId, attributeName, option, regularPrice)
        }

    fun convertToVariable(productId: Long, attributeId: Long?, attributeName: String, options: List<String>, optionPrices: Map<String, String>) =
        launchBusy("convertToVariable", "محصول به متغیر تبدیل شد") {
            repository.convertToVariable(productId, attributeId, attributeName, options, optionPrices)
        }

    /**
     * برخلاف بقیه‌ی عملیات‌ها launchBusy نداره - عمداً suspend مستقیمه، چون UI (شیت
     * تبدیل به محصول متغیر) بلافاصله بعد از ساخت به خودِ ویژگی تازه نیاز داره (برای انتخاب
     * خودکارش)، نه فقط یک پیام موفقیت کلی. حالت بارگذاری/خطا رو خودِ کامپوزبل با
     * coroutineScope محلی مدیریت می‌کنه (مثل اسکن بارکد).
     */
    /** جزئیات کامل یک محصول (variations/images/defaultAttributes واقعی) - لیست اصلی uiState.products
     * عمداً این‌ها رو نداره (بخش «رفع re-parse کامل لیست» - نگاه کن به [repository.productDetail]). */
    suspend fun productDetail(productId: Long) = repository.productDetail(productId)

    /** مثل productDetail بالا - جزئیات کامل یک سفارش برای OrderDetailScreen. */
    suspend fun orderDetail(orderId: Long) = repository.orderDetail(orderId)

    suspend fun packagingState(orderId: Long) = repository.packagingState(orderId)
    suspend fun savePackagingState(orderId: Long, packedIndexes: Set<Int>) = repository.savePackagingState(orderId, packedIndexes)

    suspend fun createAttribute(name: String, terms: List<String>) = repository.createAttributeWithTerms(name, terms)

    /** مثل createAttribute بالا - مستقیم suspend، بدون launchBusy، چون فراخوان (فرم افزودن
     * محصول) باید قبل از رفتن به مرحله‌ی بعدی (ساخت خودِ محصول) منتظر نتیجه‌ی این بمونه. */
    suspend fun addAttributeTerm(attributeId: Long, termName: String) = repository.addAttributeTerm(attributeId, termName)

    /** مثل createAttribute بالا - مستقیم suspend، بدون launchBusy، چون UI (شیت انتخاب
     * دسته‌بندی/برند) بلافاصله بعد از ساخت به خودِ آیتم تازه نیاز داره تا انتخابش کنه. */
    suspend fun createCategory(name: String) = repository.createCategory(name)

    suspend fun createBrand(name: String) = repository.createBrand(name)

    fun removeVariation(productId: Long, variationId: Long) =
        launchBusy("removeVariation", "تنوع حذف شد") {
            repository.removeVariation(productId, variationId)
        }

    fun createProduct(draft: ProductDraft) = launchBusy("createProduct", "محصول جدید ساخته شد") {
        repository.createProduct(draft)
    }

    fun createProduct(context: Context, draft: ProductDraft, imageUris: List<Uri>) = launchBusy("createProduct+images", "محصول جدید همراه عکس ساخته شد") {
        _imageUploadProgress.value = imageUris.associateWith { 0f }
        try {
            repository.createProduct(context, draft, imageUris) { uri, progress ->
                _imageUploadProgress.value = _imageUploadProgress.value + (uri to progress)
            }
        } catch (e: Exception) {
            _imageUploadProgress.value = _imageUploadProgress.value.mapValues { (_, p) -> if (p < 1f) -1f else p }
            throw e
        }
        _imageUploadProgress.value = emptyMap()
    }

    /**
     * کل جریان ثبت محصول (شامل ساخت ویژگی/مقدار تازه در صورت نیاز، بعد خودِ محصول) رو توی
     * viewModelScope اجرا می‌کنه - قبلاً این توالی (ساخت ویژگی → ساخت محصول) با یک
     * coroutineScope محلی توی خودِ AddProductScreen اجرا می‌شد که با بستن/ناوبری خارج از اون
     * صفحه (که کاربر صراحتاً خواسته: فوری بستن فرم و دیدن نتیجه بعداً) لغو می‌شد و عملاً
     * محصول هیچ‌وقت ساخته نمی‌شد. اینجا چون viewModelScope مستقل از UI زنده می‌مونه، بستن
     * فوری صفحه‌ی افزودن هیچ اثری روی این عملیات نداره؛ نتیجه (موفق/ناموفق) از همون
     * Snackbar سراسری اپ (JLuxeAdminRoot) روی هر تبی که کاربر بعدش باشه نشون داده می‌شه.
     */
    fun createProductFlow(
        context: Context?,
        draft: ProductDraft,
        imageUris: List<Uri>,
        newAttributeName: String?,
        existingAttribute: ProductAttributeOption?
    ) = launchBusyWithMessage("createProductFlow") {
        val resolvedDraft = if (draft.type == "variable") {
            // اسلاگ واقعی هر مقدار (نه اسم نمایشی فارسی) - وگرنه تنوع‌ها ساخته می‌شن ولی
            // ووکامرس نمی‌تونه به‌درستی به مقدارشون وصلشون کنه و روی فروشگاه اصلاً
            // قابل‌انتخاب نمی‌شن (توضیح کامل روی ProductVariationDraft.optionSlug).
            val finalAttribute: ProductAttributeOption? = when {
                newAttributeName != null -> repository.createAttributeWithTerms(newAttributeName, draft.attributeOptions)
                existingAttribute != null -> {
                    val newTerms = draft.attributeOptions.filterNot { it in existingAttribute.options }
                    if (newTerms.isEmpty()) {
                        existingAttribute
                    } else {
                        newTerms.forEach { term -> repository.addAttributeTerm(existingAttribute.id, term) }
                        // addAttributeTerm خودش refreshAttributes رو صدا می‌زنه، پس همین الان
                        // نسخه‌ی به‌روز (با اسلاگ واقعی مقادیر تازه) توی Room موجوده.
                        repository.attributes.first().firstOrNull { it.id == existingAttribute.id } ?: existingAttribute
                    }
                }
                else -> null
            }
            val optionToSlug = finalAttribute?.options?.zip(finalAttribute.optionSlugs).orEmpty().toMap()
            draft.copy(
                attributeId = finalAttribute?.id,
                attributeName = finalAttribute?.name.orEmpty(),
                variations = draft.variations.map { it.copy(optionSlug = optionToSlug[it.option]) }
            )
        } else draft

        if (imageUris.isNotEmpty() && context != null) {
            repository.createProduct(context, resolvedDraft, imageUris)
        } else {
            repository.createProduct(resolvedDraft)
        }
        "محصول «${draft.name}» با موفقیت اضافه شد"
    }

    fun setStoreClosed(closed: Boolean) = launchBusy("setStoreClosed", if (closed) "فروشگاه بسته شد" else "فروشگاه فعال شد") {
        repository.setStoreClosed(closed)
    }

    /** بی‌سروصدا (بدون busy indicator سراسری) وضعیت واقعیِ قفل فروشگاه رو از سرور می‌خونه -
     * برای صدا زدن از StoreControlScreen موقع باز شدن، تا وضعیت نمایش‌داده‌شده همیشه با
     * واقعیتِ سرور verify بشه، نه فقط آخرین مقداری که همین اپ خودش قبلاً پوش کرده. */
    fun refreshStoreLock() = viewModelScope.launch { repository.refreshStoreLock() }

    /** این تصویر بنر اطلاعیه‌ی بالای سایته (custom_theme_options
     * [notification_image])، نه پیام متنی «فروشگاه بسته». بعد از موفقیت، تو تاریخچه‌ی محلی
     * (savedBanners) هم ذخیره می‌شه تا بعداً بدون آپلود دوباره قابل استفاده‌ی مجدد باشه. */
    fun updateNotificationImage(context: Context, uri: Uri, label: String) = launchBusyWithMessage("updateNotificationImage") {
        val url = repository.updateNotificationImage(context, uri)
        repository.saveBannerToLibrary(url, label)
        "تصویر اطلاعیه‌ی سایت بروزرسانی شد"
    }

    val savedBanners: StateFlow<List<SavedBanner>> =
        repository.savedBanners.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), emptyList())

    fun reapplySavedBanner(imageUrl: String) = launchBusyWithMessage("reapplySavedBanner") {
        repository.reapplyNotificationImage(imageUrl)
        "همون بنر دوباره تنظیم شد"
    }

    fun deleteSavedBanner(id: Long) = viewModelScope.launch { repository.deleteSavedBanner(id) }

    fun updateOrderTracking(orderId: Long, trackingCode: String) =
        launchBusyWithMessage("updateOrderTracking") {
            if (repository.updateOrderMeta(orderId, ORDER_TRACKING_META_KEY, trackingCode)) "کد رهگیری ذخیره شد" else OFFLINE_QUEUED_MESSAGE
        }

    fun updateOrderStatus(orderId: Long, status: String) =
        launchBusyWithMessage("updateOrderStatus") {
            if (repository.updateOrderStatus(orderId, status)) "وضعیت سفارش تغییر کرد" else OFFLINE_QUEUED_MESSAGE
        }

    fun bulkUpdateOrderStatus(orderIds: List<Long>, status: String) =
        launchBusyWithMessage("bulkUpdateOrderStatus") {
            val succeeded = repository.bulkUpdateOrderStatus(orderIds, status) { _, _ -> }
            if (succeeded == orderIds.size) "وضعیت $succeeded سفارش تغییر کرد"
            else "وضعیت $succeeded از ${orderIds.size} سفارش تغییر کرد"
        }

    /** مثل createAttribute/createCategory - مستقیم suspend، بدون launchBusy، چون کارت
     * یادداشت‌های سفارش خودش لیست/خطا رو محلی مدیریت می‌کنه (لود اولیه + افزودن). */
    suspend fun orderNotes(orderId: Long) = repository.orderNotes(orderId)

    suspend fun addOrderNote(orderId: Long, note: String) = repository.addOrderNote(orderId, note)

    fun refundOrder(orderId: Long, amount: String, reason: String) =
        launchBusy("refundOrder", "بازپرداخت ثبت شد") {
            repository.refundOrder(orderId, amount, reason)
        }

    fun clearMessage() {
        message.value = null
        isError.value = false
    }

    private fun launchBusy(operation: String, success: String?, block: suspend () -> Unit) {
        launchBusyWithMessage(operation) { block(); success }
    }

    /** مثل launchBusy، ولی پیام موفقیت رو خودِ block (بر اساس نتیجه‌ی واقعی عملیات) می‌سازه -
     * برای مواردی مثل آمار سینک که نمی‌شه از قبل یک پیام ثابت نوشت. */
    private fun launchBusyWithMessage(operation: String, block: suspend () -> String?) {
        Log.d(TAG, "[$operation] launch requested")
        viewModelScope.launch {
            busyOperations.update { it + operation }
            message.value = null
            isError.value = false
            Log.d(TAG, "[$operation] busy=true")
            runCatching { block() }
                .onSuccess { successMessage ->
                    Log.d(TAG, "[$operation] SUCCESS")
                    message.value = successMessage
                    isError.value = false
                }
                .onFailure {
                    Log.e(TAG, "[$operation] FAILURE: ${it::class.simpleName} - ${it.message}", it)
                    message.value = friendlyErrorMessage(it)
                    isError.value = true
                }
            busyOperations.update { it - operation }
            Log.d(TAG, "[$operation] busy=false")
        }
    }

    /**
     * پیام‌های تکنیکی (SocketTimeoutException و ...) رو به یه پیام قابل‌فهم فارسی تبدیل می‌کنه
     * تا کاربر بفهمه مشکل شبکه‌ست، نه یه چیز مبهم.
     */
    private fun friendlyErrorMessage(e: Throwable): String = when (e) {
        is java.net.SocketTimeoutException -> "اتصال به سرور فروشگاه طول کشید. اینترنت یا وضعیت سرور رو بررسی کن و دوباره تلاش کن."
        is java.net.UnknownHostException -> "آدرس سایت پیدا نشد. اتصال اینترنت رو بررسی کن."
        is java.net.ConnectException -> "اتصال به سرور برقرار نشد."
        is retrofit2.HttpException -> when (e.code()) {
            401, 403 -> "دسترسی رد شد. کلید/رمز API رو بررسی کن."
            404 -> "آدرس API پیدا نشد."
            in 500..599 -> "سرور فروشگاه با خطا مواجه شد. کمی بعد دوباره تلاش کن."
            else -> "خطای سرور (${e.code()})"
        }
        else -> e.message ?: "خطا در ارتباط با فروشگاه"
    }

    class Factory(private val repository: AdminRepository) : ViewModelProvider.Factory {
        @Suppress("UNCHECKED_CAST")
        override fun <T : ViewModel> create(modelClass: Class<T>): T = MainViewModel(repository) as T
    }
}
