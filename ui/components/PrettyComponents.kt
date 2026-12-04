package ir.jluxe.admin.ui.components

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material.ripple.rememberRipple
import androidx.compose.material3.*
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import kotlinx.coroutines.launch
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import ir.jluxe.admin.domain.LOW_STOCK_THRESHOLD
import ir.jluxe.admin.ui.UiFormatters
import ir.jluxe.admin.ui.theme.JLuxeColors
import ir.jluxe.admin.ui.theme.JLuxeElevation


/**
 * قبلاً همه‌ی فیلدهای ورودی روی OutlinedTextFieldDefaults.colors() پیش‌فرض (بدون هیچ رنگ
 * پرشده - container کاملاً شفاف) رندر می‌شدن؛ چون کارت‌ها هم پس‌زمینه‌ی سفید دارن، مرز فیلد
 * فقط یک خط باریک خاکستری روشن بود و کاربر گزارش داد کادرها روی هم/گم به‌نظر می‌رسن. الان
 * یک پس‌زمینه‌ی خاکستریِ ملایم (JLuxeColors.SurfaceVariant) به همه‌ی فیلدها اضافه می‌شه تا
 * هر فیلد به‌عنوان یک «کادر» واقعاً از کارتِ سفید پشتش جدا دیده بشه.
 */
@Composable
fun jluxeTextFieldColors(): TextFieldColors = OutlinedTextFieldDefaults.colors(
    focusedContainerColor = JLuxeColors.SurfaceVariant,
    unfocusedContainerColor = JLuxeColors.SurfaceVariant,
    disabledContainerColor = JLuxeColors.Gray100,
    focusedBorderColor = JLuxeColors.Primary,
    unfocusedBorderColor = JLuxeColors.Gray300,
    focusedLabelColor = JLuxeColors.Primary,
    unfocusedLabelColor = JLuxeColors.TextSecondary
)

// ============================
// 0. SelectAllOutlinedTextField - فیلد متن با انتخاب خودکار همه‌ی متن موقع فوکس
// ============================
/**
 * دقیقاً مثل OutlinedTextField معمولی، با یک تفاوت: وقتی این فیلد فوکس می‌گیره (لمس می‌شه)،
 * کل متنش انتخاب می‌شه - برای فیلدهای قیمت/موجودی/نام که کاربر معمولاً می‌خواد مقدار قبلی رو
 * کامل پاک کنه و یک مقدار تازه بنویسه؛ قبلاً باید یکی‌یکی کاراکترها رو پاک می‌کرد.
 *
 * برای این‌که موقعیت cursor حین تایپ عادی خراب نشه، همگام‌سازی با `value` بیرونی فقط وقتی
 * واقعاً فرق کرده باشه انجام می‌شه (نه هر بار recomposition) - همون الگوی استاندارد پل زدن
 * بین API ساده‌ی String و TextFieldValue (که خودش selection/cursor رو هم نگه می‌داره).
 */
@Composable
fun SelectAllOutlinedTextField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: @Composable (() -> Unit)? = null,
    placeholder: @Composable (() -> Unit)? = null,
    leadingIcon: @Composable (() -> Unit)? = null,
    trailingIcon: @Composable (() -> Unit)? = null,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    keyboardActions: KeyboardActions = KeyboardActions.Default,
    singleLine: Boolean = false,
    maxLines: Int = if (singleLine) 1 else Int.MAX_VALUE,
    enabled: Boolean = true,
    colors: TextFieldColors = jluxeTextFieldColors()
) {
    var textFieldValue by remember { mutableStateOf(TextFieldValue(text = value)) }
    if (textFieldValue.text != value) {
        textFieldValue = textFieldValue.copy(text = value, selection = TextRange(value.length))
    }
    OutlinedTextField(
        value = textFieldValue,
        onValueChange = { newValue ->
            textFieldValue = newValue
            onValueChange(newValue.text)
        },
        modifier = modifier.onFocusChanged { state ->
            if (state.isFocused && textFieldValue.text.isNotEmpty()) {
                textFieldValue = textFieldValue.copy(selection = TextRange(0, textFieldValue.text.length))
            }
        },
        label = label,
        placeholder = placeholder,
        leadingIcon = leadingIcon,
        trailingIcon = trailingIcon,
        keyboardOptions = keyboardOptions,
        keyboardActions = keyboardActions,
        singleLine = singleLine,
        maxLines = maxLines,
        enabled = enabled,
        colors = colors
    )
}

