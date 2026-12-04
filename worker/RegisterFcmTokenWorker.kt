package ir.jluxe.admin.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ir.jluxe.admin.data.local.AppDatabase
import ir.jluxe.admin.data.repository.AdminRepository
import kotlinx.coroutines.CancellationException

/**
 * توکن FCM این دستگاه رو به وردپرس می‌فرسته تا سرور بدونه پوش سفارش جدید رو کجا بزنه.
 * از WorkManager استفاده می‌کنیم (نه یک coroutine ساده) چون هم onNewToken (سرویس) هم
 * استارت اپ (بدون ViewModel/Activity) نیاز به یک کار پس‌زمینه‌ی مطمئن با retry دارن.
 */
class RegisterFcmTokenWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = try {
        val token = inputData.getString(KEY_TOKEN) ?: return Result.failure()
        AdminRepository(AppDatabase.get(applicationContext)).registerFcmToken(token)
        Result.success()
    } catch (e: CancellationException) {
        // مثل SyncProductsWorker/NewOrderWorker - runCatching قبلی CancellationException رو
        // هم می‌گرفت و به‌جای لغو واقعی، Result.retry() بی‌صدا برمی‌گردوند.
        throw e
    } catch (e: Exception) {
        Result.retry()
    }

    companion object {
        private const val KEY_TOKEN = "token"

        fun enqueue(context: Context, token: String) {
            val data = Data.Builder().putString(KEY_TOKEN, token).build()
            val request = OneTimeWorkRequestBuilder<RegisterFcmTokenWorker>().setInputData(data).build()
            WorkManager.getInstance(context).enqueue(request)
        }
    }
}
