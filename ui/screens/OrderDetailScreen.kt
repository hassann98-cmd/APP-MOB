package ir.jluxe.admin.ui.screens

import android.Manifest
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Notes
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import coil.compose.AsyncImage
import com.google.android.gms.tasks.Task
import com.google.mlkit.vision.barcode.BarcodeScanning
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import ir.jluxe.admin.domain.OrderItem
import ir.jluxe.admin.domain.OrderNote
import ir.jluxe.admin.domain.OrderSummary
import ir.jluxe.admin.domain.ProductSummary
import ir.jluxe.admin.domain.ProductVariationSummary
import ir.jluxe.admin.domain.TrackingCodeExtractor
import ir.jluxe.admin.printing.printOrderInvoice
import ir.jluxe.admin.printing.printOrderLabel
import ir.jluxe.admin.ui.MainViewModel
import ir.jluxe.admin.ui.ORDER_TRACKING_META_KEY
import ir.jluxe.admin.ui.UiFormatters
import ir.jluxe.admin.ui.createCaptureImageUri
import ir.jluxe.admin.ui.components.JLuxeButton
import ir.jluxe.admin.ui.components.JLuxeButtonStyle
import ir.jluxe.admin.ui.components.JLuxeCard
import ir.jluxe.admin.ui.components.SelectAllOutlinedTextField
import ir.jluxe.admin.ui.components.jluxeTextFieldColors
import ir.jluxe.admin.ui.theme.JLuxeColors
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OrderDetailScreen(
    order: OrderSummary,
    products: List<ProductSummary>,
    viewModel: MainViewModel,
    onBack: () -> Unit
) {
    BackHandler(onBack = onBack)

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("سفارش #${order.number}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text(
                            UiFormatters.formatOrderStatus(order.status),
                            style = MaterialTheme.typography.bodySmall,
                            color = JLuxeColors.TextSecondary
                        )
                    }
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "بازگشت")
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { paddingValues ->
        LazyColumn(
            modifier = Modifier
                .fillMaxSize()
                .background(JLuxeColors.Background)
                .padding(paddingValues),
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            item { OrderStatusCard(order, viewModel) }
            item { CustomerCard(order) }
            item { CustomerMessageCard(order) }
            item { ShippingCard(order) }
            item { PackagingChecklistCard(order, viewModel) }
            item { PrintLabelCard(order) }
            item { InvoiceCard(order) }
            item { ProductsCard(order, products, viewModel) }
            item { TrackingCard(order, viewModel) }
            item { OrderNotesCard(order, viewModel) }
            item { RefundCard(order, viewModel) }
            item { Spacer(modifier = Modifier.height(16.dp)) }
        }
    }
}

@Composable
private fun CardHeader(icon: androidx.compose.ui.graphics.vector.ImageVector, title: String) {
    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Icon(icon, contentDescription = null, tint = JLuxeColors.Primary)
        Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    }
}

// عمداً private نیست - OrdersScreen.kt (همون پکیج) هم برای تغییر وضعیت گروهی همین لیست رو
// استفاده می‌کنه تا وضعیت‌های قابل‌انتخاب همیشه یکی باشن.
val ORDER_STATUS_OPTIONS = listOf(
    "shetab-approval", "processing", "completed", "bslm-wait-vendor", "cancelled"
)

/** تغییر وضعیت سفارش از داخل اپ؛ روی انتخاب، مستقیم توی ووکامرس هم PUT می‌شه. */
@Composable
private fun OrderStatusCard(order: OrderSummary, viewModel: MainViewModel) {
    var expanded by remember { mutableStateOf(false) }
    JLuxeCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeader(Icons.Default.Flag, "وضعیت سفارش")
            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(
                        text = UiFormatters.formatOrderStatus(order.status),
                        modifier = Modifier.weight(1f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                    ORDER_STATUS_OPTIONS.forEach { status ->
                        DropdownMenuItem(
                            text = { Text(UiFormatters.formatOrderStatus(status)) },
                            leadingIcon = if (status == order.status) {
                                { Icon(Icons.Default.Check, contentDescription = null, tint = JLuxeColors.Primary) }
                            } else null,
                            onClick = {
                                expanded = false
                                if (status != order.status) viewModel.updateOrderStatus(order.id, status)
                            }
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun CustomerCard(order: OrderSummary) {
    val context = LocalContext.current
    JLuxeCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeader(Icons.Default.Person, "مشتری")
            Text(order.customerName, style = MaterialTheme.typography.bodyLarge, fontWeight = FontWeight.Medium)
            if (order.phone.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickableCall(context, order.phone),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Default.Call, contentDescription = null, tint = JLuxeColors.Success, modifier = Modifier.size(18.dp))
                    Text(UiFormatters.formatPhoneNumber(order.phone), color = JLuxeColors.TextPrimary)
                }
            }
            if (order.email.isNotBlank()) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Icon(Icons.Default.Email, contentDescription = null, tint = JLuxeColors.Info, modifier = Modifier.size(18.dp))
                    Text(order.email, color = JLuxeColors.TextSecondary)
                }
            }
        }
    }
}

