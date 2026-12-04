package ir.jluxe.admin.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import ir.jluxe.admin.ui.BANNER_TEXT_SIZE_DEFAULT
import ir.jluxe.admin.ui.BANNER_TEXT_SIZE_MAX
import ir.jluxe.admin.ui.BANNER_TEXT_SIZE_MIN
import ir.jluxe.admin.ui.renderTextBanner
import ir.jluxe.admin.ui.saveBannerAndGetUri
import ir.jluxe.admin.ui.AdminUiState
import ir.jluxe.admin.ui.MainViewModel
import ir.jluxe.admin.ui.components.*
import ir.jluxe.admin.ui.theme.JLuxeColors

/**
 * ⚠️ توجه: نسخه‌ی قبلی این صفحه بر پایه‌ی یک StoreSettings خیلی غنی‌تر
 * (پذیرش سفارش، نمایش ناموجودها، ثبت‌نام، اطلاع‌رسانی‌ها، حالت تعمیرات و ...)
 * نوشته شده بود که دیگه در AdminUiState/MainViewModel فعلی وجود ندارن.
 * فعلاً این صفحه فقط با چیزی که واقعاً در دسترسه (isStoreClosed / storeNotice)
 * کار می‌کنه. اگر می‌خوای بقیه‌ی تنظیمات برگردن، باید اول فیلدهای متناظرشون
 * به AdminRepository / AdminUiState / MainViewModel اضافه بشه.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun StoreControlScreen(
    uiState: AdminUiState,
    viewModel: MainViewModel
) {
    val context = LocalContext.current

    // باگ واقعی گزارش‌شده: این صفحه «فروشگاه باز است» نشون می‌داد درحالی‌که فروشگاه واقعی
    // (طبق فیلتر woocommerce_is_purchasable روی سرور) بسته و غیرقابل‌خرید بود - چون وضعیت
    // محلی فقط وقتی آپدیت می‌شد که خودِ همین اپ فروشگاه رو باز/بسته کنه، نه با خوندن وضعیت
    // واقعی سرور. با باز شدن این صفحه، وضعیت واقعی از سرور تازه می‌شه.
    LaunchedEffect(Unit) { viewModel.refreshStoreLock() }

    var pickedNotificationImage by remember { mutableStateOf<android.net.Uri?>(null) }
    val notificationImagePicker = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        if (uri != null) {
            pickedNotificationImage = uri
            viewModel.updateNotificationImage(context, uri, "عکس آپلودی")
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "کنترل فروشگاه",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = if (uiState.isStoreClosed) "فروشگاه بسته است" else "فروشگاه باز است",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (uiState.isStoreClosed) JLuxeColors.Danger else JLuxeColors.Success
                        )
                    }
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
        }
    ) { paddingValues ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(JLuxeColors.Background)
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            SectionHeader(title = "وضعیت فروشگاه", icon = Icons.Default.Storefront)

            JLuxeCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text(
                            text = if (uiState.isStoreClosed) "فروشگاه بسته است" else "فروشگاه باز است",
                            style = MaterialTheme.typography.bodyLarge,
                            fontWeight = FontWeight.Medium
                        )
                        Text(
                            text = if (uiState.isStoreClosed)
                                "سفارش‌گیری متوقف شده است"
                            else
                                "مشتریان می‌توانند سفارش دهند",
                            style = MaterialTheme.typography.bodySmall,
                            color = JLuxeColors.TextSecondary
                        )
                    }

                    Switch(
                        checked = !uiState.isStoreClosed,
                        onCheckedChange = { open -> viewModel.setStoreClosed(!open) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = JLuxeColors.Success,
                            checkedTrackColor = JLuxeColors.SuccessContainer
                        )
                    )
                }
            }

            // جدا از وضعیت باز/بسته‌ی بالا - این تصویر بنر
            // اطلاعیه‌ی بالای سایته (custom_theme_options[notification_image] تو تنظیمات
            // قالب Boom) - یک فیلد کاملاً بی‌ربط که سایت (چون SPA‌ه) به‌صورت عکس نمایشش می‌ده.
            SectionHeader(title = "تصویر اطلاعیه‌ی بالای سایت", icon = Icons.Default.Image)

            var bannerMode by remember { mutableStateOf(0) } // 0 = انتخاب عکس آماده، 1 = نوشتن متن
            var bannerText by remember { mutableStateOf("") }
            var bannerColor by remember { mutableStateOf(JLuxeColors.Primary) }
            var bannerTextColor by remember { mutableStateOf(Color.White) }
            var bannerTextSize by remember { mutableFloatStateOf(BANNER_TEXT_SIZE_DEFAULT) }
            val savedBanners by viewModel.savedBanners.collectAsState()

            JLuxeCard {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(
                        text = "این عکس بالای همه‌ی صفحات سایت نمایش داده می‌شود (مثلاً بنر تخفیف یا اطلاع‌رسانی). جدا از پیام فروشگاه بالاست.",
                        style = MaterialTheme.typography.bodySmall,
                        color = JLuxeColors.TextSecondary
                    )

                    TabRow(selectedTabIndex = bannerMode) {
                        Tab(selected = bannerMode == 0, onClick = { bannerMode = 0 }, text = { Text("انتخاب عکس آماده") })
                        Tab(selected = bannerMode == 1, onClick = { bannerMode = 1 }, text = { Text("نوشتن متن") })
                    }

                    if (bannerMode == 0) {
                        pickedNotificationImage?.let { uri ->
                            AsyncImage(
                                model = uri,
                                contentDescription = "پیش‌نمایش تصویر اطلاعیه",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(80.dp)
                                    .clip(MaterialTheme.shapes.medium),
                                contentScale = ContentScale.Crop
                            )
                        }
                        JLuxeButton(
                            text = if (pickedNotificationImage == null) "انتخاب و آپلود تصویر" else "انتخاب تصویر دیگر",
                            icon = Icons.Default.Image,
                            onClick = { notificationImagePicker.launch("image/*") },
                            style = JLuxeButtonStyle.OUTLINED,
                            fullWidth = true
                        )
                    } else {
                        Text(
                            "متنی که می‌نویسی به‌صورت یک عکس بنر (با پس‌زمینه‌ی رنگی) ساخته و آپلود می‌شه - چون سایت فقط عکس قبول می‌کنه، نه متن خام.",
                            style = MaterialTheme.typography.labelSmall,
                            color = JLuxeColors.TextTertiary
                        )
                        OutlinedTextField(
                            value = bannerText,
                            onValueChange = { bannerText = it },
                            modifier = Modifier.fillMaxWidth(),
                            placeholder = { Text("مثلاً: تخفیف ویژه تا پایان هفته") },
                            minLines = 2,
                            maxLines = 3
                        )
                        ColorPickerSection(label = "رنگ پس‌زمینه", selectedColor = bannerColor, onColorChange = { bannerColor = it })
                        ColorPickerSection(label = "رنگ متن", selectedColor = bannerTextColor, onColorChange = { bannerTextColor = it })
                        Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                            Text(
                                "اندازه‌ی متن (${bannerTextSize.toInt()}) - چون سایت رو موبایل و دسکتاپ این عکس رو با نسبت متفاوتی نشون می‌ده، خودت با توجه به سایت واقعی تنظیم کن.",
                                style = MaterialTheme.typography.labelMedium,
                                color = JLuxeColors.TextSecondary
                            )
                            Slider(
                                value = bannerTextSize,
                                onValueChange = { bannerTextSize = it },
                                valueRange = BANNER_TEXT_SIZE_MIN..BANNER_TEXT_SIZE_MAX
                            )
                        }
                        if (bannerText.isNotBlank()) {
                            val previewBitmap = remember(bannerText, bannerColor, bannerTextColor, bannerTextSize) {
                                renderTextBanner(context, bannerText, bannerColor.toArgb(), bannerTextColor.toArgb(), bannerTextSize)
                            }
                            Image(
                                bitmap = previewBitmap.asImageBitmap(),
                                contentDescription = "پیش‌نمایش بنر متنی",
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(60.dp)
                                    .clip(MaterialTheme.shapes.medium),
                                contentScale = ContentScale.Crop
                            )
                        }
                        JLuxeButton(
                            text = "ساخت و آپلود بنر",
                            icon = Icons.Default.Image,
                            enabled = bannerText.isNotBlank(),
                            onClick = {
                                val bitmap = renderTextBanner(context, bannerText, bannerColor.toArgb(), bannerTextColor.toArgb(), bannerTextSize)
                                val uri = saveBannerAndGetUri(context, bitmap)
                                viewModel.updateNotificationImage(context, uri, bannerText.take(30))
                            },
                            style = JLuxeButtonStyle.OUTLINED,
                            fullWidth = true
                        )
                    }

                    if (savedBanners.isNotEmpty()) {
                        HorizontalDivider(color = JLuxeColors.Divider)
                        Text("بنرهای قبلی (لمس = استفاده‌ی مجدد)", style = MaterialTheme.typography.labelMedium, color = JLuxeColors.TextSecondary)
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.horizontalScroll(rememberScrollState())
                        ) {
                            savedBanners.forEach { banner ->
                                Box(modifier = Modifier.size(width = 100.dp, height = 60.dp)) {
                                    AsyncImage(
                                        model = banner.imageUrl,
                                        contentDescription = banner.label,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(MaterialTheme.shapes.small)
                                            .clickable { viewModel.reapplySavedBanner(banner.imageUrl) },
                                        contentScale = ContentScale.Crop
                                    )
                                    IconButton(
                                        onClick = { viewModel.deleteSavedBanner(banner.id) },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(22.dp)
                                            .background(JLuxeColors.Overlay, CircleShape)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "حذف از تاریخچه", tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            if (uiState.isBusy) {
                LoadingIndicator(message = "در حال ارسال...")
            }
        }
    }
}

// طبق برند اپ + یه دامنه‌ی رنگی متنوع‌تر (تیره/روشن/خنثی) تا هم برای پس‌زمینه هم برای متن
// گزینه‌های واقعاً متفاوتی باشه - قبلاً فقط ۶ رنگ برند بود.
// سفید/مشکی عمداً اول لیست - پرکاربردترین رنگ برای متن بنرن، قبلاً ته یه ردیف اسکرول‌شونده
// بودن و ممکن بود دیده نشن.
private val BANNER_COLOR_PALETTE = listOf(
    Color.White, Color.Black,
    JLuxeColors.Primary, JLuxeColors.PrimaryVariant, JLuxeColors.Secondary, JLuxeColors.SecondaryVariant,
    JLuxeColors.Success, JLuxeColors.Warning, JLuxeColors.Error, JLuxeColors.Gold,
    JLuxeColors.Premium, JLuxeColors.Discount, JLuxeColors.Info,
    Color(0xFF0F172A), Color(0xFF334155), Color(0xFF64748B)
)

/** یه ردیف چیپ‌های رنگ (پالت ثابت) + یک دکمه‌ی «رنگ دلخواه» که دیالوگ سه‌اسلایدری RGB باز
 * می‌کنه - برای هم رنگ پس‌زمینه هم رنگ متن بنر استفاده می‌شه (طبق درخواست کاربر که رنگ متن
 * قبلاً اصلاً قابل‌تغییر نبود و پس‌زمینه فقط ۶ گزینه داشت). */