// ============================
// 1. JLuxeCard - کارت اصلی
// ============================
/**
 * کارت با ظاهر «شیشه‌ای» شبیه اپل: سطح نیمه‌شفاف سفید روی پس‌زمینه‌ی روشن اپ + حاشیه‌ی
 * نوری ملایم + سایه‌ی نرم. blur واقعی پشت محتوا عمداً پیاده نشده (روی minSdk=24 پایدار/
 * ساده نیست)، ولی ترکیب شفافیت+حاشیه+سایه همون حس شیشه‌ای رو می‌ده. tonalElevation عمداً
 * صفره چون قبلاً با رنگ Primary صورتی، سطح شیشه‌ای رو کدر/رنگی می‌کرد؛ عمق فقط از shadow میاد.
 */
@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
fun JLuxeCard(
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null,
    onLongClick: (() -> Unit)? = null,
    elevation: Dp = JLuxeElevation.Level2,
    backgroundColor: Color = JLuxeColors.GlassSurface,
    borderColor: Color? = JLuxeColors.GlassBorder,
    borderWidth: Dp = 1.dp,
    contentPadding: PaddingValues = PaddingValues(16.dp),
    content: @Composable ColumnScope.() -> Unit
) {
    val shape = MaterialTheme.shapes.medium

    val baseModifier = modifier
        .fillMaxWidth()
        .shadow(elevation, shape, ambientColor = JLuxeColors.Gray400, spotColor = JLuxeColors.Gray400)
        .then(
            if (borderColor != null) {
                Modifier.border(borderWidth, borderColor, shape)
            } else Modifier
        )

    val finalModifier = if (onClick != null || onLongClick != null) {
        baseModifier.combinedClickable(
            interactionSource = remember { MutableInteractionSource() },
            indication = ripple(),
            onClick = onClick ?: {},
            onLongClick = onLongClick
        )
    } else {
        baseModifier
    }

    Surface(
        modifier = finalModifier,
        shape = shape,
        color = backgroundColor,
        tonalElevation = 0.dp
    ) {
        Column(
            modifier = Modifier.padding(contentPadding),
            content = content
        )
    }
}

// ============================
// 2. JLuxeButton - دکمه اصلی
// ============================
enum class JLuxeButtonStyle {
    PRIMARY, SECONDARY, OUTLINED, TEXT, DANGER, SUCCESS
}

