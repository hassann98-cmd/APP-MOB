@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ir.jluxe.admin.ui.screens

import android.Manifest
import android.content.Intent
import android.net.Uri
import android.util.Log
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import kotlinx.coroutines.launch
import ir.jluxe.admin.BuildConfig
import ir.jluxe.admin.data.api.WooDefaultAttribute
import ir.jluxe.admin.data.repository.ProductImageRef
import ir.jluxe.admin.domain.LOW_STOCK_THRESHOLD
import ir.jluxe.admin.domain.ProductAttributeOption
import ir.jluxe.admin.domain.ProductImageInfo
import ir.jluxe.admin.domain.ProductSummary
import ir.jluxe.admin.domain.ProductVariationSummary
import ir.jluxe.admin.ui.AdminUiState
import ir.jluxe.admin.ui.MainViewModel
import ir.jluxe.admin.ui.UiFormatters
import ir.jluxe.admin.ui.components.*
import ir.jluxe.admin.ui.createCaptureImageUri
import ir.jluxe.admin.ui.theme.JLuxeColors

private val KNOWN_PRODUCT_STATUSES = listOf("publish", "draft", "private", "pending")

private fun productStatusColor(status: String): Color = when (status.lowercase()) {
    "publish" -> JLuxeColors.Success
    "draft" -> JLuxeColors.Warning
    "private", "pending" -> JLuxeColors.Danger
    else -> JLuxeColors.Gray500
}

private fun productStatusContainerColor(status: String): Color = when (status.lowercase()) {
    "publish" -> JLuxeColors.SuccessContainer
    "draft" -> JLuxeColors.WarningContainer
    "private", "pending" -> JLuxeColors.DangerContainer
    else -> JLuxeColors.Gray100
}

private fun productStatusIcon(status: String): ImageVector = when (status.lowercase()) {
    "publish" -> Icons.Default.CheckCircle
    "draft" -> Icons.Default.Edit
    "private", "pending" -> Icons.Default.RemoveCircle
    else -> Icons.AutoMirrored.Filled.HelpOutline
}

// محصول Variable قیمت/موجودی رو روی خودِ محصول والد نداره (توی ووکامرس این فیلدها برای
// محصول متغیر همیشه خالی/صفر برمی‌گردن، چون هرکدوم مال تنوع‌هاشونه). این دو تابع قبلاً هر بار
// از روی variations خام حساب می‌کردن؛ الان displayManageStock/displayStockQuantity (محاسبه‌شده
// و ذخیره‌شده موقع نوشتن، در Mappers.kt) رو مستقیم می‌خونن - چون فیلتر/چینش/شمارش این فایل
// (پایین‌تر) روی *کل* لیست اجرا می‌شه، نه فقط کارت‌های قابل‌مشاهده.
private fun ProductSummary.effectiveManageStock(): Boolean = displayManageStock

private fun ProductSummary.effectiveStock(): Int = displayStockQuantity

private fun ProductSummary.isOutOfStock(): Boolean = effectiveManageStock() && effectiveStock() <= 0

