package ir.jluxe.admin

import android.app.Application
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import coil.Coil
import coil.ImageLoader
import coil.disk.DiskCache
import coil.memory.MemoryCache
import com.google.firebase.messaging.FirebaseMessaging
import ir.jluxe.admin.data.local.AppDatabase
import ir.jluxe.admin.data.repository.AdminRepository
import ir.jluxe.admin.notification.NotificationHelper
import ir.jluxe.admin.worker.NewOrderWorker
import ir.jluxe.admin.worker.OfflineQueueFlushWorker
import ir.jluxe.admin.worker.RegisterFcmTokenWorker
import ir.jluxe.admin.worker.SyncProductsWorker
import java.util.concurrent.TimeUnit

/**
 * قبلاً MainActivity انتظار داشت `application as JLuxeAdminApp` باشه و ازش
 * `.repository` بگیره، ولی JLuxeAdminApp یک @Composable fun بود نه یک کلاس
 * Application. این کلاس همون Application واقعیه که باید در AndroidManifest.xml
 * به عنوان android:name ثبت بشه:
 *
 *   <application android:name=".JLuxeAdminApplication" ... >
 *
 * طبق AppDatabase.kt، دیتابیس از قبل یک singleton داره (AppDatabase.get(context))
 * که خودش fallbackToDestructiveMigration رو هم مدیریت می‌کنه — پس دیگه نیازی
 * به Room.databaseBuilder دستی اینجا نیست.
 */
class JLuxeAdminApplication : Application() {

    val repository: AdminRepository by lazy {
        AdminRepository(AppDatabase.get(this))
    }

    override fun onCreate() {
        super.onCreate()
        // یک ImageLoader مشترک با کش حافظه/دیسک تنظیم‌شده - قبلاً Coil از یک نمونه‌ی
        // پیش‌فرض بدون تنظیم (اندازه‌ی کش کوچیک پیش‌فرض) استفاده می‌کرد. با
        // Coil.setImageLoader این نمونه سراسری می‌شه و همه‌ی AsyncImageهای اپ (بدون نیاز به
        // تغییر تک‌تکشون) خودکار همینو استفاده می‌کنن. کش دیسک یعنی عکس‌هایی که قبلاً دیده
        // شدن، آفلاین هم نمایش داده می‌شن.
        Coil.setImageLoader(buildImageLoader())

        // این دو خط قبلاً نوشته شده بودن ولی هیچ‌جا صدا زده نمی‌شدن؛ در نتیجه
        // نوتیفیکیشن سفارش جدید (هم از WorkManager هم از FCM) عملاً کار نمی‌کرد:
        // بدون ensureChannels کانال نوتیف روی Android 8+ ساخته نمی‌شه، و بدون
        // enqueueUniquePeriodicWork خودِ Worker هیچ‌وقت اجرا نمی‌شه.
        NotificationHelper.ensureChannels(this)
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            NewOrderWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<NewOrderWorker>(15, TimeUnit.MINUTES).build()
        )

        // سینک دوره‌ای محصولات - بعد از سینک افزایشی سبک شده، پس با خیال راحت هر ۳۰ دقیقه
        // اجرا می‌شه. setRequiresBatteryNotLow یعنی با باتری کم اجرا نمی‌شه (معادل احترام به
        // حالت صرفه‌جویی باتری)؛ NetworkType.CONNECTED یعنی فقط وقتی اینترنت (وای‌فای یا
        // موبایل) واقعاً وصله.
        val syncConstraints = Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .setRequiresBatteryNotLow(true)
            .build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            SyncProductsWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<SyncProductsWorker>(30, TimeUnit.MINUTES)
                .setConstraints(syncConstraints)
                .build()
        )

        // صف نوشتن‌های آفلاین (وضعیت سفارش/کد رهگیری/قیمت محصول ساده که موقع بی‌اینترنتی صف
        // شدن - نگاه کن به AdminRepository.flushPendingOperations). هر ۱۵ دقیقه (کمترین بازه‌ی
        // مجاز WorkManager برای کار دوره‌ای) به‌عنوان fallback، به‌علاوه یک تلاش فوری همین‌جا
        // موقع باز شدن اپ - اگه کاربر دقیقاً همون لحظه که اینترنت برگشته اپ رو باز کرده باشه،
        // منتظر ۱۵ دقیقه نمی‌مونه.
        val offlineQueueConstraints = Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
        WorkManager.getInstance(this).enqueueUniquePeriodicWork(
            OfflineQueueFlushWorker.WORK_NAME,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<OfflineQueueFlushWorker>(15, TimeUnit.MINUTES)
                .setConstraints(offlineQueueConstraints)
                .build()
        )
        WorkManager.getInstance(this).enqueueUniqueWork(
            "${OfflineQueueFlushWorker.WORK_NAME}_immediate",
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<OfflineQueueFlushWorker>().setConstraints(offlineQueueConstraints).build()
        )

        // onNewToken (در JLuxeFirebaseMessagingService) فقط وقتی توکن *عوض* بشه صدا زده می‌شه؛
        // اینجا هم توکن فعلی رو می‌گیریم تا سفارش‌سازی/آپدیت اپ که توکن قبلاً گرفته شده،
        // همون توکن ثبت‌شده رو داشته باشه. تا وقتی google-services.json واقعی توی پروژه نباشه
        // (راه‌اندازی پروژه‌ی Firebase هنوز کامل نشده)، FirebaseApp درست init نمی‌شه و این
        // فراخوانی می‌تونه شکست بخوره؛ runCatching همون رو بی‌صدا نادیده می‌گیره تا اپ کرش نکنه.
        runCatching {
            FirebaseMessaging.getInstance().token.addOnSuccessListener { token ->
                RegisterFcmTokenWorker.enqueue(this, token)
            }
        }
    }

    private fun buildImageLoader(): ImageLoader = ImageLoader.Builder(this)
        .memoryCache {
            MemoryCache.Builder(this)
                .maxSizePercent(0.25) // ~۲۵٪ حافظه‌ی در دسترس اپ
                .build()
        }
        .diskCache {
            DiskCache.Builder()
                .directory(cacheDir.resolve("image_cache"))
                .maxSizeBytes(300L * 1024 * 1024) // ~۳۰۰ مگابایت
                .build()
        }
        .crossfade(true)
        .build()
}
