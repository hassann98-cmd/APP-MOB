package ir.jluxe.admin.data.repository

import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import ir.jluxe.admin.data.api.WooAttribute
import ir.jluxe.admin.data.api.WooIdRef
import ir.jluxe.admin.data.api.WooImage
import ir.jluxe.admin.data.api.WooMetaData
import ir.jluxe.admin.data.api.WooOrder
import ir.jluxe.admin.data.api.WooProduct
import ir.jluxe.admin.data.api.WooProductRequest
import ir.jluxe.admin.data.api.WooVariation
import ir.jluxe.admin.data.local.AttributeEntity
import ir.jluxe.admin.data.local.OrderEntity
import ir.jluxe.admin.data.local.ProductEntity
import ir.jluxe.admin.data.local.StoreSettingsEntity
import ir.jluxe.admin.domain.OrderItem
import ir.jluxe.admin.domain.OrderSummary
import ir.jluxe.admin.domain.ProductAttributeOption
import ir.jluxe.admin.domain.ProductDefaultAttribute
import ir.jluxe.admin.domain.ProductDimensions
import ir.jluxe.admin.domain.ProductDraft
import ir.jluxe.admin.domain.ProductImageInfo
import ir.jluxe.admin.domain.ProductSummary
import ir.jluxe.admin.domain.ProductVariationSummary
import ir.jluxe.admin.domain.StoreSettings
import java.text.SimpleDateFormat
import java.util.Locale

private val gson = Gson()

// فرمت تاریخی که ووکامرس برای date_created/date_modified برمی‌گردونه (بدون timezone).
// نسخه‌ی مستقل از UiFormatters چون data layer نباید به ui وابسته باشه.
// عمداً یک نمونه‌ی مشترک (val) نیست - SimpleDateFormat thread-safe نیست و toEntity() (که این
// تابع رو صدا می‌زنه) الان از داخل چند coroutine هم‌زمان (fetch موازی Variationها/سینک
// افزایشی) هم صدا زده می‌شه؛ یک نمونه‌ی تازه به‌ازای هر فراخوانی این ریسک رو کاملاً حذف می‌کنه.
private fun wooDateFormat() = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US)

internal fun parseWooDateOrZero(dateCreated: String?): Long {
    if (dateCreated.isNullOrBlank()) return 0L
    return runCatching { wooDateFormat().parse(dateCreated)?.time }.getOrNull() ?: 0L
}

/** برعکسِ parseWooDateOrZero - برای ساختن مقدار پارامتر modified_after سینک افزایشی. */
internal fun formatWooDate(epochMillis: Long): String = wooDateFormat().format(java.util.Date(epochMillis))

// نام entity هایی که وردپرس/ووکامرس واقعاً برای عنوان‌ها و توضیحات تولید می‌کنه.
// عمداً از android.text.Html/HtmlCompat استفاده نشده تا این تابع یک JVM خالص
// بمونه و به runtime اندروید (و در نتیجه Robolectric توی تست‌ها) وابسته نباشه.
private val namedHtmlEntities = mapOf(
    "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'",
    "nbsp" to " ", "ndash" to "–", "mdash" to "—", "hellip" to "…",
    "laquo" to "«", "raquo" to "»",
    "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”"
)
private val htmlEntityRegex = Regex("&#(\\d+);|&#[xX]([0-9a-fA-F]+);|&([a-zA-Z]+);")

/**
 * ووکامرس/وردپرس عنوان‌ها و توضیحات رو از wptexturize/convert_chars رد می‌کنه،
 * پس کاراکترهایی مثل گیومه، خط تیره و & اغلب به شکل HTML entity خام
 * (مثل &#8211; یا &amp;) برمی‌گردن. این تابع اونها رو به کاراکتر واقعی تبدیل می‌کنه.
 */
fun String.wooDecoded(): String = htmlEntityRegex.replace(this) { match ->
    val (decimal, hex, named) = match.destructured
    when {
        decimal.isNotEmpty() -> decimal.toIntOrNull()?.let { String(Character.toChars(it)) } ?: match.value
        hex.isNotEmpty() -> hex.toIntOrNull(16)?.let { String(Character.toChars(it)) } ?: match.value
        else -> namedHtmlEntities[named] ?: match.value
    }
}.trim()