/**
 * پیام سریع آماده به مشتری - متن پیش‌فرض تو خودِ اپ قابل‌ویرایشه (قبل از انتخاب کانال ارسال)،
 * بعد کاربر یکی از واتساپ/روبیکا/بله رو انتخاب می‌کنه.
 *
 * نکته‌ی مهم (تفاوت واقعی بین این سه‌تا، تایید‌شده با بررسی مستقیم AndroidManifest خودِ
 * اپ‌های روبیکا/بله - نه حدس): واتساپ چون دیپ‌لینک شماره‌محور رسمی داره (wa.me/<phone>)،
 * مستقیم چتِ همون مخاطب با متن آماده باز می‌شه. روبیکا (app.rbmain.a) و بله (ir.nasim) هیچ
 * دیپ‌لینک عمومیِ «باز کردن چت با این شماره» ندارن - فقط ACTION_SEND عمومی (که فقط خودِ اپ رو
 * با متن آماده باز می‌کنه و صفحه‌ی انتخاب مخاطب خودشون رو نشون می‌ده، نه چت یک نفر مشخص). این
 * محدودیت پلتفرمه، نه باگ این اپ - برای همین بعد از باز شدن، یک Toast راهنما هم نشون داده
 * می‌شه که مخاطب رو با همون شماره پیدا کنه.
 *
 * package name هر دو مستقیم از خودِ فایل APK واقعی (aapt dump badging) گرفته شده - قبلاً
 * «ir.bale.app» حدس اشتباهی بود (اسم واقعی «ir.nasim»ه)، که باعث می‌شد اپ بگه «نصب نیست»
 * حتی وقتی واقعاً نصب بود.
 */
@Composable
private fun CustomerMessageCard(order: OrderSummary) {
    if (order.phone.isBlank()) return
    val context = LocalContext.current
    // نسخه‌ی «سبک» سفارش (که این کارت اول باهاش کامپوز می‌شه) metaData خالی داره - کد رهگیری
    // فقط بعد از لود کامل جزئیات میاد. کلید قبلی فقط order.id بود، یعنی این remember همون
    // پیام پیش‌فرضِ بدون-کد-رهگیری رو برای همیشه نگه می‌داشت، حتی بعد از رسیدن metaData واقعی.
    var message by remember(order.id, order.metaData) {
        mutableStateOf(buildDefaultCustomerMessage(order))
    }

    fun isPackageInstalled(packageName: String): Boolean =
        runCatching { context.packageManager.getPackageInfo(packageName, 0) }.isSuccess

    fun sendVia(packageName: String, appLabel: String, useWhatsAppDeepLink: Boolean) {
        if (!useWhatsAppDeepLink && !isPackageInstalled(packageName)) {
            Toast.makeText(context, "$appLabel روی این گوشی نصب نیست.", Toast.LENGTH_SHORT).show()
            return
        }
        val success = if (useWhatsAppDeepLink) {
            val intlPhone = order.phone.toInternationalIranPhone()
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_VIEW, Uri.parse("https://wa.me/$intlPhone?text=${Uri.encode(message)}")).apply {
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }.isSuccess
        } else {
            runCatching {
                context.startActivity(
                    Intent(Intent.ACTION_SEND).apply {
                        type = "text/plain"
                        putExtra(Intent.EXTRA_TEXT, message)
                        setPackage(packageName)
                        addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    }
                )
            }.isSuccess
        }
        if (!success) {
            Toast.makeText(context, "$appLabel روی این گوشی نصب نیست.", Toast.LENGTH_SHORT).show()
        } else if (!useWhatsAppDeepLink) {
            Toast.makeText(
                context,
                "$appLabel باز شد - چون این اپ دیپ‌لینک شماره‌محور نداره، خودت مخاطب رو با شماره ${UiFormatters.formatPhoneNumber(order.phone)} پیدا کن.",
                Toast.LENGTH_LONG
            ).show()
        }
    }

    JLuxeCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeader(Icons.AutoMirrored.Filled.Send, "پیام سریع به مشتری")
            OutlinedTextField(
                value = message,
                onValueChange = { message = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 3,
                maxLines = 6,
                colors = jluxeTextFieldColors()
            )
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                JLuxeButton(
                    text = "واتساپ",
                    onClick = { sendVia("com.whatsapp", "واتساپ", useWhatsAppDeepLink = true) },
                    modifier = Modifier.weight(1f),
                    style = JLuxeButtonStyle.SUCCESS
                )
                JLuxeButton(
                    text = "روبیکا",
                    onClick = { sendVia("app.rbmain.a", "روبیکا", useWhatsAppDeepLink = false) },
                    modifier = Modifier.weight(1f),
                    style = JLuxeButtonStyle.SECONDARY
                )
                JLuxeButton(
                    text = "بله",
                    onClick = { sendVia("ir.nasim", "بله", useWhatsAppDeepLink = false) },
                    modifier = Modifier.weight(1f),
                    style = JLuxeButtonStyle.OUTLINED
                )
            }
        }
    }
}

