package ir.jluxe.admin.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.jluxe.admin.data.repository.AdminRepository
import ir.jluxe.admin.domain.OrderSummary
import ir.jluxe.admin.ui.screens.*
import ir.jluxe.admin.ui.theme.JLuxeColors
import kotlinx.coroutines.delay

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JLuxeAdminRoot(
    repository: AdminRepository,
    viewModel: MainViewModel = viewModel { MainViewModel(repository) },
    pendingOrderId: Long? = null,
    onOrderIdConsumed: () -> Unit = {}
) {
    val uiState by viewModel.uiState.collectAsState()
    // این فروشگاه از وضعیت پیش‌فرض ووکامرس "pending" استفاده نمی‌کنه؛ سفارش‌هایی که نیاز به
    // بررسی دستی دارن با وضعیت سفارشی "shetab-approval" مشخص می‌شن. قبلاً این شمارش مستقیم
    // توی بدنه‌ی Scaffold (روی uiState.orders خام) محاسبه می‌شد - یعنی با هر recomposition
    // ریشه‌ی اپ (نه فقط تغییر واقعی سفارشات) دوباره اجرا می‌شد. derivedStateOf فقط وقتی
    // نتیجه‌ی واقعی عوض بشه باعث recomposition خواننده‌هاش می‌شه.
    val pendingOrdersCount by remember { derivedStateOf { uiState.orders.count { it.status == "shetab-approval" } } }
    var selectedTab by remember { mutableStateOf(AdminTab.DASHBOARD) }
    var selectedOrderId by remember { mutableStateOf<Long?>(null) }
    val snackbarHostState = remember { SnackbarHostState() }
    // قبلاً پیام موفقیت و پیام خطا دقیقاً یک شکل (رنگ خنثای پیش‌فرض Snackbar متریال) نشون
    // داده می‌شدن - کاربر باید متن رو کامل می‌خوند تا بفهمه عملیات موفق بوده یا شکست خورده.
    // الان رنگ Snackbar بر همین اساس فرق می‌کنه (سبز/قرمز)، مثل بقیه‌ی جاهای اپ که از
    // Success/Error تفکیک‌شده استفاده می‌کنن.
    var lastMessageWasError by remember { mutableStateOf(false) }

    // برای سوییپ افقی بین تب‌ها (علاوه بر لمس آیکون‌های پایین) - دو LaunchedEffect زیر باعث
    // می‌شن selectedTab و صفحه‌ی فعلی pager همیشه با هم هماهنگ بمونن، از هر طرف که تغییر کنه
    // (لمس آیکون پایین یا خودِ سوییپ).
    val pagerState = rememberPagerState(initialPage = selectedTab.ordinal) { AdminTab.entries.size }
    LaunchedEffect(selectedTab) {
        if (pagerState.currentPage != selectedTab.ordinal) {
            pagerState.animateScrollToPage(selectedTab.ordinal)
        }
    }
    // نکته‌ی مهم (باگ قبلی): قبلاً اینجا از pagerState.currentPage استفاده می‌شد که حین خودِ
    // کشیدن انگشت (نه فقط بعد از تموم‌شدنش) هم عوض می‌شه - یعنی هر فریم از یک سوییپ نیمه‌کاره
    // باعث recompose شدن selectedTab (و از اون‌جا BottomNavigationBar) می‌شد و این
    // recomposition مکرر وسط جابه‌جایی، انیمیشن snap خودِ Pager رو قاطی می‌کرد؛ نتیجه‌اش این
    // بود که گاهی سوییپ درست تا صفحه‌ی بعدی نمی‌رفت و بین دو صفحه گیر می‌کرد. settledPage
    // برخلاف currentPage فقط *بعد* از تموم‌شدن کامل انیمیشن/کشیدن عوض می‌شه، پس دیگه هیچ
    // recomposition ای وسط خودِ ژست اتفاق نمی‌افته.
    LaunchedEffect(pagerState.settledPage) {
        val pageTab = AdminTab.entries[pagerState.settledPage]
        if (pageTab != selectedTab) selectedTab = pageTab
    }

    // با لمس نوتیف سفارش جدید (چه سرد چه از پس‌زمینه) مستقیم صفحه‌ی جزئیات همون سفارش باز
    // می‌شه - قبلاً فقط MainActivity خام باز می‌شد و کاربر باید خودش دنبال سفارش می‌گشت.
    LaunchedEffect(pendingOrderId) {
        if (pendingOrderId != null) {
            selectedOrderId = pendingOrderId
            onOrderIdConsumed()
        }
    }

    LaunchedEffect(uiState.message) {
        uiState.message?.let { message ->
            lastMessageWasError = uiState.isError
            snackbarHostState.showSnackbar(message)
            viewModel.clearMessage()
        }
    }

    // علاوه بر رفرش موقع باز شدن اپ (توی MainViewModel.init) - اگه ادمین اپ رو برای مدت طولانی
    // باز نگه داره (مثلاً روی صفحه‌ی داشبورد بمونه)، این وضعیت قفل فروشگاه رو هر چند دقیقه
    // یک‌بار دوباره از سرور چک می‌کنه، تا اگه فروشگاه از یه مسیر دیگه بسته/باز بشه، بنر سراسری
    // بالا با تأخیر زیاد به‌روز نشه.
    LaunchedEffect(Unit) {
        while (true) {
            delay(3 * 60 * 1000L)
            viewModel.refreshStoreLock()
        }
    }

    Scaffold(
        snackbarHost = {
            SnackbarHost(snackbarHostState) { data ->
                Snackbar(
                    snackbarData = data,
                    containerColor = if (lastMessageWasError) JLuxeColors.Error else JLuxeColors.Success,
                    contentColor = Color.White,
                    actionColor = Color.White
                )
            }
        },
        bottomBar = {
            // محصول یک اپ فقط-گوشی‌ست (نه تبلت)، پس Bottom Navigation طبیعی‌تر از
            // NavigationRail کناریه که قبلاً استفاده می‌شد؛ همون AdminTab enum و
            // منطق badge سفارش‌های در انتظار بدون تغییر می‌مونه.
            AdminBottomNavigationBar(
                selectedTab = selectedTab,
                onTabSelected = { selectedTab = it },
                pendingOrdersCount = pendingOrdersCount
            )
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(paddingValues)
                .background(MaterialTheme.colorScheme.background)
        ) {
            // قبلاً کاربر فقط وقتی یه عملیات رو امتحان می‌کرد می‌فهمید آفلاینه؛ این بنر از قبل،
            // سراسری (روی هر تبی) نشون می‌ده.
            val isOnline by rememberIsOnline()
            AnimatedVisibility(visible = !isOnline) {
                Surface(color = JLuxeColors.Warning) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.CloudOff, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("بدون اینترنت", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                    }
                }
            }
            // باگ واقعی گزارش‌شده: فروشگاه از یه مسیر دیگه بسته شده بود و هیچ‌کس متوجه نشد، چون
            // «بسته بودن» فقط توی خودِ صفحه‌ی کنترل فروشگاه دیده می‌شد - اگه ادمین سراغ اون تب
            // نمی‌رفت، هیچ‌وقت نمی‌فهمید مشتری‌ها نمی‌تونن خرید کنن. این بنر (مثل بنر آفلاین
            // بالا) سراسریه، روی هر تبی دیده می‌شه، و با لمس مستقیم به تب کنترل فروشگاه می‌بره.
            AnimatedVisibility(visible = uiState.isStoreClosed) {
                Surface(
                    color = JLuxeColors.Danger,
                    onClick = { selectedTab = AdminTab.STORE_CONTROL }
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
                        horizontalArrangement = Arrangement.Center,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(Icons.Default.Storefront, contentDescription = null, tint = Color.White, modifier = Modifier.size(16.dp))
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("فروشگاه بسته است - مشتریان نمی‌توانند خرید کنند (لمس برای مدیریت)", color = Color.White, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Medium)
                    }
                }
            }
            // قبلاً Crossfade بود (فقط لمس آیکون‌های پایین) - HorizontalPager همون گذار نرم
            // بین تب‌ها رو حفظ می‌کنه ولی اضافه‌تر، سوییپ افقی روی خودِ صفحه رو هم فعال می‌کنه.
            HorizontalPager(
                state = pagerState,
                modifier = Modifier.weight(1f).fillMaxWidth()
            ) { page ->
                when (AdminTab.entries[page]) {
                    AdminTab.DASHBOARD -> DashboardScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onOpenOrder = { selectedOrderId = it }
                    )

                    AdminTab.PRODUCTS -> ProductsScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onNavigateToAddProduct = { selectedTab = AdminTab.ADD_PRODUCT }
                    )

                    AdminTab.ORDERS -> OrdersScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onOpenOrder = { selectedOrderId = it }
                    )

                    AdminTab.CUSTOMERS -> CustomersScreen(
                        uiState = uiState,
                        viewModel = viewModel,
                        onOpenOrder = { selectedOrderId = it }
                    )

                    AdminTab.STORE_CONTROL -> StoreControlScreen(
                        uiState = uiState,
                        viewModel = viewModel
                    )

                    AdminTab.ADD_PRODUCT -> AddProductScreen(
                        viewModel = viewModel,
                        onNavigateBack = { selectedTab = AdminTab.PRODUCTS }
                    )
                }
            }
        }
    }

    // نمایش صفحه‌ی جزئیات سفارش به‌صورت overlay تمام‌صفحه روی تب فعلی، با یک
    // اسلاید+فید ملایم به‌جای ظاهر/ناپدید شدن ناگهانی. این‌جا چون باید روی هر
    // تبی (داشبورد/سفارشات) قابل باز شدن باشه، به‌جای تب، یک state جدا
    // (selectedOrderId) نگه می‌داریم.
    val ordersById by remember { derivedStateOf { uiState.orders.associateBy { it.id } } }
    val openOrder = selectedOrderId?.let { orderId -> ordersById[orderId] }
    // «orderId پیدا نشد» فقط وقتی معنی‌دار قابل‌اعتماده که سفارش‌ها واقعاً حداقل یک‌بار لود شده
    // باشن. uiState.orders تا وقتی repository.orders برای اولین‌بار subscribe/emit بشه خالیه؛
    // اگه یک پوش «سفارش جدید» درست بعد از باز کردن اپ از حالت بسته لمس بشه، pendingOrderId ست
    // می‌شه ولی uiState.orders هنوز خالیه - این افکت قبلاً بدون قید، selectedOrderId رو بلافاصله
    // null می‌کرد (چون openOrder موقتاً null بود)، یعنی باز شدن سفارش از روی پوش با شرایط رقابتی
    // بی‌صدا شکست می‌خورد. حالا فقط بعد از اولین بار غیرخالی شدن لیست سفارش‌ها این پاک‌سازی مجازه.
    var ordersEverLoaded by remember { mutableStateOf(false) }
    LaunchedEffect(uiState.orders) {
        if (uiState.orders.isNotEmpty()) ordersEverLoaded = true
    }
    if (selectedOrderId != null && openOrder == null && ordersEverLoaded) {
        LaunchedEffect(selectedOrderId) { selectedOrderId = null }
    }
    AnimatedVisibility(
        visible = openOrder != null,
        enter = slideInHorizontally(animationSpec = tween(220)) { fullWidth -> fullWidth / 6 } + fadeIn(tween(220)),
        exit = slideOutHorizontally(animationSpec = tween(180)) { fullWidth -> fullWidth / 6 } + fadeOut(tween(180))
    ) {
        openOrder?.let { lightOrder ->
            // uiState.orders سبکه (items/metaData خالی - نگاه کن به Mappers.kt
            // OrderEntity.toDomainLight). items/metaData رو فقط یک‌بار به‌ازای هر شناسه‌ی
            // سفارش می‌گیریم (نه با هر recomposition)؛ بقیه‌ی فیلدها (status و ...) هر بار از
            // خودِ lightOrder تازه merge می‌شن - وگرنه اگه توی همین صفحه وضعیت سفارش عوض بشه
            // (produceState با همون id دوباره اجرا نمی‌شد)، صفحه وضعیت قدیمی رو نشون می‌داد.
            var orderDetailPart by remember(lightOrder.id) { mutableStateOf<OrderSummary?>(null) }
            LaunchedEffect(lightOrder.id) { orderDetailPart = viewModel.orderDetail(lightOrder.id) }
            val order = orderDetailPart?.let { lightOrder.copy(items = it.items, metaData = it.metaData) } ?: lightOrder
            OrderDetailScreen(
                order = order,
                products = uiState.products,
                viewModel = viewModel,
                onBack = { selectedOrderId = null }
            )
        }
    }
}

