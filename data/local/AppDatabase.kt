package ir.jluxe.admin.data.local

import android.content.Context
import android.util.Log
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase

@Database(
    entities = [
        ProductEntity::class, OrderEntity::class, StoreSettingsEntity::class,
        CategoryEntity::class, BrandEntity::class, SyncStateEntity::class, AttributeEntity::class,
        ImageThumbnailEntity::class, PendingOperationEntity::class, PackagingStateEntity::class,
        CustomerCrmEntity::class, SavedBannerEntity::class
    ],
    // v7 -> v8: دو جدول جدید (categories/brands) اضافه شدن تا دسته‌بندی/برند هم مثل
    // محصولات/سفارشات واقعاً کش بمونن (قبلاً فقط StateFlow حافظه‌ای بودن، با کشته‌شدن
    // پروسه پاک می‌شدن).
    // v8 -> v9: defaultVariationOption (فقط یک رشته، فقط اولین ویژگی) با defaultAttributesJson
    // (کل لیست default_attributes) جایگزین شد تا محصول متغیر با چند ویژگی (رنگ+سایز) هم
    // درست پشتیبانی بشه.
    // v9 -> v10: جدول sync_state (lastProductSyncAt) برای سینک افزایشی اضافه شد.
    // v10 -> v11: جدول attributes برای کش کردن ویژگی‌های سراسری ووکامرس اضافه شد.
    // v11 -> v12: جدول image_thumbnails برای کش کردن آدرس نسخه‌ی کوچیک‌شده‌ی عکس محصولات
    // اضافه شد (سرعت لود لیست محصولات).
    // v12 -> v13: ایندکس روی products.name و orders.dateCreated - هر دو ستونی هستن که همیشه
    // توی ORDER BY کوئری‌های observeProducts/observeOrders استفاده می‌شن.
    // v13 -> v14: ستون‌های denormalize‌شده‌ی firstImageId/displayRegularPrice/displaySalePrice/
    // displayManageStock/displayStockQuantity روی products - برای این‌که لیست محصولات دیگه
    // نیازی به parse کردن variationsJson/imagesJson برای هر ردیف با هر نوشتن تکی نداشته باشه.
    // v14 -> v15: جدول pending_operations - صف نوشتن‌های آفلاین (وضعیت سفارش/meta سفارش/قیمت
    // محصول ساده) که با قطعی اینترنت به‌جای شکست کامل، صف و بعداً خودکار retry می‌شن.
    // v15 -> v16: ستون denormalize‌شده‌ی orders.itemCount - همون فیکس re-parse که برای
    // products انجام شد، حالا برای orders (itemsJson/metaDataJson دیگه برای لیست parse نمی‌شن).
    // v16 -> v17: جدول packaging_state - وضعیت چک‌لیست بسته‌بندی هر سفارش (کاملاً محلی، هیچ‌وقت
    // به ووکامرس فرستاده نمی‌شه).
    // v17 -> v18: جدول customer_crm - مرحله‌ی پیگیری/برچسب/یادداشت هر مشتری (کاملاً محلی).
    // v18 -> v19: جدول saved_banners - تاریخچه‌ی بنرهای اطلاعیه‌ی بالای سایت (قابل استفاده‌ی
    // مجدد/حذف)، کاملاً محلی.
    version = 19,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun dao(): AppDao

    companion object {
        @Volatile private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase = instance ?: synchronized(this) {
            instance ?: Room.databaseBuilder(
                context.applicationContext,
                AppDatabase::class.java,
                "jluxe_admin.db"
            )
                .fallbackToDestructiveMigration()
                // هیچ Migration واقعی‌ای نوشته نشده (۱۹ نسخه، همه با fallbackToDestructiveMigration
                // یعنی بالا رفتن ورژن دیتابیس کل DB رو پاک می‌کنه - از جمله pending_operations
                // (صف نوشتن‌های آفلاین، دقیقاً همون چیزی که قراره تضمین کنه هیچ نوشتنی گم نشه).
                // اگه کاربر موقع آپدیت اپ به نسخه‌ای با ورژن DB بالاتر، صف خالی‌نشده داشته باشه،
                // همون صف بی‌صدا از بین می‌ره. این callback جلوی پاک‌شدن رو نمی‌گیره (چون نوشتن
                // Migration واقعی برای ۱۹ نسخه‌ی گذشته بدون schema صادرشده ریسک بیشتری داره)، ولی
                // حداقل قبل از پاک شدن توی Logcat هشدار واضح می‌ده تا این اتفاق دیگه کاملاً نامرئی
                // نباشه. از این نسخه به بعد، هر تغییر schema باید با یک Migration واقعی بیاد، نه
                // فقط افزایش version.
                .addCallback(object : RoomDatabase.Callback() {
                    override fun onDestructiveMigration(db: SupportSQLiteDatabase) {
                        runCatching {
                            db.query("SELECT COUNT(*) FROM pending_operations").use { cursor ->
                                if (cursor.moveToFirst()) {
                                    val pendingCount = cursor.getInt(0)
                                    if (pendingCount > 0) {
                                        Log.e(
                                            "AppDatabase",
                                            "[onDestructiveMigration] DATA LOSS: $pendingCount pending offline operation(s) " +
                                                "are about to be wiped by a destructive DB migration."
                                        )
                                    }
                                }
                            }
                        }
                    }
                })
                .build().also { instance = it }
        }
    }
}