fun WooProduct.toEntity(variations: List<WooVariation> = emptyList()) = ProductEntity(
    id = id,
    name = name.wooDecoded(),
    sku = sku.orEmpty(),
    type = type,
    regularPrice = regularPrice.orEmpty(),
    salePrice = salePrice.orEmpty(),
    stockQuantity = stockQuantity,
    manageStock = manageStock,
    featured = featured,
    isSpecialSale = metaData.any { it.key == "_is_special_sale" && it.value?.toString() == "yes" },
    status = status,
    shortDescription = shortDescription.orEmpty().wooDecoded(),
    brand = detectBrand().wooDecoded(),
    category = categories.firstOrNull()?.name?.wooDecoded().orEmpty(),
    createdAt = parseWooDateOrZero(dateCreated),
    imageUrl = images.firstOrNull()?.src,
    imagesJson = gson.toJson(images.filter { !it.src.isNullOrBlank() }.map { ProductImageInfo(id = it.id, url = it.src!!) }),
    variationsJson = gson.toJson(variations.map { it.toDomain(parentId = id) }),
    permalink = permalink.orEmpty(),
    // کل لیست default_attributes نگه داشته می‌شه، نه فقط اولی - محصول متغیر می‌تونه چند ویژگی
    // (رنگ+سایز) داشته باشه که هرکدوم پیش‌فرض جدای خودشون رو دارن.
    defaultAttributesJson = gson.toJson(defaultAttributes.mapNotNull { attr ->
        val name = attr.name?.wooDecoded()
        val option = attr.option?.wooDecoded()
        if (name.isNullOrBlank() || option.isNullOrBlank()) null
        else ProductDefaultAttribute(id = attr.id, name = name, option = option)
    }),
    firstImageId = images.firstOrNull()?.id,
    // برای محصول متغیر، قیمت/موجودی سطح-محصول همیشه خالی/صفره (مال هر تنوعه) - این چهار
    // مقدار همون منطقی‌ست که قبلاً هر بار توی ProductCardItem از روی variations خام محاسبه
    // می‌شد (effectiveManageStock/effectiveStock/cheapestVariation)، الان یک‌بار همینجا موقع
    // نوشتن حساب و ذخیره می‌شه تا خوندن لیست دیگه نیازی به parse کردن variationsJson نداشته
    // باشه. عمداً جدا از regularPrice/salePrice/manageStock/stockQuantity خامِ بالا نگه داشته
    // می‌شن - آن‌ها دقیقاً همون چیزی‌ان که موقع ذخیره‌ی مجدد محصول باید بدون تغییر به ووکامرس
    // برگردن.
    displayRegularPrice = if (type == "variable") {
        variations.minByOrNull { it.regularPrice?.toDoubleOrNull() ?: Double.MAX_VALUE }?.regularPrice?.toDoubleOrNull() ?: 0.0
    } else regularPrice?.toDoubleOrNull() ?: 0.0,
    displaySalePrice = if (type == "variable") {
        variations.minByOrNull { it.regularPrice?.toDoubleOrNull() ?: Double.MAX_VALUE }?.salePrice?.toDoubleOrNull()
    } else salePrice?.toDoubleOrNull(),
    displayManageStock = if (type == "variable") variations.any { it.manageStock } else manageStock,
    displayStockQuantity = if (type == "variable") variations.sumOf { it.stockQuantity ?: 0 } else stockQuantity ?: 0
)

/**
 * نسخه‌ی سبک - variations/images/defaultAttributes رو parse نمی‌کنه (خالی برمی‌گردونتشون).
 * این چیزیه که observeProducts() برای کل لیست استفاده می‌کنه - چون Room هر نوشتن روی جدول
 * products رو با re-run کامل observeProducts() invalidate می‌کنه (سطح‌بندی Room جدولیه نه
 * ردیفی)، parse کردن سه ستون JSON برای همه‌ی محصولات با هر ویرایش تکی هزینه‌ی واقعی و
 * اندازه‌گیری‌شده‌ای داشت (بنچمارک: با ۱۰هزار محصول ~۲۲۰ میلی‌ثانیه، ۹۳٪ش فقط Gson).
 * فیلدهای display و firstImageId که توی toEntity() از قبل محاسبه شدن، همون چیزی رو که کارت/
 * فیلتر لیست لازم دارن بدون نیاز به variations خام تامین می‌کنن.
 */
fun ProductEntity.toDomainLight(): ProductSummary = ProductSummary(
    id = id,
    name = name,
    sku = sku,
    type = type,
    regularPrice = regularPrice,
    salePrice = salePrice,
    stockQuantity = stockQuantity,
    manageStock = manageStock,
    featured = featured,
    isSpecialSale = isSpecialSale,
    status = status,
    shortDescription = shortDescription,
    brand = brand,
    imageUrl = imageUrl,
    images = emptyList(),
    variations = emptyList(),
    category = category,
    createdAt = createdAt,
    permalink = permalink,
    defaultAttributes = emptyList(),
    firstImageId = firstImageId,
    displayRegularPrice = displayRegularPrice,
    displaySalePrice = displaySalePrice,
    displayManageStock = displayManageStock,
    displayStockQuantity = displayStockQuantity
)

