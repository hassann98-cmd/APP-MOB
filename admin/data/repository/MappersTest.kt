package ir.jluxe.admin.data.repository

import ir.jluxe.admin.data.api.WooDefaultAttribute
import ir.jluxe.admin.data.api.WooProduct
import ir.jluxe.admin.data.api.WooVariation
import ir.jluxe.admin.domain.ProductDraft
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MappersTest {

    @Test
    fun `wooDecoded converts numeric html entities used for persian punctuation`() {
        // وردپرس اغلب خط‌تیره/گیومه فارسی رو به‌صورت entity عددی برمی‌گردونه
        assertEquals("محصول – ویژه", "محصول &#8211; ویژه".wooDecoded())
    }

    @Test
    fun `wooDecoded converts named html entities`() {
        assertEquals("A & B", "A &amp; B".wooDecoded())
        assertEquals("it's", "it&#039;s".wooDecoded())
    }

    @Test
    fun `wooDecoded leaves plain persian text untouched`() {
        assertEquals("گوشی سامسونگ گلکسی", "گوشی سامسونگ گلکسی".wooDecoded())
    }

    @Test
    fun `specialSaleMeta encodes boolean as yes no string for woocommerce`() {
        val enabledMeta = specialSaleMeta(true)
        assertEquals("_is_special_sale", enabledMeta.single().key)
        assertEquals("yes", enabledMeta.single().value)

        val disabledMeta = specialSaleMeta(false)
        assertEquals("no", disabledMeta.single().value)
    }

    @Test
    fun `ProductDraft toRequest only sends price fields for simple products`() {
        val variableDraft = ProductDraft(
            name = "تیشرت",
            sku = "",
            type = "variable",
            regularPrice = "100000",
            salePrice = "",
            stockQuantity = 0,
            shortDescription = "",
            status = "publish",
            featured = false,
            isSpecialSale = false,
            imageUrls = emptyList(),
            attributeId = 1L,
            attributeName = "سایز",
            attributeOptions = listOf("S", "M"),
            variations = emptyList()
        )
        val request = variableDraft.toRequest()

        // برای محصول variable، قیمت/موجودی در سطح محصول اصلی نباید ست بشه
        // (اینها روی هر Variation جداگونه تنظیم می‌شن)
        assertEquals(null, request.regularPrice)
        assertFalse(request.manageStock == true)
        assertTrue(request.attributes?.single()?.variation == true)
    }

    @Test
    fun `toEntity keeps every default attribute not just the first`() {
        // محصول متغیر با دو ویژگی (رنگ + سایز)، هر دو توی WooCommerce پیش‌فرض دارن.
        val product = WooProduct(
            id = 1L,
            name = "تیشرت",
            type = "variable",
            defaultAttributes = listOf(
                WooDefaultAttribute(id = 5L, name = "pa_color", option = "sorati"),
                WooDefaultAttribute(id = null, name = "سایز", option = "بزرگ")
            )
        )

        val domain = product.toEntity().toDomainFull()

        assertEquals(2, domain.defaultAttributes.size)
        assertEquals(5L, domain.defaultAttributes[0].id)
        assertEquals("pa_color", domain.defaultAttributes[0].name)
        assertEquals("sorati", domain.defaultAttributes[0].option)
        assertEquals(null, domain.defaultAttributes[1].id)
        assertEquals("سایز", domain.defaultAttributes[1].name)
        assertEquals("بزرگ", domain.defaultAttributes[1].option)
    }

    @Test
    fun `toEntity computes effective price and stock from cheapest variation for variable products`() {
        // محصول متغیر خودش قیمت/موجودی سطح-بالا نداره - displayRegularPrice باید از ارزان‌ترین
        // تنوع بیاد، displayStockQuantity باید مجموع موجودی همه‌ی تنوع‌ها باشه.
        val product = WooProduct(id = 1L, name = "کفش", type = "variable")
        val variations = listOf(
            WooVariation(id = 10L, regularPrice = "500000", salePrice = "450000", manageStock = true, stockQuantity = 3),
            WooVariation(id = 11L, regularPrice = "300000", salePrice = null, manageStock = true, stockQuantity = 5)
        )

        val entity = product.toEntity(variations)

        assertEquals(300000.0, entity.displayRegularPrice, 0.0)
        assertNull(entity.displaySalePrice)
        assertTrue(entity.displayManageStock)
        assertEquals(8, entity.displayStockQuantity)
    }

    @Test
    fun `toEntity uses top-level price and stock directly for simple products`() {
        val product = WooProduct(
            id = 2L, name = "کیف", type = "simple",
            regularPrice = "200000", salePrice = "180000", manageStock = true, stockQuantity = 4
        )

        val entity = product.toEntity()

        assertEquals(200000.0, entity.displayRegularPrice, 0.0)
        assertEquals(180000.0, entity.displaySalePrice)
        assertTrue(entity.displayManageStock)
        assertEquals(4, entity.displayStockQuantity)
    }

    @Test
    fun `toDomainLight does not populate variations images or defaultAttributes`() {
        val product = WooProduct(id = 3L, name = "شلوار", type = "variable")
        val variations = listOf(WooVariation(id = 20L, regularPrice = "100000", manageStock = true, stockQuantity = 2))

        val light = product.toEntity(variations).toDomainLight()

        assertTrue(light.variations.isEmpty())
        assertTrue(light.images.isEmpty())
        assertTrue(light.defaultAttributes.isEmpty())
        // ولی فیلدهای denormalize‌شده باید درست پر شده باشن - همون چیزی که کارت لیست لازم داره.
        assertEquals(100000.0, light.displayRegularPrice, 0.0)
        assertEquals(2, light.displayStockQuantity)
    }

    @Test
    fun `toDomainFull populates variations from the same entity toDomainLight leaves empty`() {
        val product = WooProduct(id = 4L, name = "شلوار", type = "variable")
        val variations = listOf(WooVariation(id = 21L, regularPrice = "100000", manageStock = true, stockQuantity = 2))
        val entity = product.toEntity(variations)

        val full = entity.toDomainFull()

        assertEquals(1, full.variations.size)
        assertEquals(21L, full.variations.single().id)
        // مقادیر مشترک بین دو نسخه باید یکسان بمونن.
        assertEquals(entity.toDomainLight().displayRegularPrice, full.displayRegularPrice, 0.0)
    }
}