@Composable
fun JLuxeButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    style: JLuxeButtonStyle = JLuxeButtonStyle.PRIMARY,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    loading: Boolean = false,
    fullWidth: Boolean = false
) {
    val containerColor = when (style) {
        JLuxeButtonStyle.PRIMARY -> JLuxeColors.Primary
        JLuxeButtonStyle.SECONDARY -> JLuxeColors.Secondary
        JLuxeButtonStyle.DANGER -> JLuxeColors.Error
        JLuxeButtonStyle.SUCCESS -> JLuxeColors.Success
        JLuxeButtonStyle.OUTLINED, JLuxeButtonStyle.TEXT -> Color.Transparent
    }
    
    val contentColor = when (style) {
        JLuxeButtonStyle.PRIMARY -> Color.White
        JLuxeButtonStyle.SECONDARY -> Color.White
        JLuxeButtonStyle.DANGER -> Color.White
        JLuxeButtonStyle.SUCCESS -> Color.White
        JLuxeButtonStyle.OUTLINED -> JLuxeColors.Primary
        JLuxeButtonStyle.TEXT -> JLuxeColors.Primary
    }
    
    val border = if (style == JLuxeButtonStyle.OUTLINED) {
        BorderStroke(1.dp, JLuxeColors.Primary)
    } else null

    Button(
        onClick = onClick,
        modifier = modifier.then(if (fullWidth) Modifier.fillMaxWidth() else Modifier),
        enabled = enabled && !loading,
        colors = ButtonDefaults.buttonColors(
            containerColor = containerColor,
            contentColor = contentColor,
            disabledContainerColor = JLuxeColors.Gray300,
            disabledContentColor = JLuxeColors.Gray600
        ),
        border = border,
        elevation = if (style == JLuxeButtonStyle.TEXT) null else ButtonDefaults.buttonElevation(
            defaultElevation = JLuxeElevation.Level2,
            pressedElevation = JLuxeElevation.Level4
        ),
        // قبلاً ۲۴dp افقی بود که توی ردیف‌های نصف‌عرض (مثلاً «پاک کردن» / «اعمال فیلتر» کنار هم)
        // فضای کافی برای متن فارسی نمی‌ذاشت.
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp)
    ) {
        if (loading) {
            CircularProgressIndicator(
                modifier = Modifier.size(20.dp),
                color = contentColor,
                strokeWidth = 2.dp
            )
        } else {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                icon?.let {
                    Icon(
                        imageVector = it,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = text,
                    style = MaterialTheme.typography.labelLarge,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

// ============================
// 3. StatCard - کارت آمار (Dashboard)
// ============================
@Composable
fun StatCard(
    title: String,
    value: String,
    icon: ImageVector,
    iconBackgroundColor: Color,
    iconTint: Color = Color.White,
    subtitle: String? = null,
    trend: String? = null,
    trendPositive: Boolean = true,
    modifier: Modifier = Modifier,
    onClick: (() -> Unit)? = null
) {
    JLuxeCard(
        // قبلاً هر StatCard فقط به اندازه‌ی محتوای خودش قد می‌گرفت؛ توی یک Row با weight(1f)
        // (فقط هم‌عرض) اگه مقدار یکی طولانی‌تر بود و به خط دوم می‌رفت، اون کارت از بقیه‌ی
        // کارت‌های همون ردیف بلندتر می‌شد. حالا با fillMaxHeight() + مادر Row که
        // IntrinsicSize.Min داره، همه‌ی کارت‌های یک ردیف هم‌قد می‌مونن.
        modifier = modifier.fillMaxHeight(),
        onClick = onClick,
        elevation = JLuxeElevation.Level3,
        contentPadding = PaddingValues(12.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.Top
        ) {
            // محتوای متنی
            Column(
                modifier = Modifier.weight(1f),
                verticalArrangement = Arrangement.spacedBy(2.dp)
            ) {
                Text(
                    text = title,
                    style = MaterialTheme.typography.bodySmall,
                    color = JLuxeColors.TextSecondary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                Text(
                    text = value,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = JLuxeColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )

                subtitle?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.labelSmall,
                        color = JLuxeColors.TextTertiary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }

                trend?.let {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (trendPositive) Icons.AutoMirrored.Filled.TrendingUp else Icons.AutoMirrored.Filled.TrendingDown,
                            contentDescription = null,
                            tint = if (trendPositive) JLuxeColors.Success else JLuxeColors.Error,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = it,
                            style = MaterialTheme.typography.labelSmall,
                            color = if (trendPositive) JLuxeColors.Success else JLuxeColors.Error,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // آیکون
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .background(iconBackgroundColor),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon,
                    contentDescription = null,
                    tint = iconTint,
                    modifier = Modifier.size(22.dp)
                )
            }
        }
    }
}

// ============================
// 4. OrderCard - کارت سفارش
// ============================
@Composable
fun OrderCard(
    orderNumber: String,
    customerName: String,
    totalPrice: String,
    status: String,
    statusColor: Color,
    date: String,
    itemCount: Int,
    modifier: Modifier = Modifier,
    selectionMode: Boolean = false,
    isSelected: Boolean = false,
    onLongClick: (() -> Unit)? = null,
    // اقدام سریع تغییر وضعیت با یک لمس، مستقیم از داخل کارت (بدون باز کردن جزئیات سفارش و
    // منوی کشویی) - فقط وقتی برای وضعیت فعلی سفارش یک «قدم بعدی منطقی» تعریف شده باشه نشون
    // داده می‌شه.
    quickActionLabel: String? = null,
    onQuickAction: (() -> Unit)? = null,
    // true یعنی یک تغییر روی این سفارش (وضعیت/کد رهگیری) به‌خاطر بی‌اینترنتی هنوز صف‌شده و
    // منتظر ارسال خودکاره - نگاه کن به سند طراحی «صف نوشتن آفلاین».
    isPendingSync: Boolean = false,
    onClick: () -> Unit
) {
    JLuxeCard(
        modifier = modifier,
        onClick = onClick,
        onLongClick = onLongClick,
        elevation = JLuxeElevation.Level2,
        // موقع حالت انتخاب چندتایی، حاشیه‌ی رنگی نشون می‌ده کدوم کارت انتخاب شده - جایگزین
        // چک‌باکس مجزا چون اینجا JLuxeCard خودش یک حاشیه‌ی ثابت (borderColor) داره که
        // نمی‌خوایم دوتا حاشیه‌ی روی‌هم داشته باشیم.
        borderColor = if (selectionMode && isSelected) JLuxeColors.Primary else JLuxeColors.GlassBorder,
        borderWidth = if (selectionMode && isSelected) 2.dp else 1.dp,
        contentPadding = PaddingValues(16.dp)
    ) {
        // هدر
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (selectionMode) {
                    Icon(
                        imageVector = if (isSelected) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                        contentDescription = if (isSelected) "انتخاب‌شده" else "انتخاب‌نشده",
                        tint = if (isSelected) JLuxeColors.Primary else JLuxeColors.Gray400,
                        modifier = Modifier.size(20.dp)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.Receipt,
                        contentDescription = null,
                        tint = JLuxeColors.Primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Text(
                    text = orderNumber,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = JLuxeColors.TextPrimary
                )
                if (isPendingSync) {
                    Icon(
                        imageVector = Icons.Default.CloudOff,
                        contentDescription = "در انتظار ارسال - بدون اینترنت",
                        tint = JLuxeColors.Gray500,
                        modifier = Modifier.size(16.dp)
                    )
                }
            }

            // وضعیت - قبلاً یک pill کم‌رنگ (۱۰٪ شفافیت رنگ روی متن) بود؛ طبق نمونه‌ی مرجع
            // (بج‌های توپر با متن سفید) و درخواست «رنگ‌های زنده‌تر»، الان توپره.
            Surface(
                color = statusColor,
                shape = RoundedCornerShape(50),
                modifier = Modifier.padding(0.dp)
            ) {
                Text(
                    text = status,
                    style = MaterialTheme.typography.labelSmall,
                    color = Color.White,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp)
                )
            }
        }
        
        Spacer(modifier = Modifier.height(12.dp))
        
        // جزئیات
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            OrderDetailRow(
                icon = Icons.Default.Person,
                label = "مشتری",
                value = customerName
            )
            OrderDetailRow(
                icon = Icons.Default.ShoppingCart,
                label = "تعداد کالا",
                value = "$itemCount قلم"
            )
            OrderDetailRow(
                icon = Icons.Default.Schedule,
                label = "تاریخ",
                value = date
            )
        }
        
        HorizontalDivider(
            modifier = Modifier.padding(vertical = 12.dp),
            color = JLuxeColors.Divider
        )
        
        // فوتر (قیمت)
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = "مبلغ کل:",
                style = MaterialTheme.typography.bodyMedium,
                color = JLuxeColors.TextSecondary
            )
            Text(
                text = totalPrice,
                style = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
                color = JLuxeColors.Primary
            )
        }

        if (!selectionMode && quickActionLabel != null && onQuickAction != null) {
            Spacer(modifier = Modifier.height(12.dp))
            JLuxeButton(
                text = quickActionLabel,
                onClick = onQuickAction,
                style = JLuxeButtonStyle.SECONDARY,
                modifier = Modifier.fillMaxWidth()
            )
        }
    }
}

