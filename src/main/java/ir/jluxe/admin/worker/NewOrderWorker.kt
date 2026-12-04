package ir.jluxe.admin.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import ir.jluxe.admin.data.local.AppDatabase
import ir.jluxe.admin.data.repository.AdminRepository
import ir.jluxe.admin.notification.NotificationHelper
import kotlinx.coroutines.CancellationException

class NewOrderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val newOrderIds = AdminRepository(AppDatabase.get(applicationContext)).refreshOrders()
        newOrderIds.forEach { orderId -> NotificationHelper.showNewOrder(applicationContext, orderId) }
        Result.success()
    } catch (e: CancellationException) {
        // مثل SyncProductsWorker - runCatching قبلی اینجا CancellationException رو هم می‌گرفت
        // و بی‌صدا Result.retry() برمی‌گردوند؛ یعنی وقتی خودِ WorkManager این کار رو (به‌خاطر
        // از دست رفتن constraint) لغو می‌کرد، به‌جای لغو واقعی، دوباره زمان‌بندی می‌شد.
        throw e
    } catch (e: Exception) {
        Result.retry()
    }

    companion object {
        const val WORK_NAME = "new_order_polling"
    }
}