private fun buildDefaultCustomerMessage(order: OrderSummary): String {
    val trackingCode = order.metaData.firstOrNull { it.first == ORDER_TRACKING_META_KEY }?.second
    val statusText = UiFormatters.formatOrderStatus(order.status)
    return buildString {
        append("سلام ${order.customerName} عزیز،\n")
        append("سفارش شماره #${order.number} شما در وضعیت «$statusText» قرار داره.")
        if (!trackingCode.isNullOrBlank()) append("\nکد رهگیری مرسوله: $trackingCode")
        append("\n\nفروشگاه ${ir.jluxe.admin.printing.StoreLabelInfo.NAME}")
    }
}

/** شماره‌ی محلی ایران («۰۹۱۲...» یا رقم فارسی) رو به فرمت بین‌المللی («۹۸۹۱۲...») برای wa.me تبدیل می‌کنه. */
private fun String.toInternationalIranPhone(): String {
    // ارقام فارسی/عربی هم ممکنه باشن (WooCommerce گاهی همون‌جوری برمی‌گردونه) - Character.digit
    // خودش یونیکدآگاهه و این ارقام رو هم به‌درستی می‌شناسه، نه فقط 0-9 لاتین.
    val digits = this.mapNotNull { ch -> Character.digit(ch, 10).takeIf { it in 0..9 } }.joinToString("")
    return when {
        digits.startsWith("0") -> "98" + digits.substring(1)
        digits.startsWith("98") -> digits
        digits.length == 10 -> "98$digits"
        else -> digits
    }
}

private fun Modifier.clickableCall(context: Context, phone: String): Modifier = this.clickable {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_DIAL, Uri.parse("tel:$phone")).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
        )
    }
}

@Composable
private fun ShippingCard(order: OrderSummary) {
    val context = LocalContext.current
    val clipboard = LocalClipboardManager.current

    fun copy(label: String, value: String) {
        clipboard.setText(AnnotatedString(value))
        Toast.makeText(context, "$label کپی شد", Toast.LENGTH_SHORT).show()
    }

    JLuxeCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeader(Icons.Default.LocalShipping, "ارسال")
            InfoRow("تاریخ ثبت سفارش", UiFormatters.formatDateTime(UiFormatters.parseWooDate(order.dateCreated)))
            CopyableInfoRow("آدرس", order.address.ifBlank { "ثبت نشده" }, onCopy = { copy("آدرس", order.address) })
            CopyableInfoRow("کد پستی", order.postcode.ifBlank { "-" }, onCopy = { copy("کد پستی", order.postcode) })
            InfoRow("روش ارسال", order.shippingMethod.ifBlank { "-" })
            if (order.shippingTotal.isNotBlank()) {
                InfoRow("هزینه ارسال", UiFormatters.formatPrice(order.shippingTotal.toDoubleOrNull() ?: 0.0))
            }
            if (order.customerNote.isNotBlank()) {
                HorizontalDivider(color = JLuxeColors.Divider)
                Text("یادداشت مشتری", style = MaterialTheme.typography.labelLarge, color = JLuxeColors.TextSecondary)
                Text(order.customerNote, style = MaterialTheme.typography.bodyMedium)
            }
        }
    }
}

/**
 * چک‌لیست بسته‌بندی سفارش - هر قلم رو می‌شه با لمس دستی علامت زد، یا با اسکن بارکد/SKU
 * (همون Intent استاندارد اپ‌های اسکنر که پایین‌تر برای کد رهگیری هم استفاده شده) خودکار تأیید
 * کرد. وضعیت تیک‌خورده‌ها توی Room ذخیره می‌شه (PackagingStateEntity) تا اگه کاربر وسط کار
 * از صفحه خارج بشه، بعداً از همونجا ادامه بده.
 */