private fun ProductSummary.isLowStock(): Boolean =
    effectiveManageStock() && effectiveStock() in 1..LOW_STOCK_THRESHOLD

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ProductsScreen(
    uiState: AdminUiState,
    viewModel: MainViewModel,
    onNavigateToAddProduct: () -> Unit
) {
    var searchQuery by remember { mutableStateOf("") }
    var selectedCategory by remember { mutableStateOf<String?>(null) }
    var selectedBrand by remember { mutableStateOf<String?>(null) }
    var selectedStatus by remember { mutableStateOf<String?>(null) }
    // فیلتر واقعی موجودی (نه فقط چینش پیش‌فرض) - null=همه، "in_stock"=فقط موجود، "out_of_stock"=فقط ناموجود.
    var selectedAvailability by remember { mutableStateOf<String?>(null) }
    var isGridView by remember { mutableStateOf(true) }
    var showFilterSheet by remember { mutableStateOf(false) }
    var showBulkPriceSheet by remember { mutableStateOf(false) }
    // قبلاً خودِ ProductSummary (یک snapshot لحظه‌ی باز شدن) نگه داشته می‌شد، نه فقط id - یعنی
    // بعد از ذخیره‌ی موفق مقدار پیش‌فرض (که Room/uiState.products رو به‌روز می‌کنه)، این کارت
    // باز همون نسخه‌ی قدیمی رو نشون می‌داد و یک ادیت بعدی روی داده‌ی کهنه انجام می‌شد (باگ:
    // «Old Default» توی لاگ همیشه مقدار قبل از باز شدن صفحه رو نشون می‌داد، نه آخرین مقدار
    // واقعاً ذخیره‌شده). با نگه‌داشتن فقط id و lookup زنده از uiState.products، هر ذخیره‌ی
    // موفق بلافاصله توی همین صفحه هم منعکس می‌شه.
    var openedProductId by remember { mutableStateOf<Long?>(null) }
    val context = LocalContext.current

    // قبلاً یک «مرتب‌سازی بر اساس» دستی هم اینجا بود که کاربر خواست کلاً حذف بشه. به‌جاش
    // یک چینش پیش‌فرض ثابت داریم: محصولات موجود (و جدیدتر) اول، ناموجودها ته لیست - چه
    // فیلتری فعال باشه چه نه (چون sortedWith بعد از filter اجرا می‌شه، همیشه روی همون
    // زیرمجموعه‌ی فیلترشده‌ی فعلی هم اعمال می‌شه).
    val filteredProducts = remember(uiState.products, searchQuery, selectedCategory, selectedBrand, selectedStatus, selectedAvailability) {
        uiState.products
            .filter { product ->
                (searchQuery.isBlank() ||
                    product.name.contains(searchQuery, ignoreCase = true) ||
                    product.sku.contains(searchQuery, ignoreCase = true) ||
                    product.category.contains(searchQuery, ignoreCase = true)) &&
                    (selectedCategory == null || product.category == selectedCategory) &&
                    (selectedBrand == null || product.brand == selectedBrand) &&
                    (selectedStatus == null || product.status == selectedStatus) &&
                    (selectedAvailability == null || when (selectedAvailability) {
                        "out_of_stock" -> product.isOutOfStock()
                        "low_stock" -> product.isLowStock()
                        else -> !product.isOutOfStock()
                    })
            }
            .sortedWith(compareBy<ProductSummary> { it.isOutOfStock() }.thenByDescending { it.createdAt })
    }

    val categories = remember(uiState.products) {
        uiState.products.map { it.category }.filter { it.isNotBlank() }.distinct().sorted()
    }

    val statusCounts = remember(uiState.products) {
        KNOWN_PRODUCT_STATUSES.associateWith { status -> uiState.products.count { it.status == status } }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(text = "محصولات", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            text = "${filteredProducts.size} از ${uiState.products.size} محصول",
                            style = MaterialTheme.typography.bodySmall,
                            color = JLuxeColors.TextSecondary
                        )
                    }
                },
                actions = {
                    IconButton(onClick = { isGridView = !isGridView }) {
                        Icon(
                            imageVector = if (isGridView) Icons.AutoMirrored.Filled.ViewList else Icons.Default.ViewModule,
                            contentDescription = if (isGridView) "نمایش لیستی" else "نمایش شبکه‌ای",
                            tint = JLuxeColors.Primary
                        )
                    }
                    IconButton(onClick = { showFilterSheet = true }) {
                        Icon(
                            imageVector = Icons.Default.FilterList,
                            contentDescription = "فیلتر",
                            tint = if (selectedCategory != null || selectedBrand != null || selectedStatus != null || selectedAvailability != null) JLuxeColors.Primary else JLuxeColors.Gray500
                        )
                    }
                    IconButton(onClick = { showBulkPriceSheet = true }) {
                        Icon(imageVector = Icons.Default.Percent, contentDescription = "تغییر قیمت گروهی", tint = JLuxeColors.Gray500)
                    }
                    IconButton(onClick = { viewModel.refreshProducts() }, enabled = !uiState.isBusy) {
                        if (uiState.isBusy) {
                            CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = JLuxeColors.Primary)
                        } else {
                            Icon(imageVector = Icons.Default.Refresh, contentDescription = "بارگذاری مجدد", tint = JLuxeColors.Primary)
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        },
        floatingActionButton = {
            ExtendedFloatingActionButton(
                onClick = onNavigateToAddProduct,
                icon = { Icon(imageVector = Icons.Default.Add, contentDescription = null) },
                text = { Text("افزودن")},
                containerColor = JLuxeColors.Primary,
                contentColor = Color.White
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier.fillMaxSize().background(JLuxeColors.Background).padding(paddingValues)
        ) {
            JLuxeSearchBar(
                query = searchQuery,
                onQueryChange = { searchQuery = it },
                placeholder = "جستجو در محصولات (نام، SKU، دسته‌بندی)",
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
                        label = { Text("همه (${uiState.products.size})") },
                        leadingIcon = { Icon(Icons.Default.AllInclusive, null, Modifier.size(18.dp)) }
                    )
                }
                items(KNOWN_PRODUCT_STATUSES) { status ->
                    FilterChip(
                        selected = selectedStatus == status,
                        onClick = { selectedStatus = if (selectedStatus == status) null else status },
                        label = { Text("${UiFormatters.formatProductStatus(status)} (${statusCounts[status] ?: 0})") },
                        leadingIcon = { Icon(productStatusIcon(status), null, Modifier.size(18.dp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = productStatusContainerColor(status),
                            selectedLabelColor = productStatusColor(status)
                        )
                    )
                }
            }

            // فیلتر جدید موجودی - قبلاً فقط چینش پیش‌فرض (خودکار، بدون امکان انتخاب) بود؛
            // این‌جا کاربر می‌تونه صریحاً فقط موجود یا فقط ناموجود رو ببینه.
            LazyRow(
                modifier = Modifier.fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = selectedAvailability == "in_stock",
                        onClick = { selectedAvailability = if (selectedAvailability == "in_stock") null else "in_stock" },
                        label = { Text("موجود (${uiState.products.count { !it.isOutOfStock() }})") },
                        leadingIcon = { Icon(Icons.Default.CheckCircle, null, Modifier.size(18.dp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = JLuxeColors.SecondaryContainer,
                            selectedLabelColor = JLuxeColors.Secondary
                        )
                    )
                }
                item {
                    FilterChip(
                        selected = selectedAvailability == "out_of_stock",
                        onClick = { selectedAvailability = if (selectedAvailability == "out_of_stock") null else "out_of_stock" },
                        label = { Text("ناموجود (${uiState.products.count { it.isOutOfStock() }})") },
                        leadingIcon = { Icon(Icons.Default.Cancel, null, Modifier.size(18.dp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = JLuxeColors.DangerContainer,
                            selectedLabelColor = JLuxeColors.Danger
                        )
                    )
                }
                item {
                    FilterChip(
                        selected = selectedAvailability == "low_stock",
                        onClick = { selectedAvailability = if (selectedAvailability == "low_stock") null else "low_stock" },
                        label = { Text("موجودی کم (${uiState.products.count { it.isLowStock() }})") },
                        leadingIcon = { Icon(Icons.Default.Warning, null, Modifier.size(18.dp)) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = JLuxeColors.WarningContainer,
                            selectedLabelColor = JLuxeColors.Warning
                        )
                    )
                }
            }

            if (selectedCategory != null || selectedBrand != null) {
                Column(modifier = Modifier.padding(horizontal = 16.dp, vertical = 4.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    selectedCategory?.let { category ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = JLuxeColors.PrimaryContainer,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("دسته‌بندی: $category", color = JLuxeColors.Primary, fontWeight = FontWeight.Medium)
                                IconButton(onClick = { selectedCategory = null }, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "حذف فیلتر دسته‌بندی", tint = JLuxeColors.Primary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                    selectedBrand?.let { brand ->
                        Surface(
                            modifier = Modifier.fillMaxWidth(),
                            color = JLuxeColors.PrimaryContainer,
                            shape = MaterialTheme.shapes.small
                        ) {
                            Row(
                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("برند: $brand", color = JLuxeColors.Primary, fontWeight = FontWeight.Medium)
                                IconButton(onClick = { selectedBrand = null }, modifier = Modifier.size(24.dp)) {
                                    Icon(Icons.Default.Close, contentDescription = "حذف فیلتر برند", tint = JLuxeColors.Primary, modifier = Modifier.size(18.dp))
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(8.dp))

            // قبلاً تنها راه بروزرسانی محصولات، آیکون بالای صفحه بود - کشیدن لیست/شبکه به پایین
            // هم حالا رفرش کامل رو trigger می‌کنه، مثل بقیه‌ی صفحات لیستی اپ.
            val isRefreshing by viewModel.isRefreshingProducts.collectAsState()
            PullToRefreshBox(
                isRefreshing = isRefreshing,
                onRefresh = { viewModel.refreshProducts() },
                modifier = Modifier.fillMaxSize()
            ) {
            when {
                uiState.isBusy && uiState.products.isEmpty() -> {
                    Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) { LoadingIndicator() }
                }
                // تفکیک «سینک شکست خورد» از «واقعاً هیچ محصولی نیست» - وگرنه کاربر با نصب اول
                // + بی‌اینترنتی، به‌جای پیام خطا و دکمه‌ی تلاش دوباره، پیام «محصول اول رو اضافه
                // کن» می‌دید که گمراه‌کننده‌ست.
                uiState.lastSyncFailed && uiState.products.isEmpty() -> {
                    EmptyState(
                        icon = Icons.Default.SyncProblem,
                        title = "بارگذاری محصولات ناموفق بود",
                        description = "اتصال اینترنت یا وضعیت سرور رو بررسی کن",
                        actionText = "تلاش دوباره",
                        onAction = { viewModel.refreshProducts() }
                    )
                }
                filteredProducts.isEmpty() -> {
                    EmptyState(
                        icon = Icons.Default.Inventory,
                        title = if (searchQuery.isNotBlank()) "محصولی یافت نشد" else "هنوز محصولی اضافه نشده است",
                        description = "محصول جدید اضافه کنید",
                        actionText = if (searchQuery.isBlank() && selectedCategory == null && selectedBrand == null && selectedStatus == null && selectedAvailability == null) "افزودن محصول اول" else null,
                        onAction = if (searchQuery.isBlank() && selectedCategory == null && selectedBrand == null && selectedStatus == null && selectedAvailability == null) onNavigateToAddProduct else null
                    )
                }
                isGridView -> {
                    LazyVerticalGrid(
                        // قبلاً همیشه ۲ ستون فرض می‌شد؛ روی صفحه‌های بزرگ‌تر (مثل Galaxy S23 Ultra)
                        // این باعث کارت‌های بیش از حد کشیده می‌شد. Adaptive خودش تعداد ستون‌ها
                        // رو بر اساس عرض واقعی صفحه حساب می‌کنه.
                        columns = GridCells.Adaptive(minSize = 160.dp),
                        contentPadding = PaddingValues(16.dp),
                        horizontalArrangement = Arrangement.spacedBy(12.dp),
                        verticalArrangement = Arrangement.spacedBy(12.dp)
                    ) {
                        items(items = filteredProducts, key = { it.id }) { product ->
                            ProductCardItem(
                                product = product,
                                viewModel = viewModel,
                                onOpen = { openedProductId = product.id },
                                // fillMaxHeight فقط اینجا (حالت گرید) اضافه می‌شه تا کارت‌های یک ردیف
                                // هم‌قد بشن؛ توی حالت لیستی (تک‌ستونه، پایین‌تر) نباید باشه چون اونجا
                                // ارتفاع LazyColumn نامحدوده و fillMaxHeight کرش می‌کنه.
                                modifier = Modifier.fillMaxHeight().animateItem()
                            )
                        }
                        item(span = { GridItemSpan(2) }) { Spacer(modifier = Modifier.height(80.dp)) }
                    }
                }
                else -> {
                    LazyColumn(contentPadding = PaddingValues(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        items(items = filteredProducts, key = { it.id }) { product ->
                            ProductCardItem(
                                product = product,
                                viewModel = viewModel,
                                onOpen = { openedProductId = product.id },
                                modifier = Modifier.animateItem()
                            )
                        }
                        item { Spacer(modifier = Modifier.height(80.dp)) }
                    }
                }
            }
            }
        }
    }

    if (showFilterSheet) {
        ModalBottomSheet(onDismissRequest = { showFilterSheet = false }) {
            // قبلاً این Column اصلاً اسکرول نداشت؛ با تعداد زیاد دسته‌بندی/برند، محتوا (حتی
            // دکمه‌ی «بستن») می‌تونست از ارتفاع صفحه بیرون بزنه و اصلاً قابل‌دسترس نباشه. الان
            // هم قابل‌اسکروله، هم دسته‌بندی/برند به‌صورت کرکره‌ای (باز/بسته‌شدنی) هستن تا معمولاً
            // اصلاً لازم نباشه اسکرول کنی - فقط بخشی که باز می‌کنی جا می‌گیره.
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Text("فیلترهای پیشرفته", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

                FilterAccordionSection(
                    title = "دسته‌بندی",
                    selectedLabel = selectedCategory,
                    initiallyExpanded = selectedCategory != null
                ) {
                    if (categories.isEmpty()) {
                        Text("دسته‌بندی‌ای وجود ندارد", color = JLuxeColors.TextSecondary)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            categories.forEach { category ->
                                FilterChip(
                                    selected = selectedCategory == category,
                                    onClick = { selectedCategory = if (selectedCategory == category) null else category },
                                    label = { Text(category) }
                                )
                            }
                        }
                    }
                }

                HorizontalDivider(color = JLuxeColors.Divider)

                FilterAccordionSection(
                    title = "برند",
                    selectedLabel = selectedBrand,
                    initiallyExpanded = selectedBrand != null
                ) {
                    if (uiState.brands.isEmpty()) {
                        Text("برندی وجود ندارد", color = JLuxeColors.TextSecondary)
                    } else {
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            uiState.brands.forEach { brand ->
                                FilterChip(
                                    selected = selectedBrand == brand.name,
                                    onClick = { selectedBrand = if (selectedBrand == brand.name) null else brand.name },
                                    label = { Text(brand.name) }
                                )
                            }
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                JLuxeButton(text = "بستن", onClick = { showFilterSheet = false }, fullWidth = true)
                Spacer(modifier = Modifier.height(16.dp))
            }
        }
    }

    if (showBulkPriceSheet) {
        BulkPriceChangeSheet(
            uiState = uiState,
            viewModel = viewModel,
            onDismiss = { showBulkPriceSheet = false }
        )
    }

    // uiState.products سبکه (variations/images/defaultAttributes خالی - نگاه کن به
    // Mappers.kt toDomainLight)، پس صفحه‌ی ویرایش که واقعاً به گالری/تنوع‌های کامل نیاز داره
    // باید صبر کنه تا جزئیات کامل جدا از Room خونده بشه (یک کوئری تک‌ردیفی سریع، نه شبکه).
    //
    // باگ قبلی (گزارش‌شده: «تو ویرایش محصول فقط عکس اولی لود می‌شه، گالری لود نمی‌شه»): قبلاً
    // produceState با initialValue=lightProduct شروع می‌شد و ProductEditAccordion بلافاصله
    // با همون نسخه‌ی سبک (images=[]) کامپوز می‌شد؛ چون imageEntries اونجا با
    // remember(product.id) کش می‌شه و id عوض نمی‌شه، وقتی چند لحظه بعد نسخه‌ی کامل
    // (images واقعی) می‌رسید، imageEntries هرگز از نو محاسبه نمی‌شد (remember همون مقدار
    // قدیمیِ کش‌شده رو نگه می‌داشت) - یعنی گالری برای همیشه خالی می‌موند. الان تا وقتی نسخه‌ی
    // کامل واقعاً نرسیده، اصلاً ProductEditAccordion کامپوز نمی‌شه (یک لودینگ کوتاه به‌جاش).
    uiState.products.firstOrNull { it.id == openedProductId }?.let { lightProduct ->
        val fullProduct by produceState<ProductSummary?>(initialValue = null, key1 = lightProduct.id) {
            value = viewModel.productDetail(lightProduct.id) ?: lightProduct
        }
        val loaded = fullProduct
        if (loaded != null) {
            ProductDetailSheet(
                product = loaded,
                attributes = uiState.attributes,
                viewModel = viewModel,
                onDismiss = { openedProductId = null }
            )
        }
    }
}

/**
 * یک بخش کرکره‌ای (باز/بسته‌شدنی) برای فیلترهای پیشرفته - به‌جای این‌که همه‌ی گزینه‌های
 * دسته‌بندی و برند هم‌زمان باز و روی هم انباشته بشن (و شیت رو بیش از حد بلند کنن)، هر بخش با
 * لمس عنوانش باز/بسته می‌شه. اگه از قبل روی این فیلتر چیزی انتخاب شده، پیش‌فرض باز می‌مونه.
 */
@Composable
private fun FilterAccordionSection(
    title: String,
    selectedLabel: String?,
    initiallyExpanded: Boolean,
    content: @Composable () -> Unit
) {
    var expanded by remember { mutableStateOf(initiallyExpanded) }
    Column(modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = !expanded }
                .padding(vertical = 8.dp),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Medium)
                if (selectedLabel != null) {
                    Text(selectedLabel, style = MaterialTheme.typography.bodySmall, color = JLuxeColors.Primary)
                }
            }
            Icon(
                imageVector = if (expanded) Icons.Default.ExpandLess else Icons.Default.ExpandMore,
                contentDescription = if (expanded) "بستن" else "باز کردن",
                tint = JLuxeColors.Gray500
            )
        }
        if (expanded) {
            Box(modifier = Modifier.padding(bottom = 8.dp)) { content() }
        }
    }
}

/**
 * تغییر قیمت گروهی: یک برند انتخاب می‌شه، قیمت اصلی (و قیمت ویژه‌ی فعال، به همون نسبت)
 * همه‌ی محصولات اون برند - هم ساده هم متغیر (همه‌ی Variationها) - با یک درصد مشترک تغییر
 * می‌کنه. مستقیم توی ووکامرس ثبت می‌شه، برای همین قبل از اجرا یک تأیید صریح می‌گیره.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun BulkPriceChangeSheet(
    uiState: AdminUiState,
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    var selectedBrandId by remember { mutableStateOf<Long?>(null) }
    var selectedBrandName by remember { mutableStateOf("") }
    var showBrandPicker by remember { mutableStateOf(false) }
    var percentText by remember { mutableStateOf("") }
    var showConfirm by remember { mutableStateOf(false) }
    val progress by viewModel.bulkPriceProgress.collectAsState()
    val isRunning = progress != null

    val estimatedCount = remember(selectedBrandName, uiState.products) {
        if (selectedBrandName.isBlank()) 0 else uiState.products.count { it.brand == selectedBrandName }
    }
    val percentValue = percentText.toDoubleOrNull()

    ModalBottomSheet(onDismissRequest = { if (!isRunning) onDismiss() }) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Text("تغییر قیمت گروهی", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(
                "قیمت اصلی (و قیمت ویژه‌ی فعال، به همون نسبت) همه‌ی محصولات یک برند رو یک‌جا با درصد دلخواه تغییر می‌ده - هم محصول ساده، هم همه‌ی تنوع‌های محصول متغیر.",
                style = MaterialTheme.typography.bodySmall,
                color = JLuxeColors.TextSecondary
            )

            OutlinedButton(
                onClick = { showBrandPicker = true },
                enabled = !isRunning,
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.AutoMirrored.Filled.BrandingWatermark, contentDescription = null)
                Spacer(modifier = Modifier.width(8.dp))
                Text(selectedBrandName.ifBlank { "انتخاب برند" }, modifier = Modifier.weight(1f), maxLines = 1, overflow = TextOverflow.Ellipsis)
                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
            }
            if (selectedBrandName.isNotBlank()) {
                Text("$estimatedCount محصول از این برند توی کش فعلی (تعداد واقعی موقع اجرا از ووکامرس گرفته می‌شه)", style = MaterialTheme.typography.labelSmall, color = JLuxeColors.TextSecondary)
            }

            SelectAllOutlinedTextField(
                value = percentText,
                onValueChange = { value -> percentText = value.filter { it.isDigit() || it == '-' || it == '.' } },
                label = { Text("درصد تغییر قیمت") },
                placeholder = { Text("مثلاً 10 برای افزایش ۱۰٪، یا 10- برای کاهش ۱۰٪") },
                trailingIcon = { Text("٪", modifier = Modifier.padding(end = 12.dp)) },
                enabled = !isRunning,
                singleLine = true,
                modifier = Modifier.fillMaxWidth()
            )

            if (isRunning) {
                val current = progress!!
                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    LinearProgressIndicator(
                        progress = { if (current.total > 0) current.processed / current.total.toFloat() else 0f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Text(
                        if (current.total > 0) "${current.processed} از ${current.total} به‌روزرسانی شد..." else "در حال آماده‌سازی لیست محصولات...",
                        style = MaterialTheme.typography.bodySmall,
                        color = JLuxeColors.TextSecondary
                    )
                }
            }

            JLuxeButton(
                text = "اعمال تغییر قیمت",
                onClick = { showConfirm = true },
                enabled = !isRunning && selectedBrandId != null && percentValue != null && percentValue != 0.0,
                loading = isRunning,
                fullWidth = true
            )
        }
    }

    if (showBrandPicker) {
        SearchableOptionSheet(
            title = "انتخاب برند",
            emptyHint = "برندی موجود نیست یا هنوز از ووکامرس خونده نشده.",
            options = uiState.brands.map { it.id to it.name },
            onDismiss = { showBrandPicker = false },
            onSelect = { id, name ->
                selectedBrandId = id
                selectedBrandName = name
                showBrandPicker = false
            }
        )
    }

    if (showConfirm) {
        AlertDialog(
            onDismissRequest = { showConfirm = false },
            title = { Text("مطمئنید؟") },
            text = {
                Text("قیمت همه‌ی محصولات برند «$selectedBrandName» با ${percentText}٪ تغییر می‌کنه و مستقیم توی ووکامرس ثبت می‌شه. این کار خودکار قابل بازگشت نیست.")
            },
            confirmButton = {
                TextButton(onClick = {
                    showConfirm = false
                    val id = selectedBrandId
                    val percent = percentValue
                    if (id != null && percent != null) {
                        viewModel.bulkAdjustBrandPrices(id, selectedBrandName, percent)
                    }
                }) { Text("بله، اعمال کن") }
            },
            dismissButton = {
                TextButton(onClick = { showConfirm = false }) { Text("انصراف") }
            }
        )
    }
}

@Composable
private fun ProductCardItem(
    product: ProductSummary,
    viewModel: MainViewModel,
    onOpen: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    // نسخه‌ی کوچیک‌شده‌ی عکس اصلی (اگه از سینک قبلی کش شده باشه) - برای اسکرول سریع‌تر لیست؛
    // اگه هنوز کش نشده (مثلاً محصول تازه یا سایت این endpoint رو نداره)، fallback به همون
    // عکس با سایز کامل که قبلاً استفاده می‌شد.
    val thumbnails by viewModel.thumbnails.collectAsState()
    val cardImageUrl = product.firstImageId?.let { thumbnails[it] } ?: product.imageUrl

    // قیمت/موجودیِ «مؤثر» (برای محصول متغیر: ارزان‌ترین تنوع/مجموع موجودی تنوع‌ها) دیگه اینجا
    // از روی product.variations خام حساب نمی‌شه - این فیلدها یک‌بار موقع نوشتن محصول
    // (Mappers.kt toEntity) محاسبه و ذخیره شدن، چون لیست محصولات دیگه variationsJson رو برای
    // هر ردیف parse نمی‌کنه (نگاه کن به AdminRepository.kt products = ...toDomainLight()).
    val displayRegularPrice = product.displayRegularPrice
    val displaySalePrice = product.displaySalePrice
    val manageStockEffective = product.displayManageStock
    val displayStock = product.displayStockQuantity
    var showDeleteConfirm by remember { mutableStateOf(false) }

    ProductCard(
        name = product.name,
        regularPrice = displayRegularPrice,
        salePrice = displaySalePrice,
        stock = displayStock,
        stockUnlimited = !manageStockEffective,
        category = product.category,
        isVariable = product.type == "variable",
        imageUrl = cardImageUrl,
        isActive = product.status == "publish",
        modifier = modifier,
        onEdit = onOpen,
        onViewOnSite = if (product.permalink.isNotBlank()) {
            {
                runCatching {
                    context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(product.permalink)))
                }
            }
        } else null,
        onEditInWordPress = {
            runCatching {
                val editUrl = "${BuildConfig.STORE_URL.trimEnd('/')}/wp-admin/post.php?post=${product.id}&action=edit"
                context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(editUrl)))
            }
        },
        onDelete = { showDeleteConfirm = true }
    )

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("حذف محصول؟") },
            text = { Text("محصول «${product.name}» حذف می‌شه (به سطل زباله‌ی ووکامرس منتقل می‌شه، از wp-admin قابل بازیابیه).") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    viewModel.deleteProduct(product)
                }) { Text("حذف کن", color = JLuxeColors.Error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("انصراف") }
            }
        )
    }
}

/**
 * صفحه‌ی جزئیات محصول: برای محصول ساده فقط اطلاعات پایه رو نشون می‌ده؛
 * برای محصول Variable لیست کامل Variationها با قابلیت ویرایش قیمت/موجودی/
 * وزن/ابعاد/تصویر/وضعیت رو نشون می‌ده.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProductDetailSheet(
    product: ProductSummary,
    attributes: List<ProductAttributeOption>,
    viewModel: MainViewModel,
    onDismiss: () -> Unit
) {
    ModalBottomSheet(onDismissRequest = onDismiss) {
        // قبلاً این Column اسکرول نمی‌شد - برای محصول متغیر با تعداد کم Variation مشکلی نبود،
        // ولی هر محصولی که تعداد Variationش از ارتفاع صفحه بیشتر می‌شد (مثلاً بیشتر از ۳-۴ تا
        // بسته به اندازه‌ی صفحه)، بقیه‌ی Variationها بعد از پایین صفحه قطع می‌شدن و اصلاً قابل
        // دیدن/اسکرول نبودن - انگار محصول فقط همون چندتای اول رو داره (در حالی که همه‌شون از
        // قبل با loadVariations/pagination درست از ووکامرس گرفته و توی state موجود بودن).
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column {
                Text(product.name, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    if (product.type == "variable") "محصول متغیر · ${product.variations.size} تنوع" else "محصول ساده",
                    style = MaterialTheme.typography.bodySmall,
                    color = JLuxeColors.TextSecondary
                )
            }

            ProductEditAccordion(product = product, attributes = attributes, viewModel = viewModel)

            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

/**
 * ردیف مشترک مدیریت عکس‌های محصول (اولی = تصویر اصلی) - هم توی ویرایش محصول ساده هم
 * محصول متغیر استفاده می‌شه. قبلاً این منطق فقط داخل SimpleProductEditCard بود و محصول
 * متغیر اصلاً راهی برای دیدن/تغییر تصویر اصلی و گالری خودش نداشت.
 */
@Composable
private fun ProductImageManagerRow(
    imageEntries: List<ProductImageRef>,
    onImageEntriesChange: (List<ProductImageRef>) -> Unit,
    viewModel: MainViewModel
) {
    val context = LocalContext.current
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    val uploadProgress by viewModel.imageUploadProgress.collectAsState()

    fun setAsMain(index: Int) {
        if (index <= 0) return
        val entry = imageEntries[index]
        onImageEntriesChange(listOf(entry) + imageEntries.filterIndexed { i, _ -> i != index })
    }

    fun removeAt(index: Int) {
        onImageEntriesChange(imageEntries.filterIndexed { i, _ -> i != index })
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) pendingCameraUri?.let { onImageEntriesChange(imageEntries + ProductImageRef.Local(it)) }
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val uri = createCaptureImageUri(context, "product_images")
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        }
    }
    val galleryPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) onImageEntriesChange(imageEntries + uris.map { ProductImageRef.Local(it) })
    }

    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Text("تصاویر محصول (اولی = تصویر اصلی)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            // کلید LazyRow عمداً صریح نیست (پیش‌فرض ایندکسه) - قبلاً خودِ آدرس عکس کلید بود
            // که اگه محصولی توی ووکامرس یک عکس رو دوبار توی گالری داشته باشه (آدرس تکراری)،
            // کلید یکتا نبود و اپ با IllegalArgumentException کرش می‌کرد.
            itemsIndexed(imageEntries) { index, entry ->
                val model = when (entry) {
                    is ProductImageRef.Existing -> entry.url
                    is ProductImageRef.Local -> entry.uri
                }
                val isMain = index == 0
                Box(modifier = Modifier.size(72.dp)) {
                    AsyncImage(
                        // ImageLoader سراسری از قبل crossfade داره؛ مدل خام رو مستقیم می‌دیم تا
                        // هر recomposition (مثلاً موقع اسکرول) یک ImageRequest تازه ساخته نشه.
                        model = model,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier
                            .fillMaxSize()
                            .clip(RoundedCornerShape(8.dp))
                            .then(
                                if (isMain) Modifier.border(2.dp, JLuxeColors.Primary, RoundedCornerShape(8.dp))
                                else Modifier
                            )
                            .then(if (!isMain) Modifier.clickable { setAsMain(index) } else Modifier)
                    )
                    if (isMain) {
                        Surface(
                            modifier = Modifier.align(Alignment.BottomCenter).fillMaxWidth(),
                            color = JLuxeColors.Primary
                        ) {
                            Text(
                                "اصلی",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                modifier = Modifier.fillMaxWidth().padding(vertical = 2.dp)
                            )
                        }
                    }
                    // نوار پیشرفت آپلود واقعی روی خودِ عکس - قبلاً هیچ بازخوردی حین آپلود نبود
                    // و اگه آپلود/اتصال به گالری محصول بی‌سروصدا شکست می‌خورد، کاربر متوجه
                    // نمی‌شد (باگ گزارش‌شده).
                    val progress = (entry as? ProductImageRef.Local)?.let { uploadProgress[it.uri] }
                    if (progress != null && progress < 1f) {
                        Box(
                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(JLuxeColors.Overlay),
                            contentAlignment = Alignment.Center
                        ) {
                            if (progress < 0f) {
                                Icon(Icons.Default.ErrorOutline, contentDescription = "آپلود این عکس ناموفق بود", tint = Color.White, modifier = Modifier.size(28.dp))
                            } else {
                                CircularProgressIndicator(progress = { progress }, color = Color.White, trackColor = Color.White.copy(alpha = 0.3f), modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                            }
                        }
                    }
                    IconButton(
                        onClick = { removeAt(index) },
                        modifier = Modifier.align(Alignment.TopEnd).size(24.dp).background(JLuxeColors.Overlay, shape = CircleShape)
                    ) {
                        Icon(Icons.Default.Close, contentDescription = "حذف این عکس", tint = Color.White, modifier = Modifier.size(14.dp))
                    }
                }
            }
            item {
                Box(
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)).background(JLuxeColors.Gray100)
                        .clickable { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = "افزودن عکس از دوربین", tint = JLuxeColors.Gray500)
                }
            }
            item {
                Box(
                    modifier = Modifier.size(72.dp).clip(RoundedCornerShape(8.dp)).background(JLuxeColors.Gray100)
                        .clickable { galleryPickerLauncher.launch("image/*") },
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Default.Add, contentDescription = "افزودن عکس از گالری", tint = JLuxeColors.Gray500)
                }
            }
        }
        if (imageEntries.size > 1) {
            Text(
                "برای انتخاب یک عکس دیگه به‌عنوان تصویر اصلی، روش لمس کن",
                style = MaterialTheme.typography.labelSmall,
                color = JLuxeColors.TextSecondary
            )
        }
    }
}

