package ir.jluxe.admin.data.repository

import com.google.gson.Gson
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * تست‌های صف نوشتن آفلاین (نگاه کن به AdminRepository.queuePendingOperation/
 * flushPendingOperations) - چون خودِ repository به AppDatabase (Room/رانتایم اندروید) نیاز
 * داره، فقط بخش خالص JVM (سریالایز/دیسریالایز payload و نگاشت enum) اینجا تست می‌شه.
 */
class PendingOperationTest {

    private val gson = Gson()

    @Test
    fun `OrderStatusPayload round-trips through Gson`() {
        val json = gson.toJson(OrderStatusPayload(status = "processing"))
        val decoded = gson.fromJson(json, OrderStatusPayload::class.java)
        assertEquals("processing", decoded.status)
    }

    @Test
    fun `OrderMetaPayload round-trips through Gson`() {
        val json = gson.toJson(OrderMetaPayload(key = "tracking_number", value = "TRACK123"))
        val decoded = gson.fromJson(json, OrderMetaPayload::class.java)
        assertEquals("tracking_number", decoded.key)
        assertEquals("TRACK123", decoded.value)
    }

    @Test
    fun `ProductSimpleUpdatePayload round-trips through Gson including nullable stockQuantity`() {
        val payload = ProductSimpleUpdatePayload(
            name = "تیشرت", regularPrice = "250000", salePrice = "",
            manageStock = true, stockQuantity = 5, featured = false,
            status = "publish", shortDescription = "توضیح", isSpecialSale = false
        )
        val decoded = gson.fromJson(gson.toJson(payload), ProductSimpleUpdatePayload::class.java)
        assertEquals(payload, decoded)

        val withNullStock = payload.copy(stockQuantity = null, manageStock = false)
        val decodedNullStock = gson.fromJson(gson.toJson(withNullStock), ProductSimpleUpdatePayload::class.java)
        assertEquals(null, decodedNullStock.stockQuantity)
    }

    @Test
    fun `PendingOperationType name round-trips through valueOf - guards the string stored in Room`() {
        // queuePendingOperation ذخیره می‌کنه type.name رو، flushPendingOperations با valueOf
        // برش می‌گردونه - این تست تضمین می‌کنه هر مقدار enum واقعاً از این مسیر رفت‌وبرگشت داره.
        PendingOperationType.entries.forEach { type ->
            assertEquals(type, PendingOperationType.valueOf(type.name))
        }
    }
}