@Composable
private fun OrderDetailRow(
    icon: ImageVector,
    label: String,
    value: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = JLuxeColors.TextTertiary,
            modifier = Modifier.size(16.dp)
        )
        // قبلاً عرض لیبل با یه 60.dp ثابت تعیین می‌شد که روی صفحه‌های بزرگ‌تر
        // (مثل Galaxy S23 Ultra) نامتناسب می‌شد؛ حالا با weight نسبت به عرض واقعی می‌گیره.
        Text(
            text = "$label:",
            style = MaterialTheme.typography.bodySmall,
            color = JLuxeColors.TextSecondary,
            modifier = Modifier.weight(0.32f)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.bodyMedium,
            color = JLuxeColors.TextPrimary,
            fontWeight = FontWeight.Medium,
            modifier = Modifier.weight(0.68f)
        )
    }
}

// ============================
// 4b. PriceTag - قیمت با احتساب قیمت ویژه
// ============================
/**
 * وقتی قیمت ویژه (sale price) معتبر و کمتر از قیمت اصلیه، قیمت ویژه رو پررنگ
 * و قیمت اصلی رو با خط‌خورده نشون می‌ده؛ در غیر این صورت فقط قیمت اصلی.
 * قبلاً همه‌جا فقط regularPrice نشون داده می‌شد و salePrice نادیده گرفته می‌شد.
 */
@Composable
fun PriceTag(
    regularPrice: Double,
    salePrice: Double?,
    modifier: Modifier = Modifier,
    priceStyle: androidx.compose.ui.text.TextStyle = MaterialTheme.typography.titleMedium
) {
    val hasDiscount = salePrice != null && salePrice > 0 && salePrice < regularPrice
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = UiFormatters.formatPrice(if (hasDiscount) salePrice!! else regularPrice),
            style = priceStyle,
            fontWeight = FontWeight.Bold,
            color = JLuxeColors.Primary
        )
        if (hasDiscount) {
            Text(
                text = UiFormatters.formatPrice(regularPrice),
                style = MaterialTheme.typography.bodySmall,
                color = JLuxeColors.TextTertiary,
                textDecoration = TextDecoration.LineThrough
            )
        }
    }
}

