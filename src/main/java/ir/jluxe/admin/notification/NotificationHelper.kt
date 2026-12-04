package ir.jluxe.admin.notification

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.work.ForegroundInfo
import ir.jluxe.admin.MainActivity
import ir.jluxe.admin.R

object NotificationHelper {
    const val ORDER_CHANNEL = "orders"
    private const val PUSH_WORK_NOTIFICATION_ID = 9001

    fun ensureChannels(context: Context) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = context.getSystemService(NotificationManager::class.java)
            val channel = NotificationChannel(ORDER_CHANNEL, "سفارش‌ها", NotificationManager.IMPORTANCE_HIGH).apply {
                description = "اطلاع‌رسانی سفارش‌های جدید ووکامرس"
                enableVibration(true)
            }
            manager.createNotificationChannel(channel)
        }
    }

    fun showNewOrder(context: Context, orderId: Long? = null) {
        val text = orderId?.let { "سفارش جدید شماره $it ثبت شد" } ?: "سفارش جدید ثبت شد"
        // با لمس نوتیف، مستقیم صفحه‌ی جزئیات همون سفارش باز بشه (قبلاً فقط MainActivity خام
        // باز می‌شد و کاربر باید خودش دنبال سفارش می‌گشت). SINGLE_TOP یعنی اگه اپ از قبل باز
        // بود، Activity جدید ساخته نمی‌شه - فقط onNewIntent با order_id جدید صدا زده می‌شه.
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_ORDER_ID, orderId ?: -1L)
        }
        val pendingIntent = PendingIntent.getActivity(
            context,
            (orderId ?: 1L).toInt(),
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notification = NotificationCompat.Builder(context, ORDER_CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("خرید جدید در JLuxe")
            .setContentText(text)
            .setStyle(NotificationCompat.BigTextStyle().bigText("$text\nبرای مشاهده جزئیات، اپ مدیریت را باز کنید."))
            .setContentIntent(pendingIntent)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setCategory(NotificationCompat.CATEGORY_STATUS)
            .setDefaults(NotificationCompat.DEFAULT_ALL)
            .setAutoCancel(true)
            .build()
        runCatching { NotificationManagerCompat.from(context).notify((orderId ?: 1L).toInt(), notification) }
    }

    /** روی اندروید ۱۲+، اگه سیستم تصمیم بگیره یک Expedited Work رو به‌عنوان foreground service
     * اجرا کنه، این نوتیف موقت («در حال بررسی سفارش جدید») لازمه - وگرنه WorkManager با
     * IllegalStateException کرش می‌کنه چون getForegroundInfo پیاده‌سازی نشده. خودِ نوتیف واقعیِ
     * سفارش (showNewOrder) جداگونه و بعدش نمایش داده می‌شه. */
    fun foregroundInfo(context: Context): ForegroundInfo {
        val notification = NotificationCompat.Builder(context, ORDER_CHANNEL)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle("در حال بررسی سفارش جدید...")
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setOngoing(true)
            .build()
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(PUSH_WORK_NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC)
        } else {
            ForegroundInfo(PUSH_WORK_NOTIFICATION_ID, notification)
        }
    }
}
