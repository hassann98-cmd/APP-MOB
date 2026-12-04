package ir.jluxe.admin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.platform.LocalContext
import ir.jluxe.admin.printing.printOrderLabels
import ir.jluxe.admin.ui.AdminUiState
import ir.jluxe.admin.ui.MainViewModel
import ir.jluxe.admin.ui.UiFormatters
import ir.jluxe.admin.ui.components.*
import ir.jluxe.admin.ui.theme.JLuxeColors

// وضعیت‌های شناخته‌شده‌ی سفارش که این فروشگاه واقعاً استفاده می‌کنه (مطابق UiFormatters.formatOrderStatus).
private val KNOWN_ORDER_STATUSES = listOf("shetab-approval", "processing", "completed", "bslm-wait-vendor", "cancelled")

// قدم بعدیِ منطقیِ هر وضعیت - برای دکمه‌ی تغییر وضعیت با یک لمس مستقیم از داخل لیست سفارشات
// (قبلاً فقط از داخل جزئیات سفارش با یک منوی کشویی ممکن بود). وضعیت‌هایی که اینجا نیستن
// (مثل completed یا cancelled) قدم بعدی ندارن، پس دکمه‌ای نشون داده نمی‌شه.
private val ORDER_STATUS_QUICK_NEXT = mapOf(
    "shetab-approval" to ("processing" to "شروع پردازش سفارش"),
    "processing" to ("completed" to "علامت‌گذاری به‌عنوان تکمیل‌شده"),
    "bslm-wait-vendor" to ("processing" to "شروع پردازش سفارش")
)

private fun orderStatusIcon(status: String): ImageVector = when (status.lowercase()) {
    "shetab-approval" -> Icons.AutoMirrored.Filled.ReceiptLong
    "processing" -> Icons.Default.Sync
    "completed" -> Icons.Default.CheckCircle
    "bslm-wait-vendor" -> Icons.Default.Storefront
    "cancelled" -> Icons.Default.Cancel
    "pending" -> Icons.Default.Schedule
    "on-hold" -> Icons.Default.PauseCircle
    "refunded" -> Icons.AutoMirrored.Filled.Undo
    "failed" -> Icons.Default.ErrorOutline
    else -> Icons.AutoMirrored.Filled.HelpOutline
}

private fun orderStatusColor(status: String): Color = when (status.lowercase()) {
    "shetab-approval" -> JLuxeColors.Warning
    "processing" -> JLuxeColors.Info
    "completed" -> JLuxeColors.Success
    "bslm-wait-vendor" -> JLuxeColors.Premium
    "cancelled", "failed" -> JLuxeColors.Danger
    "pending" -> JLuxeColors.Warning
    else -> JLuxeColors.Gray500
}

