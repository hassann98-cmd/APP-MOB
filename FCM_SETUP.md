# راه‌اندازی نوتیفیکیشن آنی سفارش جدید (Firebase Cloud Messaging)

سمت اپ (ثبت توکن دستگاه، دریافت و نمایش پوش) کامل نوشته شده. برای فعال شدن واقعی، باید
شما این مراحل رو (خارج از این پروژه، توی کنسول Firebase و سایت وردپرس) انجام بدید.

## ۱. ساخت پروژه‌ی Firebase و گرفتن google-services.json

1. برو به https://console.firebase.google.com و یک پروژه‌ی جدید بساز (یا از یک پروژه‌ی
   موجود استفاده کن).
2. داخل پروژه: «Add app» → Android. Package name رو دقیقاً همین بزن: `ir.jluxe.admin`
3. فایل `google-services.json` رو دانلود کن و دقیقاً کنار `app/build.gradle.kts` (یعنی توی
   پوشه‌ی `app/`) این پروژه قرار بده.
4. توی `app/build.gradle.kts`، داخل بلاک `plugins { ... }` این خط رو اضافه کن (نسخه‌اش از
   قبل توی `build.gradle.kts` ریشه تعریف شده، اینجا فقط اسم پلاگین کافیه):
   ```kotlin
   id("com.google.gms.google-services")
   ```
   **مهم:** این خط رو فقط *بعد* از این‌که فایل `google-services.json` واقعی رو گذاشتی اضافه
   کن؛ اگه فایل نباشه، کل build با خطای «google-services.json is missing» شکست می‌خوره.

بعد از این مرحله، یک بار `./gradlew :app:assembleDebug` بگیر تا مطمئن بشی درست وصل شده.

## ۲. گرفتن کلید سرویس‌اکانت (برای سمت سرور/وردپرس)

این جدا از `google-services.json`ه - این یکی مخصوص سمت سروره تا خودِ وردپرس بتونه به FCM
پوش بفرسته:

1. توی همون پروژه‌ی Firebase: **⚙️ Project settings** → تب **Service accounts**
2. دکمه‌ی **Generate new private key** رو بزن → یک فایل JSON دانلود می‌شه.
3. این فایل یک رازه (مثل رمز عبور) - هرگز توی اپ موبایل قرارش نده. فقط قراره محتوای کاملش
   رو توی اسنیپت وردپرس (پایین همین صفحه) جای‌گذاری کنی.
4. از همون صفحه‌ی Project settings (تب General)، مقدار **Project ID** رو هم یادداشت کن.

## ۳. اسنیپت وردپرس

این کد رو به همون اسنیپتی که `WORDPRESS_SNIPPET.md` توضیح داده اضافه کن (زیرش، توی همون
فایل PHP Code Snippets). قبل از پیست کردن، دو تا `TODO` پایین رو با مقادیر واقعی خودت پر کن:

```php
// ============================================================
// نوتیفیکیشن آنی سفارش جدید (FCM HTTP v1)
// ============================================================

if (!defined('JLUXE_FCM_PROJECT_ID')) {
    define('JLUXE_FCM_PROJECT_ID', 'TODO-project-id-از-Firebase-Project-Settings');
}

// محتوای کامل فایلی که مرحله‌ی ۲ (Generate new private key) دانلود کردی - عیناً همون JSON.
if (!defined('JLUXE_FCM_SERVICE_ACCOUNT_JSON')) {
    define('JLUXE_FCM_SERVICE_ACCOUNT_JSON', <<<'JSON'
TODO-محتوای-کامل-فایل-service-account-اینجا
JSON
    );
}

add_action('rest_api_init', function () {
    register_rest_route('jluxe-admin/v1', '/register-token', [
        'methods' => 'POST',
        'callback' => 'jluxe_admin_register_fcm_token',
        'permission_callback' => 'jluxe_admin_check_token',
    ]);
});

function jluxe_admin_register_fcm_token(WP_REST_Request $request) {
    $token = sanitize_text_field($request->get_param('token'));
    if (empty($token)) {
        return new WP_Error('missing_token', 'توکن ارسال نشده است.', ['status' => 400]);
    }
    $tokens = get_option('jluxe_fcm_tokens', []);
    if (!is_array($tokens)) $tokens = [];
    if (!in_array($token, $tokens, true)) {
        $tokens[] = $token;
        update_option('jluxe_fcm_tokens', $tokens, false);
    }
    return ['registered' => true];
}

function jluxe_fcm_remove_token($token) {
    $tokens = get_option('jluxe_fcm_tokens', []);
    if (!is_array($tokens)) return;
    update_option('jluxe_fcm_tokens', array_values(array_diff($tokens, [$token])), false);
}

/**
 * توکن OAuth2 لازم برای صدا زدن FCM HTTP v1 رو با امضای JWT (RS256) از سرویس‌اکانت
 * می‌سازه و ۵۰ دقیقه کش می‌کنه (توکن واقعی ۶۰ دقیقه اعتبار داره).
 */
function jluxe_fcm_get_access_token() {
    $cached = get_transient('jluxe_fcm_access_token');
    if ($cached) return $cached;

    $account = json_decode(JLUXE_FCM_SERVICE_ACCOUNT_JSON, true);
    if (!$account || empty($account['private_key']) || empty($account['client_email'])) {
        return null;
    }

    $now = time();
    $header = ['alg' => 'RS256', 'typ' => 'JWT'];
    $claims = [
        'iss' => $account['client_email'],
        'scope' => 'https://www.googleapis.com/auth/firebase.messaging',
        'aud' => 'https://oauth2.googleapis.com/token',
        'iat' => $now,
        'exp' => $now + 3600,
    ];

    $b64 = function ($data) {
        return rtrim(strtr(base64_encode($data), '+/', '-_'), '=');
    };

    $segments = [$b64(wp_json_encode($header)), $b64(wp_json_encode($claims))];
    $signingInput = implode('.', $segments);

    $privateKey = openssl_pkey_get_private($account['private_key']);
    if (!$privateKey) return null;
    $signature = '';
    openssl_sign($signingInput, $signature, $privateKey, 'sha256WithRSAEncryption');
    $segments[] = $b64($signature);
    $jwt = implode('.', $segments);

    $response = wp_remote_post('https://oauth2.googleapis.com/token', [
        'body' => [
            'grant_type' => 'urn:ietf:params:oauth:grant-type:jwt-bearer',
            'assertion' => $jwt,
        ],
        'timeout' => 15,
    ]);

    if (is_wp_error($response)) return null;
    $body = json_decode(wp_remote_retrieve_body($response), true);
    if (empty($body['access_token'])) return null;

    $ttl = max(60, (int) ($body['expires_in'] ?? 3600) - 300);
    set_transient('jluxe_fcm_access_token', $body['access_token'], $ttl);
    return $body['access_token'];
}

function jluxe_fcm_send_order_notification($order_id) {
    $tokens = get_option('jluxe_fcm_tokens', []);
    if (empty($tokens) || !is_array($tokens)) return;

    $accessToken = jluxe_fcm_get_access_token();
    if (!$accessToken) return;

    foreach ($tokens as $token) {
        $payload = [
            'message' => [
                'token' => $token,
                'data' => ['order_id' => (string) $order_id],
                'android' => ['priority' => 'high'],
            ],
        ];

        $response = wp_remote_post(
            'https://fcm.googleapis.com/v1/projects/' . JLUXE_FCM_PROJECT_ID . '/messages:send',
            [
                'headers' => [
                    'Authorization' => 'Bearer ' . $accessToken,
                    'Content-Type' => 'application/json',
                ],
                'body' => wp_json_encode($payload),
                'timeout' => 15,
            ]
        );

        if (!is_wp_error($response)) {
            $body = json_decode(wp_remote_retrieve_body($response), true);
            $errorStatus = $body['error']['status'] ?? null;
            // اگه FCM بگه این توکن دیگه معتبر نیست (اپ حذف شده/دیتای اپ پاک شده)، حذفش کن.
            if (in_array($errorStatus, ['UNREGISTERED', 'NOT_FOUND', 'INVALID_ARGUMENT'], true)) {
                jluxe_fcm_remove_token($token);
            }
        }
    }
}

// نکته‌ی مهم (باگ قبلی): 'woocommerce_new_order' همون لحظه‌ای اجرا می‌شه که ووکامرس رکورد
// سفارش رو می‌سازه - یعنی همون لحظه‌ای که مشتری وارد صفحه‌ی پرداخت می‌شه (وضعیت pending)،
// حتی اگه هیچ‌وقت پرداخت رو کامل نکنه. برای همین به‌جای اون، فقط وقتی وضعیت سفارش واقعاً به
// «در انتظار تایید پرداخت دستی» (on-hold، مثلاً کارت‌به‌کارت) یا «در حال پردازش» (processing،
// یعنی پرداخت آنلاین تایید شده) تغییر کنه پوش می‌فرستیم؛ با یک متا-فیلد جلوی ارسال تکراری
// (مثلاً اگه سفارش چندبار بین این دو وضعیت جابه‌جا بشه) گرفته می‌شه.
add_action('woocommerce_order_status_changed', function ($order_id, $old_status, $new_status, $order) {
    if (!in_array($new_status, ['processing', 'on-hold'], true)) {
        return;
    }
    if (get_post_meta($order_id, '_jluxe_fcm_notified', true)) {
        return;
    }
    update_post_meta($order_id, '_jluxe_fcm_notified', '1');
    jluxe_fcm_send_order_notification($order_id);
}, 20, 4);
```

## ۴. تست

بعد از انجام مراحل ۱-۳ و نصب نسخه‌ی جدید اپ روی گوشی (تا توکن FCM واقعی ساخته و به سرور
فرستاده بشه)، یک سفارش تستی توی سایت بساز **و کامل تا مرحله‌ی پرداخت (یا ثبت با روش پرداخت
در محل/کارت‌به‌کارت) پیش ببر** - چون الان نوتیف فقط وقتی وضعیت سفارش به «در حال پردازش» یا
«در انتظار تایید پرداخت» برسه فرستاده می‌شه، نه همون لحظه‌ی ورود به صفحه‌ی تسویه‌حساب. اگه
نیومد، لاگ وردپرس (یا لاگ خطای PHP) رو چک کن - `wp_remote_post` خطاها رو silent می‌بلعه، پس اگه
لازم شد یک `error_log()` موقت توی `jluxe_fcm_send_order_notification` بذار.

## نکته: polling هر ۱۵ دقیقه هنوز فعاله

`NewOrderWorker` (polling هر ۱۵ دقیقه) عمداً حذف نشده - به‌عنوان fallback اگه پوش FCM به هر
دلیلی (اینترنت قطع، خطای سرور، ...) نرسه، بازم حداکثر با ۱۵ دقیقه تأخیر نوتیف می‌بینی.