/**
 * نسخه‌ی کامل - variations/images/defaultAttributes واقعاً parse می‌شن. فقط وقتی لازمه صدا
 * زده بشه: باز شدن یک محصول برای ویرایش (ProductDetailSheet)، یا نمایش جزئیات تنوع خریداری‌شده
 * توی یک سفارش (OrderDetailScreen) - نه برای کل لیست.
 */
fun ProductEntity.toDomainFull(): ProductSummary {
    val variationType = object : TypeToken<List<ProductVariationSummary>>() {}.type
    val variations = runCatching { gson.fromJson<List<ProductVariationSummary>>(variationsJson, variationType) }.getOrDefault(emptyList())
    val imagesType = object : TypeToken<List<ProductImageInfo>>() {}.type
    val images = runCatching { gson.fromJson<List<ProductImageInfo>>(imagesJson, imagesType) }.getOrDefault(emptyList())
    val defaultAttributesType = object : TypeToken<List<ProductDefaultAttribute>>() {}.type
    val defaultAttributes = runCatching {
        gson.fromJson<List<ProductDefaultAttribute>>(defaultAttributesJson, defaultAttributesType)
    }.getOrDefault(emptyList())
    return toDomainLight().copy(images = images, variations = variations, defaultAttributes = defaultAttributes)
}

fun WooVariation.toDomain(parentId: Long) = ProductVariationSummary(
    id = id,
    parentId = parentId,
    name = attributes.joinToString(" / ") { attribute ->
        listOfNotNull(attribute.name, attribute.option).joinToString(": ")
    }.wooDecoded().ifBlank { "متغیر #$id" },
    sku = sku.orEmpty(),
    regularPrice = regularPrice.orEmpty(),
    salePrice = salePrice.orEmpty(),
    stockQuantity = stockQuantity,
    manageStock = manageStock,
    status = status,
    weight = weight.orEmpty(),
    dimensions = ProductDimensions(
        length = dimensions?.length.orEmpty(),
        width = dimensions?.width.orEmpty(),
        height = dimensions?.height.orEmpty()
    ),
    imageUrl = image?.src,
    imageId = image?.id,
    attributes = attributes.mapNotNull { attribute ->
        val attrName = attribute.name?.wooDecoded()
        val option = attribute.option?.wooDecoded()
        if (!attrName.isNullOrBlank() && !option.isNullOrBlank()) attrName to option else null
    }
)

fun WooOrder.toEntity(): OrderEntity {
    val address = shipping.fullAddress().ifBlank { billing.fullAddress() }
    val shippingMethod = shippingLines.joinToString("، ") { it.methodTitle.orEmpty() }.ifBlank { "-" }
    val items = lineItems.map {
        OrderItem(
            name = it.name.wooDecoded(),
            quantity = it.quantity,
            total = it.total,
            sku = it.sku.orEmpty(),
            price = it.price?.toString().orEmpty(),
            productId = it.productId,
            variationId = it.variationId?.takeIf { id -> id != 0L },
            // meta_data خودِ آیتم سفارش (نه محصول) دقیقاً همون ویژگی‌ای رو نگه می‌داره که
            // مشتری موقع خرید انتخاب کرده (مثلاً رنگ/سایز) - قبلاً کلاً نادیده گرفته می‌شد و
            // فقط اسم محصول والد نشون داده می‌شد، بدون این‌که مشخص باشه کدوم تنوع خریداری شده.
            // کلیدهای داخلی ووکامرس (با _ شروع می‌شن، مثل _reduced_stock) فیلتر می‌شن؛
            // display_key/display_value (اگه باشن) به key/value خام ترجیح دارن چون برای
            // نمایش به کاربر ساخته شدن (مثلاً "attribute_رنگ" → "رنگ").
            attributes = it.metaData
                .filter { meta -> meta.key?.startsWith("_") != true }
                .mapNotNull { meta ->
                    val attrName = (meta.displayKey ?: meta.key)?.wooDecoded()
                    val attrValue = (meta.displayValue ?: meta.value)?.toString()?.wooDecoded()
                    if (!attrName.isNullOrBlank() && !attrValue.isNullOrBlank()) attrName to attrValue else null
                }
        )
    }
    return OrderEntity(
        id = id,
        number = number,
        status = status,
        total = total,
        dateCreated = dateCreated,
        customerName = billing.fullName().wooDecoded(),
        phone = billing.phone.orEmpty(),
        email = billing.email.orEmpty(),
        address = address.wooDecoded(),
        postcode = shipping.postcode ?: billing.postcode.orEmpty(),
        paymentMethod = paymentMethodTitle.orEmpty(),
        shippingMethod = shippingMethod,
        shippingTotal = shippingTotal.orEmpty(),
        discountTotal = discountTotal.orEmpty(),
        customerNote = customerNote.orEmpty().wooDecoded(),
        itemsJson = gson.toJson(items),
        metaDataJson = gson.toJson(metaData.filter { !it.key.isNullOrBlank() }),
        itemCount = items.size
    )
}