@Composable
private fun PackagingChecklistCard(order: OrderSummary, viewModel: MainViewModel) {
    if (order.items.isEmpty()) return
    val coroutineScope = rememberCoroutineScope()
    var packedIndexes by remember(order.id) { mutableStateOf<Set<Int>>(emptySet()) }
    var loaded by remember(order.id) { mutableStateOf(false) }
    LaunchedEffect(order.id) {
        packedIndexes = viewModel.packagingState(order.id)
        loaded = true
    }

    fun togglePacked(index: Int) {
        packedIndexes = if (index in packedIndexes) packedIndexes - index else packedIndexes + index
        coroutineScope.launch { viewModel.savePackagingState(order.id, packedIndexes) }
    }

    var scanMessage by remember { mutableStateOf<String?>(null) }
    val scannerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val scanned = result.data?.getStringExtra("SCAN_RESULT")?.trim()
        if (result.resultCode == android.app.Activity.RESULT_OK && !scanned.isNullOrBlank()) {
            val matchIndex = order.items.withIndex().firstOrNull { (index, item) ->
                index !in packedIndexes && item.sku.isNotBlank() && item.sku.equals(scanned, ignoreCase = true)
            }?.index
            if (matchIndex != null) {
                togglePacked(matchIndex)
                scanMessage = "«${order.items[matchIndex].name}» بسته‌بندی‌شده علامت خورد"
            } else {
                scanMessage = "قلمی با SKU «$scanned» تو این سفارش پیدا نشد (یا از قبل تأیید شده)"
            }
        }
    }
    fun launchPackagingScanner() {
        val intent = Intent("com.google.zxing.client.android.SCAN").apply { putExtra("SCAN_MODE", "MIXED_MODE") }
        runCatching { scannerLauncher.launch(intent) }.onFailure {
            scanMessage = "اپ اسکن بارکد روی گوشی نصب نیست. «Barcode Scanner» رو از Play Store نصب کن یا دستی از لیست زیر تیک بزن."
        }
    }

    JLuxeCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeader(Icons.Default.Inventory2, "چک‌لیست بسته‌بندی")
            if (loaded) {
                val progress = packedIndexes.size.toFloat() / order.items.size
                LinearProgressIndicator(
                    progress = { progress },
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(4.dp)),
                    color = JLuxeColors.Success,
                    trackColor = JLuxeColors.Gray200
                )
                Text(
                    "${packedIndexes.size} از ${order.items.size} قلم بسته‌بندی شد",
                    style = MaterialTheme.typography.bodySmall,
                    color = JLuxeColors.TextSecondary
                )
                order.items.forEachIndexed { index, item ->
                    val isPacked = index in packedIndexes
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { togglePacked(index) }
                            .padding(vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Icon(
                            imageVector = if (isPacked) Icons.Default.CheckCircle else Icons.Default.RadioButtonUnchecked,
                            contentDescription = if (isPacked) "بسته‌بندی‌شده" else "بسته‌بندی‌نشده",
                            tint = if (isPacked) JLuxeColors.Success else JLuxeColors.Gray400
                        )
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = "${item.name} × ${item.quantity}",
                                style = MaterialTheme.typography.bodyMedium,
                                textDecoration = if (isPacked) TextDecoration.LineThrough else null,
                                color = if (isPacked) JLuxeColors.TextTertiary else JLuxeColors.TextPrimary
                            )
                            if (item.sku.isNotBlank()) {
                                Text("SKU: ${item.sku}", style = MaterialTheme.typography.labelSmall, color = JLuxeColors.TextTertiary)
                            }
                        }
                    }
                }
                scanMessage?.let {
                    Text(it, style = MaterialTheme.typography.bodySmall, color = JLuxeColors.Info)
                }
                JLuxeButton(
                    text = "اسکن بارکد/SKU برای تأیید خودکار",
                    icon = Icons.Default.QrCodeScanner,
                    onClick = { launchPackagingScanner() },
                    fullWidth = true,
                    style = JLuxeButtonStyle.OUTLINED
                )
            }
        }
    }
}

/**
 * فاکتور فروش قابل‌چاپ/ذخیره‌به‌PDF از طریق دیالوگ چاپ استاندارد اندروید - نگاه کن به
 * InvoicePrinter.kt (چیدمانش با HTML/WebView ساخته می‌شه، نه Canvas دستی مثل برچسب پستی).
 */
@Composable
private fun InvoiceCard(order: OrderSummary) {
    val context = LocalContext.current
    JLuxeCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeader(Icons.Default.Receipt, "فاکتور فروش")
            JLuxeButton(
                text = "چاپ / ذخیره فاکتور",
                icon = Icons.Default.Receipt,
                onClick = { printOrderInvoice(context, order) },
                fullWidth = true
            )
        }
    }
}