private enum class ProductEditSection { BASIC, IMAGES, INVENTORY, ATTRIBUTES, VARIATIONS }

/**
 * ویرایشگر یکپارچه‌ی محصول - طبق درخواست کاربر، پنج بخش آکاردئونی دقیقاً به همین ترتیب:
 * ۱) نام + قیمت اصلی/ویژه   ۲) تصاویر (اصلی + گالری)   ۳) موجودی + نوع محصول (ساده/متغیر)
 * ۴) ویژگی‌ها (برای ساخت تنوع، اگه لازم بود - می‌تونه ویژگی تازه هم طبق خودِ ووکامرس بسازه،
 * بدون نیاز به رفتن به wp-admin)   ۵) خودِ تنوع‌ها (فقط اگه محصول واقعاً متغیره) - قیمت/موجودی/
 * عکسِ هر تنوع از گالری. قبلاً این‌ها بین چند کامپوننت کاملاً جدا (SimpleProductEditCard فقط
 * محصول ساده، ProductImagesCard/DefaultVariationPicker فقط محصول متغیر، ConvertToVariableSheet
 * یک شیت کاملاً مجزا) پخش بودن.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ProductEditAccordion(product: ProductSummary, attributes: List<ProductAttributeOption>, viewModel: MainViewModel) {
    val context = LocalContext.current
    val coroutineScope = rememberCoroutineScope()
    val isVariableProduct = product.type == "variable"

    // مثل AddProductScreen: چرخش صفحه/تغییر پیکربندی وسط ویرایش محصول قبلاً کل فرم رو پاک می‌کرد.
    var name by rememberSaveable(product.id) { mutableStateOf(product.name) }
    var regularPrice by rememberSaveable(product.id) { mutableStateOf(product.regularPrice) }
    var salePrice by rememberSaveable(product.id) { mutableStateOf(product.salePrice) }

    // یک لیست ترتیبی واحد از عکس‌ها (چه از قبل روی سایت بوده - Existing، چه محلی و
    // هنوز‌آپلودنشده - Local)؛ ترتیب همین لیست = ترتیب نهایی عکس‌های محصول، یعنی همیشه
    // اولین آیتم = تصویر اصلی.
    val initialImages = remember(product.id) {
        product.images.ifEmpty { listOfNotNull(product.imageUrl).map { ProductImageInfo(id = null, url = it) } }
            .map { ProductImageRef.Existing(url = it.url, id = it.id) }
    }
    // ProductImageRef.Local یک Uri داره که Parcelable است نه Serializable، پس List<ProductImageRef>
    // به‌صورت پیش‌فرض قابل‌ذخیره نیست. هر آیتم به یک رشته‌ی ساده رمزگذاری می‌شه («E|id|url» برای
    // عکس‌های از‌قبل‌موجود، «L|uri» برای عکس تازه‌گرفته‌شده/انتخاب‌شده) تا بشه با rememberSaveable
    // نگهش داشت - همون الگوی uriListSaver توی AddProductScreen، فقط با یک نوع پیچیده‌تر.
    val imageEntriesSaver = remember {
        listSaver<List<ProductImageRef>, String>(
            save = { list ->
                list.map { ref ->
                    when (ref) {
                        is ProductImageRef.Existing -> "E|${ref.id ?: ""}|${ref.url}"
                        is ProductImageRef.Local -> "L|${ref.uri}"
                    }
                }
            },
            restore = { encoded ->
                encoded.map { entry ->
                    val type = entry.substringBefore('|')
                    val rest = entry.substringAfter('|')
                    if (type == "E") {
                        val idPart = rest.substringBefore('|')
                        val url = rest.substringAfter('|')
                        ProductImageRef.Existing(url = url, id = idPart.toLongOrNull())
                    } else {
                        ProductImageRef.Local(uri = Uri.parse(rest))
                    }
                }
            }
        )
    }
    var imageEntries by rememberSaveable(product.id, stateSaver = imageEntriesSaver) {
        mutableStateOf<List<ProductImageRef>>(initialImages)
    }

    var manageStock by rememberSaveable(product.id) { mutableStateOf(product.manageStock) }
    var stockQuantity by rememberSaveable(product.id) { mutableStateOf((product.stockQuantity ?: 0).toString()) }
    var wantsVariable by rememberSaveable(product.id) { mutableStateOf(isVariableProduct) }

    // بخش ۴ (ویژگی‌ها) - هم برای تبدیل ساده→متغیر، هم برای افزودن یک ویژگی کاملاً تازه به
    // محصولی که از قبل متغیره (باگ گزارش‌شده: قبلاً هیچ راهی برای این حالت دوم نبود -
    // AddVariationSheet فقط به ویژگی‌های از‌قبل‌روی‌تنوع‌ها مقدار جدید اضافه می‌کرد، نه ویژگی
    // کاملاً جدید). هر دو حالت از همون state ها استفاده می‌کنن چون هم‌زمان باز نیستن.
    var showAttributeDialog by remember { mutableStateOf(false) }
    var showAddNewAttribute by remember(product.id) { mutableStateOf(false) }
    var selectedAttribute by rememberSaveable { mutableStateOf<ProductAttributeOption?>(null) }
    var customAttributeName by rememberSaveable { mutableStateOf("") }
    var selectedOptions by rememberSaveable { mutableStateOf(listOf<String>()) }
    var customOptionInput by remember { mutableStateOf("") }
    var optionPrices by rememberSaveable { mutableStateOf(mapOf<String, String>()) }
    // جستجو در مقادیر ویژگیِ از‌قبل‌موجود (مثلاً ده‌ها رنگ) - قبلاً همه‌ی مقادیر یک‌جا و بدون
    // جستجو نشون داده می‌شدن، برای ویژگی‌های پرتعداد پیدا کردن مقدار موردنظر سخت بود.
    var attributeOptionSearch by remember { mutableStateOf("") }
    var isCreatingAttribute by remember { mutableStateOf(false) }
    var attributeError by remember { mutableStateOf<String?>(null) }
    val attributeName = selectedAttribute?.name ?: customAttributeName.trim()
    val isNewAttribute = selectedAttribute == null

    // بخش ۵ (تنوع‌ها)
    var editingVariation by remember { mutableStateOf<ProductVariationSummary?>(null) }
    var showAddVariation by remember { mutableStateOf(false) }

    var activeSection by remember { mutableStateOf<ProductEditSection?>(null) }

    // ذخیره‌ی مشترک بخش‌های اطلاعات اصلی/تصاویر/موجودی - هر سه از همون منطقی استفاده می‌کنن که
    // قبلاً دکمه‌ی مشترک «ذخیره تغییرات» داشت (همیشه مقدار فعلیِ همه‌ی این فیلدها با هم فرستاده
    // می‌شه، نه فقط فیلد همون بخش) - چون این state ها (name/regularPrice/.../imageEntries) در
    // سطح همین کامپوزبل مشترکن، هر کدوم از این سه پاپ‌آپ که «ذخیره» بزنه، آخرین مقدار همه‌شون
    // با هم ذخیره می‌شه؛ این از یک باگ واقعی جلوگیری می‌کنه: اگه هر پاپ‌آپ فقط فیلد خودش رو
    // می‌فرستاد و بین دو ذخیره‌ی جدا (مثلاً اول قیمت، بعد موجودی) خودِ `product` رفرش نمی‌شد
    // (که همینجوریه - produceState بالادستی یک‌بارمصرفه)، ذخیره‌ی دوم می‌تونست مقدار
    // ذخیره‌شده‌ی اولی رو با نسخه‌ی کهنه بازنویسی/پاک کنه.
    fun saveCoreChanges() {
        val updated = product.copy(
            name = name,
            regularPrice = regularPrice,
            salePrice = salePrice,
            manageStock = manageStock,
            stockQuantity = if (manageStock) stockQuantity.toIntOrNull() else null
        )
        if (imageEntries == initialImages) {
            viewModel.saveProduct(updated)
        } else {
            viewModel.saveProductWithImages(context, updated, imageEntries)
        }
        activeSection = null
    }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        SectionEntryButton(
            title = "اطلاعات اصلی",
            subtitle = if (isVariableProduct) name.ifBlank { "نام محصول" } else "$name — ${UiFormatters.formatPrice(regularPrice.toDoubleOrNull() ?: 0.0)}",
            icon = Icons.Default.Info,
            containerColor = JLuxeColors.PrimaryContainer,
            contentColor = JLuxeColors.Primary,
            onClick = { activeSection = ProductEditSection.BASIC }
        )
        SectionEntryButton(
            title = "تصاویر",
            subtitle = "${imageEntries.size} عکس",
            icon = Icons.Default.Image,
            containerColor = JLuxeColors.InfoContainer,
            contentColor = JLuxeColors.Info,
            onClick = { activeSection = ProductEditSection.IMAGES }
        )
        SectionEntryButton(
            title = "موجودی و نوع محصول",
            subtitle = when {
                isVariableProduct -> "متغیر · ${product.variations.size} تنوع"
                manageStock -> "$stockQuantity عدد موجود"
                else -> "بدون مدیریت موجودی"
            },
            icon = Icons.Default.Inventory,
            containerColor = JLuxeColors.WarningContainer,
            contentColor = JLuxeColors.Warning,
            onClick = { activeSection = ProductEditSection.INVENTORY }
        )
        if (wantsVariable) {
            SectionEntryButton(
                title = "ویژگی‌های محصول",
                subtitle = if (isVariableProduct) "افزودن ویژگی تازه به محصول متغیر" else "برای ساخت تنوع لازمه",
                icon = Icons.Default.Tune,
                containerColor = JLuxeColors.SecondaryContainer,
                contentColor = JLuxeColors.Secondary,
                onClick = { activeSection = ProductEditSection.ATTRIBUTES }
            )
        }
        if (isVariableProduct) {
            SectionEntryButton(
                title = "تنوع‌ها",
                subtitle = "${product.variations.size} تنوع",
                icon = Icons.Default.Category,
                containerColor = JLuxeColors.Discount.copy(alpha = 0.15f),
                contentColor = JLuxeColors.Discount,
                onClick = { activeSection = ProductEditSection.VARIATIONS }
            )
        }
    }

    if (activeSection == ProductEditSection.BASIC) {
        ModalBottomSheet(onDismissRequest = { activeSection = null }) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("اطلاعات اصلی", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                SelectAllOutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text("نام محصول") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )
                if (!isVariableProduct) {
                    SelectAllOutlinedTextField(
                        value = regularPrice,
                        onValueChange = { regularPrice = it.filter(Char::isDigit) },
                        label = { Text("قیمت اصلی") },
                        trailingIcon = { Text("تومان", style = MaterialTheme.typography.bodySmall, color = JLuxeColors.TextSecondary, modifier = Modifier.padding(end = 12.dp)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    SelectAllOutlinedTextField(
                        value = salePrice,
                        onValueChange = { salePrice = it.filter(Char::isDigit) },
                        label = { Text("قیمت ویژه") },
                        trailingIcon = { Text("تومان", style = MaterialTheme.typography.bodySmall, color = JLuxeColors.TextSecondary, modifier = Modifier.padding(end = 12.dp)) },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                } else {
                    Text(
                        "قیمت این محصول از روی تنوع‌هاش تعیین می‌شه (بخش «تنوع‌ها»).",
                        style = MaterialTheme.typography.bodySmall,
                        color = JLuxeColors.TextSecondary
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { activeSection = null }, modifier = Modifier.weight(1f)) { Text("انصراف") }
                    JLuxeButton(text = "ذخیره", onClick = { saveCoreChanges() }, modifier = Modifier.weight(2f))
                }
            }
        }
    }

    if (activeSection == ProductEditSection.IMAGES) {
        ModalBottomSheet(onDismissRequest = { activeSection = null }) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("تصاویر محصول", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                ProductImageManagerRow(imageEntries = imageEntries, onImageEntriesChange = { imageEntries = it }, viewModel = viewModel)
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { activeSection = null }, modifier = Modifier.weight(1f)) { Text("انصراف") }
                    JLuxeButton(text = "ذخیره", onClick = { saveCoreChanges() }, modifier = Modifier.weight(2f))
                }
            }
        }
    }

    if (activeSection == ProductEditSection.INVENTORY) {
        ModalBottomSheet(onDismissRequest = { activeSection = null }) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Text("موجودی و نوع محصول", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("مدیریت موجودی", fontWeight = FontWeight.Medium)
                    Switch(checked = manageStock, onCheckedChange = { manageStock = it }, enabled = !isVariableProduct)
                }

                if (!isVariableProduct && manageStock) {
                    SelectAllOutlinedTextField(
                        value = stockQuantity,
                        onValueChange = { stockQuantity = it.filter(Char::isDigit) },
                        label = { Text("موجودی") },
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                }
                if (isVariableProduct) {
                    Text("موجودی این محصول از روی تنوع‌هاش مدیریت می‌شه.", style = MaterialTheme.typography.bodySmall, color = JLuxeColors.TextSecondary)
                }

                DetailRow("SKU", UiFormatters.formatSKU(product.sku))
                DetailRow("دسته‌بندی", product.category.ifBlank { "بدون دسته" })

                HorizontalDivider(color = JLuxeColors.Divider)
                Text("نوع محصول", fontWeight = FontWeight.Medium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    FilterChip(
                        selected = !wantsVariable,
                        onClick = { if (!isVariableProduct) wantsVariable = false },
                        label = { Text("ساده") },
                        enabled = !isVariableProduct
                    )
                    FilterChip(
                        selected = wantsVariable,
                        onClick = { wantsVariable = true },
                        label = { Text("متغیر") }
                    )
                }
                if (isVariableProduct) {
                    Text(
                        "این محصول از قبل متغیره؛ برگردوندنش به ساده از داخل اپ پشتیبانی نمی‌شه (تنوع‌هاش از دست می‌ره).",
                        style = MaterialTheme.typography.bodySmall,
                        color = JLuxeColors.TextSecondary
                    )
                }

                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    OutlinedButton(onClick = { activeSection = null }, modifier = Modifier.weight(1f)) { Text("انصراف") }
                    JLuxeButton(text = "ذخیره", onClick = { saveCoreChanges() }, modifier = Modifier.weight(2f))
                }
            }
        }
    }

    if (activeSection == ProductEditSection.ATTRIBUTES) {
        ModalBottomSheet(onDismissRequest = { activeSection = null }) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("ویژگی‌های محصول", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
        if (wantsVariable && !isVariableProduct) {
                OutlinedButton(onClick = { showAttributeDialog = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Tune, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text(
                        text = selectedAttribute?.name ?: "انتخاب ویژگی از ووکامرس",
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                }

                SelectAllOutlinedTextField(
                    value = customAttributeName,
                    onValueChange = { customAttributeName = it; selectedAttribute = null; selectedOptions = emptyList() },
                    label = { Text("یا یک ویژگی تازه بساز (مثلاً «جنس»)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                if (attributeName.isNotBlank()) {
                    if (!isNewAttribute && selectedAttribute!!.options.isNotEmpty()) {
                        Text("مقادیری که می‌خوای به‌عنوان تنوع تعریف بشن:", style = MaterialTheme.typography.bodySmall, color = JLuxeColors.TextSecondary)
                        if (selectedAttribute!!.options.size > 6) {
                            JLuxeSearchBar(
                                query = attributeOptionSearch,
                                onQueryChange = { attributeOptionSearch = it },
                                placeholder = "جستجو در مقادیر ${attributeName}..."
                            )
                        }
                        val filteredAttrOptions = remember(selectedAttribute, attributeOptionSearch) {
                            selectedAttribute!!.options.filter {
                                attributeOptionSearch.isBlank() || it.contains(attributeOptionSearch, ignoreCase = true)
                            }
                        }
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            filteredAttrOptions.forEach { option ->
                                val isSelected = option in selectedOptions
                                FilterChip(
                                    selected = isSelected,
                                    onClick = {
                                        if (isSelected) {
                                            selectedOptions = selectedOptions - option
                                        } else {
                                            selectedOptions = selectedOptions + option
                                            if (optionPrices[option] == null) optionPrices = optionPrices + (option to product.regularPrice)
                                        }
                                    },
                                    label = { Text(option) }
                                )
                            }
                        }
                    } else {
                        Text(
                            if (isNewAttribute) "مقادیر این ویژگی تازه (مثلاً چرم، پارچه) - طبق خودِ ووکامرس ساخته می‌شن:" else "این ویژگی هنوز مقداری نداره؛ مقدار جدید اضافه کن:",
                            style = MaterialTheme.typography.bodySmall,
                            color = JLuxeColors.TextSecondary
                        )
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            SelectAllOutlinedTextField(
                                value = customOptionInput,
                                onValueChange = { customOptionInput = it },
                                label = { Text("مقدار جدید") },
                                modifier = Modifier.weight(1f),
                                singleLine = true
                            )
                            IconButton(onClick = {
                                val trimmed = customOptionInput.trim()
                                if (trimmed.isNotBlank() && trimmed !in selectedOptions) {
                                    selectedOptions = selectedOptions + trimmed
                                    optionPrices = optionPrices + (trimmed to product.regularPrice)
                                    customOptionInput = ""
                                }
                            }) { Icon(Icons.Default.Add, contentDescription = "افزودن مقدار") }
                        }
                        if (selectedOptions.isNotEmpty()) {
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                selectedOptions.forEach { option ->
                                    FilterChip(
                                        selected = true,
                                        onClick = { selectedOptions = selectedOptions - option },
                                        label = { Text(option) },
                                        trailingIcon = { Icon(Icons.Default.Close, contentDescription = "حذف", modifier = Modifier.size(16.dp)) }
                                    )
                                }
                            }
                        }
                    }

                    selectedOptions.forEach { option ->
                        SelectAllOutlinedTextField(
                            value = optionPrices[option].orEmpty(),
                            onValueChange = { optionPrices = optionPrices + (option to it.filter(Char::isDigit)) },
                            label = { Text("قیمت برای «$option»") },
                            trailingIcon = { Text("تومان", style = MaterialTheme.typography.bodySmall, color = JLuxeColors.TextSecondary, modifier = Modifier.padding(end = 12.dp)) },
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                    }
                }

                attributeError?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = JLuxeColors.Error)
                }

                JLuxeButton(
                    text = if (isCreatingAttribute) "در حال ساخت..." else "تبدیل به محصول متغیر",
                    onClick = {
                        attributeError = null
                        if (isNewAttribute) {
                            isCreatingAttribute = true
                            coroutineScope.launch {
                                runCatching { viewModel.createAttribute(attributeName, selectedOptions) }
                                    .onSuccess { created ->
                                        isCreatingAttribute = false
                                        viewModel.convertToVariable(product.id, created.id, created.name, selectedOptions, optionPrices)
                                    }
                                    .onFailure { e ->
                                        isCreatingAttribute = false
                                        attributeError = "ساخت ویژگی روی ووکامرس ناموفق بود: ${e.message}"
                                    }
                            }
                        } else {
                            viewModel.convertToVariable(product.id, selectedAttribute?.id, attributeName, selectedOptions, optionPrices)
                        }
                    },
                    enabled = !isCreatingAttribute && attributeName.isNotBlank() && selectedOptions.isNotEmpty() && selectedOptions.all { !optionPrices[it].isNullOrBlank() },
                    fullWidth = true
                )
        } else if (isVariableProduct) {
            val existingAttributeNames = remember(product.variations) {
                product.variations.flatMap { v -> v.attributes.map { it.first } }.distinct()
            }
            run {
                Text(
                    if (existingAttributeNames.isEmpty()) "ویژگی این محصول شناسایی نشد."
                    else "این محصول با " + existingAttributeNames.joinToString("، ") + " متغیره.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = JLuxeColors.TextSecondary
                )
                Text(
                    "برای اضافه‌کردن مقدار جدید به همین ویژگی‌ها (مثلاً یک سایز تازه به «سایز»)، از بخش «تنوع‌ها» پایین استفاده کن.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JLuxeColors.TextSecondary
                )

                if (!showAddNewAttribute) {
                    OutlinedButton(
                        onClick = {
                            selectedAttribute = null
                            customAttributeName = ""
                            selectedOptions = emptyList()
                            attributeError = null
                            showAddNewAttribute = true
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Default.Add, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("افزودن ویژگی کاملاً جدید (مثلاً «سایز» کنار «رنگ»)")
                    }
                } else {
                    HorizontalDivider(color = JLuxeColors.Divider)
                    Text(
                        "ویژگی تازه با مقادیرش به محصول اضافه می‌شه، بدون دست‌زدن به ویژگی‌ها/تنوع‌های فعلی.",
                        style = MaterialTheme.typography.bodySmall,
                        color = JLuxeColors.TextSecondary
                    )

                    OutlinedButton(onClick = { showAttributeDialog = true }, modifier = Modifier.fillMaxWidth()) {
                        Icon(Icons.Default.Tune, contentDescription = null)
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = selectedAttribute?.name ?: "انتخاب ویژگی از ووکامرس",
                            modifier = Modifier.weight(1f),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                        Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                    }

                    SelectAllOutlinedTextField(
                        value = customAttributeName,
                        onValueChange = { customAttributeName = it; selectedAttribute = null; selectedOptions = emptyList() },
                        label = { Text("یا یک ویژگی تازه بساز (مثلاً «سایز»)") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )

                    // ایمنی: اگه کاربر ویژگی‌ای که از قبل روی این محصول استفاده شده رو دوباره
                    // انتخاب/تایپ کنه، اجازه‌ی ادامه نمی‌دیم - چون فرستادن این مسیر برای ویژگی
                    // تکراری، آرایه‌ی options سطح محصول رو با فقط مقادیر تازه جایگزین می‌کنه و
                    // مقادیر قبلی از نمایش گم می‌شن (باید از «افزودن تنوع جدید» استفاده بشه).
                    val isDuplicateAttribute = attributeName.isNotBlank() && attributeName in existingAttributeNames
                    if (isDuplicateAttribute) {
                        Text(
                            "این ویژگی از قبل روی محصول هست - برای افزودن مقدار جدید بهش، از «تنوع‌ها» پایین استفاده کن.",
                            style = MaterialTheme.typography.bodySmall,
                            color = JLuxeColors.Error
                        )
                    }

                    if (attributeName.isNotBlank() && !isDuplicateAttribute) {
                        if (!isNewAttribute && selectedAttribute!!.options.isNotEmpty()) {
                            Text("مقادیری که می‌خوای برای این ویژگی تعریف بشن:", style = MaterialTheme.typography.bodySmall, color = JLuxeColors.TextSecondary)
                            if (selectedAttribute!!.options.size > 6) {
                                JLuxeSearchBar(
                                    query = attributeOptionSearch,
                                    onQueryChange = { attributeOptionSearch = it },
                                    placeholder = "جستجو در مقادیر ${attributeName}..."
                                )
                            }
                            val filteredAttrOptions = remember(selectedAttribute, attributeOptionSearch) {
                                selectedAttribute!!.options.filter {
                                    attributeOptionSearch.isBlank() || it.contains(attributeOptionSearch, ignoreCase = true)
                                }
                            }
                            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                filteredAttrOptions.forEach { option ->
                                    val isSelected = option in selectedOptions
                                    FilterChip(
                                        selected = isSelected,
                                        onClick = {
                                            selectedOptions = if (isSelected) selectedOptions - option else selectedOptions + option
                                            if (!isSelected && optionPrices[option] == null) optionPrices = optionPrices + (option to product.regularPrice)
                                        },
                                        label = { Text(option) }
                                    )
                                }
                            }
                        } else {
                            Text(
                                if (isNewAttribute) "مقادیر این ویژگی تازه (مثلاً کوچک، بزرگ) - طبق خودِ ووکامرس ساخته می‌شن:" else "این ویژگی هنوز مقداری نداره؛ مقدار جدید اضافه کن:",
                                style = MaterialTheme.typography.bodySmall,
                                color = JLuxeColors.TextSecondary
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SelectAllOutlinedTextField(
                                    value = customOptionInput,
                                    onValueChange = { customOptionInput = it },
                                    label = { Text("مقدار جدید") },
                                    modifier = Modifier.weight(1f),
                                    singleLine = true
                                )
                                IconButton(onClick = {
                                    val trimmed = customOptionInput.trim()
                                    if (trimmed.isNotBlank() && trimmed !in selectedOptions) {
                                        selectedOptions = selectedOptions + trimmed
                                        optionPrices = optionPrices + (trimmed to product.regularPrice)
                                        customOptionInput = ""
                                    }
                                }) { Icon(Icons.Default.Add, contentDescription = "افزودن مقدار") }
                            }
                            if (selectedOptions.isNotEmpty()) {
                                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    selectedOptions.forEach { option ->
                                        FilterChip(
                                            selected = true,
                                            onClick = { selectedOptions = selectedOptions - option },
                                            label = { Text(option) },
                                            trailingIcon = { Icon(Icons.Default.Close, contentDescription = "حذف", modifier = Modifier.size(16.dp)) }
                                        )
                                    }
                                }
                            }
                        }

                        selectedOptions.forEach { option ->
                            SelectAllOutlinedTextField(
                                value = optionPrices[option].orEmpty(),
                                onValueChange = { optionPrices = optionPrices + (option to it.filter(Char::isDigit)) },
                                label = { Text("قیمت برای «$option»") },
                                trailingIcon = { Text("تومان", style = MaterialTheme.typography.bodySmall, color = JLuxeColors.TextSecondary, modifier = Modifier.padding(end = 12.dp)) },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }
                    }

                    attributeError?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = JLuxeColors.Error)
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                showAddNewAttribute = false
                                selectedAttribute = null
                                customAttributeName = ""
                                selectedOptions = emptyList()
                                attributeError = null
                            },
                            modifier = Modifier.weight(1f)
                        ) { Text("انصراف") }
                        JLuxeButton(
                            text = if (isCreatingAttribute) "در حال ساخت..." else "افزودن ویژگی",
                            onClick = {
                                attributeError = null
                                if (isNewAttribute) {
                                    isCreatingAttribute = true
                                    coroutineScope.launch {
                                        runCatching { viewModel.createAttribute(attributeName, selectedOptions) }
                                            .onSuccess { created ->
                                                isCreatingAttribute = false
                                                viewModel.convertToVariable(product.id, created.id, created.name, selectedOptions, optionPrices)
                                                showAddNewAttribute = false
                                            }
                                            .onFailure { e ->
                                                isCreatingAttribute = false
                                                attributeError = "ساخت ویژگی روی ووکامرس ناموفق بود: ${e.message}"
                                            }
                                    }
                                } else {
                                    viewModel.convertToVariable(product.id, selectedAttribute?.id, attributeName, selectedOptions, optionPrices)
                                    showAddNewAttribute = false
                                }
                            },
                            enabled = !isCreatingAttribute && attributeName.isNotBlank() && !isDuplicateAttribute &&
                                selectedOptions.isNotEmpty() && selectedOptions.all { !optionPrices[it].isNullOrBlank() },
                            modifier = Modifier.weight(2f)
                        )
                    }
                }
            }
        }
            }
        }
    }

    if (activeSection == ProductEditSection.VARIATIONS) {
        ModalBottomSheet(onDismissRequest = { activeSection = null }) {
            Column(
                modifier = Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                Text("تنوع‌ها", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                if (product.variations.isNotEmpty()) {
                    DefaultVariationPicker(product = product, attributes = attributes, viewModel = viewModel)
                }
                if (product.variations.isEmpty()) {
                    Text("این محصول هنوز تنوعی نداره", color = JLuxeColors.TextSecondary)
                } else {
                    product.variations.forEach { variation ->
                        VariationRow(variation = variation, onClick = { editingVariation = variation })
                    }
                }
                OutlinedButton(onClick = { showAddVariation = true }, modifier = Modifier.fillMaxWidth()) {
                    Icon(Icons.Default.Add, contentDescription = null)
                    Spacer(modifier = Modifier.width(8.dp))
                    Text("افزودن تنوع جدید")
                }
            }
        }
    }

    editingVariation?.let { variation ->
        VariationEditSheet(
            variation = variation,
            galleryImages = product.images.ifEmpty { listOfNotNull(product.imageUrl).map { ProductImageInfo(id = null, url = it) } },
            onDismiss = { editingVariation = null },
            onSave = { updated ->
                viewModel.saveVariation(updated)
                editingVariation = null
            },
            onDelete = {
                viewModel.removeVariation(product.id, variation.id)
                editingVariation = null
            }
        )
    }

    if (showAddVariation) {
        AddVariationSheet(
            product = product,
            attributes = attributes,
            onDismiss = { showAddVariation = false },
            onAdd = { attributeId, addAttributeName, option, regularPrice ->
                viewModel.addVariation(product.id, product.status, attributeId, addAttributeName, option, regularPrice)
                showAddVariation = false
            }
        )
    }

    if (showAttributeDialog) {
        SearchableOptionSheet(
            title = "انتخاب ویژگی",
            emptyHint = "ویژگی‌ای کش‌نشده؛ می‌تونی بالاتر یک ویژگی تازه هم بسازی.",
            options = attributes.map { it.id to it.name },
            onDismiss = { showAttributeDialog = false },
            onSelect = { id, _ ->
                selectedAttribute = attributes.firstOrNull { it.id == id }
                customAttributeName = ""
                selectedOptions = emptyList()
                attributeOptionSearch = ""
                showAttributeDialog = false
            },
            onRefresh = { viewModel.refreshAttributes() }
        )
    }
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = JLuxeColors.TextSecondary)
        Text(value, fontWeight = FontWeight.Medium)
    }
}

/**
 * معادل «مقادیر پیش‌فرض فرم» ووکامرس (default_attributes) - مقداری که وقتی مشتری وارد صفحه‌ی
 * محصول متغیر می‌شه، از قبل انتخاب‌شده نشون داده می‌شه.
 *
 * نکته‌ی مهم (باگ قبلی #۱): برای ویژگی‌های سراسری/تاکسونومی، ووکامرس مقدار
 * default_attributes[].option رو با «اسلاگ» ترم می‌خونه/می‌نویسه (مثلاً "sorati")، در حالی
 * که خودِ Variation (WooVariation.attributes[].option) اسم نمایشی رو برمی‌گردونه (مثلاً
 * "صورتی") - این دو معمولاً یکی نیستن. با attributes (که از /products/attributes/{id}/terms
 * اسلاگ واقعی هر ترم رو هم داره) بین اسلاگ و اسم نمایشی تبدیل انجام می‌شه.
 *
 * نکته‌ی مهم (باگ قبلی #۲ - هنوز حل‌نشده تا قبل از این تغییر): این کامپوننت فرض می‌کرد محصول
 * متغیر فقط یک ویژگی داره و فقط اولین (نام، مقدار) هر Variation رو می‌خوند. برای محصولی با چند
 * ویژگی (مثلاً رنگ + سایز): (۱) پیش‌فرض ویژگی‌های بعدی اصلاً توی UI دیده نمی‌شد، و (۲) موقع
 * ذخیره، چون ووکامرس هنگام PUT کل آرایه‌ی default_attributes رو جایگزین می‌کنه نه merge،
 * فرستادن فقط یک ویژگی باعث پاک‌شدن پیش‌فرضِ بقیه‌ی ویژگی‌ها توی خودِ ووکامرس می‌شد. الان یک
 * Dropdown جدا برای هر ویژگی نشون داده می‌شه و هر ذخیره، مقدار فعلیِ *همه‌ی* ویژگی‌ها رو با
 * هم می‌فرسته.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DefaultVariationPicker(product: ProductSummary, attributes: List<ProductAttributeOption>, viewModel: MainViewModel) {
    // همه‌ی نام‌های ویژگی که واقعاً روی Variationهای این محصول هستن (نه فقط اولین ویژگی) -
    // محصول متغیر می‌تونه چند ویژگی داشته باشه (رنگ + سایز) که هرکدوم پیش‌فرض جدای خودشون رو دارن.
    val attributeNames = remember(product.variations) {
        product.variations.flatMap { variation -> variation.attributes.map { it.first } }.distinct()
    }
    if (attributeNames.isEmpty()) return

    // مقادیر ممکن هر ویژگی (اسم نمایشی)، به ترتیب اولین باری که توی Variationها دیده می‌شن.
    val optionsByAttribute = remember(product.variations, attributeNames) {
        attributeNames.associateWith { attrName ->
            product.variations.mapNotNull { variation -> variation.attributes.firstOrNull { it.first == attrName }?.second }.distinct()
        }
    }

    // فقط برای ویژگی‌های سراسری (که از /products/attributes میان) پیدا می‌شه؛ برای ویژگی‌های
    // محلی/سفارشیِ مخصوص همین محصول، matchedAttribute نال می‌مونه و اسم/مقدار نمایشی خودش
    // به‌جای اسلاگ استفاده می‌شه (چون ووکامرس برای ویژگی محلی اسلاگ نمی‌خواد).
    fun matchedAttribute(attrName: String) = attributes.firstOrNull { it.name == attrName }

    fun slugForOption(attr: ProductAttributeOption?, optionName: String): String {
        if (attr == null) return optionName
        val index = attr.options.indexOf(optionName)
        return if (index in attr.optionSlugs.indices) attr.optionSlugs[index] else optionName
    }

    fun displayNameForOption(attr: ProductAttributeOption?, slugOrName: String): String {
        if (attr == null) return slugOrName
        val slugIndex = attr.optionSlugs.indexOf(slugOrName)
        return if (slugIndex in attr.options.indices) attr.options[slugIndex] else slugOrName
    }

    // مقدار پیش‌فرض فعلیِ هر ویژگی (اسم نمایشی) - از default_attributes که سرور برگردونده.
    // با id ویژگی سراسری match می‌شه (نه اسم)، چون فیلد name توی پاسخ ووکامرس بسته به نسخه/نوع
    // ویژگی می‌تونه اسلاگ تاکسونومی یا اسم نمایشی باشه؛ id عددی همیشه قابل‌اعتمادتره.
    val currentDefaults = remember(product.defaultAttributes, attributes, attributeNames) {
        attributeNames.associateWith { attrName ->
            val global = matchedAttribute(attrName)
            val entry = product.defaultAttributes.firstOrNull { d ->
                if (global != null) (d.id != null && d.id == global.id) || d.name == global.slug || d.name == global.name
                else d.name == attrName
            }
            entry?.let { displayNameForOption(global, it.option) }
        }
    }

    Log.d(
        "DefaultVariationPicker",
        "Product ID: ${product.id} | Default Attributes From API: ${product.defaultAttributes} | Selected Default Variation: $currentDefaults"
    )

    // مقدار پیش‌فرضِ *همه‌ی* ویژگی‌ها رو با هم می‌سازه (نه فقط اونی که همین الان تغییر کرده) تا
    // ذخیره باعث پاک‌شدن پیش‌فرض بقیه‌ی ویژگی‌ها توی ووکامرس نشه (توضیح در AdminRepository).
    fun buildDefaultsRequest(changedAttr: String, changedValue: String?): List<WooDefaultAttribute> =
        attributeNames.mapNotNull { attrName ->
            val displayValue = if (attrName == changedAttr) changedValue else currentDefaults[attrName]
            if (displayValue.isNullOrBlank()) return@mapNotNull null
            val global = matchedAttribute(attrName)
            if (global != null) {
                WooDefaultAttribute(id = global.id, name = global.slug, option = slugForOption(global, displayValue))
            } else {
                WooDefaultAttribute(id = null, name = attrName, option = displayValue)
            }
        }

    fun onSelect(attrName: String, newValue: String?) {
        val oldValue = currentDefaults[attrName]
        val request = buildDefaultsRequest(attrName, newValue)
        Log.d(
            "DefaultVariationPicker",
            "Old Default: ${product.defaultAttributes} | New Default: $request (changed attribute=$attrName old=$oldValue new=$newValue)"
        )
        viewModel.updateDefaultVariation(product.id, request)
    }

    JLuxeCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("مقادیر پیش‌فرض", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
            attributeNames.forEach { attrName ->
                var expanded by remember(attrName) { mutableStateOf(false) }
                val options = optionsByAttribute[attrName].orEmpty()
                val currentValue = currentDefaults[attrName]

                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(attrName, style = MaterialTheme.typography.bodySmall, color = JLuxeColors.TextSecondary)
                    Box(modifier = Modifier.fillMaxWidth()) {
                        OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                            Text(
                                text = currentValue ?: "بدون پیش‌فرض",
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                        }
                        DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                            DropdownMenuItem(
                                text = { Text("بدون پیش‌فرض") },
                                onClick = {
                                    expanded = false
                                    onSelect(attrName, null)
                                }
                            )
                            options.forEach { option ->
                                DropdownMenuItem(
                                    text = { Text(option) },
                                    leadingIcon = if (option == currentValue) {
                                        { Icon(Icons.Default.Check, contentDescription = null, tint = JLuxeColors.Primary) }
                                    } else null,
                                    onClick = {
                                        expanded = false
                                        onSelect(attrName, option)
                                    }
                                )
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun VariationRow(variation: ProductVariationSummary, onClick: () -> Unit) {
    JLuxeCard(onClick = onClick, modifier = Modifier.fillMaxWidth()) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            // نمایش تصویر مخصوص همین تنوع (اگه انتخاب شده باشه) تا از لیست هم مشخص باشه
            // کدوم تنوع عکس اختصاصی داره، بدون نیاز به باز کردن هرکدوم.
            Box(
                modifier = Modifier.size(40.dp).clip(RoundedCornerShape(8.dp)).background(JLuxeColors.Gray100),
                contentAlignment = Alignment.Center
            ) {
                if (!variation.imageUrl.isNullOrBlank()) {
                    AsyncImage(
                        model = variation.imageUrl,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(Icons.Default.Image, contentDescription = null, tint = JLuxeColors.Gray400, modifier = Modifier.size(18.dp))
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    variation.name.ifBlank { "#${variation.id}" },
                    fontWeight = FontWeight.Medium
                )
                Text(
                    UiFormatters.formatStock(variation.stockQuantity, variation.manageStock),
                    style = MaterialTheme.typography.bodySmall,
                    color = JLuxeColors.TextSecondary
                )
            }
            PriceTag(
                regularPrice = variation.regularPrice.toDoubleOrNull() ?: 0.0,
                salePrice = variation.salePrice.toDoubleOrNull()
            )
        }
    }
}

/**
 * افزودن یک مقدار جدید (تنوع تازه) به ویژگیِ محصول متغیر - قبلاً بعد از ساخت محصول اصلاً راهی
 * برای اضافه‌کردن تنوع جدید نبود (فقط موقع ساخت اولیه‌ی محصول). ویژگی از روی خودِ تنوع‌های
 * موجود محصول تشخیص داده می‌شه (این اپ فقط محصول متغیر تک‌ویژگی می‌سازه/ویرایش می‌کنه).
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddVariationSheet(
    product: ProductSummary,
    attributes: List<ProductAttributeOption>,
    onDismiss: () -> Unit,
    onAdd: (attributeId: Long?, attributeName: String, option: String, regularPrice: String) -> Unit
) {
    // همه‌ی نام‌های ویژگی که واقعاً روی Variationهای این محصول هستن (نه فقط اولین ویژگیِ
    // اولین Variation) - محصول می‌تونه چند ویژگی داشته باشه (مثلاً رنگ + سایز). قبلاً همیشه
    // فقط اولین ویژگی در نظر گرفته می‌شد و اصلاً مشخص نبود کاربر داره برای کدوم ویژگی مقدار
    // جدید اضافه می‌کنه - این همون ابهامی بود که کاربر گزارش کرد.
    val attributeNames = remember(product.variations) {
        product.variations.flatMap { v -> v.attributes.map { it.first } }.distinct()
    }
    var selectedAttributeName by remember(attributeNames) { mutableStateOf(attributeNames.firstOrNull().orEmpty()) }
    val attributeName = selectedAttributeName

    // فقط برای ویژگی‌های سراسری (نه ویژگی محلی/سفارشی مخصوص همین محصول) پیدا می‌شه - مثل همون
    // منطق matchedAttribute توی DefaultVariationPicker.
    val matchedAttribute = remember(attributeName, attributes) { attributes.firstOrNull { it.name == attributeName } }
    val usedOptions = remember(product.variations, attributeName) {
        product.variations.mapNotNull { v -> v.attributes.firstOrNull { it.first == attributeName }?.second }.toSet()
    }
    val remainingOptions = remember(matchedAttribute, usedOptions) {
        matchedAttribute?.options?.filter { it !in usedOptions }.orEmpty()
    }

    var selectedOption by remember(attributeName) { mutableStateOf("") }
    var customOption by remember(attributeName) { mutableStateOf("") }
    var regularPrice by remember { mutableStateOf("") }
    val finalOption = selectedOption.ifBlank { customOption.trim() }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(modifier = Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text("افزودن تنوع جدید", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)

            if (attributeNames.isEmpty()) {
                Text(
                    "این محصول هیچ تنوعی نداره تا ویژگیش تشخیص داده بشه؛ اول یک Variation از wp-admin بساز.",
                    color = JLuxeColors.TextSecondary
                )
            } else {
                if (attributeNames.size > 1) {
                    Text("این محصول چند ویژگی داره - برای کدومش مقدار جدید اضافه می‌کنی؟", style = MaterialTheme.typography.bodySmall, color = JLuxeColors.TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        attributeNames.forEach { name ->
                            FilterChip(
                                selected = selectedAttributeName == name,
                                onClick = { selectedAttributeName = name },
                                label = { Text(name) }
                            )
                        }
                    }
                } else {
                    Text("ویژگی: $attributeName", style = MaterialTheme.typography.bodyMedium, color = JLuxeColors.TextSecondary)
                }

                if (remainingOptions.isNotEmpty()) {
                    Text("یک مقدار جدید انتخاب کن:", style = MaterialTheme.typography.bodySmall, color = JLuxeColors.TextSecondary)
                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        remainingOptions.forEach { option ->
                            FilterChip(
                                selected = selectedOption == option,
                                onClick = { selectedOption = if (selectedOption == option) "" else option; customOption = "" },
                                label = { Text(option) }
                            )
                        }
                    }
                }

                SelectAllOutlinedTextField(
                    value = customOption,
                    onValueChange = { customOption = it; selectedOption = "" },
                    label = { Text(if (matchedAttribute != null) "یا یک مقدار سفارشی بنویس" else "مقدار (مثلاً XXL)") },
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                SelectAllOutlinedTextField(
                    value = regularPrice,
                    onValueChange = { regularPrice = it.filter(Char::isDigit) },
                    label = { Text("قیمت اصلی") },
                    trailingIcon = { Text("تومان", style = MaterialTheme.typography.bodySmall, color = JLuxeColors.TextSecondary, modifier = Modifier.padding(end = 12.dp)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                    modifier = Modifier.fillMaxWidth(),
                    singleLine = true
                )

                JLuxeButton(
                    text = "افزودن تنوع",
                    onClick = { onAdd(matchedAttribute?.id, attributeName, finalOption, regularPrice) },
                    enabled = finalOption.isNotBlank() && regularPrice.isNotBlank(),
                    fullWidth = true
                )
            }
            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun VariationEditSheet(
    variation: ProductVariationSummary,
    galleryImages: List<ProductImageInfo>,
    onDismiss: () -> Unit,
    onSave: (ProductVariationSummary) -> Unit,
    onDelete: () -> Unit
) {
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var regularPrice by rememberSaveable { mutableStateOf(variation.regularPrice) }
    var salePrice by rememberSaveable { mutableStateOf(variation.salePrice) }
    var manageStock by rememberSaveable { mutableStateOf(variation.manageStock) }
    var stockQuantity by rememberSaveable { mutableStateOf((variation.stockQuantity ?: 0).toString()) }
    var weight by rememberSaveable { mutableStateOf(variation.weight) }
    var length by rememberSaveable { mutableStateOf(variation.dimensions.length) }
    var width by rememberSaveable { mutableStateOf(variation.dimensions.width) }
    var height by rememberSaveable { mutableStateOf(variation.dimensions.height) }
    var imageUrl by rememberSaveable { mutableStateOf(variation.imageUrl ?: "") }
    // شناسه‌ی رسانه‌ی همون عکس - برای این‌که موقع ذخیره id فرستاده بشه نه آدرس (باگ قبلی:
    // همیشه src می‌رفت، یعنی هر ذخیره‌ی تنوع - حتی فقط تغییر قیمت - عکسش رو روی هاست
    // تکراری می‌کرد چون ووکامرس مجبور می‌شد دوباره از روی آدرس خودش دانلودش کنه).
    var imageId by rememberSaveable { mutableStateOf(variation.imageId) }
    var isActive by remember { mutableStateOf(variation.status == "publish") }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "ویرایش تنوع: ${variation.name.ifBlank { "#${variation.id}" }}",
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = { showDeleteConfirm = true }) {
                    Icon(Icons.Default.Delete, contentDescription = "حذف این تنوع", tint = JLuxeColors.Error)
                }
            }

            Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                SelectAllOutlinedTextField(
                    value = regularPrice, onValueChange = { regularPrice = it },
                    label = { Text("قیمت") }, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                SelectAllOutlinedTextField(
                    value = salePrice, onValueChange = { salePrice = it },
                    label = { Text("قیمت ویژه") }, modifier = Modifier.weight(1f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            }

            // معادل چک‌باکس «مدیریت موجودی انبار؟» (variable_manage_stock) توی ووکامرس -
            // قبلاً برای Variation اصلاً قابل تغییر نبود.
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("مدیریت موجودی انبار؟")
                Switch(checked = manageStock, onCheckedChange = { manageStock = it })
            }

            if (manageStock) {
                SelectAllOutlinedTextField(
                    value = stockQuantity, onValueChange = { stockQuantity = it },
                    label = { Text("موجودی") }, modifier = Modifier.fillMaxWidth(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
            }

            SelectAllOutlinedTextField(
                value = weight, onValueChange = { weight = it },
                label = { Text("وزن (کیلوگرم)") }, modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal)
            )

            Text("ابعاد (سانتی‌متر)", style = MaterialTheme.typography.labelLarge, color = JLuxeColors.TextSecondary)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SelectAllOutlinedTextField(value = length, onValueChange = { length = it }, label = { Text("طول") }, modifier = Modifier.weight(1f))
                SelectAllOutlinedTextField(value = width, onValueChange = { width = it }, label = { Text("عرض") }, modifier = Modifier.weight(1f))
                SelectAllOutlinedTextField(value = height, onValueChange = { height = it }, label = { Text("ارتفاع") }, modifier = Modifier.weight(1f))
            }

            // قبلاً اینجا فقط یک فیلد متنی خام برای پیست‌کردن آدرس عکس بود. طبق ووکامرس واقعی
            // (که برای هر Variation از گالری محصول یک عکس انتخاب می‌کنی، نه آدرس تایپ می‌کنی)،
            // الان از همون گالری محصول (که بالاتر توی ProductImagesCard مدیریت می‌شه) انتخاب می‌شه.
            Text("تصویر این تنوع (از گالری محصول)", style = MaterialTheme.typography.labelLarge, color = JLuxeColors.TextSecondary)
            if (galleryImages.isEmpty()) {
                Text("این محصول هنوز عکسی در گالری نداره؛ اول از بخش تصاویر محصول عکس اضافه کن.", style = MaterialTheme.typography.bodySmall, color = JLuxeColors.TextSecondary)
            } else {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    item {
                        val isSelected = imageUrl.isBlank()
                        Box(
                            modifier = Modifier
                                .size(64.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(JLuxeColors.Gray100)
                                .then(if (isSelected) Modifier.border(2.dp, JLuxeColors.Primary, RoundedCornerShape(8.dp)) else Modifier)
                                .clickable { imageUrl = ""; imageId = null },
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Default.Close, contentDescription = "بدون تصویر اختصاصی", tint = JLuxeColors.Gray500, modifier = Modifier.size(20.dp))
                        }
                    }
                    itemsIndexed(galleryImages) { index, image ->
                        val isSelected = imageUrl == image.url
                        Box(modifier = Modifier.size(64.dp)) {
                            AsyncImage(
                                model = image.url,
                                contentDescription = null,
                                contentScale = ContentScale.Crop,
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(8.dp))
                                    .then(if (isSelected) Modifier.border(2.dp, JLuxeColors.Primary, RoundedCornerShape(8.dp)) else Modifier)
                                    .clickable { imageUrl = image.url; imageId = image.id }
                            )
                            if (isSelected) {
                                Icon(
                                    Icons.Default.CheckCircle,
                                    contentDescription = null,
                                    tint = JLuxeColors.Primary,
                                    modifier = Modifier.align(Alignment.BottomEnd).padding(2.dp).size(18.dp).background(Color.White, CircleShape)
                                )
                            }
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text("فعال (Publish)")
                Switch(checked = isActive, onCheckedChange = { isActive = it })
            }

            JLuxeButton(
                text = "ذخیره تنوع",
                onClick = {
                    onSave(
                        variation.copy(
                            regularPrice = regularPrice,
                            salePrice = salePrice,
                            manageStock = manageStock,
                            stockQuantity = if (manageStock) stockQuantity.toIntOrNull() else null,
                            weight = weight,
                            dimensions = variation.dimensions.copy(length = length, width = width, height = height),
                            imageUrl = imageUrl.ifBlank { null },
                            imageId = imageUrl.ifBlank { null }?.let { imageId },
                            status = if (isActive) "publish" else "draft"
                        )
                    )
                },
                fullWidth = true
            )
            Spacer(modifier = Modifier.height(16.dp))
        }
    }

    if (showDeleteConfirm) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text("حذف این تنوع؟") },
            text = { Text("تنوع «${variation.name.ifBlank { "#${variation.id}" }}» برای همیشه حذف می‌شه (بر خلاف محصول، تنوع سطل زباله نداره).") },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    onDelete()
                }) { Text("حذف کن", color = JLuxeColors.Error) }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text("انصراف") }
            }
        )
    }
}
