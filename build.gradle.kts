import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
    id("com.google.gms.google-services")
}

val localProps = Properties().apply {
    val file = rootProject.file("local.properties")
    if (file.exists()) file.inputStream().use(::load)
}

// اطلاعات امضای release توی keystore.properties (خارج از گیت، مثل local.properties) نگه داشته
// می‌شه - نه مستقیم اینجا، تا رمز/مسیر keystore وارد تاریخچه‌ی گیت نشه.
val keystoreProps = Properties().apply {
    val file = rootProject.file("keystore.properties")
    if (file.exists()) file.inputStream().use(::load)
}
val hasReleaseSigning = keystoreProps.getProperty("storeFile") != null

android {
    namespace = "ir.jluxe.admin"
    compileSdk = 34

    defaultConfig {
        applicationId = "ir.jluxe.admin"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"

        buildConfigField("String", "STORE_URL", "\"${localProps.getProperty("storeUrl", "https://jluxe.ir")}\"")
        buildConfigField("String", "WOO_KEY", "\"${localProps.getProperty("wooConsumerKey", "")}\"")
        buildConfigField("String", "WOO_SECRET", "\"${localProps.getProperty("wooConsumerSecret", "")}\"")
        buildConfigField("String", "ADMIN_TOKEN", "\"${localProps.getProperty("adminToken", "change-this-token")}\"")
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    // قبلاً buildTypes/release اصلاً تعریف نشده بود - یعنی build انتشار بدون R8 ساخته می‌شد،
    // پس هیچ‌کدوم از ۱۲۳ تا Log.d/Log.e پراکنده تو کد (که برخلاف interceptor سطح OkHttp، هیچ‌کدوم
    // با BuildConfig.DEBUG گیت نشدن) حذف نمی‌شدن و واقعاً تو Logcat نسخه‌ی نصب‌شده می‌موندن.
    // proguard-rules.pro قاعده‌ی assumenosideeffects داره که همه‌ی Log.*‌ها رو (با آرگومان‌هاشون)
    // از بایت‌کد release حذف می‌کنه - بدون نیاز به دست‌زدن تک‌تک ۱۲۳ فراخوانی.
    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

// فقط برای ممیزی کارایی Compose (بخش ۴ استاندارد مهندسی این پروژه) - گزارش پایداری/
// skippability هر composable رو توی build/compose_reports می‌نویسه. بدون نیاز به دستگاه/
// امولاتور، فقط با یک کامپایل معمولی قابل تولیده؛ evidence واقعیه نه حدس.
composeCompiler {
    metricsDestination = layout.buildDirectory.dir("compose_metrics")
    reportsDestination = layout.buildDirectory.dir("compose_reports")
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.5")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.5")
    implementation("androidx.compose.ui:ui:1.7.2")
    implementation("androidx.compose.ui:ui-tooling-preview:1.7.2")
    implementation("androidx.compose.material3:material3:1.3.0")
    implementation("androidx.compose.material:material-icons-extended:1.7.2")
    implementation("androidx.navigation:navigation-compose:2.8.1")

    implementation("com.squareup.retrofit2:retrofit:2.11.0")
    implementation("com.squareup.retrofit2:converter-gson:2.11.0")
    implementation("com.squareup.okhttp3:logging-interceptor:4.12.0")
    implementation("io.coil-kt:coil-compose:2.7.0")

    // Room 2.6.1 با بک‌اند Analysis API که نسخه‌های جدید KSP2 استفاده می‌کنن ناسازگار بود
    // (باعث می‌شد kspDebugKotlin با خطای مبهم "unexpected jvm signature V" شکست بخوره، حتی
    // برای query هایی که هیچ ربطی به تغییرات این پروژه نداشتن) - Room از 2.7.x به بعد این
    // بک‌اند رو رسماً پشتیبانی می‌کنه.
    implementation("androidx.room:room-runtime:2.7.1")
    implementation("androidx.room:room-ktx:2.7.1")
    ksp("androidx.room:room-compiler:2.7.1")

    implementation("androidx.work:work-runtime-ktx:2.9.1")
    implementation("com.google.firebase:firebase-messaging-ktx:24.0.1")

    // اسکن کد رهگیری در کارت Tracking سفارش: اول بارکد/QR، اگر پیدا نشد OCR
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
    implementation("com.google.mlkit:text-recognition:16.0.1")

    debugImplementation("androidx.compose.ui:ui-tooling:1.7.2")

    testImplementation("junit:junit:4.13.2")
}
