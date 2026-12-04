@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ir.jluxe.admin.ui.screens

import android.Manifest
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.*
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.clickable
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import ir.jluxe.admin.domain.ProductAttributeOption
import ir.jluxe.admin.domain.ProductDraft
import ir.jluxe.admin.domain.ProductVariationDraft
import ir.jluxe.admin.ui.MainViewModel
import ir.jluxe.admin.ui.UiFormatters
import ir.jluxe.admin.ui.components.*
import ir.jluxe.admin.ui.createCaptureImageUri
import ir.jluxe.admin.ui.theme.JLuxeColors

private enum class ImagePickTarget { MAIN, GALLERY }

private enum class AddProductSection { BASIC, IMAGES, TYPE, ATTRIBUTES, PRICE_STOCK, CATEGORY_PUBLISH }

/** ورودی‌های قیمت/موجودی/عکس هر تنوع (option) از ویژگی انتخاب‌شده، قبل از تبدیل به ProductVariationDraft. */
private data class VariationInput(
    val regularPrice: String = "",
    val salePrice: String = "",
    val manageStock: Boolean = true,
    val stockQuantity: String = "",
    // ایندکس این عکس توی لیست «تصویر اصلی + گالری» بالای همین فرم - نه خودِ Uri، چون بعد از
    // آپلود باید به شناسه‌ی رسانه‌ی واقعی روی ووکامرس نگاشت بشه (AdminRepository این کار رو
    // با هم‌ایندکس‌کردن همین لیست با نتیجه‌ی آپلود انجام می‌ده).
    val imageIndex: Int? = null
) : java.io.Serializable

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AddProductScreen(
    viewModel: MainViewModel,
    onNavigateBack: () -> Unit
) {
    val uiState by viewModel.uiState.collectAsState()
    val uploadProgress by viewModel.imageUploadProgress.collectAsState()

    // چرخش صفحه/تغییر پیکربندی (تاریک/روشن، تغییر فونت، ورود به حالت split-screen) Activity رو
    // از نو می‌سازه. این فرم قبلاً همه‌جا از remember ساده استفاده می‌کرد، یعنی هر بار که همچین
    // چیزی وسط پر کردن فرم (شاید بعد از گرفتن چند عکس با دوربین) اتفاق می‌افتاد، کل ورودی کاربر
    // بی‌هیچ هشداری پاک می‌شد. فیلدهای ورودی واقعی کاربر الان rememberSaveable هستن؛ حالت‌های
    // صرفاً موقتِ UI (باز/بسته بودن دیالوگ‌ها، پیشرفتِ درحال‌انجامِ دوربین) عمداً remember ساده
    // موندن چون از دست رفتنشون موقع چرخش صفحه بی‌ضرره.
    var productName by rememberSaveable { mutableStateOf("") }
    var productSlug by rememberSaveable { mutableStateOf("") }
    var productSku by rememberSaveable { mutableStateOf("") }
    var regularPrice by rememberSaveable { mutableStateOf("") }
    var salePrice by rememberSaveable { mutableStateOf("") }
    var stockQuantity by rememberSaveable { mutableStateOf("") }
    var productDescription by rememberSaveable { mutableStateOf("") }
    var shortDescription by rememberSaveable { mutableStateOf("") }
    var selectedCategory by rememberSaveable { mutableStateOf("") }
    var selectedCategoryId by rememberSaveable { mutableStateOf<Long?>(null) }
    var selectedBrand by rememberSaveable { mutableStateOf("") }
    var selectedBrandId by rememberSaveable { mutableStateOf<Long?>(null) }

    // محصول متغیر: یک ویژگی سراسری ووکامرس (مثلاً سایز/رنگ) انتخاب می‌شه (یا یک ویژگی کاملاً
    // تازه تعریف می‌شه)، بعد چند تا از مقادیرش به‌عنوان تنوع (variation) با قیمت/موجودی/عکس
    // جدا انتخاب می‌شن.
    var productType by rememberSaveable { mutableStateOf("simple") }
    var selectedAttribute by rememberSaveable { mutableStateOf<ProductAttributeOption?>(null) }
    var showAttributeDialog by remember { mutableStateOf(false) }
    // اگه selectedAttribute==null ولی این پر باشه، یعنی کاربر داره یک ویژگی کاملاً تازه
    // (که هنوز روی ووکامرس وجود نداره) تعریف می‌کنه.
    var customAttributeName by rememberSaveable { mutableStateOf("") }
    // فیلتر جستجو روی مقادیر (options) ویژگیِ از‌قبل‌موجودِ انتخاب‌شده - برای ویژگی‌هایی با
    // مقادیر زیاد (مثلاً ۵۰ رنگ) که پیدا کردن مقدار موردنظر با چشم سخته.
    var attributeOptionSearch by remember { mutableStateOf("") }
    // مقدار تازه‌ای که کاربر می‌خواد اضافه کنه - چه ویژگی کاملاً تازه باشه چه ویژگیِ موجود که
    // این مقدار خاص هنوز بین گزینه‌هاش نیست.
    var customOptionInput by remember { mutableStateOf("") }
    var selectedVariationOptions by rememberSaveable { mutableStateOf(listOf<String>()) }
    var variationInputs by rememberSaveable { mutableStateOf(mapOf<String, VariationInput>()) }
    val isVariable = productType == "variable"
    val isNewAttribute = selectedAttribute == null && customAttributeName.isNotBlank()

    var isPublished by rememberSaveable { mutableStateOf(true) }
    var isFeatured by rememberSaveable { mutableStateOf(false) }
    var isSpecialSale by rememberSaveable { mutableStateOf(false) }
    var manageStock by rememberSaveable { mutableStateOf(true) }

    var showCategoryDialog by remember { mutableStateOf(false) }
    var showBrandDialog by remember { mutableStateOf(false) }

    // تصویر اصلی + گالری - قبلاً اصلاً UI انتخاب عکس نبود و draft.imageUrls همیشه خالی ارسال می‌شد.
    // Uri به‌تنهایی Parcelable است (rememberSaveable مستقیم پشتیبانی می‌کنه)، ولی یک List<Uri>
    // ساده به‌صورت پیش‌فرض ذخیره‌پذیر نیست - برای همین با یک Saver صریح (تبدیل به/از List<String>)
    // ذخیره می‌شه.
    val uriListSaver = remember {
        listSaver<List<Uri>, String>(save = { it.map(Uri::toString) }, restore = { it.map(Uri::parse) })
    }
    var mainImageUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var galleryImageUris by rememberSaveable(stateSaver = uriListSaver) { mutableStateOf(listOf<Uri>()) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }
    var cameraTarget by remember { mutableStateOf<ImagePickTarget?>(null) }

    val context = LocalContext.current
    val focusManager = LocalFocusManager.current

    fun addImage(target: ImagePickTarget, uri: Uri) {
        when (target) {
            ImagePickTarget.MAIN -> mainImageUri = uri
            ImagePickTarget.GALLERY -> galleryImageUris = galleryImageUris + uri
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        val uri = pendingCameraUri
        val target = cameraTarget
        if (success && uri != null && target != null) addImage(target, uri)
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val target = cameraTarget
        if (granted && target != null) {
            val uri = createCaptureImageUri(context, "product_images")
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        }
    }
    val mainGalleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let { addImage(ImagePickTarget.MAIN, it) }
    }
    val galleryMultiPickerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetMultipleContents()) { uris ->
        if (uris.isNotEmpty()) galleryImageUris = galleryImageUris + uris
    }

    fun launchCamera(target: ImagePickTarget) {
        cameraTarget = target
        cameraPermissionLauncher.launch(Manifest.permission.CAMERA)
    }

    // طبق درخواست صریح کاربر: کلیک روی «ثبت محصول» بلافاصله همین صفحه رو می‌بنده (منتظر
    // نتیجه نمی‌مونیم) - خودِ ساخت محصول (و در صورت نیاز، ساخت ویژگی/مقدار تازه قبلش) توی
    // MainViewModel.createProductFlow با viewModelScope ادامه پیدا می‌کنه (مستقل از این
    // صفحه، پس بستن صفحه لغوش نمی‌کنه) و نتیجه‌ی نهایی (موفق/ناموفق) از همون Snackbar
    // سراسری اپ (JLuxeAdminRoot) - روی هر تبی که کاربر تا اون موقع رفته باشه - نشون داده می‌شه.

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text(
                            text = "افزودن محصول جدید",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                        Text(
                            text = "ایجاد محصول در فروشگاه",
                            style = MaterialTheme.typography.bodySmall,
                            color = JLuxeColors.TextSecondary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onNavigateBack) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.ArrowForward,
                            contentDescription = "بازگشت",
                            tint = JLuxeColors.Primary
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.surface,
                    titleContentColor = JLuxeColors.TextPrimary
                )
            )
        },
        bottomBar = {
            Surface(
                shadowElevation = 8.dp,
                color = MaterialTheme.colorScheme.surface
            ) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(16.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedButton(
                        onClick = onNavigateBack,
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(
                            contentColor = JLuxeColors.TextSecondary
                        )
                    ) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text("انصراف")
                    }
                    
                    val hasAttribute = selectedAttribute != null || customAttributeName.isNotBlank()
                    val canSubmit = productName.isNotBlank() && if (isVariable) {
                        hasAttribute && selectedVariationOptions.isNotEmpty() &&
                            selectedVariationOptions.all { option ->
                                val input = variationInputs[option]
                                // قبلاً موجودی این‌جا اجباری نبود - یعنی می‌شد بدون وارد کردن
                                // عدد موجودی «ثبت محصول» رو زد؛ چون manageStock همیشه true
                                // فرستاده می‌شد، این یعنی تنوع با موجودی ۰ (ناموجود) ساخته
                                // می‌شد، بدون این‌که کاربر متوجه بشه. الان اگه مدیریت موجودی
                                // برای این تنوع روشنه، عدد موجودی هم باید صریحاً پر بشه.
                                input?.regularPrice?.isNotBlank() == true &&
                                    (input.manageStock.not() || input.stockQuantity.isNotBlank())
                            }
                    } else {
                        regularPrice.isNotBlank()
                    }

                    JLuxeButton(
                        text = "ثبت محصول",
                        onClick = {
                            val draft = ProductDraft(
                                name = productName,
                                slug = productSlug.trim(),
                                sku = productSku.trim(),
                                type = productType,
                                regularPrice = regularPrice,
                                salePrice = salePrice,
                                manageStock = manageStock,
                                stockQuantity = stockQuantity.toIntOrNull() ?: 0,
                                shortDescription = shortDescription,
                                description = productDescription,
                                status = if (isPublished) "publish" else "draft",
                                featured = isFeatured,
                                isSpecialSale = isSpecialSale,
                                imageUrls = emptyList(),
                                // اگه ویژگیِ کاملاً تازه یا مقدار جدید باشه، این‌ها هنوز id
                                // واقعی ندارن - createProductFlow (توی MainViewModel) قبل از
                                // ساخت محصول، اول این‌ها رو واقعاً روی ووکامرس می‌سازه و
                                // attributeId/attributeName واقعی رو جایگزین می‌کنه.
                                attributeId = selectedAttribute?.id,
                                attributeName = selectedAttribute?.name.orEmpty(),
                                attributeOptions = selectedVariationOptions,
                                variations = selectedVariationOptions.map { option ->
                                    val input = variationInputs[option] ?: VariationInput()
                                    ProductVariationDraft(
                                        option = option,
                                        regularPrice = input.regularPrice,
                                        salePrice = input.salePrice,
                                        manageStock = input.manageStock,
                                        stockQuantity = input.stockQuantity.toIntOrNull() ?: 0,
                                        imageIndex = input.imageIndex
                                    )
                                },
                                categoryId = selectedCategoryId,
                                brandId = selectedBrandId
                            )
                            val imageUris = listOfNotNull(mainImageUri) + galleryImageUris
                            // طبق درخواست کاربر: بلافاصله فرم رو می‌بندیم و منتظر نتیجه
                            // نمی‌مونیم - createProductFlow با viewModelScope (نه scope این
                            // صفحه) ادامه پیدا می‌کنه، پس بستن فرم عملیات رو لغو نمی‌کنه.
                            viewModel.createProductFlow(
                                context = context,
                                draft = draft,
                                imageUris = imageUris,
                                newAttributeName = if (isVariable && selectedAttribute == null) customAttributeName.trim() else null,
                                existingAttribute = if (isVariable) selectedAttribute else null
                            )
                            onNavigateBack()
                        },
                        icon = Icons.Default.Add,
                        enabled = canSubmit,
                        modifier = Modifier.weight(2f)
                    )
                }
            }
        }
    ) { paddingValues ->
        var activeSection by remember { mutableStateOf<AddProductSection?>(null) }

        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(JLuxeColors.Background)
                .padding(paddingValues)
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            SectionEntryButton(
                title = "اطلاعات اصلی",
                subtitle = productName.ifBlank { "نام، اسلاگ، کد و توضیحات محصول" },
                icon = Icons.Default.Info,
                containerColor = JLuxeColors.PrimaryContainer,
                contentColor = JLuxeColors.Primary,
                onClick = { activeSection = AddProductSection.BASIC }
            )
            SectionEntryButton(
                title = "تصاویر محصول",
                subtitle = "${listOfNotNull(mainImageUri).size + galleryImageUris.size} عکس",
                icon = Icons.Default.Image,
                containerColor = JLuxeColors.InfoContainer,
                contentColor = JLuxeColors.Info,
                onClick = { activeSection = AddProductSection.IMAGES }
            )
            SectionEntryButton(
                title = "نوع محصول",
                subtitle = if (isVariable) "متغیر (چند تنوع)" else "ساده (یک قیمت)",
                icon = Icons.Default.Widgets,
                containerColor = JLuxeColors.WarningContainer,
                contentColor = JLuxeColors.Warning,
                onClick = { activeSection = AddProductSection.TYPE }
            )
            if (isVariable) {
                SectionEntryButton(
                    title = "ویژگی و تنوع‌ها",
                    subtitle = if (selectedVariationOptions.isEmpty()) "هنوز تنوعی تعریف نشده" else "${selectedVariationOptions.size} تنوع",
                    icon = Icons.Default.Tune,
                    containerColor = JLuxeColors.SecondaryContainer,
                    contentColor = JLuxeColors.Secondary,
                    onClick = { activeSection = AddProductSection.ATTRIBUTES }
                )
            }
            if (!isVariable) {
                SectionEntryButton(
                    title = "قیمت‌گذاری و موجودی",
                    subtitle = if (regularPrice.isBlank()) "قیمت تعیین‌نشده" else UiFormatters.formatPrice(regularPrice.toDoubleOrNull() ?: 0.0),
                    icon = Icons.Default.AttachMoney,
                    containerColor = JLuxeColors.Gold.copy(alpha = 0.18f),
                    contentColor = JLuxeColors.Gold,
                    onClick = { activeSection = AddProductSection.PRICE_STOCK }
                )
            }
            SectionEntryButton(
                title = "دسته‌بندی و انتشار",
                subtitle = selectedCategory.ifBlank { "بدون دسته‌بندی" } + " — " + (if (isPublished) "منتشرشده" else "پیش‌نویس"),
                icon = Icons.Default.Category,
                containerColor = JLuxeColors.Discount.copy(alpha = 0.15f),
                contentColor = JLuxeColors.Discount,
                onClick = { activeSection = AddProductSection.CATEGORY_PUBLISH }
            )
        }

        if (activeSection == AddProductSection.BASIC) {
            ModalBottomSheet(onDismissRequest = { activeSection = null }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("اطلاعات اصلی", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        // نام محصول
                        SelectAllOutlinedTextField(
                            value = productName,
                            onValueChange = { productName = it },
                            label = { Text("نام محصول *") },
                            placeholder = { Text("مثال: گوشی Samsung Galaxy S24") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Label,
                                    contentDescription = null,
                                    tint = JLuxeColors.Primary
                                )
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) }
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            colors = jluxeTextFieldColors(),
                            singleLine = true
                        )

                        // اسلاگ (آدرس اینترنتی) - اختیاری؛ اگه خالی بمونه، ووکامرس خودش از
                        // روی نام محصول می‌سازتش. قبلاً اصلاً قابل تنظیم نبود.
                        SelectAllOutlinedTextField(
                            value = productSlug,
                            onValueChange = { productSlug = it },
                            label = { Text("آدرس اینترنتی (Slug)") },
                            placeholder = { Text("مثال: samsung-galaxy-s24 (اختیاری)") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Link,
                                    contentDescription = null,
                                    tint = JLuxeColors.Info
                                )
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) }
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )

                        // SKU
                        SelectAllOutlinedTextField(
                            value = productSku,
                            onValueChange = { productSku = it },
                            label = { Text("کد محصول (SKU)") },
                            placeholder = { Text("SAM-S24-BLK-128") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Tag,
                                    contentDescription = null,
                                    tint = JLuxeColors.Info
                                )
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) }
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            singleLine = true
                        )
                        
                        // توضیحات کوتاه
                        OutlinedTextField(
                            value = shortDescription,
                            onValueChange = { shortDescription = it },
                            label = { Text("توضیحات کوتاه") },
                            placeholder = { Text("خلاصه‌ای از ویژگی‌های محصول") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.Default.Description,
                                    contentDescription = null,
                                    tint = JLuxeColors.Secondary
                                )
                            },
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                            keyboardActions = KeyboardActions(
                                onNext = { focusManager.moveFocus(FocusDirection.Down) }
                            ),
                            modifier = Modifier.fillMaxWidth(),
                            maxLines = 3
                        )
                        
                        // توضیحات کامل
                        OutlinedTextField(
                            value = productDescription,
                            onValueChange = { productDescription = it },
                            label = { Text("توضیحات کامل") },
                            placeholder = { Text("توضیحات تکمیلی و مشخصات فنی محصول") },
                            leadingIcon = {
                                Icon(
                                    imageVector = Icons.AutoMirrored.Filled.Article,
                                    contentDescription = null,
                                    tint = JLuxeColors.Secondary
                                )
                            },
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(120.dp),
                            maxLines = 6
                        )
                    JLuxeButton(text = "تایید", onClick = { activeSection = null }, fullWidth = true)
                }
            }
        }

        if (activeSection == AddProductSection.IMAGES) {
            ModalBottomSheet(onDismissRequest = { activeSection = null }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("تصاویر محصول", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        // تصویر اصلی
                        Text("تصویر اصلی", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                        Box(
                            modifier = Modifier
                                .size(120.dp)
                                .clip(RoundedCornerShape(12.dp))
                                .background(JLuxeColors.Gray100),
                            contentAlignment = Alignment.Center
                        ) {
                            if (mainImageUri != null) {
                                AsyncImage(
                                    model = mainImageUri,
                                    contentDescription = "تصویر اصلی محصول",
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize()
                                )
                                IconButton(
                                    onClick = { mainImageUri = null },
                                    modifier = Modifier
                                        .align(Alignment.TopEnd)
                                        .size(28.dp)
                                        .background(JLuxeColors.Overlay, shape = CircleShape)
                                ) {
                                    Icon(Icons.Default.Close, contentDescription = "حذف تصویر اصلی", tint = Color.White, modifier = Modifier.size(16.dp))
                                }
                                val mainProgress = uploadProgress[mainImageUri]
                                if (mainProgress != null && mainProgress < 1f) {
                                    Box(
                                        modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(12.dp)).background(JLuxeColors.Overlay),
                                        contentAlignment = Alignment.Center
                                    ) {
                                        if (mainProgress < 0f) {
                                            Icon(Icons.Default.ErrorOutline, contentDescription = "آپلود تصویر اصلی ناموفق بود", tint = Color.White, modifier = Modifier.size(32.dp))
                                        } else {
                                            CircularProgressIndicator(progress = { mainProgress }, color = Color.White, trackColor = Color.White.copy(alpha = 0.3f), modifier = Modifier.size(36.dp), strokeWidth = 3.dp)
                                        }
                                    }
                                }
                            } else {
                                Icon(Icons.Default.AddPhotoAlternate, contentDescription = null, tint = JLuxeColors.Gray400, modifier = Modifier.size(40.dp))
                            }
                        }
                        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            CompactActionButton(
                                text = "دوربین",
                                icon = Icons.Default.CameraAlt,
                                color = JLuxeColors.Primary,
                                onClick = { launchCamera(ImagePickTarget.MAIN) },
                                modifier = Modifier.weight(1f)
                            )
                            CompactActionButton(
                                text = "گالری",
                                icon = Icons.Default.PhotoLibrary,
                                color = JLuxeColors.Info,
                                onClick = { mainGalleryLauncher.launch("image/*") },
                                modifier = Modifier.weight(1f)
                            )
                        }

                        HorizontalDivider(color = JLuxeColors.Divider)

                        // گالری تصاویر (اختیاری، چندتایی)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text("گالری (اختیاری)", style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                            IconButton(onClick = { launchCamera(ImagePickTarget.GALLERY) }) {
                                Icon(Icons.Default.CameraAlt, contentDescription = "افزودن عکس گالری با دوربین", tint = JLuxeColors.Primary)
                            }
                        }
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            // قبلاً کلید خودِ Uri بود؛ اگه کاربر یک عکس رو دوبار از گالری انتخاب کنه
                            // (content Uri یکسان)، این کلید یکتا نبود و اپ کرش می‌کرد
                            // (IllegalArgumentException: Key ... was already used). الان بر اساس
                            // ایندکس (پیش‌فرض بدون key صریح) که همیشه یکتاست.
                            itemsIndexed(galleryImageUris) { index, uri ->
                                Box(modifier = Modifier.size(72.dp)) {
                                    AsyncImage(
                                        model = uri,
                                        contentDescription = null,
                                        contentScale = ContentScale.Crop,
                                        modifier = Modifier
                                            .fillMaxSize()
                                            .clip(RoundedCornerShape(8.dp))
                                    )
                                    val galleryProgress = uploadProgress[uri]
                                    if (galleryProgress != null && galleryProgress < 1f) {
                                        Box(
                                            modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(8.dp)).background(JLuxeColors.Overlay),
                                            contentAlignment = Alignment.Center
                                        ) {
                                            if (galleryProgress < 0f) {
                                                Icon(Icons.Default.ErrorOutline, contentDescription = "آپلود این عکس ناموفق بود", tint = Color.White, modifier = Modifier.size(28.dp))
                                            } else {
                                                CircularProgressIndicator(progress = { galleryProgress }, color = Color.White, trackColor = Color.White.copy(alpha = 0.3f), modifier = Modifier.size(32.dp), strokeWidth = 3.dp)
                                            }
                                        }
                                    }
                                    IconButton(
                                        onClick = { galleryImageUris = galleryImageUris.toMutableList().apply { removeAt(index) } },
                                        modifier = Modifier
                                            .align(Alignment.TopEnd)
                                            .size(24.dp)
                                            .background(JLuxeColors.Overlay, shape = CircleShape)
                                    ) {
                                        Icon(Icons.Default.Close, contentDescription = "حذف این عکس", tint = Color.White, modifier = Modifier.size(14.dp))
                                    }
                                }
                            }
                            item {
                                Box(
                                    modifier = Modifier
                                        .size(72.dp)
                                        .clip(RoundedCornerShape(8.dp))
                                        .background(JLuxeColors.Gray100)
                                        .clickable { galleryMultiPickerLauncher.launch("image/*") },
                                    contentAlignment = Alignment.Center
                                ) {
                                    Icon(Icons.Default.Add, contentDescription = "افزودن عکس از گالری", tint = JLuxeColors.Gray500)
                                }
                            }
                        }
                    JLuxeButton(text = "تایید", onClick = { activeSection = null }, fullWidth = true)
                }
            }
        }

        if (activeSection == AddProductSection.TYPE) {
            ModalBottomSheet(onDismissRequest = { activeSection = null }) {
                Column(
                    modifier = Modifier.fillMaxWidth().padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("نوع محصول", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "ساده (یک قیمت) یا متغیر (چند تنوع مثل سایز/رنگ)",
                        style = MaterialTheme.typography.bodySmall,
                        color = JLuxeColors.TextSecondary
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(
                            selected = !isVariable,
                            onClick = { productType = "simple" },
                            label = { Text("ساده") },
                            leadingIcon = { Icon(Icons.Default.Inventory2, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier.weight(1f)
                        )
                        FilterChip(
                            selected = isVariable,
                            onClick = { productType = "variable" },
                            label = { Text("متغیر") },
                            leadingIcon = { Icon(Icons.Default.Category, contentDescription = null, modifier = Modifier.size(18.dp)) },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    JLuxeButton(text = "تایید", onClick = { activeSection = null }, fullWidth = true)
                }
            }
        }

        if (activeSection == AddProductSection.ATTRIBUTES) {
            ModalBottomSheet(onDismissRequest = { activeSection = null }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("ویژگی و تنوع‌ها", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "یک ویژگی ووکامرس رو انتخاب کن و تنوع‌هاش رو با قیمت/موجودی جدا مشخص کن",
                        style = MaterialTheme.typography.bodySmall,
                        color = JLuxeColors.TextSecondary
                    )
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                            OutlinedButton(
                                onClick = { showAttributeDialog = true },
                                modifier = Modifier.fillMaxWidth(),
                                colors = ButtonDefaults.outlinedButtonColors(
                                    contentColor = if (selectedAttribute != null) JLuxeColors.Primary else JLuxeColors.TextSecondary
                                )
                            ) {
                                Icon(Icons.Default.Tune, contentDescription = null)
                                Spacer(modifier = Modifier.width(8.dp))
                                Text(
                                    text = selectedAttribute?.name ?: "انتخاب ویژگی از ووکامرس (مثلاً رنگ)",
                                    modifier = Modifier.weight(1f),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                            }

                            // یا یک ویژگی کاملاً تازه (که هنوز روی ووکامرس وجود نداره) - مثل
                            // Products → Attributes خودِ ووکامرس. با تایپ اینجا، انتخاب بالا
                            // پاک می‌شه (این دو با هم منافات دارن).
                            SelectAllOutlinedTextField(
                                value = customAttributeName,
                                onValueChange = { value ->
                                    customAttributeName = value
                                    selectedAttribute = null
                                    selectedVariationOptions = emptyList()
                                    variationInputs = emptyMap()
                                },
                                label = { Text("یا یک ویژگی تازه بساز (مثلاً «جنس»)") },
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )

                            val attributeName = selectedAttribute?.name ?: customAttributeName.trim()

                            if (attributeName.isNotBlank()) {
                                // مقادیر از‌قبل‌موجودِ همین ویژگی (فقط وقتی ویژگیِ واقعاً
                                // موجود انتخاب شده، نه تازه) - با جستجو، چون بعضی ویژگی‌ها
                                // (مثلاً رنگ) می‌تونن ده‌ها مقدار داشته باشن.
                                if (!isNewAttribute && selectedAttribute!!.options.isNotEmpty()) {
                                    Text(
                                        "مقادیری که می‌خوای به‌عنوان تنوع محصول متغیر تعریف بشن:",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = JLuxeColors.TextSecondary
                                    )
                                    if (selectedAttribute!!.options.size > 6) {
                                        JLuxeSearchBar(
                                            query = attributeOptionSearch,
                                            onQueryChange = { attributeOptionSearch = it },
                                            placeholder = "جستجو در مقادیر ${attributeName}..."
                                        )
                                    }
                                    val filteredOptions = remember(selectedAttribute, attributeOptionSearch) {
                                        selectedAttribute!!.options.filter {
                                            attributeOptionSearch.isBlank() || it.contains(attributeOptionSearch, ignoreCase = true)
                                        }
                                    }
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        filteredOptions.forEach { option ->
                                            val isSelected = option in selectedVariationOptions
                                            FilterChip(
                                                selected = isSelected,
                                                onClick = {
                                                    selectedVariationOptions = if (isSelected) {
                                                        selectedVariationOptions - option
                                                    } else {
                                                        selectedVariationOptions + option
                                                    }
                                                    if (!isSelected && variationInputs[option] == null) {
                                                        variationInputs = variationInputs + (option to VariationInput())
                                                    }
                                                },
                                                label = { Text(option) }
                                            )
                                        }
                                    }
                                } else if (!isNewAttribute) {
                                    Text(
                                        "این ویژگی هنوز مقداری در ووکامرس نداره؛ مقدار جدید اضافه کن:",
                                        color = JLuxeColors.TextSecondary,
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }

                                // افزودن مقدار جدید - چه ویژگی کاملاً تازه باشه (که هنوز هیچ
                                // مقداری نداره) چه ویژگیِ موجودی که این مقدار خاص هنوز بینشون
                                // نیست (مثلاً رنگ تازه‌ای که هنوز تعریف نشده). موقع ثبت نهایی
                                // محصول، این مقادیر تازه واقعاً روی ووکامرس ساخته می‌شن
                                // (createAttribute برای ویژگی تازه، addAttributeTerm برای
                                // ویژگیِ موجود) - نه همین الان، تا اگه کاربر منصرف شد چیز
                                // اضافه‌ای روی ووکامرس نمونه.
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
                                        if (trimmed.isNotBlank() && trimmed !in selectedVariationOptions) {
                                            selectedVariationOptions = selectedVariationOptions + trimmed
                                            variationInputs = variationInputs + (trimmed to VariationInput())
                                            customOptionInput = ""
                                        }
                                    }) { Icon(Icons.Default.Add, contentDescription = "افزودن مقدار") }
                                }

                                if (selectedVariationOptions.isNotEmpty()) {
                                    Text(
                                        "مقادیر انتخاب‌شده:",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = JLuxeColors.TextSecondary
                                    )
                                    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        selectedVariationOptions.forEach { option ->
                                            FilterChip(
                                                selected = true,
                                                onClick = { selectedVariationOptions = selectedVariationOptions - option },
                                                label = { Text(option) },
                                                trailingIcon = { Icon(Icons.Default.Close, contentDescription = "حذف", modifier = Modifier.size(16.dp)) }
                                            )
                                        }
                                    }
                                }
                            }

                            val availableImages = remember(mainImageUri, galleryImageUris) {
                                listOfNotNull(mainImageUri) + galleryImageUris
                            }

                            selectedVariationOptions.forEach { option ->
                                val input = variationInputs[option] ?: VariationInput()
                                HorizontalDivider(color = JLuxeColors.Divider)
                                Text(option, style = MaterialTheme.typography.titleSmall, fontWeight = FontWeight.Medium)
                                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                    SelectAllOutlinedTextField(
                                        value = input.regularPrice,
                                        onValueChange = { value ->
                                            variationInputs = variationInputs + (option to input.copy(regularPrice = value.filter(Char::isDigit)))
                                        },
                                        label = { Text("قیمت اصلی") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f),
                                        singleLine = true
                                    )
                                    SelectAllOutlinedTextField(
                                        value = input.salePrice,
                                        onValueChange = { value ->
                                            variationInputs = variationInputs + (option to input.copy(salePrice = value.filter(Char::isDigit)))
                                        },
                                        label = { Text("قیمت ویژه") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.weight(1f),
                                        singleLine = true
                                    )
                                }
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.SpaceBetween,
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Text(
                                        "مدیریت موجودی این تنوع",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = JLuxeColors.TextSecondary
                                    )
                                    Switch(
                                        checked = input.manageStock,
                                        onCheckedChange = { checked ->
                                            variationInputs = variationInputs + (option to input.copy(manageStock = checked))
                                        },
                                        colors = SwitchDefaults.colors(
                                            checkedThumbColor = JLuxeColors.Primary,
                                            checkedTrackColor = JLuxeColors.PrimaryContainer
                                        )
                                    )
                                }
                                // قبلاً این تنوع همیشه manageStock=true و موجودی=۰ (پیش‌فرض
                                // خالی) به ووکامرس فرستاده می‌شد مگر این‌که کاربر خودش عدد
                                // می‌زد - چون این فیلد اجباری نبود، محصولات متغیر تازه اغلب
                                // «ناموجود» ثبت می‌شدن. الان اگه سوییچ بالا روشن باشه (پیش‌فرض)،
                                // ثبت محصول تا وقتی این عدد پر نشه غیرفعال می‌مونه (canSubmit).
                                AnimatedVisibility(visible = input.manageStock) {
                                    SelectAllOutlinedTextField(
                                        value = input.stockQuantity,
                                        onValueChange = { value ->
                                            variationInputs = variationInputs + (option to input.copy(stockQuantity = value.filter(Char::isDigit)))
                                        },
                                        label = { Text("موجودی *") },
                                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                                        modifier = Modifier.fillMaxWidth(),
                                        singleLine = true
                                    )
                                }

                                // انتخاب عکس این تنوع از همون تصویر اصلی/گالری که بالای همین
                                // فرم اضافه شده - قبلاً اصلاً امکانش نبود (هر تنوع فقط عکس
                                // خودِ محصول والد رو نشون می‌داد).
                                if (availableImages.isNotEmpty()) {
                                    Text(
                                        "عکس این تنوع (اختیاری - از عکس‌های بالا)",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = JLuxeColors.TextSecondary
                                    )
                                    LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                        itemsIndexed(availableImages) { index, uri ->
                                            val isSelected = input.imageIndex == index
                                            Box(
                                                modifier = Modifier
                                                    .size(56.dp)
                                                    .clip(RoundedCornerShape(8.dp))
                                                    .border(
                                                        width = if (isSelected) 2.dp else 1.dp,
                                                        color = if (isSelected) JLuxeColors.Primary else JLuxeColors.Divider,
                                                        shape = RoundedCornerShape(8.dp)
                                                    )
                                                    .clickable {
                                                        variationInputs = variationInputs + (option to input.copy(imageIndex = if (isSelected) null else index))
                                                    }
                                            ) {
                                                AsyncImage(
                                                    model = uri,
                                                    contentDescription = null,
                                                    contentScale = ContentScale.Crop,
                                                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(7.dp))
                                                )
                                                if (isSelected) {
                                                    Icon(
                                                        imageVector = Icons.Default.CheckCircle,
                                                        contentDescription = "انتخاب‌شده",
                                                        tint = JLuxeColors.Primary,
                                                        modifier = Modifier
                                                            .align(Alignment.TopEnd)
                                                            .size(18.dp)
                                                            .background(Color.White, CircleShape)
                                                    )
                                                }
                                            }
                                        }
                                    }
                                }
                            }
                        }
                    JLuxeButton(text = "تایید", onClick = { activeSection = null }, fullWidth = true)
                }
            }
        }

        if (activeSection == AddProductSection.PRICE_STOCK) {
            ModalBottomSheet(onDismissRequest = { activeSection = null }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)
                ) {
                    Text("قیمت‌گذاری و موجودی", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                        // قبلاً این دو فیلد کنار هم (هر کدوم نصف عرض) با هم leadingIcon و هم
                        // trailingIcon="تومان" بودن که فضای کافی برای برچسب/متن فارسی نمی‌موند
                        // و حروف روی هم می‌افتاد. الان هر فیلد تمام عرض کارت رو می‌گیره.
                        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                            // قیمت اصلی
                            SelectAllOutlinedTextField(
                                value = regularPrice,
                                onValueChange = { regularPrice = it.filter { char -> char.isDigit() } },
                                label = { Text("قیمت اصلی *") },
                                placeholder = { Text("۱۰،۰۰۰،۰۰۰") },
                                trailingIcon = {
                                    Text(
                                        text = "تومان",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = JLuxeColors.TextSecondary,
                                        modifier = Modifier.padding(end = 12.dp)
                                    )
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Next
                                ),
                                keyboardActions = KeyboardActions(
                                    onNext = { focusManager.moveFocus(FocusDirection.Down) }
                                ),
                                modifier = Modifier.fillMaxWidth(),
                                colors = jluxeTextFieldColors(),
                                singleLine = true
                            )

                            // قیمت فروش
                            SelectAllOutlinedTextField(
                                value = salePrice,
                                onValueChange = { salePrice = it.filter { char -> char.isDigit() } },
                                label = { Text("قیمت فروش (ویژه)") },
                                placeholder = { Text("۸،۵۰۰،۰۰۰") },
                                trailingIcon = {
                                    Text(
                                        text = "تومان",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = JLuxeColors.TextSecondary,
                                        modifier = Modifier.padding(end = 12.dp)
                                    )
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Done
                                ),
                                keyboardActions = KeyboardActions(
                                    onDone = { focusManager.clearFocus() }
                                ),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }
                        
                        // محاسبه درصد تخفیف
                        AnimatedVisibility(
                            visible = regularPrice.isNotBlank() && salePrice.isNotBlank()
                        ) {
                            val regular = regularPrice.toLongOrNull() ?: 0
                            val sale = salePrice.toLongOrNull() ?: 0
                            val discount = if (regular > 0 && sale > 0 && sale < regular) {
                                ((regular - sale) * 100 / regular).toInt()
                            } else 0
                            
                            if (discount > 0) {
                                Row(
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .background(
                                            color = JLuxeColors.SuccessContainer,
                                            shape = MaterialTheme.shapes.small
                                        )
                                        .padding(12.dp),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalAlignment = Alignment.CenterVertically
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.LocalOffer,
                                        contentDescription = null,
                                        tint = JLuxeColors.Success,
                                        modifier = Modifier.size(20.dp)
                                    )
                                    Text(
                                        text = "$discount% تخفیف",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Bold,
                                        color = JLuxeColors.Success
                                    )
                                }
                            }
                        }

                        HorizontalDivider(color = JLuxeColors.Divider)

                        // فروش ویژه (پرچم اختصاصی این فروشگاه - _is_special_sale - جدا از
                        // «محصول ویژه»/featured خودِ ووکامرس؛ قبلاً هیچ‌جای اپ قابل تنظیم نبود).
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.LocalOffer,
                                    contentDescription = null,
                                    tint = if (isSpecialSale) JLuxeColors.Discount else JLuxeColors.Gray400
                                )
                                Column {
                                    Text(
                                        text = "فروش ویژه",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "نمایش در بخش فروش ویژه فروشگاه",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = JLuxeColors.TextSecondary
                                    )
                                }
                            }
                            Switch(
                                checked = isSpecialSale,
                                onCheckedChange = { isSpecialSale = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = JLuxeColors.Discount,
                                    checkedTrackColor = JLuxeColors.Discount.copy(alpha = 0.25f)
                                )
                            )
                        }
                    }

                    HorizontalDivider(color = JLuxeColors.Divider)
                    Text("موجودی", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Warehouse,
                                    contentDescription = null,
                                    tint = JLuxeColors.Info
                                )
                                Column {
                                    Text(
                                        text = "مدیریت موجودی",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "فعال‌سازی کنترل انبار",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = JLuxeColors.TextSecondary
                                    )
                                }
                            }
                            Switch(
                                checked = manageStock,
                                onCheckedChange = { manageStock = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = JLuxeColors.Primary,
                                    checkedTrackColor = JLuxeColors.PrimaryContainer
                                )
                            )
                        }
                        
                        AnimatedVisibility(visible = manageStock) {
                            SelectAllOutlinedTextField(
                                value = stockQuantity,
                                onValueChange = { stockQuantity = it.filter { char -> char.isDigit() } },
                                label = { Text("تعداد موجودی") },
                                placeholder = { Text("۱۰۰") },
                                leadingIcon = {
                                    Icon(
                                        imageVector = Icons.Default.Inventory2,
                                        contentDescription = null,
                                        tint = JLuxeColors.Info
                                    )
                                },
                                trailingIcon = {
                                    Text(
                                        text = "عدد",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = JLuxeColors.TextSecondary
                                    )
                                },
                                keyboardOptions = KeyboardOptions(
                                    keyboardType = KeyboardType.Number,
                                    imeAction = ImeAction.Done
                                ),
                                modifier = Modifier.fillMaxWidth(),
                                singleLine = true
                            )
                        }
                    JLuxeButton(text = "تایید", onClick = { activeSection = null }, fullWidth = true)
                }
            }
        }

        if (activeSection == AddProductSection.CATEGORY_PUBLISH) {
            ModalBottomSheet(onDismissRequest = { activeSection = null }) {
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .verticalScroll(rememberScrollState())
                        .padding(16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Text("دسته‌بندی و انتشار", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        // انتخاب دسته‌بندی
                        OutlinedButton(
                            onClick = { showCategoryDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = if (selectedCategory.isNotBlank())
                                    JLuxeColors.Primary else JLuxeColors.TextSecondary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.Default.Category,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = selectedCategory.ifBlank { "انتخاب دسته‌بندی" },
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = null
                            )
                        }

                        // انتخاب برند
                        OutlinedButton(
                            onClick = { showBrandDialog = true },
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.outlinedButtonColors(
                                contentColor = if (selectedBrand.isNotBlank())
                                    JLuxeColors.Primary else JLuxeColors.TextSecondary
                            )
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.BrandingWatermark,
                                contentDescription = null
                            )
                            Spacer(modifier = Modifier.width(8.dp))
                            Text(
                                text = selectedBrand.ifBlank { "انتخاب برند" },
                                modifier = Modifier.weight(1f),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Icon(
                                imageVector = Icons.Default.ArrowDropDown,
                                contentDescription = null
                            )
                        }

                    HorizontalDivider(color = JLuxeColors.Divider)
                    Text("تنظیمات انتشار", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                        // منتشر شده
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Public,
                                    contentDescription = null,
                                    tint = if (isPublished) JLuxeColors.Success else JLuxeColors.Gray400
                                )
                                Column {
                                    Text(
                                        text = "منتشر شده",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "نمایش در فروشگاه",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = JLuxeColors.TextSecondary
                                    )
                                }
                            }
                            Switch(
                                checked = isPublished,
                                onCheckedChange = { isPublished = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = JLuxeColors.Success,
                                    checkedTrackColor = JLuxeColors.SuccessContainer
                                )
                            )
                        }
                        
                        HorizontalDivider(color = JLuxeColors.Gray200)
                        
                        // محصول ویژه
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Row(
                                horizontalArrangement = Arrangement.spacedBy(12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Star,
                                    contentDescription = null,
                                    tint = if (isFeatured) JLuxeColors.Warning else JLuxeColors.Gray400
                                )
                                Column {
                                    Text(
                                        text = "محصول ویژه",
                                        style = MaterialTheme.typography.titleSmall,
                                        fontWeight = FontWeight.Medium
                                    )
                                    Text(
                                        text = "نمایش در اسلایدر",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = JLuxeColors.TextSecondary
                                    )
                                }
                            }
                            Switch(
                                checked = isFeatured,
                                onCheckedChange = { isFeatured = it },
                                colors = SwitchDefaults.colors(
                                    checkedThumbColor = JLuxeColors.Warning,
                                    checkedTrackColor = JLuxeColors.WarningContainer
                                )
                            )
                        }
                    JLuxeButton(text = "تایید", onClick = { activeSection = null }, fullWidth = true)
                }
            }
        }
    }

    if (showCategoryDialog) {
        SearchableOptionSheet(
            title = "انتخاب دسته‌بندی",
            emptyHint = "دسته‌بندی‌ای موجود نیست یا هنوز از ووکامرس خونده نشده. یک دسته‌بندی تازه بساز یا از تب محصولات «بروزرسانی» بزن.",
            options = uiState.categories.map { it.id to it.name },
            onDismiss = { showCategoryDialog = false },
            onSelect = { id, name ->
                selectedCategoryId = id
                selectedCategory = name
                showCategoryDialog = false
            },
            createLabel = "یا یک دسته‌بندی تازه بساز",
            onCreateNew = { name -> viewModel.createCategory(name).let { it.id to it.name } }
        )
    }

    if (showBrandDialog) {
        SearchableOptionSheet(
            title = "انتخاب برند",
            emptyHint = "برندی موجود نیست یا هنوز از ووکامرس خونده نشده. یک برند تازه بساز یا از تب محصولات «بروزرسانی» بزن.",
            options = uiState.brands.map { it.id to it.name },
            onDismiss = { showBrandDialog = false },
            onSelect = { id, name ->
                selectedBrandId = id
                selectedBrand = name
                showBrandDialog = false
            },
            createLabel = "یا یک برند تازه بساز",
            onCreateNew = { name -> viewModel.createBrand(name).let { it.id to it.name } }
        )
    }

    if (showAttributeDialog) {
        SearchableOptionSheet(
            title = "انتخاب ویژگی",
            emptyHint = "ویژگی‌ای موجود نیست. روی آیکون بروزرسانی بالا بزن تا از ووکامرس خونده بشه.",
            options = uiState.attributes.map { it.id to it.name },
            onDismiss = { showAttributeDialog = false },
            onSelect = { id, _ ->
                val attribute = uiState.attributes.firstOrNull { it.id == id }
                if (attribute != selectedAttribute) {
                    selectedVariationOptions = emptyList()
                    variationInputs = emptyMap()
                    attributeOptionSearch = ""
                }
                selectedAttribute = attribute
                customAttributeName = ""
                showAttributeDialog = false
            },
            onRefresh = { viewModel.refreshAttributes() },
            isRefreshing = viewModel.isRefreshingAttributes.collectAsState().value
        )
    }
}

// SearchableOptionSheet به ui/components/PrettyComponents.kt منتقل شد (public) چون
// صفحه‌ی محصولات (فیلتر/تغییر قیمت گروهی بر اساس برند) هم بهش نیاز داره، نه فقط این صفحه.
