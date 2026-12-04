package ir.jluxe.admin.data.api

import android.util.Log
import ir.jluxe.admin.BuildConfig
import okhttp3.OkHttpClient
import okhttp3.logging.HttpLoggingInterceptor
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import java.util.concurrent.TimeUnit

object ApiClient {
    private const val TAG = "ApiClient"

    // سطح لاگ فقط توی build دیباگ روی BODY می‌ره تا کل Request/Response (هدرها + بدنه) تو
    // Logcat دیده بشه (فیلتر Logcat: tag:OkHttp). قبلاً این همیشه (حتی توی build انتشار)
    // فعال بود - یعنی consumer_key/consumer_secret ووکامرس (که توی URL به‌عنوان query param
    // می‌رن) و اطلاعات شخصی مشتری‌ها (نام/تلفن/آدرس، توی جواب سفارشات) همیشه کامل توی
    // Logcat دستگاه کاربر واقعی ثبت می‌شد - یک ریسک امنیتی/حریم‌خصوصی واقعی برای نسخه‌ی
    // نهایی. توی release، هیچ لاگی از OkHttp نمی‌ره.
    private val logging = HttpLoggingInterceptor { message -> Log.d("OkHttp", message) }.apply {
        level = if (BuildConfig.DEBUG) HttpLoggingInterceptor.Level.BODY else HttpLoggingInterceptor.Level.NONE
    }

    private val client = OkHttpClient.Builder()
        .addInterceptor(logging)
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(45, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()

    private val resolvedBaseUrl: String = BuildConfig.STORE_URL.trimEnd('/') + "/"

    val woo: WooCommerceApi = run {
        // این سه خط دقیقاً همون چیزیه که باید تو Logcat موقع باز شدن اپ ببینی (فقط دیباگ).
        // اگه STORE_URL خالی یا اشتباه باشه، همینجا مشخص می‌شه.
        if (BuildConfig.DEBUG) {
            Log.d(TAG, "STORE_URL (raw) = '${BuildConfig.STORE_URL}'")
            Log.d(TAG, "Resolved base URL = '$resolvedBaseUrl'")
            Log.d(TAG, "WOO_KEY length = ${BuildConfig.WOO_KEY.length}, WOO_SECRET length = ${BuildConfig.WOO_SECRET.length}")
        }

        Retrofit.Builder()
            .baseUrl(resolvedBaseUrl)
            .client(client)
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(WooCommerceApi::class.java)
    }
}