/**
 * چاپ برچسب پستی A5 (افقی، ۲ برچسب در هر برگه) از طریق دیالوگ چاپ استاندارد اندروید -
 * کاربر توی همون دیالوگ پرینتر شبکه/وای‌فای خودش (مثلاً یک پرینتر لیزری معمولی) رو انتخاب
 * می‌کنه، نیازی به SDK یا درایور اختصاصی پرینتر برچسب نیست.
 */
@Composable
private fun PrintLabelCard(order: OrderSummary) {
    val context = LocalContext.current
    JLuxeCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeader(Icons.Default.Print, "چاپ برچسب پستی")
            JLuxeButton(
                text = "چاپ برچسب این سفارش",
                icon = Icons.Default.Print,
                onClick = { printOrderLabel(context, order) },
                fullWidth = true
            )
        }
    }
}

@Composable
private fun InfoRow(label: String, value: String) {
    Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, color = JLuxeColors.TextSecondary)
        Text(value, fontWeight = FontWeight.Medium, textAlign = androidx.compose.ui.text.style.TextAlign.End, modifier = Modifier.weight(1f, fill = false))
    }
}

/** مثل InfoRow ولی با یک دکمه‌ی کپی کنار مقدار - برای آدرس/کد پستی که معمولاً باید جای دیگه (مثلاً اپ پست) پیست بشن. */
@Composable
private fun CopyableInfoRow(label: String, value: String, onCopy: () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = JLuxeColors.TextSecondary)
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                value,
                fontWeight = FontWeight.Medium,
                textAlign = androidx.compose.ui.text.style.TextAlign.End,
                modifier = Modifier.weight(1f, fill = false)
            )
            IconButton(onClick = onCopy, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.ContentCopy, contentDescription = "کپی $label", tint = JLuxeColors.TextSecondary, modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun ProductsCard(order: OrderSummary, products: List<ProductSummary>, viewModel: MainViewModel) {
    JLuxeCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CardHeader(Icons.Default.ShoppingBag, "اقلام سفارش (${order.items.size})")
            order.items.forEachIndexed { index, item ->
                OrderProductRow(item, products, viewModel)
                if (index != order.items.lastIndex) {
                    HorizontalDivider(color = JLuxeColors.Divider)
                }
            }
            HorizontalDivider(color = JLuxeColors.Divider)
            Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("مبلغ کل", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    UiFormatters.formatPrice(order.total.toDoubleOrNull() ?: 0.0),
                    style = MaterialTheme.typography.titleLarge,
                    fontWeight = FontWeight.Bold,
                    color = JLuxeColors.Primary
                )
            }
        }
    }
}

@Composable
private fun OrderProductRow(item: OrderItem, products: List<ProductSummary>, viewModel: MainViewModel) {
    val product = remember(item.productId, products) { products.firstOrNull { it.id == item.productId } }
    // products سبکه (variations خالی - نگاه کن به Mappers.kt toDomainLight)، پس برای پیدا کردن
    // عکس/ویژگی‌های همون تنوع خریداری‌شده، جزئیات کامل همین یک محصول جدا (کوئری تک‌ردیفی سریع
    // روی Room، نه شبکه) خونده می‌شه - فقط وقتی آیتم واقعاً به یک تنوع اشاره می‌کنه.
    val variation by produceState<ProductVariationSummary?>(initialValue = null, key1 = item.productId, key2 = item.variationId) {
        val productId = item.productId
        value = if (productId != null && item.variationId != null) {
            viewModel.productDetail(productId)?.variations?.firstOrNull { it.id == item.variationId }
        } else null
    }
    val imageUrl = variation?.imageUrl ?: product?.imageUrl
    // ترجیح با ویژگی‌های ثبت‌شده‌ی خودِ سفارش (meta_data آیتم، دقیقاً چیزی که مشتری موقع
    // خرید انتخاب کرده)؛ اگه سفارش قدیمی این meta رو نداشت، از تنوع فعلی محصول (اگه هنوز
    // با همون id موجود باشه) به‌عنوان جایگزین استفاده می‌شه.
    val displayAttributes = remember(item.attributes, variation) {
        item.attributes.ifEmpty { variation?.attributes.orEmpty() }
    }

    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(JLuxeColors.Gray100),
            contentAlignment = Alignment.Center
        ) {
            if (!imageUrl.isNullOrBlank()) {
                AsyncImage(
                    model = imageUrl,
                    contentDescription = item.name,
                    contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
            } else {
                Icon(Icons.Default.Inventory2, contentDescription = null, tint = JLuxeColors.Gray400, modifier = Modifier.size(24.dp))
            }
        }

        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text(item.name, fontWeight = FontWeight.Medium, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (displayAttributes.isNotEmpty()) {
                Text(
                    displayAttributes.joinToString("، ") { (attrName, attrValue) -> "$attrName: $attrValue" },
                    style = MaterialTheme.typography.bodySmall,
                    color = JLuxeColors.Primary,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                Surface(color = JLuxeColors.PrimaryContainer, shape = MaterialTheme.shapes.extraSmall) {
                    Text(
                        "${item.quantity} عدد",
                        style = MaterialTheme.typography.labelSmall,
                        color = JLuxeColors.Primary,
                        fontWeight = FontWeight.Medium,
                        modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                    )
                }
                if (item.sku.isNotBlank()) {
                    Surface(color = JLuxeColors.Gray100, shape = MaterialTheme.shapes.extraSmall) {
                        Text(
                            "SKU: ${item.sku}",
                            style = MaterialTheme.typography.labelSmall,
                            color = JLuxeColors.TextSecondary,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp)
                        )
                    }
                }
            }
        }

        Column(horizontalAlignment = Alignment.End) {
            Text(
                UiFormatters.formatPrice(item.total.toDoubleOrNull() ?: 0.0),
                fontWeight = FontWeight.Bold,
                color = JLuxeColors.Primary
            )
            if (item.quantity > 1 && item.price.isNotBlank()) {
                Text(
                    "${UiFormatters.formatPrice(item.price.toDoubleOrNull() ?: 0.0)} / عدد",
                    style = MaterialTheme.typography.bodySmall,
                    color = JLuxeColors.TextTertiary
                )
            }
        }
    }
}

