package ir.jluxe.admin.worker

import android.content.Context
import androidx.work.CoroutineWorker
import androidx.work.Data
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ir.jluxe.admin.data.local.AppDatabase
import ir.jluxe.admin.data.repository.AdminRepository
import ir.jluxe.admin.notification.NotificationHelper

/**
 * وقتی یک پوش FCM سفارش جدید می‌رسه، قبل از نمایش نوتیف، کش محلی (Room) هم رفرش می‌شه.
 * قبلاً `JLuxeFirebaseMessagingService.onMessageReceived` مستقیم فقط نوتیف رو نشون می‌داد و
 * کاری به کش محلی نداشت - این دو باگ واقعی ایجاد می‌کرد: (۱) لمس نوتیف صفحه‌ی جزئیات سفارش رو
 * باز می‌کرد، ولی چون سفارش هنوز توی کش Room نبود، `JLuxeAdminRoot` بلافاصله
 * `selectedOrderId` رو null می‌کرد (`openOrder == null`) - انگار لمس هیچ اثری نداشت. (۲)
 * پولینگ ۱۵دقیقه‌ای بعدی (`NewOrderWorker`) چون کش رو هنوز آپدیت‌شده نمی‌دید، همون سفارش رو
 * دوباره «تازه» تشخیص می‌داد و یک نوتیف/زنگ تکراری برای همون سفارش می‌فرستاد.
 *
 * باگ واقعی دیگه (گزارش‌شده): نوتیف سفارش جدید تا باز کردن دستیِ اپ اصلاً دیده نمی‌شد -
 * درحالی‌که «حالت ذخیره‌ی باتری» روی اپ فعال نبود. علتش این نبود؛ علتش این بود که یک
 * OneTimeWorkRequest معمولی (بدون expedite) هیچ تضمین فوریتی نداره - سیستم می‌تونه (مستقل از
 * تنظیم Battery Saver که کاربر می‌بینه) بر اساس Doze/App Standby اجراش رو عقب بندازه تا هر
 * وقت اپ خودش دوباره فعال بشه. onMessageReceived خودش فوری و مطمئن صدا زده می‌شد (این بخش
 * FCM درست کار می‌کرد)، ولی کاری که توش صف می‌شد (رفرش سفارشات از شبکه + نمایش نوتیف) معطل
 * می‌موند. الان با setExpedited، این کار به سیستم می‌گه فوریه؛ اندروید تا حد امکان بلافاصله
 * اجراش می‌کنه (و فقط اگه سهمیه‌ی expedited اپ تموم شده باشه - خیلی به‌ندرت - به کار معمولی
 * برمی‌گرده، نه این‌که کلاً نوتیف رو گم کنه).
 */
class NewOrderPushWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result = runCatching {
        AdminRepository(AppDatabase.get(applicationContext)).refreshOrders()
        val orderId = inputData.getLong(KEY_ORDER_ID, -1L).takeIf { it > 0 }
        NotificationHelper.showNewOrder(applicationContext, orderId)
        Result.success()
    }.getOrElse { Result.retry() }

    override suspend fun getForegroundInfo() = ir.jluxe.admin.notification.NotificationHelper.foregroundInfo(applicationContext)

    companion object {
        private const val KEY_ORDER_ID = "order_id"
        private const val UNIQUE_WORK_PREFIX = "new_order_push_"

        fun enqueue(context: Context, orderId: Long?) {
            val data = Data.Builder().apply {
                if (orderId != null) putLong(KEY_ORDER_ID, orderId)
            }.build()
            val request = OneTimeWorkRequestBuilder<NewOrderPushWorker>()
                .setInputData(data)
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .build()
            // نام یکتا بر اساس orderId (نه enqueue ساده) - اگه به هر دلیلی FCM همون پوش رو
            // دوبار تحویل بده (رفتار مستندشده‌ی خودِ FCM، نه یک حالت نادر)، این از صف‌شدن دوباره‌ی
            // همون کار (و در نتیجه یک درخواست شبکه/نوتیف تکراری) جلوگیری می‌کنه.
            val uniqueName = UNIQUE_WORK_PREFIX + (orderId ?: "unknown")
            WorkManager.getInstance(context).enqueueUniqueWork(uniqueName, ExistingWorkPolicy.KEEP, request)
        }
    }
}
