@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package ir.jluxe.admin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.jluxe.admin.ui.AdminUiState
import ir.jluxe.admin.ui.MainViewModel
import ir.jluxe.admin.ui.UiFormatters
import ir.jluxe.admin.ui.components.*
import ir.jluxe.admin.ui.theme.JLuxeColors

/**
 * ⚠️ فایل قبلی روی دیسک عیناً کپی PrettyComponents.kt بود (همون علت اصلی
 * خطاهای Conflicting overloads/Redeclaration). این نسخه از صفر و بر اساس
 * AdminUiState فعلی نوشته شده. اگر ساختار SalesReport (که از UiFormatters.salesReport
 * میاد) با چیزی که اینجا استفاده شده فرق داره، فقط همون قسمت رو تطبیق بده.
 */
@Composable
fun DashboardScreen(
    uiState: AdminUiState,
    viewModel: MainViewModel,
    onOpenOrder: (Long) -> Unit
) {
    // قبلاً همیشه ۵ سفارش آخر (فارغ از تاریخ) نشون داده می‌شد؛ الان فقط سفارش‌های همین امروز.
    val recentOrders = remember(uiState.orders) {
        uiState.orders
            .filter { UiFormatters.isToday(it.dateCreated) }
            .sortedByDescending { UiFormatters.parseWooDate(it.dateCreated) }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(JLuxeColors.Background)
    ) {
        TopAppBar(
            title = {
                Text(
                    text = "داشبورد",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
            },
            actions = {
                IconButton(onClick = { viewModel.refreshAll() }) {
                    Icon(
                        imageVector = Icons.Default.Refresh,
                        contentDescription = "بارگذاری مجدد",
                        tint = JLuxeColors.Primary
                    )
                }
            },
            colors = TopAppBarDefaults.topAppBarColors(
                containerColor = MaterialTheme.colorScheme.surface
            )
        )

        if (uiState.isBusy && uiState.products.isEmpty() && uiState.orders.isEmpty()) {
            Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                LoadingIndicator()
            }
            return
        }

        // قبلاً تنها راه بروزرسانی داشبورد، آیکون بالای صفحه بود - کشیدن لیست به پایین هم حالا
        // یک رفرش کامل رو trigger می‌کنه، مثل بقیه‌ی صفحات لیستی اپ.
        val isRefreshing by viewModel.isRefreshingDashboard.collectAsState()
        PullToRefreshBox(
            isRefreshing = isRefreshing,
            onRefresh = { viewModel.refreshAll() },
            modifier = Modifier.fillMaxSize()
        ) {
        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            if (uiState.isStoreClosed) {
                item {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = JLuxeColors.DangerContainer,
                        shape = MaterialTheme.shapes.medium
                    ) {
                        Row(
                            modifier = Modifier.padding(16.dp),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = Icons.Default.Storefront,
                                contentDescription = null,
                                tint = JLuxeColors.Danger
                            )
                            Column {
                                Text(
                                    text = "فروشگاه در حال حاضر بسته است",
                                    style = MaterialTheme.typography.bodyLarge,
                                    fontWeight = FontWeight.Bold,
                                    color = JLuxeColors.Danger
                                )
                                if (uiState.storeNotice.isNotBlank()) {
                                    Text(
                                        text = uiState.storeNotice,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = JLuxeColors.TextSecondary
                                    )
                                }
                            }
                        }
                    }
                }
            }

            item {
                SectionHeader(title = "آمار کلی", icon = Icons.Default.Insights)
            }

            item {
                // IntrinsicSize.Min بهش یه ارتفاع محدود (بر اساس بلندترین بچه) می‌ده تا
                // fillMaxHeight() روی StatCardها بتونه بدون کرش «ارتفاع نامحدود» کار کنه
                // و هر دو کارت این ردیف هم‌قد بشن.
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatCard(
                        title = "فروش امروز",
                        value = UiFormatters.formatPriceShort(uiState.salesReport.todayTotal.toDouble()),
                        icon = Icons.Default.AttachMoney,
                        iconBackgroundColor = JLuxeColors.Success,
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        title = "سفارشات امروز",
                        value = UiFormatters.formatNumber(uiState.salesReport.todayOrders.toLong()),
                        icon = Icons.Default.ShoppingCart,
                        iconBackgroundColor = JLuxeColors.Info,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                Row(
                    modifier = Modifier.fillMaxWidth().height(IntrinsicSize.Min),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    StatCard(
                        title = "فروش این ماه",
                        value = UiFormatters.formatPriceShort(uiState.salesReport.monthTotal.toDouble()),
                        icon = Icons.Default.Schedule,
                        iconBackgroundColor = JLuxeColors.Warning,
                        modifier = Modifier.weight(1f)
                    )
                    StatCard(
                        title = "تعداد محصولات",
                        value = UiFormatters.formatNumber(uiState.products.size.toLong()),
                        icon = Icons.Default.Inventory,
                        iconBackgroundColor = JLuxeColors.Primary,
                        modifier = Modifier.weight(1f)
                    )
                }
            }

            item {
                SectionHeader(title = "سفارشات امروز", icon = Icons.Default.Receipt)
            }

            if (recentOrders.isEmpty()) {
                item {
                    EmptyState(
                        icon = Icons.Default.ShoppingCart,
                        title = "امروز سفارشی ثبت نشده است",
                        description = "سفارشات امروز مشتریان اینجا نمایش داده می‌شوند"
                    )
                }
            } else {
                items(items = recentOrders, key = { it.id }) { order ->
                    val statusColor = when (order.status.lowercase()) {
                        "completed" -> JLuxeColors.Success
                        "processing" -> JLuxeColors.Info
                        "shetab-approval", "pending", "on-hold" -> JLuxeColors.Warning
                        "bslm-wait-vendor" -> JLuxeColors.Premium
                        "cancelled", "failed" -> JLuxeColors.Danger
                        else -> JLuxeColors.Gray500
                    }
                    OrderCard(
                        orderNumber = "#${order.number}",
                        customerName = order.customerName,
                        totalPrice = UiFormatters.formatPrice(order.total.toDoubleOrNull() ?: 0.0),
                        status = UiFormatters.formatOrderStatus(order.status),
                        statusColor = statusColor,
                        date = UiFormatters.formatDateTime(UiFormatters.parseWooDate(order.dateCreated)),
                        itemCount = order.itemCount,
                        modifier = Modifier.animateItem(),
                        onClick = { onOpenOrder(order.id) }
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
        }
    }
}
