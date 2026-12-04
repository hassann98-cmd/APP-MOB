package ir.jluxe.admin.ui

import android.content.Context
import android.net.Uri
import androidx.core.content.FileProvider
import java.io.File

/**
 * یک Uri موقت (از طریق FileProvider) برای ذخیره‌ی عکس گرفته‌شده با دوربین می‌سازه.
 * subfolder جدا برای هر مصرف‌کننده (اسکن کد رهگیری، عکس محصول، ...) تا فایل‌های موقت
 * قاطی نشن؛ همه زیر cacheDir هستن و با پاک شدن کش اپ خودشون پاک می‌شن.
 */
fun createCaptureImageUri(context: Context, subfolder: String): Uri {
    val dir = File(context.cacheDir, subfolder).apply { mkdirs() }
    val file = File(dir, "capture_${System.currentTimeMillis()}.jpg")
    return FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
}