// ============================
// Tracking Card - اسکن بارکد/OCR کد رهگیری
// ============================
@Composable
private fun TrackingCard(order: OrderSummary, viewModel: MainViewModel) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    // همون دلیل CustomerMessageCard: نسخه‌ی سبک سفارش metaData خالی داره، پس کلید باید
    // order.metaData رو هم شامل بشه وگرنه کد رهگیریِ از قبل ذخیره‌شده هیچ‌وقت توی این فیلد
    // نمایش داده نمی‌شه (انگار هیچ‌وقت ثبت نشده).
    var trackingCode by remember(order.id, order.metaData) {
        mutableStateOf(order.metaData.firstOrNull { it.first == ORDER_TRACKING_META_KEY }?.second.orEmpty())
    }
    var isScanning by remember { mutableStateOf(false) }
    var scanMessage by remember { mutableStateOf<String?>(null) }
    var pendingCameraUri by remember { mutableStateOf<Uri?>(null) }

    fun runScanOn(uri: Uri) {
        isScanning = true
        scanMessage = null
        scope.launch {
            val result = scanTrackingCode(context, uri)
            isScanning = false
            if (result.isBlank()) {
                scanMessage = "چیزی پیدا نشد؛ کد رو دستی وارد کن."
            } else {
                trackingCode = result
            }
        }
    }

    val cameraLauncher = rememberLauncherForActivityResult(ActivityResultContracts.TakePicture()) { success ->
        if (success) pendingCameraUri?.let(::runScanOn) else isScanning = false
    }
    val cameraPermissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) {
            val uri = createTrackingImageUri(context)
            pendingCameraUri = uri
            cameraLauncher.launch(uri)
        } else {
            scanMessage = "برای اسکن عکس، دسترسی دوربین لازمه."
        }
    }
    val galleryLauncher = rememberLauncherForActivityResult(ActivityResultContracts.GetContent()) { uri ->
        uri?.let(::runScanOn)
    }

    // اپ‌های اسکن بارکد (مثل «Barcode Scanner» از ZXing Team) از یک Intent استاندارد
    // پشتیبانی می‌کنن: باز می‌شن، بارکد رو می‌خونن و خودشون نتیجه رو برمی‌گردونن و می‌بندن -
    // نیازی به گرفتن عکس دستی و پردازش ML Kit توی اپ نیست. اگه چنین اپی نصب نباشه،
    // ActivityNotFoundException می‌گیریم و پیام می‌دیم که نصبش کنه.
    val externalScannerLauncher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        val scanned = result.data?.getStringExtra("SCAN_RESULT")
        if (result.resultCode == android.app.Activity.RESULT_OK && !scanned.isNullOrBlank()) {
            trackingCode = scanned
            scanMessage = null
        }
    }

    fun launchExternalScanner() {
        val intent = Intent("com.google.zxing.client.android.SCAN").apply {
            putExtra("SCAN_MODE", "MIXED_MODE")
        }
        runCatching { externalScannerLauncher.launch(intent) }.onFailure {
            scanMessage = "اپ اسکن بارکد روی گوشی نصب نیست. «Barcode Scanner» رو از Play Store نصب کن یا از دکمه‌های دوربین/گالری زیر استفاده کن."
        }
    }

    JLuxeCard {
        Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
            CardHeader(Icons.Default.QrCodeScanner, "کد رهگیری پستی")

            JLuxeButton(
                text = "اسکن با اپ بارکدخوان",
                onClick = { launchExternalScanner() },
                icon = Icons.Default.QrCodeScanner,
                enabled = !isScanning,
                fullWidth = true
            )

            Text(
                "یا از عکس داخل اپ استخراج کن:",
                style = MaterialTheme.typography.bodySmall,
                color = JLuxeColors.TextSecondary
            )

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedButton(
                    onClick = { cameraPermissionLauncher.launch(Manifest.permission.CAMERA) },
                    modifier = Modifier.weight(1f),
                    enabled = !isScanning
                ) {
                    Icon(Icons.Default.CameraAlt, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("گرفتن عکس")
                }
                OutlinedButton(
                    onClick = { galleryLauncher.launch("image/*") },
                    modifier = Modifier.weight(1f),
                    enabled = !isScanning
                ) {
                    Icon(Icons.Default.PhotoLibrary, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("گالری")
                }
            }

            if (isScanning) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp, color = JLuxeColors.Primary)
                    Text("در حال اسکن بارکد و خواندن متن عکس...", style = MaterialTheme.typography.bodySmall, color = JLuxeColors.TextSecondary)
                }
            }

            scanMessage?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = JLuxeColors.Warning)
            }

            OutlinedTextField(
                value = trackingCode,
                onValueChange = { trackingCode = it },
                label = { Text("کد رهگیری") },
                placeholder = { Text("مثلاً RA123456789IR") },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true
            )

            JLuxeButton(
                text = "ذخیره کد رهگیری",
                onClick = { viewModel.updateOrderTracking(order.id, trackingCode.trim()) },
                enabled = trackingCode.isNotBlank(),
                fullWidth = true
            )
        }
    }
}

