# کد Snippet ووکامرس برای کنترل فروشگاه و آپلود عکس

این کد را در افزونه Code Snippets وردپرس اضافه و فعال کنید. مقدار `JLUXE_ADMIN_TOKEN` باید دقیقاً با `adminToken` داخل `local.properties` اپ یکی باشد.

**مهم:** این نسخه جایگزین *هر دوی* اسنیپت‌های قبلی («کنترل اپلود عکس اپلیکیشن» و «قفل کردن
فروشگاه از طریق اپلیکیشن» / JLuxe Store Lock) است. چون هر دو روی مسیر یکسان
`jluxe-admin/v1/store-lock` جداگانه `register_rest_route` می‌زدند و `JLUXE_ADMIN_TOKEN` رو
هرکدوم با یه مقدار متفاوت `define` می‌کردند، همیشه اولین اسنیپتی که اجرا می‌شد (نه لزوماً
جدیدترین) برنده می‌شد و باعث خطای ۴۰۱ (`rest_forbidden`) روی آپلود عکس و قفل فروشگاه هردو
می‌شد؛ این نسخه‌ی واحد و ادغام‌شده اون تناقض رو حذف می‌کنه (همون ۵ لایه محافظت از قفل فروشگاه
+ آپلود عکس، هر دو با یک تعریف توکن و یک مسیر).

**قبل از جای‌گذاری این کد:** برو به wp-admin → Snippets → «قفل کردن فروشگاه از طریق اپلیکیشن»
(JLuxe Store Lock) و کاملاً غیرفعالش کن یا حذفش کن؛ محتوای اون به‌طور کامل اینجا ادغام شده.

```php
<?php
if (!defined('JLUXE_ADMIN_TOKEN')) {
    define('JLUXE_ADMIN_TOKEN', 'tAcFRtqsQAi7DOarCOra7T8m');
}

add_action('rest_api_init', function () {
    register_rest_route('jluxe-admin/v1', '/store-lock', [
        'methods' => ['GET', 'POST'],
        'callback' => 'jluxe_admin_store_lock',
        'permission_callback' => 'jluxe_admin_check_token',
    ]);

    register_rest_route('jluxe-admin/v1', '/media', [
        'methods' => 'POST',
        'callback' => 'jluxe_admin_upload_media',
        'permission_callback' => 'jluxe_admin_check_token',
    ]);
});

function jluxe_admin_check_token(WP_REST_Request $request) {
    $header = $request->get_header('x-jluxe-token');
    return $header && hash_equals(JLUXE_ADMIN_TOKEN, $header);
}

function jluxe_store_is_closed() {
    return get_option('jluxe_store_closed', '0') === '1';
}

function jluxe_store_notice_text() {
    return get_option('jluxe_store_notice', 'فروشگاه موقتاً غیرفعال است. لطفاً بعداً مراجعه کنید.');
}

function jluxe_admin_store_lock(WP_REST_Request $request) {
    if ($request->get_method() === 'GET') {
        return [
            'closed' => jluxe_store_is_closed(),
            'message' => jluxe_store_notice_text(),
        ];
    }

    $closed = (bool) $request->get_param('closed');
    $message = sanitize_text_field($request->get_param('message') ?: 'فروشگاه موقتاً غیرفعال است.');

    update_option('jluxe_store_closed', $closed ? '1' : '0', false);
    update_option('jluxe_store_notice', $message, false);

    return [
        'closed' => $closed,
        'message' => $message,
    ];
}

// لایه ۱: مخفی/غیرفعال‌کردن واقعی دکمه‌ی «افزودن به سبد خرید» همه‌جا
add_filter('woocommerce_is_purchasable', function ($purchasable, $product) {
    return jluxe_store_is_closed() ? false : $purchasable;
}, 10, 2);

// لایه ۲: پیام روی صفحات فروشگاه/محصول/سبد/تسویه‌حساب
add_action('woocommerce_before_shop_loop', 'jluxe_store_closed_notice');
add_action('woocommerce_before_single_product', 'jluxe_store_closed_notice');
add_action('woocommerce_before_cart', 'jluxe_store_closed_notice');
add_action('woocommerce_before_checkout_form', 'jluxe_store_closed_notice');
function jluxe_store_closed_notice() {
    if (!jluxe_store_is_closed()) return;
    echo '<div class="woocommerce-info" style="text-align:center;font-weight:bold;">' . esc_html(jluxe_store_notice_text()) . '</div>';
}

// لایه ۳: بلاک کردن تکمیل سفارش از فرم تسویه‌حساب
add_action('woocommerce_checkout_process', function () {
    if (jluxe_store_is_closed()) {
        wc_add_notice(jluxe_store_notice_text(), 'error');
    }
});

// لایه ۴: ریدایرکت مستقیم صفحات سبد/تسویه‌حساب به فروشگاه وقتی بسته‌ست
add_action('template_redirect', function () {
    if (!jluxe_store_is_closed()) return;
    if (function_exists('is_checkout') && (is_checkout() || is_cart())) {
        wc_add_notice(jluxe_store_notice_text(), 'notice');
        wp_safe_redirect(wc_get_page_permalink('shop'));
        exit;
    }
});

// لایه ۵: بلاک ثبت سفارش جدید حتی با درخواست مستقیم REST به /wc/v3/orders
add_filter('rest_pre_dispatch', function ($result, $server, $request) {
    if (
        jluxe_store_is_closed() &&
        $request->get_method() === 'POST' &&
        strpos($request->get_route(), '/wc/v3/orders') !== false
    ) {
        return new WP_Error('jluxe_store_closed', jluxe_store_notice_text(), ['status' => 403]);
    }
    return $result;
}, 10, 3);

function jluxe_admin_upload_media(WP_REST_Request $request) {
    if (empty($_FILES['file'])) {
        return new WP_Error('missing_file', 'فایل ارسال نشده است.', ['status' => 400]);
    }

    require_once ABSPATH . 'wp-admin/includes/file.php';
    require_once ABSPATH . 'wp-admin/includes/media.php';
    require_once ABSPATH . 'wp-admin/includes/image.php';

    $attachment_id = media_handle_upload('file', 0);
    if (is_wp_error($attachment_id)) {
        return $attachment_id;
    }

    return [
        'id' => $attachment_id,
        'source_url' => wp_get_attachment_url($attachment_id),
    ];
}
```
