package ir.jluxe.admin.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.MapInfo
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Transaction
import kotlinx.coroutines.flow.Flow

@Dao
interface AppDao {
    @Query("SELECT * FROM products ORDER BY name")
    fun observeProducts(): Flow<List<ProductEntity>>

    /** برای گرفتن جزئیات کامل یک محصول مشخص (variations/images/defaultAttributes) - فقط وقتی
     * لازمه (باز شدن محصول برای ویرایش، یا نمایش جزئیات تنوعِ یک آیتم سفارش)، نه برای کل لیست. */
    @Query("SELECT * FROM products WHERE id = :id")
    suspend fun product(id: Long): ProductEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProducts(products: List<ProductEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveProduct(product: ProductEntity)

    @Query("SELECT * FROM orders ORDER BY dateCreated DESC")
    fun observeOrders(): Flow<List<OrderEntity>>

    @Query("SELECT * FROM orders WHERE id = :id")
    suspend fun order(id: Long): OrderEntity?

    @Query("SELECT MAX(id) FROM orders")
    suspend fun newestOrderId(): Long?

    /** برای تشخیص «سفارشی که تازه وارد وضعیت قطعی شده» (نه فقط سفارش تازه‌ساخته‌شده با هر
     * وضعیتی) - وضعیت قبلیِ هر سفارش (قبل از رفرش جدید) با وضعیت جدید مقایسه می‌شه. */
    @MapInfo(keyColumn = "id", valueColumn = "status")
    @Query("SELECT id, status FROM orders")
    suspend fun orderStatuses(): Map<Long, String>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveOrders(orders: List<OrderEntity>)

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveOrder(order: OrderEntity)

    @Query("SELECT * FROM store_settings WHERE id = 1")
    fun observeStoreSettings(): Flow<StoreSettingsEntity?>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveStoreSettings(settings: StoreSettingsEntity)

    @Query("SELECT * FROM categories ORDER BY name")
    fun observeCategories(): Flow<List<CategoryEntity>>

    @Query("DELETE FROM categories")
    suspend fun clearCategories()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveCategories(categories: List<CategoryEntity>)

    /** پاک‌کردن+ذخیره‌ی دسته‌بندی‌ها توی یک تراکنش، تا اگه دسته‌بندی‌ای سمت ووکامرس حذف شده باشه
     * اینجا هم واقعاً حذف بشه (نه فقط insert-or-replace که فقط رکوردهای موجود رو آپدیت می‌کنه)،
     * بدون این‌که یک لحظه‌ی میانی جدول خالی به Flow observer برسه. */
    @Transaction
    suspend fun replaceCategories(categories: List<CategoryEntity>) {
        clearCategories()
        saveCategories(categories)
    }

    @Query("SELECT * FROM brands ORDER BY name")
    fun observeBrands(): Flow<List<BrandEntity>>

    @Query("DELETE FROM brands")
    suspend fun clearBrands()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveBrands(brands: List<BrandEntity>)

    @Transaction
    suspend fun replaceBrands(brands: List<BrandEntity>) {
        clearBrands()
        saveBrands(brands)
    }

    @Query("DELETE FROM products WHERE id = :id")
    suspend fun deleteProduct(id: Long)

    @Query("DELETE FROM products WHERE id IN (:ids)")
    suspend fun deleteProducts(ids: List<Long>)

    @Query("SELECT id FROM products")
    suspend fun allProductIds(): List<Long>

    @Query("SELECT * FROM sync_state WHERE id = 1")
    suspend fun syncState(): SyncStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveSyncState(state: SyncStateEntity)

    @Query("SELECT * FROM attributes ORDER BY name")
    fun observeAttributes(): Flow<List<AttributeEntity>>

    @Query("DELETE FROM attributes")
    suspend fun clearAttributes()

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveAttributes(attributes: List<AttributeEntity>)

    @Transaction
    suspend fun replaceAttributes(attributes: List<AttributeEntity>) {
        clearAttributes()
        saveAttributes(attributes)
    }

    @Query("SELECT * FROM image_thumbnails")
    fun observeThumbnails(): Flow<List<ImageThumbnailEntity>>

    @Query("SELECT imageId FROM image_thumbnails")
    suspend fun thumbnailImageIds(): List<Long>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveThumbnails(thumbnails: List<ImageThumbnailEntity>)

    @Query("SELECT * FROM pending_operations ORDER BY createdAt")
    fun observePendingOperations(): Flow<List<PendingOperationEntity>>

    @Query("SELECT * FROM pending_operations ORDER BY createdAt")
    suspend fun pendingOperations(): List<PendingOperationEntity>

    @Insert
    suspend fun insertPendingOperation(operation: PendingOperationEntity): Long

    @Query("DELETE FROM pending_operations WHERE id = :id")
    suspend fun deletePendingOperation(id: Long)

    @Query("SELECT * FROM packaging_state WHERE orderId = :orderId")
    suspend fun packagingState(orderId: Long): PackagingStateEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun savePackagingState(state: PackagingStateEntity)

    @Query("SELECT * FROM customer_crm")
    fun observeCustomerCrm(): Flow<List<CustomerCrmEntity>>

    @Query("SELECT * FROM customer_crm WHERE phone = :phone")
    suspend fun customerCrm(phone: String): CustomerCrmEntity?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun saveCustomerCrm(entity: CustomerCrmEntity)

    @Query("SELECT * FROM saved_banners ORDER BY createdAt DESC")
    fun observeSavedBanners(): Flow<List<SavedBannerEntity>>

    @Insert
    suspend fun insertSavedBanner(entity: SavedBannerEntity)

    @Query("DELETE FROM saved_banners WHERE id = :id")
    suspend fun deleteSavedBanner(id: Long)
}