// ============================
// 4c. CompactActionButton - دکمه‌ی فشرده برای فضاهای نصف‌عرض (کارت‌ها)
// ============================
/**
 * OutlinedButton معمولی با contentPadding پیش‌فرض متریال (۲۴dp افقی) توی جایی که فقط نصف
 * عرض کارت در اختیار داره جا نمی‌شه و متن فارسی بریده/تودرتو می‌شه. این نسخه padding خیلی
 * کمتر و maxLines=1 + ellipsis داره تا در هر عرضی درست نمایش داده بشه.
 */
@Composable
fun CompactActionButton(
    text: String,
    icon: ImageVector,
    color: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    OutlinedButton(
        onClick = onClick,
        modifier = modifier.heightIn(min = 40.dp),
        colors = ButtonDefaults.outlinedButtonColors(contentColor = color),
        border = BorderStroke(1.dp, color),
        contentPadding = PaddingValues(horizontal = 6.dp, vertical = 8.dp)
    ) {
        Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(16.dp))
        Spacer(modifier = Modifier.width(4.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

// ============================
// 5. ProductCard - کارت محصول
// ============================
@Composable
fun ProductCard(
    name: String,
    regularPrice: Double,
    salePrice: Double?,
    stock: Int,
    stockUnlimited: Boolean = false,
    category: String,
    isVariable: Boolean = false,
    imageUrl: String?,
    isActive: Boolean,
    modifier: Modifier = Modifier,
    onEdit: () -> Unit,
    onViewOnSite: (() -> Unit)? = null,
    onEditInWordPress: (() -> Unit)? = null,
    onDelete: (() -> Unit)? = null
) {
    JLuxeCard(
        // قبلاً ProductCard فقط به اندازه‌ی محتوای خودش قد می‌گرفت؛ توی گرید Adaptive وقتی
        // یک کارت متن بلندتر/کوتاه‌تر داشت، قد کارت‌های همون ردیف نابرابر می‌شد. صفحه‌ی
        // گرید (ProductsScreen) روی modifier این تابع یک fillMaxHeight() اضافه می‌کنه که
        // باعث می‌شه Surface این کارت به اندازه‌ی قدبلندترین کارت همون ردیف کشیده بشه.
        // عمداً fillMaxHeight داخل خود این تابع اعمال نشده چون در حالت لیستی (تک‌ستونه)
        // ارتفاع بی‌نهایته و fillMaxHeight اونجا کرش می‌کنه.
        modifier = modifier,
        onClick = onEdit,
        elevation = JLuxeElevation.Level2,
        contentPadding = PaddingValues(0.dp)
    ) {
        Column {
            // تصویر محصول - قبلاً کارت یک ردیف کامل دکمه‌ی «ویرایش/مشاهده در سایت» زیر متن
            // داشت که همراه با فاصله‌های زیاد بین اسم/دسته/قیمت، کارت رو خیلی کشیده و با
            // فضای خالی زیاد می‌کرد. حالا کل کارت با لمس، صفحه‌ی ویرایش رو باز می‌کنه (دیگه
            // دکمه‌ی جدا لازم نیست) و «مشاهده در سایت» فقط یک آیکون کوچیک روی خود تصویره.
            //
            // قبلاً ارتفاع تصویر یک عدد ثابت (120.dp) بود در حالی که عرض کارت بسته به تعداد
            // ستون گرید (GridCells.Adaptive) متغیره؛ یعنی نسبت تصویر بسته به عرض صفحه از
            // مربع تا مستطیل کشیده در نوسان بود. با aspectRatio همیشه یک نسبت ثابت داره -
            // مستقل از عرض واقعی کارت - و چون ContentScale.Crop عکس اصلی رو (با هر نسبتی)
            // می‌بره توی همون فضا، شکل جعبه‌ی تصویر همیشه برای همه‌ی محصولات یکسانه. عدد
            // 4f/3f (به‌جای مربع کامل 1f) رو عمداً انتخاب کردیم چون مربع کامل توی گرید
            // دوستونه کارت رو خیلی بلند می‌کرد؛ این یکی کوتاه‌تر و جمع‌وجورتره.
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(4f / 3f)
                    .background(JLuxeColors.Gray100),
                contentAlignment = Alignment.Center
            ) {
                if (!imageUrl.isNullOrBlank()) {
                    AsyncImage(
                        // ImageLoader سراسری (JLuxeAdminApplication) از قبل crossfade(true) داره؛
                        // ساختن ImageRequest جدا اینجا فقط یک تخصیص بی‌دلیل روی هر recomposition
                        // بود - چون هیچ پارامتر دیگه‌ای غیر از data/crossfade نداشت، مدل خام کافیه.
                        model = imageUrl,
                        contentDescription = name,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                        error = rememberVectorPainter(Icons.Default.BrokenImage),
                        placeholder = rememberVectorPainter(Icons.Default.Image)
                    )
                } else {
                    Icon(
                        imageVector = Icons.Default.BrokenImage,
                        contentDescription = null,
                        tint = JLuxeColors.Gray400,
                        modifier = Modifier.size(64.dp)
                    )
                }

                // بج وضعیت - قبلاً گوشه‌ی بالا-راست بود که حالا محل دکمه‌ی حذفه، برد پایین.
                if (!isActive) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomStart)
                            .padding(8.dp),
                        color = JLuxeColors.Error,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = "غیرفعال",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                // بج موجودی کم - برای این‌که مدیر فروشگاه بدون باز کردن هر محصول متوجه بشه
                // کدوم‌ها دارن تموم می‌شن (زیر LOW_STOCK_THRESHOLD ولی هنوز ناموجود نیستن).
                if (!stockUnlimited && stock in 1..LOW_STOCK_THRESHOLD) {
                    Surface(
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .padding(8.dp),
                        color = JLuxeColors.Warning,
                        shape = MaterialTheme.shapes.small
                    ) {
                        Text(
                            text = "موجودی کم: $stock",
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }

                if (onViewOnSite != null || onEditInWordPress != null) {
                    Row(
                        modifier = Modifier.align(Alignment.TopStart).padding(6.dp),
                        horizontalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        if (onViewOnSite != null) {
                            IconButton(
                                onClick = onViewOnSite,
                                modifier = Modifier
                                    .size(30.dp)
                                    .background(JLuxeColors.Overlay, shape = CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.OpenInBrowser,
                                    contentDescription = "مشاهده در سایت",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                        if (onEditInWordPress != null) {
                            IconButton(
                                onClick = onEditInWordPress,
                                modifier = Modifier
                                    .size(30.dp)
                                    .background(JLuxeColors.Overlay, shape = CircleShape)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Edit,
                                    contentDescription = "ویرایش در وردپرس",
                                    tint = Color.White,
                                    modifier = Modifier.size(16.dp)
                                )
                            }
                        }
                    }
                }

                if (onDelete != null) {
                    IconButton(
                        onClick = onDelete,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .padding(6.dp)
                            .size(30.dp)
                            .background(JLuxeColors.Overlay, shape = CircleShape)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Delete,
                            contentDescription = "حذف محصول",
                            tint = Color.White,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            // محتوای متنی - تک‌خطی برای اسم/دسته تا کارت‌های یک ردیف بدون نیاز به ارتفاع
            // ثابت دستی هم‌قد بمونن.
            Column(
                modifier = Modifier.padding(10.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = JLuxeColors.TextPrimary,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.fillMaxWidth()
                )

                Row(
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = category.ifBlank { "بدون دسته" },
                        style = MaterialTheme.typography.bodySmall,
                        color = JLuxeColors.TextSecondary,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    // مشخص کردن ساده/متغیر بودن محصول - قبلاً فقط وقتی دسته‌بندی خالی بود
                    // به‌جای دسته‌بندی «محصول متغیر» نشون داده می‌شد؛ یعنی برای بیشتر محصولات
                    // (که دسته‌بندی دارن) این اطلاعات اصلاً دیده نمی‌شد.
                    Surface(
                        color = if (isVariable) JLuxeColors.PrimaryContainer else JLuxeColors.Gray100,
                        shape = MaterialTheme.shapes.extraSmall
                    ) {
                        Text(
                            text = if (isVariable) "متغیر" else "ساده",
                            style = MaterialTheme.typography.labelSmall,
                            color = if (isVariable) JLuxeColors.Primary else JLuxeColors.TextSecondary,
                            fontWeight = FontWeight.Medium,
                            maxLines = 1,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    PriceTag(regularPrice = regularPrice, salePrice = salePrice)

                    Surface(
                        color = if (stockUnlimited || stock > 0) JLuxeColors.Secondary else JLuxeColors.Error,
                        shape = RoundedCornerShape(50)
                    ) {
                        Text(
                            text = when {
                                stockUnlimited -> "نامحدود"
                                stock > 0 -> "موجودی: $stock"
                                else -> "ناموجود"
                            },
                            style = MaterialTheme.typography.labelSmall,
                            color = Color.White,
                            fontWeight = FontWeight.Medium,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)
                        )
                    }
                }
            }
        }
    }
}

// ============================
// 6. SectionHeader - هدر بخش
// ============================
@Composable
fun SectionHeader(
    title: String,
    subtitle: String? = null,
    icon: ImageVector? = null,
    actionButton: (@Composable () -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 8.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Row(
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.weight(1f)
        ) {
            icon?.let {
                Box(
                    modifier = Modifier
                        .size(40.dp)
                        .clip(CircleShape)
                        .background(JLuxeColors.PrimaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = it,
                        contentDescription = null,
                        tint = JLuxeColors.Primary,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }
            
            Column {
                Text(
                    text = title,
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = JLuxeColors.TextPrimary
                )
                subtitle?.let {
                    Text(
                        text = it,
                        style = MaterialTheme.typography.bodySmall,
                        color = JLuxeColors.TextSecondary
                    )
                }
            }
        }
        
        actionButton?.invoke()
    }
}

// ============================
// 7. EmptyState - حالت خالی
// ============================
@Composable
fun EmptyState(
    icon: ImageVector,
    title: String,
    description: String,
    actionText: String? = null,
    onAction: (() -> Unit)? = null,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Box(
            modifier = Modifier
                .size(120.dp)
                .clip(CircleShape)
                .background(JLuxeColors.Gray100),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = JLuxeColors.Gray400,
                modifier = Modifier.size(60.dp)
            )
        }
        
        Text(
            text = title,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            color = JLuxeColors.TextPrimary,
            textAlign = TextAlign.Center
        )
        
        Text(
            text = description,
            style = MaterialTheme.typography.bodyMedium,
            color = JLuxeColors.TextSecondary,
            textAlign = TextAlign.Center
        )
        
        if (actionText != null && onAction != null) {
            Spacer(modifier = Modifier.height(8.dp))
            JLuxeButton(
                text = actionText,
                onClick = onAction,
                style = JLuxeButtonStyle.PRIMARY
            )
        }
    }
}

// ============================
// 8. LoadingIndicator - لودینگ
// ============================
@Composable
fun LoadingIndicator(
    message: String = "در حال بارگذاری...",
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(32.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        CircularProgressIndicator(
            modifier = Modifier.size(48.dp),
            color = JLuxeColors.Primary,
            strokeWidth = 4.dp
        )
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = JLuxeColors.TextSecondary
        )
    }
}

// ============================
// 9. SearchBar - نوار جستجو
// ============================
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun JLuxeSearchBar(
    query: String,
    onQueryChange: (String) -> Unit,
    placeholder: String = "جستجو...",
    modifier: Modifier = Modifier
) {
    OutlinedTextField(
        value = query,
        onValueChange = onQueryChange,
        modifier = modifier.fillMaxWidth(),
        placeholder = {
            Text(
                text = placeholder,
                style = MaterialTheme.typography.bodyMedium
            )
        },
        leadingIcon = {
            Icon(
                imageVector = Icons.Default.Search,
                contentDescription = null,
                tint = JLuxeColors.Gray500
            )
        },
        trailingIcon = if (query.isNotEmpty()) {
            {
                IconButton(onClick = { onQueryChange("") }) {
                    Icon(
                        imageVector = Icons.Default.Clear,
                        contentDescription = "پاک کردن",
                        tint = JLuxeColors.Gray500
                    )
                }
            }
        } else null,
        singleLine = true,
        shape = MaterialTheme.shapes.medium,
        colors = OutlinedTextFieldDefaults.colors(
            focusedBorderColor = JLuxeColors.Primary,
            unfocusedBorderColor = JLuxeColors.Gray300,
            focusedContainerColor = Color.White,
            unfocusedContainerColor = Color.White
        )
    )
}

// ============================================================
// 10. SearchableOptionSheet - شیت انتخاب با سرچ بالای لیست
// ============================================================
/**
 * برای دسته‌بندی/برند/ویژگی هر سه استفاده می‌شه چون همه مستقیم از ووکامرس
 * (wp-json/wc/v3/products/categories, .../brands, .../attributes) خونده می‌شن.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SearchableOptionSheet(
    title: String,
    emptyHint: String,
    options: List<Pair<Long, String>>,
    onDismiss: () -> Unit,
    onSelect: (Long, String) -> Unit,
    onRefresh: (() -> Unit)? = null,
    isRefreshing: Boolean = false,
    // ساخت آیتم تازه (مثلاً دسته‌بندی/برند) مستقیم روی ووکامرس، بدون نیاز به wp-admin - فقط
    // وقتی createLabel/onCreateNew هر دو پر باشن این بخش نشون داده می‌شه (مثلاً برای انتخاب
    // ویژگی که ساختش جای دیگه‌ای مدیریت می‌شه، این دو null می‌مونن).
    createLabel: String? = null,
    onCreateNew: (suspend (String) -> Pair<Long, String>)? = null
) {
    var query by remember { mutableStateOf("") }
    val filtered = remember(options, query) {
        if (query.isBlank()) options else options.filter { it.second.contains(query, ignoreCase = true) }
    }
    var newName by remember { mutableStateOf("") }
    var isCreating by remember { mutableStateOf(false) }
    var createError by remember { mutableStateOf<String?>(null) }
    val coroutineScope = rememberCoroutineScope()

    ModalBottomSheet(onDismissRequest = onDismiss) {
        LazyColumn(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(max = 480.dp)
                .padding(horizontal = 16.dp)
        ) {
            item {
                Row(
                    modifier = Modifier.fillMaxWidth().padding(top = 8.dp, bottom = 12.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = title,
                        style = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold
                    )
                    // فقط برای لیست‌هایی (مثل ویژگی‌ها) که عمداً خودکار رفرش نمی‌شن تا فشار
                    // اضافه به ووکامرس نیاد - این دکمه راه دستی/صریح برای گرفتن آخرین مقادیره.
                    if (onRefresh != null) {
                        IconButton(onClick = onRefresh, enabled = !isRefreshing) {
                            if (isRefreshing) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = JLuxeColors.Primary)
                            } else {
                                Icon(Icons.Default.Refresh, contentDescription = "بروزرسانی از ووکامرس", tint = JLuxeColors.Primary)
                            }
                        }
                    }
                }
                JLuxeSearchBar(
                    query = query,
                    onQueryChange = { query = it },
                    placeholder = "جستجو..."
                )

                if (createLabel != null && onCreateNew != null) {
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        SelectAllOutlinedTextField(
                            value = newName,
                            onValueChange = { newName = it; createError = null },
                            label = { Text(createLabel) },
                            modifier = Modifier.weight(1f),
                            singleLine = true
                        )
                        IconButton(
                            onClick = {
                                val trimmed = newName.trim()
                                if (trimmed.isBlank()) return@IconButton
                                isCreating = true
                                createError = null
                                coroutineScope.launch {
                                    runCatching { onCreateNew(trimmed) }
                                        .onSuccess { (id, name) ->
                                            isCreating = false
                                            newName = ""
                                            onSelect(id, name)
                                        }
                                        .onFailure { e ->
                                            isCreating = false
                                            createError = "ساخت روی ووکامرس ناموفق بود: ${e.message}"
                                        }
                                }
                            },
                            enabled = !isCreating
                        ) {
                            if (isCreating) {
                                CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = JLuxeColors.Primary)
                            } else {
                                Icon(Icons.Default.Add, contentDescription = "ساخت", tint = JLuxeColors.Primary)
                            }
                        }
                    }
                    createError?.let {
                        Text(it, style = MaterialTheme.typography.bodySmall, color = JLuxeColors.Error)
                    }

                    HorizontalDivider(modifier = Modifier.padding(top = 8.dp), color = JLuxeColors.Divider)
                }

                Spacer(modifier = Modifier.height(4.dp))
            }

            when {
                options.isEmpty() -> item {
                    Text(
                        text = emptyHint,
                        color = JLuxeColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
                filtered.isEmpty() -> item {
                    Text(
                        text = "چیزی پیدا نشد",
                        color = JLuxeColors.TextSecondary,
                        modifier = Modifier.padding(vertical = 24.dp)
                    )
                }
                else -> items(filtered, key = { it.first }) { (id, name) ->
                    Column {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { onSelect(id, name) }
                                .padding(vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Text(text = name, modifier = Modifier.weight(1f))
                        }
                        HorizontalDivider(color = JLuxeColors.Divider)
                    }
                }
            }

            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

/** دکمه‌ی ورودی هر بخش فرم‌های چندبخشی محصول (افزودن/ویرایش) - رنگ پس‌زمینه‌ی هر بخش عمداً
 * متفاوته (به‌جای همه با یک رنگ خنثی) تا بخش‌ها با یک نگاه از هم قابل‌تشخیص باشن. با لمس، همون
 * بخش به‌صورت یک صفحه‌ی پاپ‌آپ (ModalBottomSheet) جدا با دکمه‌ی ذخیره‌ی مخصوص خودش باز می‌شه. */
@Composable
fun SectionEntryButton(
    title: String,
    subtitle: String,
    icon: ImageVector,
    containerColor: Color,
    contentColor: Color,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        color = containerColor,
        shape = MaterialTheme.shapes.medium
    ) {
        Row(
            modifier = Modifier.fillMaxWidth().padding(16.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier.size(40.dp).clip(CircleShape).background(contentColor.copy(alpha = 0.18f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(icon, contentDescription = null, tint = contentColor)
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = JLuxeColors.TextPrimary)
                Text(subtitle, style = MaterialTheme.typography.bodySmall, color = JLuxeColors.TextSecondary, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null, tint = contentColor)
        }
    }
}
