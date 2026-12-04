# حذف کامل Log.d/v/i/e/wtf (با آرگومان‌هاشون) از بایت‌کد release - R8 هر جایی که این متدها
# صدا زده می‌شن رو با فرض بی‌اثر بودن (assumenosideeffects) کلاً حذف می‌کنه، پس نیازی به گیت
# کردن دستی هر ۱۲۳ فراخوانی Log.* پراکنده تو کد نیست. Log.isLoggable/getStackTraceString عمداً
# اینجا نیستن چون نتیجه‌شون ممکنه جای دیگه استفاده بشه (side effect ندارن که چیزی رو مخفی کنه).
-assumenosideeffects class android.util.Log {
    public static boolean isLoggable(java.lang.String, int);
    public static int v(...);
    public static int i(...);
    public static int d(...);
    public static int w(...);
    public static int e(...);
    public static int wtf(...);
}