@Composable
private fun ColorPickerSection(label: String, selectedColor: Color, onColorChange: (Color) -> Unit) {
    var showCustomDialog by remember { mutableStateOf(false) }
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Text(label, style = MaterialTheme.typography.labelMedium, color = JLuxeColors.TextSecondary)
        Row(
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            modifier = Modifier.horizontalScroll(rememberScrollState())
        ) {
            BANNER_COLOR_PALETTE.forEach { color ->
                ColorSwatch(color = color, selected = color == selectedColor, onClick = { onColorChange(color) })
            }
            Box(
                modifier = Modifier
                    .size(36.dp)
                    .clip(CircleShape)
                    .background(
                        Brush.sweepGradient(
                            listOf(Color.Red, Color.Yellow, Color.Green, Color.Cyan, Color.Blue, Color.Magenta, Color.Red)
                        )
                    )
                    .clickable { showCustomDialog = true },
                contentAlignment = Alignment.Center
            ) {
                Icon(Icons.Default.Colorize, contentDescription = "رنگ دلخواه", tint = Color.White, modifier = Modifier.size(16.dp))
            }
        }
    }
    if (showCustomDialog) {
        CustomColorDialog(
            initialColor = selectedColor,
            onDismiss = { showCustomDialog = false },
            onConfirm = {
                onColorChange(it)
                showCustomDialog = false
            }
        )
    }
}