private fun orderStatusContainerColor(status: String): Color = when (status.lowercase()) {
    "shetab-approval" -> JLuxeColors.WarningContainer
    "processing" -> JLuxeColors.InfoContainer
    "completed" -> JLuxeColors.SuccessContainer
    "bslm-wait-vendor" -> JLuxeColors.PrimaryContainer
    "cancelled", "failed" -> JLuxeColors.DangerContainer
    "pending" -> JLuxeColors.WarningContainer
    else -> JLuxeColors.Gray100
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrdersScreen(
    uiState: AdminUiState,
    viewModel: MainViewModel,
    onOpenOrder: (Long) -> Unit
) {
    var selectedStatus by remember { mutableStateOf<String?>(null) }
    var searchQuery by remember { mutableStateOf("") }
    var showFilterSheet by remember { mutableStateOf(false) }
    // حالت انتخاب چندتایی - برای چاپ گروهی برچسب پستی چند سفارش با هم. با لمس‌طولانی روی
    // یک کارت فعال می‌شه و همون کارت رو هم انتخاب می‌کنه.
    var selectionMode by remember { mutableStateOf(false) }
    var selectedOrderIds by remember { mutableStateOf(setOf<Long>()) }
    val context = LocalContext.current
    val pendingOperationTargetIds by viewModel.pendingOperationTargetIds.collectAsState()

    val filteredOrders = remember(uiState.orders, selectedStatus, searchQuery) {
        uiState.orders.filter { order ->
            (selectedStatus == null || order.status == selectedStatus) &&
                (searchQuery.isBlank() ||
                    order.id.toString().contains(searchQuery, ignoreCase = true) ||
                    order.number.contains(searchQuery, ignoreCase = true) ||
                    order.customerName.contains(searchQuery, ignoreCase = true))
        }
    }

    val statusCounts = remember(uiState.orders) {
        KNOWN_ORDER_STATUSES.associateWith { status ->
            uiState.orders.count { it.status == status }
        }
    }

    fun exitSelectionMode() {
        selectionMode = false
        selectedOrderIds = emptySet()
    }

    fun toggleSelection(orderId: Long) {
        selectedOrderIds = if (orderId in selectedOrderIds) selectedOrderIds - orderId else selectedOrderIds + orderId
        if (selectedOrderIds.isEmpty()) selectionMode = false
    }

    Scaffold(
        topBar = {
            if (selectionMode) {
                TopAppBar(
                    title = {
                        Column {
                            Text("${selectedOrderIds.size} سفارش انتخاب شد", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                            Text(
                                "هر برگه‌ی A5 دو برچسب می‌گیره",
                                style = MaterialTheme.typography.bodySmall,
                                color = JLuxeColors.TextSecondary
                            )
                        }
                    },
                    navigationIcon = {
                        IconButton(onClick = { exitSelectionMode() }) {
                            Icon(Icons.Default.Close, contentDescription = "لغو انتخاب")
                        }
                    },
                    actions = {
                        var showBulkStatusMenu by remember { mutableStateOf(false) }
                        Box {
                            IconButton(
                                onClick = { showBulkStatusMenu = true },
                                enabled = selectedOrderIds.isNotEmpty()
                            ) {
                                Icon(Icons.Default.Flag, contentDescription = "تغییر وضعیت سفارش‌های انتخاب‌شده", tint = JLuxeColors.Primary)
                            }
                            DropdownMenu(expanded = showBulkStatusMenu, onDismissRequest = { showBulkStatusMenu = false }) {
                                ORDER_STATUS_OPTIONS.forEach { status ->
                                    DropdownMenuItem(
                                        text = { Text(UiFormatters.formatOrderStatus(status)) },
                                        onClick = {
                                            showBulkStatusMenu = false
                                            viewModel.bulkUpdateOrderStatus(selectedOrderIds.toList(), status)
                                            exitSelectionMode()
                                        }
                                    )
                                }
                            }
                        }
                        IconButton(
                            onClick = {
                                // از uiState.orders (لیست کامل)، نه filteredOrders - وگرنه اگه کاربر
                                // بعد از انتخاب چند سفارش، جستجو/فیلتر رو عوض کنه، سفارش‌های انتخاب‌شده‌ای
                                // که دیگه با فیلتر جدید مطابقت ندارن بی‌صدا از چاپ حذف می‌شن، در حالی که
                                // نوار بالا هنوز همون تعداد اولیه رو «انتخاب‌شده» نشون می‌ده. تغییر وضعیت
                                // گروهی بالا هم همین‌جوری از selectedOrderIds مستقیم استفاده می‌کنه.
                                val selectedOrders = uiState.orders.filter { it.id in selectedOrderIds }
                                printOrderLabels(context, selectedOrders)
                                exitSelectionMode()
                            },
                            enabled = selectedOrderIds.isNotEmpty()
                        ) {
                            Icon(Icons.Default.Print, contentDescription = "چاپ برچسب سفارش‌های انتخاب‌شده", tint = JLuxeColors.Primary)
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
                )
            } else {
                TopAppBar(
                    title = {
                        Column {
                            Text(
                                text = "سفارشات",
                                style = MaterialTheme.typography.titleLarge,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                text = "${filteredOrders.size} سفارش",
                                style = MaterialTheme.typography.bodySmall,
                                color = JLuxeColors.TextSecondary
                            )
                        }
                    },
                    actions = {
                        IconButton(onClick = { showFilterSheet = true }) {
                            Icon(
                                imageVector = Icons.Default.FilterList,
                                contentDescription = "فیلتر",
                                tint = if (selectedStatus != null) JLuxeColors.Primary else JLuxeColors.Gray500
                            )
                        }
                        IconButton(onClick = { viewModel.refreshOrders() }, enabled = !uiState.isBusy) {
                            if (uiState.isBusy) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = JLuxeColors.Primary)
                            } else {
                                Icon(
                                    imageVector = Icons.Default.Refresh,
                                    contentDescription = "بارگذاری مجدد",
                                    tint = JLuxeColors.Primary
                                )
                            }
                        }
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface
                    )
                )
            }
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(JLuxeColors.Background)
                .padding(paddingValues)
        ) {
            JLuxeSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "جستجو در سفارشات (نام، شماره سفارش)",
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
            )

            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedStatus == null,
                        onClick = { selectedStatus = null },
                        label = { Text("همه (${uiState.orders.size})") },
                        leadingIcon = {
                            Icon(
                                imageVector = Icons.Default.AllInclusive,
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = JLuxeColors.PrimaryContainer,
                            selectedLabelColor = JLuxeColors.Primary
                        )
                    )
                }

                items(KNOWN_ORDER_STATUSES) { status ->
                    FilterChip(
                        selected = selectedStatus == status,
                        onClick = { selectedStatus = if (selectedStatus == status) null else status },
                        label = { Text("${UiFormatters.formatOrderStatus(status)} (${statusCounts[status] ?: 0})") },
                        leadingIcon = {
                            Icon(
                                imageVector = orderStatusIcon(status),
                                contentDescription = null,
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = orderStatusContainerColor(status),
                            selectedLabelColor = orderStatusColor(status)
                        )
                    )
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // قبلاً تنها راه بروزرسانی سفارشات، آیکون کوچیک بالای صفحه بود - کشیدن لیست به
            // پایین (کشو-برای-تازه‌سازی) الگوی استانداردیه که کاربر از هر اپ لیستی دیگه انتظارش
            // رو داره؛ آیکون بالا هم برای وقتی که کاربر انگشتش پایین لیست نیست دست‌نخورده می‌مونه.
            val isRefreshing by viewModel.isRefreshingOrders.collectAsState()
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { viewModel.refreshOrders() },
                modifier = Modifier.fillMaxSize()
            ) {
                when {
                    uiState.isBusy && uiState.orders.isEmpty() -> {
                        Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            LoadingIndicator()
                        }
                    }

                    // مثل ProductsScreen - تفکیک «سینک شکست خورد» از «واقعاً هیچ سفارشی نیست».
                    uiState.lastSyncFailed && uiState.orders.isEmpty() -> {
                        EmptyState(
                            icon = Icons.Default.SyncProblem,
                            title = "بارگذاری سفارشات ناموفق بود",
                            description = "اتصال اینترنت یا وضعیت سرور رو بررسی کن",
                            actionText = "تلاش دوباره",
                            onAction = { viewModel.refreshOrders() }
                        )
                    }

                    filteredOrders.isEmpty() -> {
                        EmptyState(
                            icon = Icons.Default.ShoppingCart,
                            title = if (searchQuery.isNotBlank())
                                "سفارشی یافت نشد"
                            else if (selectedStatus != null)
                                "سفارشی با این وضعیت وجود ندارد"
                            else
                                "هنوز سفارشی ثبت نشده است",
                            description = if (searchQuery.isNotBlank())
                                "عبارت جستجو را تغییر دهید"
                            else
                                "سفارشات مشتریان اینجا نمایش داده می‌شوند"
                        )
                    }

                    else -> {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            items(items = filteredOrders, key = { it.id }) { order ->
                                OrderCard(
                                    orderNumber = "#${order.number}",
                                    customerName = order.customerName,
                                    totalPrice = UiFormatters.formatPrice(order.total.toDoubleOrNull() ?: 0.0),
                                    status = UiFormatters.formatOrderStatus(order.status),
                                    statusColor = orderStatusColor(order.status),
                                    // قبلاً تاریخ نسبی («امروز»/«دیروز») نشون داده می‌شد که با اختلاف
                                    // ساعت کامل (نه مرز روز تقویمی) حساب می‌شد و می‌تونست برای سفارشی
                                    // که واقعاً ۲ روز پیش ثبت شده، اشتباهاً «امروز/دیروز» نشون بده.
                                    // حالا تاریخ و ساعت شمسی دقیق ثبت سفارش نمایش داده می‌شه.
                                    date = UiFormatters.formatDateTime(UiFormatters.parseWooDate(order.dateCreated)),
                                    itemCount = order.itemCount,
                                    modifier = Modifier.animateItem(),
                                    selectionMode = selectionMode,
                                    isSelected = order.id in selectedOrderIds,
                                    onLongClick = {
                                        if (!selectionMode) selectionMode = true
                                        toggleSelection(order.id)
                                    },
                                    onClick = {
                                        if (selectionMode) toggleSelection(order.id) else onOpenOrder(order.id)
                                    },
                                    quickActionLabel = ORDER_STATUS_QUICK_NEXT[order.status]?.second,
                                    onQuickAction = ORDER_STATUS_QUICK_NEXT[order.status]?.let { (nextStatus, _) ->
                                        { viewModel.updateOrderStatus(order.id, nextStatus) }
                                    },
                                    isPendingSync = order.id in pendingOperationTargetIds
                                )
                            }
                            item { Spacer(modifier = Modifier.height(16.dp)) }
                        }
                    }
                }
            }
        }
    }

    if (showFilterSheet) {
        // قبلاً این ردیف‌ها فقط نمایشی بودن (بدون onClick) و دکمه‌ی «اعمال فیلتر» فقط شیت رو
        // می‌بست بدون این‌که چیزی انتخاب بشه - در نتیجه «فیلترهای پیشرفته» عملاً کاری نمی‌کرد.
        // حالا با یک انتخاب موقت (pendingStatus) هر ردیف قابل لمسه و با «اعمال فیلتر» واقعاً
        // اعمال می‌شه؛ با «پاک کردن» هم فیلتر و هم انتخاب موقت خالی می‌شه.
        var pendingStatus by remember(showFilterSheet) { mutableStateOf(selectedStatus) }
        ModalBottomSheet(
            onDismissRequest = { showFilterSheet = false },
            containerColor = MaterialTheme.colorScheme.surface
        ) {
            Column(
                modifier = Modifier.fillMaxWidth().padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text(
                    text = "فیلترهای پیشرفته",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    text = "بر اساس وضعیت",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Medium
                )

                KNOWN_ORDER_STATUSES.forEach { status ->
                    val isSelected = pendingStatus == status
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(MaterialTheme.shapes.small)
                            .background(if (isSelected) orderStatusContainerColor(status) else Color.Transparent)
                            .clickable { pendingStatus = if (isSelected) null else status }
                            .padding(horizontal = 8.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                imageVector = orderStatusIcon(status),
                                contentDescription = null,
                                tint = orderStatusColor(status)
                            )
                            Text(text = UiFormatters.formatOrderStatus(status), style = MaterialTheme.typography.bodyLarge)
                        }
                        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text(
                                text = "${statusCounts[status] ?: 0} سفارش",
                                style = MaterialTheme.typography.bodyMedium,
                                color = JLuxeColors.TextSecondary
                            )
                            if (isSelected) {
                                Icon(Icons.Default.Check, contentDescription = null, tint = orderStatusColor(status))
                            }
                        }
                    }
                }

                HorizontalDivider()

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = {
                            selectedStatus = null
                            showFilterSheet = false
                        },
                        modifier = Modifier.weight(1f)
                    ) { Text("پاک کردن") }

                    JLuxeButton(
                        text = "اعمال فیلتر",
                        onClick = {
                            selectedStatus = pendingStatus
                            showFilterSheet = false
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }
}