/** نسخه‌ی سبک - itemsJson/metaDataJson رو parse نمی‌کنه، مثل ProductEntity.toDomainLight().
 * observeOrders() این رو استفاده می‌کنه تا هر نوشتن تکی (تغییر وضعیت/کد رهگیری) دیگه کل جدول
 * سفارشات رو دوباره parse نکنه. */
fun OrderEntity.toDomainLight(): OrderSummary = OrderSummary(
    id = id,
    number = number,
    status = status,
    total = total,
    dateCreated = dateCreated,
    customerName = customerName,
    phone = phone,
    email = email,
    address = address,
    postcode = postcode,
    paymentMethod = paymentMethod,
    shippingMethod = shippingMethod,
    shippingTotal = shippingTotal,
    discountTotal = discountTotal,
    customerNote = customerNote,
    items = emptyList(),
    metaData = emptyList(),
    itemCount = itemCount
)

/** نسخه‌ی کامل - فقط وقتی سفارش واقعاً باز می‌شه (OrderDetailScreen) صدا زده بشه. */
fun OrderEntity.toDomainFull(): OrderSummary {
    val itemsType = object : TypeToken<List<OrderItem>>() {}.type
    val metaType = object : TypeToken<List<WooMetaData>>() {}.type
    val metaData = runCatching { gson.fromJson<List<WooMetaData>>(metaDataJson, metaType) }.getOrDefault(emptyList())
    return toDomainLight().copy(
        items = runCatching { gson.fromJson<List<OrderItem>>(itemsJson, itemsType) }.getOrDefault(emptyList()),
        metaData = metaData.mapNotNull { meta ->
            val key = meta.key?.takeIf { it.isNotBlank() } ?: return@mapNotNull null
            val value = meta.value?.toString().orEmpty()
            key to value.wooDecoded()
        }
    )
}

fun ProductDraft.toRequest(images: List<WooImage> = imageUrls.filter { it.isNotBlank() }.map { WooImage(src = it) }) = WooProductRequest(
    name = name,
    slug = slug.ifBlank { null },
    sku = sku.ifBlank { null },
    type = type,
    status = status,
    featured = featured,
    regularPrice = regularPrice.takeIf { type == "simple" },
    salePrice = salePrice.takeIf { type == "simple" && it.isNotBlank() },
    // محصول متغیر قیمت/موجودی خودش رو نداره (این‌ها روی تک‌تک تنوع‌هاست) - فارغ از حالت
    // سوییچ «مدیریت موجودی»، برای type=="variable" همیشه null/false فرستاده می‌شه.
    manageStock = type == "simple" && manageStock,
    stockQuantity = stockQuantity.takeIf { type == "simple" && manageStock },
    shortDescription = shortDescription,
    description = description.ifBlank { null },
    images = images,
    attributes = if (type == "variable" && attributeOptions.isNotEmpty()) {
        listOf(WooAttribute(id = attributeId, name = attributeName, options = attributeOptions, variation = true, visible = true))
    } else null,
    categories = categoryId?.let { listOf(WooIdRef(it)) },
    brands = brandId?.let { listOf(WooIdRef(it)) },
    metaData = specialSaleMeta(isSpecialSale)
)

fun specialSaleMeta(enabled: Boolean) = listOf(WooMetaData(key = "_is_special_sale", value = if (enabled) "yes" else "no"))

fun StoreSettingsEntity.toDomain() = StoreSettings(isClosed = isClosed, notice = notice)

fun ProductAttributeOption.toEntity() = AttributeEntity(
    id = id,
    name = name,
    slug = slug,
    optionsJson = gson.toJson(options),
    optionSlugsJson = gson.toJson(optionSlugs)
)

fun AttributeEntity.toDomain(): ProductAttributeOption {
    val stringListType = object : TypeToken<List<String>>() {}.type
    return ProductAttributeOption(
        id = id,
        name = name,
        slug = slug,
        options = runCatching { gson.fromJson<List<String>>(optionsJson, stringListType) }.getOrDefault(emptyList()),
        optionSlugs = runCatching { gson.fromJson<List<String>>(optionSlugsJson, stringListType) }.getOrDefault(emptyList())
    )
}

private fun WooProduct.detectBrand(): String {
    val brandAttribute = attributes.firstOrNull { attribute ->
        val name = attribute.name.orEmpty().lowercase()
        name.contains("brand") || name.contains("برند")
    }
    return brandAttribute?.options?.firstOrNull().orEmpty()
        .ifBlank { brands.firstOrNull()?.name.orEmpty() }
        .ifBlank { categories.firstOrNull { it.slug.contains("brand", ignoreCase = true) }?.name.orEmpty() }
}
