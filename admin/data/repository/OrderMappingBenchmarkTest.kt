package ir.jluxe.admin.data.repository

import com.google.gson.Gson
import ir.jluxe.admin.data.local.OrderEntity
import ir.jluxe.admin.domain.OrderItem
import org.junit.Test
import java.io.File

/**
 * بنچمارک واقعی toDomainLight (مسیر تولیدی فعلی observeOrders) در برابر toDomainFull (رفتار
 * قبلی) - همون الگوی ProductMappingBenchmarkTest، برای orders.
 */
class OrderMappingBenchmarkTest {

    private val gson = Gson()

    private fun syntheticEntity(id: Long): OrderEntity {
        val items = (1..4).map { i ->
            OrderItem(
                name = "کالای نمونه $id-$i", quantity = 1, total = "${100000 + i * 1000}",
                sku = "SKU-$id-$i", price = "${100000 + i * 1000}",
                productId = id * 10 + i, variationId = null,
                attributes = listOf("رنگ" to "قرمز", "سایز" to "M")
            )
        }
        val metaData = listOf("_billing_extra" to "x", "shipping_note" to "درب منزل تحویل بشه")
        return OrderEntity(
            id = id,
            number = "10$id",
            status = "processing",
            total = "${400000 + id}",
            dateCreated = "2026-07-24T10:00:00",
            customerName = "مشتری نمونه $id",
            phone = "0912XXXXXXX",
            email = "customer$id@example.com",
            address = "آدرس نمونه‌ی نسبتاً طولانی برای شبیه‌سازی واقعی، شهر تهران",
            postcode = "1234567890",
            paymentMethod = "آنلاین",
            shippingMethod = "پست پیشتاز",
            shippingTotal = "30000",
            discountTotal = "0",
            customerNote = "",
            itemsJson = gson.toJson(items),
            metaDataJson = gson.toJson(metaData.map { mapOf("key" to it.first, "value" to it.second) }),
            itemCount = items.size
        )
    }

    private fun timeAvgMs(runs: Int, block: () -> Unit): Double {
        repeat(1) { block() }
        val timings = (1..runs).map {
            val start = System.nanoTime()
            block()
            (System.nanoTime() - start) / 1_000_000.0
        }
        return timings.average()
    }

    @Test
    fun `compare toDomainLight against toDomainFull for orders at scale`() {
        val results = StringBuilder()
        results.appendLine("=== OrderEntity toDomainLight vs toDomainFull benchmark (JVM) ===")
        for (n in listOf(1_000, 10_000, 30_000)) {
            val entities = (1..n).map { i -> syntheticEntity(i.toLong()) }
            val lightMs = timeAvgMs(3) { check(entities.map { it.toDomainLight() }.size == n) }
            val fullMs = timeAvgMs(3) { check(entities.map { it.toDomainFull() }.size == n) }
            results.appendLine("--- N=$n orders ---")
            results.appendLine("toDomainLight (current): %.2f ms".format(lightMs))
            results.appendLine("toDomainFull  (old):     %.2f ms".format(fullMs))
            results.appendLine("reduction: %.1f%%".format((1 - lightMs / fullMs) * 100))
        }
        val outFile = File(System.getProperty("user.dir"), "order_benchmark_results.txt")
        outFile.writeText(results.toString())
        println(results.toString())
    }
}
