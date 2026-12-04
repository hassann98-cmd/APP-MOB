package ir.jluxe.admin.ui

import androidx.compose.runtime.Immutable
import ir.jluxe.admin.domain.OrderSummary
import ir.jluxe.admin.domain.ProductAttributeOption
import ir.jluxe.admin.domain.ProductBrandOption
import ir.jluxe.admin.domain.ProductCategoryOption
import ir.jluxe.admin.domain.ProductSummary
import ir.jluxe.admin.domain.SalesReport

// @Immutable عمداً (نگاه کن به کامنت مشابه روی ProductSummary) - بدونش، هر composable که
// uiState می‌گیره (تقریباً همه‌ی صفحات) با هر emission تازه‌ی MainViewModel.uiState کامل
// recompose می‌شد، حتی وقتی فقط یه فیلد بی‌ربط (مثلاً isBusy) عوض شده بود.
@Immutable
data class AdminUiState(
    val products: List<ProductSummary> = emptyList(),
    val orders: List<OrderSummary> = emptyList(),
    val attributes: List<ProductAttributeOption> = emptyList(),
    val categories: List<ProductCategoryOption> = emptyList(),
    val brands: List<ProductBrandOption> = emptyList(),
    val salesReport: SalesReport = SalesReport(),
    val isStoreClosed: Boolean = false,
    val storeNotice: String = "",
    val isBusy: Boolean = false,
    val message: String? = null,
    val isError: Boolean = false,
    /** true یعنی آخرین تلاش سینک (نه هر عملیات دیگه‌ای) شکست خورد - برای تفکیک «واقعاً هیچ
     * محصولی/سفارشی نیست» از «سینک شکست خورد». نگاه کن به MainViewModel._lastSyncFailed. */
    val lastSyncFailed: Boolean = false
)
