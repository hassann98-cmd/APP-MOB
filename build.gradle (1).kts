plugins {
    id("com.android.application") version "9.3.0" apply false
    id("org.jetbrains.kotlin.android") version "2.2.10" apply false
    id("org.jetbrains.kotlin.plugin.compose") version "2.2.10" apply false
    // نسخه‌ی KSP باید دقیقاً مطابق نسخه‌ی Kotlin (بالا، 2.2.10) باشه - قبلاً "2.3.2" بود که
    // با Kotlin 2.2.10 ناسازگار بود و باعث می‌شد هر build کاملاً تازه (بدون کش قبلی) توی
    // مرحله‌ی kspDebugKotlin با خطای مبهم "unexpected jvm signature V" شکست بخوره (چون
    // Room از Analysis API خودِ کاتلین برای تحلیل نوع‌ها استفاده می‌کنه و این دو نسخه سازگار
    // نبودن). با کش قبلی build گاهی «تصادفاً» رد می‌شد، ولی هر بار که کش پاک می‌شد (یا روی
    // دستگاه/CI دیگه) دوباره شکست می‌خورد.
    id("com.google.devtools.ksp") version "2.3.2" apply false
    // نوتیفیکیشن آنی سفارش جدید (FCM واقعی) - این پلاگین فقط تا اینجا apply false ست چون
    // بدون app/google-services.json (که هنوز پروژه‌ی Firebase براش ساخته نشده) اگه توی
    // app/build.gradle.kts واقعاً apply بشه، کل build خطا می‌ده. جزئیات کامل مراحل راه‌اندازی
    // توی FCM_SETUP.md هست.
    id("com.google.gms.google-services") version "4.4.2" apply false
}
