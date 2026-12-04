package ir.jluxe.admin.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ir.jluxe.admin.data.local.AppDatabase
import ir.jluxe.admin.data.repository.AdminRepository
import kotlinx.coroutines.CancellationException

/**
 * سینک دوره‌ای محصولات در پس‌زمینه - چون الان (بعد از سینک افزایشی) خیلی سبکه، اجرای دوره‌ایش
 * دیگه هزینه‌ی شبکه/باتری قابل‌توجهی نداره. Constraintهاش (اتصال اینترنت لازم، عدم اجرا با
 * باتری کم) توی JLuxeAdminApplication موقع enqueue تنظیم می‌شن.
 */
class SyncProductsWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        AdminRepository(AppDatabase.get(applicationContext)).refreshProducts()
        Result.success()
    } catch (e: CancellationException) {
        // وقتی خودِ WorkManager به‌خاطر از دست رفتن Constraint (مثلاً قطع اینترنت وسط کار)
        // این Job رو لغو می‌کنه، نباید runCatching جلوشو بگیره و Result.retry() برگردونه -
        // این باعث می‌شه اپ با چرخه‌ی cancellation واقعی WorkManager دربیفته به‌جای این‌که
        // بذاره خودش طبق قواعدش (وقتی دوباره Constraint برقرار شد) از نو زمان‌بندی کنه.
        throw e
    } catch (e: Exception) {
        Result.retry()
    }

    companion object {
        const val WORK_NAME = "product_sync_periodic"
    }
}