@Composable
private fun ColorSwatch(color: Color, selected: Boolean, onClick: () -> Unit) {
    Box(
        modifier = Modifier
            .size(36.dp)
            .clip(CircleShape)
            .background(color)
            // بدون این حاشیه‌ی نازک همیشگی، رنگ سفید (که تازه اضافه شد) رو پس‌زمینه‌ی روشن
            // کارت عملاً نامرئی بود - فقط رنگ انتخاب‌شده حاشیه‌ی پررنگ‌تر می‌گیره.
            .border(if (selected) 2.dp else 1.dp, if (selected) JLuxeColors.Primary else JLuxeColors.CardBorder, CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        if (selected) {
            val checkColor = if (color.luminance() > 0.5f) Color.Black else Color.White
            Icon(Icons.Default.Check, contentDescription = "انتخاب‌شده", tint = checkColor, modifier = Modifier.size(18.dp))
        }
    }
}

@Composable
private fun CustomColorDialog(initialColor: Color, onDismiss: () -> Unit, onConfirm: (Color) -> Unit) {
    var r by remember { mutableFloatStateOf(initialColor.red) }
    var g by remember { mutableFloatStateOf(initialColor.green) }
    var b by remember { mutableFloatStateOf(initialColor.blue) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("رنگ دلخواه") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(48.dp)
                        .clip(MaterialTheme.shapes.small)
                        .background(Color(r, g, b))
                )
                Text("قرمز", style = MaterialTheme.typography.labelSmall, color = JLuxeColors.TextSecondary)
                Slider(value = r, onValueChange = { r = it })
                Text("سبز", style = MaterialTheme.typography.labelSmall, color = JLuxeColors.TextSecondary)
                Slider(value = g, onValueChange = { g = it })
                Text("آبی", style = MaterialTheme.typography.labelSmall, color = JLuxeColors.TextSecondary)
                Slider(value = b, onValueChange = { b = it })
            }
        },
        confirmButton = { TextButton(onClick = { onConfirm(Color(r, g, b)) }) { Text("انتخاب") } },
        dismissButton = { TextButton(onClick = onDismiss) { Text("انصراف") } }
    )
}