/**
 * یادداشت داخلی سفارش (نه ایمیل به مشتری) - برای هماهنگی با انبار/حسابداری بدون نیاز به
 * wp-admin. لیست فقط موقع باز شدن این صفحه گرفته می‌شه (نه با هر رفرش کلی سفارشات، که سنگین
 * می‌شد اگه برای هر سفارش لیست یادداشت‌هاش رو جدا می‌گرفت)، پس با کلید order.id دوباره لود
 * می‌شه اگه کاربر بین دو سفارش مختلف جابه‌جا بشه.
 */
@Composable
private fun OrderNotesCard(order: OrderSummary, viewModel: MainViewModel) {
    val scope = rememberCoroutineScope()
    var notes by remember(order.id) { mutableStateOf<List<OrderNote>>(emptyList()) }
    var isLoading by remember(order.id) { mutableStateOf(true) }
    var loadError by remember(order.id) { mutableStateOf<String?>(null) }
    var newNote by remember(order.id) { mutableStateOf("") }
    var isSending by remember(order.id) { mutableStateOf(false) }

    LaunchedEffect(order.id) {
        isLoading = true
        loadError = null
        runCatching { viewModel.orderNotes(order.id) }
            .onSuccess { notes = it }
            .onFailure { e -> loadError = e.message ?: "خطا در گرفتن یادداشت‌ها" }
        isLoading = false
    }

    JLuxeCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeader(Icons.AutoMirrored.Filled.Notes, "یادداشت‌های سفارش")

            when {
                isLoading -> LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                loadError != null -> Text(loadError!!, style = MaterialTheme.typography.bodySmall, color = JLuxeColors.Error)
                notes.isEmpty() -> Text(
                    "یادداشتی برای این سفارش ثبت نشده.",
                    style = MaterialTheme.typography.bodySmall,
                    color = JLuxeColors.TextSecondary
                )
                else -> Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    notes.forEach { note ->
                        Column {
                            Text(note.note, style = MaterialTheme.typography.bodyMedium)
                            Text(
                                "${note.author.ifBlank { "سیستم" }} · ${UiFormatters.formatDateTime(UiFormatters.parseWooDate(note.dateCreated))}",
                                style = MaterialTheme.typography.labelSmall,
                                color = JLuxeColors.TextSecondary
                            )
                        }
                    }
                }
            }

            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                SelectAllOutlinedTextField(
                    value = newNote,
                    onValueChange = { newNote = it },
                    label = { Text("یادداشت جدید") },
                    modifier = Modifier.weight(1f)
                )
                IconButton(
                    onClick = {
                        val trimmed = newNote.trim()
                        if (trimmed.isBlank()) return@IconButton
                        isSending = true
                        scope.launch {
                            runCatching { viewModel.addOrderNote(order.id, trimmed) }
                                .onSuccess { created ->
                                    notes = listOf(created) + notes
                                    newNote = ""
                                }
                                .onFailure { e -> loadError = e.message ?: "ثبت یادداشت ناموفق بود" }
                            isSending = false
                        }
                    },
                    enabled = !isSending && newNote.isNotBlank()
                ) {
                    if (isSending) {
                        CircularProgressIndicator(modifier = Modifier.size(20.dp), strokeWidth = 2.dp, color = JLuxeColors.Primary)
                    } else {
                        Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "ثبت یادداشت", tint = JLuxeColors.Primary)
                    }
                }
            }
        }
    }
}