@Composable
fun AdminBottomNavigationBar(
    selectedTab: AdminTab,
    onTabSelected: (AdminTab) -> Unit,
    pendingOrdersCount: Int,
    modifier: Modifier = Modifier
) {
    NavigationBar(
        modifier = modifier,
        containerColor = MaterialTheme.colorScheme.surface
    ) {
        AdminTab.entries.forEach { tab ->
            NavigationBarItem(
                selected = selectedTab == tab,
                onClick = { onTabSelected(tab) },
                // قبلاً اینجا colors صریح نبود، پس NavigationBarItem از پیش‌فرض Material3
                // استفاده می‌کرد که indicator/آیکون تبِ انتخاب‌شده رو از رنگ secondary (فیروزه‌ای
                // کم‌رنگ) می‌گرفت - در حالی که رنگ اصلی هویت اپ (Primary) آبیه. این ناهماهنگی
                // دقیقاً همون چیزی بود که به‌نظر «هاور منو» کدر/نامرتب می‌اومد؛ الان صریح از
                // آبی اصلی برای تب انتخاب‌شده استفاده می‌شه تا با بقیه‌ی اپ یکدست باشه.
                colors = NavigationBarItemDefaults.colors(
                    selectedIconColor = JLuxeColors.Primary,
                    selectedTextColor = JLuxeColors.Primary,
                    indicatorColor = JLuxeColors.PrimaryContainer,
                    unselectedIconColor = JLuxeColors.Gray400,
                    unselectedTextColor = JLuxeColors.Gray500
                ),
                icon = {
                    if (tab == AdminTab.ORDERS && pendingOrdersCount > 0) {
                        BadgedBox(
                            badge = {
                                Badge {
                                    Text(text = pendingOrdersCount.toString())
                                }
                            }
                        ) {
                            Icon(
                                imageVector = tab.icon,
                                contentDescription = tab.title
                            )
                        }
                    } else {
                        Icon(
                            imageVector = tab.icon,
                            contentDescription = tab.title
                        )
                    }
                },
                label = {
                    Text(
                        text = tab.title,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            )
        }
    }
}

enum class AdminTab(
    val title: String,
    val icon: ImageVector
) {
    DASHBOARD(title = "خانه", icon = Icons.Default.Home),
    PRODUCTS(title = "محصولات", icon = Icons.Default.Inventory2),
    ORDERS(title = "سفارشات", icon = Icons.AutoMirrored.Filled.ReceiptLong),
    CUSTOMERS(title = "مشتریان", icon = Icons.Default.People),
    STORE_CONTROL(title = "تنظیمات", icon = Icons.Default.Settings),
    ADD_PRODUCT(title = "افزودن", icon = Icons.Default.AddCircle);
}
