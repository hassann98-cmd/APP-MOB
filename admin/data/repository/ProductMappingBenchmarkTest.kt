package ir.jluxe.admin.data.repository

import com.google.gson.Gson
import ir.jluxe.admin.data.local.ProductEntity
import ir.jluxe.admin.domain.ProductDefaultAttribute
import ir.jluxe.admin.domain.ProductDimensions
import ir.jluxe.admin.domain.ProductImageInfo
import ir.jluxe.admin.domain.ProductVariationSummary
import org.junit.Test
import java.io.File

/**
 * بنچمارک واقعی (نه تخمینی) برای مسیر داغِ observeProducts() که AdminRepository.kt با هر بار
 * invalidation جدول products (حتی یک ردیف) کامل اجرا می‌شه. چون Mappers.kt/Gson هیچ وابستگی
 * به android.* نداره، این مسیر مستقیم روی JVM (بدون امولاتور/دستگاه) قابل اندازه‌گیری واقعیه.
 * toDomainLight() (نسخه‌ی فعلی مسیر تولیدی، بدون parse سه ستون JSON) در برابر toDomainFull()
 * (رفتار قبلی) مقایسه می‌شه تا سود واقعیِ رفع گلوگاه اندازه‌گیری‌شده باشه، نه فرض‌شده. نتیجه
 * توی benchmark_results.txt نوشته می‌شه تا مستقل از capture شدن stdout توسط Gradle قابل خوندن باشه.
 */
class ProductMappingBenchmarkTest {

    private val gson = Gson()

    private fun syntheticEntity(id: Long, variableRatio: Boolean): ProductEntity {
        val isVariable = variableRatio
        val variations = if (isVariable) {
            (1..8).map { i ->
                ProductVariationSummary(
                    id = id * 100 + i,
                    parentId = id,
                    name = "رنگ قرمز / سایز $i",
                    sku = "SKU-$id-$i",
                    regularPrice = "${250000 + i * 1000}",
                    salePrice = "",
                    stockQuantity = 5,
                    manageStock = true,
                    status = "publish",
                    weight = "0.5",
                    dimensions = ProductDimensions("10", "10", "5"),
                    imageUrl = "https://jluxe.ir/wp-content/uploads/2025/product-$id-$i.jpg",
                    imageId = id * 100 + i,
                    attributes = listOf("رنگ" to "قرمز", "سایز" to i.toString())
                )
            }
        } else emptyList()
        val images = (1..4).map { i ->
            ProductImageInfo(id = id * 10 + i, url = "https://jluxe.ir/wp-content/uploads/2025/product-$id-img$i.jpg")
        }
        val defaultAttrs = if (isVariable) {
            listOf(ProductDefaultAttribute(id = id, name = "رنگ", option = "قرمز"))
        } else emptyList()

        return ProductEntity(
            id = id,
            name = "محصول نمونه شماره $id با یک اسم نسبتاً طولانی برای شبیه‌سازی واقعی",
            sku = "SKU-$id",
            type = if (isVariable) "variable" else "simple",
            regularPrice = if (isVariable) "" else "${300000 + id}",
            salePrice = "",
            stockQuantity = if (isVariable) null else 12,
            manageStock = !isVariable,
            featured = id % 20 == 0L,
            isSpecialSale = id % 15 == 0L,
            status = "publish",
            shortDescription = "توضیح کوتاه محصول $id برای نمایش توی لیست و کارت محصول در اپ ادمین",
            brand = "برند نمونه",
            category = "دسته نمونه",
            createdAt = System.currentTimeMillis(),
            imageUrl = images.firstOrNull()?.url,
            imagesJson = gson.toJson(images),
            variationsJson = gson.toJson(variations),
            permalink = "https://jluxe.ir/product/product-$id",
            defaultAttributesJson = gson.toJson(defaultAttrs)
        )
    }

    private fun timeAvgMs(runs: Int, block: () -> Unit): Double {
        repeat(1) { block() } // JIT warmup, excluded
        val timings = (1..runs).map {
            val start = System.nanoTime()
            block()
            (System.nanoTime() - start) / 1_000_000.0
        }
        return timings.average()
    }

    @Test
    fun `compare toDomainLight (current production path) against toDomainFull (old behavior) at catalog scale`() {
        val results = StringBuilder()
        results.appendLine("=== toDomainLight vs toDomainFull benchmark (JVM, real execution via Mappers.kt) ===")
        results.appendLine("toDomainLight() is what AdminRepository.kt's `products` Flow now uses on every observeProducts() emission.")
        results.appendLine("toDomainFull() is the old behavior (parses variations/images/defaultAttributes for every row).")
        results.appendLine()

        for (n in listOf(1_000, 10_000, 30_000)) {
            // ۳۰٪ از کاتالوگ variable فرض شده (نسبتی که توی محصولات پوشاک/کفش این فروشگاه رایجه).
            val entities = (1..n).map { i -> syntheticEntity(i.toLong(), variableRatio = i % 10 < 3) }

            val lightMs = timeAvgMs(3) { check(entities.map { it.toDomainLight() }.size == n) }
            val fullMs = timeAvgMs(3) { check(entities.map { it.toDomainFull() }.size == n) }

            val fullHeld = entities.map { it.toDomainFull() }
            val childObjectsIfFull = fullHeld.sumOf { it.variations.size + it.images.size + it.defaultAttributes.size }
            val lightHeld = entities.map { it.toDomainLight() }
            val childObjectsLight = lightHeld.sumOf { it.variations.size + it.images.size + it.defaultAttributes.size }

            results.appendLine("--- N=$n products (${entities.count { it.type == "variable" }} variable, ${entities.count { it.type == "simple" }} simple) ---")
            results.appendLine("toDomainLight (current):  %.2f ms  (child objects created: $childObjectsLight)".format(lightMs))
            results.appendLine("toDomainFull  (old):      %.2f ms  (child objects created: $childObjectsIfFull)".format(fullMs))
            results.appendLine("reduction: %.1f%%".format((1 - lightMs / fullMs) * 100))
            results.appendLine()
        }

        results.appendLine("Note: this isolates repository/mapping-layer cost only (JVM, no Android runtime).")
        results.appendLine("Room query execution time, Compose recomposition count, and on-device allocation")
        results.appendLine("tracing require an emulator + Android Studio Profiler/Layout Inspector, which this")
        results.appendLine("environment cannot drive interactively.")

        val outFile = File(System.getProperty("user.dir"), "benchmark_results.txt")
        outFile.writeText(results.toString())
        println(results.toString())
    }
}