/**
 * ثبت بازپرداخت مستقیم از داخل اپ. چون این فروشگاه از درگاهی که از طریق API قابل استرداد
 * خودکار باشه استفاده نمی‌کنه، این فقط بازپرداخت رو توی ووکامرس *ثبت* می‌کنه (وضعیت سفارش و
 * گزارش‌ها به‌روز می‌شه) - مبلغ واقعی باید جدا و دستی به حساب مشتری برگرده؛ این توی متن کارت
 * صریح به کاربر گفته می‌شه تا اشتباه نکنه.
 */
@Composable
private fun RefundCard(order: OrderSummary, viewModel: MainViewModel) {
    var showDialog by remember { mutableStateOf(false) }

    JLuxeCard {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            CardHeader(Icons.Default.MoneyOff, "بازپرداخت")
            Text(
                "این فقط بازپرداخت رو توی ووکامرس ثبت می‌کنه (برای گزارش/تغییر وضعیت سفارش) - مبلغ واقعی باید جدا و دستی به حساب مشتری برگردونده بشه.",
                style = MaterialTheme.typography.bodySmall,
                color = JLuxeColors.TextSecondary
            )
            JLuxeButton(
                text = "ثبت بازپرداخت",
                onClick = { showDialog = true },
                style = JLuxeButtonStyle.DANGER,
                fullWidth = true
            )
        }
    }

    if (showDialog) {
        var amount by remember { mutableStateOf(order.total) }
        var reason by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showDialog = false },
            title = { Text("ثبت بازپرداخت سفارش #${order.number}") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    SelectAllOutlinedTextField(
                        value = amount,
                        onValueChange = { amount = it },
                        label = { Text("مبلغ بازپرداخت") },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true
                    )
                    SelectAllOutlinedTextField(
                        value = reason,
                        onValueChange = { reason = it },
                        label = { Text("دلیل (اختیاری)") },
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        showDialog = false
                        viewModel.refundOrder(order.id, amount.trim(), reason.trim())
                    },
                    enabled = amount.isNotBlank()
                ) { Text("ثبت بازپرداخت") }
            },
            dismissButton = {
                TextButton(onClick = { showDialog = false }) { Text("انصراف") }
            }
        )
    }
}

private fun createTrackingImageUri(context: Context): Uri =
    createCaptureImageUri(context, "tracking_scans")

/**
 * اول بارکد/QR رو امتحان می‌کنه (رسیدهای پستی معمولاً بارکد دارن)؛ اگه چیزی
 * پیدا نشد، خودکار می‌ره سراغ OCR و از متن خونده‌شده بهترین کاندید کد رهگیری
 * رو با هیوریستیک extractTrackingCandidate در میاره.
 */
private suspend fun scanTrackingCode(context: Context, uri: Uri): String {
    val image = runCatching { InputImage.fromFilePath(context, uri) }.getOrNull() ?: return ""

    val barcodes = runCatching { BarcodeScanning.getClient().process(image).awaitResult() }.getOrDefault(emptyList())
    val barcodeValue = barcodes.firstNotNullOfOrNull { it.rawValue?.takeIf(String::isNotBlank) }
    if (barcodeValue != null) return barcodeValue

    val recognizedText = runCatching {
        TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS).process(image).awaitResult().text
    }.getOrDefault("")
    return TrackingCodeExtractor.extract(recognizedText)
}

private suspend fun <T> Task<T>.awaitResult(): T =
    suspendCancellableCoroutine { cont ->
        addOnSuccessListener { result -> if (cont.isActive) cont.resume(result) }
        addOnFailureListener { e -> if (cont.isActive) cont.resumeWithException(e) }
    }
