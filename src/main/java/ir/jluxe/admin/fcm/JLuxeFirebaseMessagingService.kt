package ir.jluxe.admin.fcm

import com.google.firebase.messaging.FirebaseMessagingService
import com.google.firebase.messaging.RemoteMessage
import ir.jluxe.admin.worker.NewOrderPushWorker
import ir.jluxe.admin.worker.RegisterFcmTokenWorker

class JLuxeFirebaseMessagingService : FirebaseMessagingService() {
    // قبلاً اینجا مستقیم NotificationHelper.showNewOrder صدا زده می‌شد، بدون رفرش کش محلی -
    // هم لمس نوتیف (سفارش هنوز توی Room نبود) بی‌اثر بود، هم پولینگ ۱۵دقیقه‌ای بعدی همون
    // سفارش رو دوباره «تازه» می‌دید و یک زنگ تکراری می‌زد. NewOrderPushWorker اول کش رو
    // رفرش می‌کنه، بعد نوتیف رو نشون می‌ده.
    override fun onMessageReceived(message: RemoteMessage) {
        NewOrderPushWorker.enqueue(this, message.data["order_id"]?.toLongOrNull())
    }

    // فقط وقتی توکن عوض بشه (نصب مجدد، پاک شدن دیتای اپ، ...) صدا زده می‌شه؛ برای همین
    // JLuxeAdminApplication.onCreate هم جدا توکن فعلی رو می‌گیره و می‌فرسته (پوشش اولین اجرا).
    override fun onNewToken(token: String) {
        RegisterFcmTokenWorker.enqueue(this, token)
    }
}
