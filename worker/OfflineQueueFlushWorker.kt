package ir.jluxe.admin.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ir.jluxe.admin.data.local.AppDatabase
import ir.jluxe.admin.data.repository.AdminRepository
import kotlinx.coroutines.CancellationException

/**
 * نوشتن‌های صف‌شده‌ی آفلاین (وضعیت سفارش/meta سفارش/قیمت محصول ساده - نگاه کن به
 * AdminRepository.flushPendingOperations) رو وقتی اینترنت وصل شد replay می‌کنه. مثل
 * SyncProductsWorker با NetworkType.CONNECTED enqueue می‌شه؛ خودِ flushPendingOperations اگه
 * بازم شکست شبکه‌ای بگیره زودتر متوقف می‌شه، پس این Worker با خیال راحت هر بار که constraint
 * دوباره برقرار شد اجرا می‌شه.
 */
class OfflineQueueFlushWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val flushed = AdminRepository(AppDatabase.get(applicationContext)).flushPendingOperations()
        android.util.Log.d("OfflineQueueFlushWorker", "flushed=$flushed")
        Result.success()
    } catch (e: CancellationException) {
        throw e
    } catch (e: Exception) {
        Result.retry()
    }

    companion object {
        const val WORK_NAME = "offline_queue_flush"
    }
}
