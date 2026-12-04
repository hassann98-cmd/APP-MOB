@file:OptIn(androidx.compose.foundation.layout.ExperimentalLayoutApi::class)

package ir.jluxe.admin.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.jluxe.admin.domain.CustomerProfile
import ir.jluxe.admin.domain.OrderSummary
import ir.jluxe.admin.ui.AdminUiState
import ir.jluxe.admin.ui.MainViewModel
import ir.jluxe.admin.ui.UiFormatters
import ir.jluxe.admin.ui.components.JLuxeButton
import ir.jluxe.admin.ui.components.JLuxeButtonStyle
import ir.jluxe.admin.ui.components.JLuxeCard
import ir.jluxe.admin.ui.components.SelectAllOutlinedTextField
import ir.jluxe.admin.ui.components.jluxeTextFieldColors
import ir.jluxe.admin.ui.theme.JLuxeColors

private const val AT_RISK_DAYS = 60
private const val NEW_CUSTOMER_DAYS = 30

private fun CustomerProfile.daysSinceLastPurchase(): Long =
    ((System.currentTimeMillis() - UiFormatters.parseWooDate(lastPurchaseAt)) / (1000L * 60 * 60 * 24)).coerceAtLeast(0)

private fun CustomerProfile.isNew(): Boolean = orderCount == 1 && daysSinceLastPurchase() <= NEW_CUSTOMER_DAYS
private fun CustomerProfile.isReturning(): Boolean = orderCount >= 2
private fun CustomerProfile.isAtRisk(): Boolean = daysSinceLastPurchase() > AT_RISK_DAYS

/** ده‌درصد بالای مشتری‌ها از نظر مجموع خرید (حداقل ۳ نفر، اگه اصلاً کمتر از ۳ مشتری بود همون تعداد). */
private fun List<CustomerProfile>.vipPhones(): Set<String> {
    val sorted = sortedByDescending { it.totalSpent }.filter { it.totalSpent > 0 }
    val count = maxOf(3, sorted.size / 10).coerceAtMost(sorted.size)
    return sorted.take(count).map { it.phone }.toSet()
}

private val STAGE_OPTIONS = listOf("new", "contacted", "needs_followup", "confirmed", "won", "lost")
private fun stageLabel(stage: String): String = when (stage) {
    "contacted" -> "تماس‌گرفته‌شده"
    "needs_followup" -> "نیازمند پیگیری"
    "confirmed" -> "تأییدشده"
    "won" -> "موفق"
    "lost" -> "ازدست‌رفته"
    else -> "جدید"
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun CustomersScreen(
    uiState: AdminUiState,
    viewModel: MainViewModel,
    onOpenOrder: (Long) -> Unit
) {
    val customers by viewModel.customers.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var segment by remember { mutableStateOf<String?>(null) }
    var openedPhone by remember { mutableStateOf<String?>(null) }

    val vipPhones = remember(customers) { customers.vipPhones() }
    val filtered = remember(customers, searchQuery, segment, vipPhones) {
        customers.filter { c ->
            val matchesSearch = searchQuery.isBlank() ||
                c.name.contains(searchQuery, ignoreCase = true) ||
                c.phone.contains(searchQuery, ignoreCase = true)
            val matchesSegment = when (segment) {
                "vip" -> c.phone in vipPhones
                "at_risk" -> c.isAtRisk()
                "returning" -> c.isReturning()
                "new" -> c.isNew()
                else -> true
            }
            matchesSearch && matchesSegment
        }
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("مشتریان", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                        Text("${filtered.size} از ${customers.size} مشتری", style = MaterialTheme.typography.bodySmall, color = JLuxeColors.TextSecondary)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = MaterialTheme.colorScheme.surface)
            )
        }
    ) { paddingValues ->
        Column(modifier = Modifier.fillMaxSize().padding(paddingValues)) {
            SelectAllOutlinedTextField(
                value = searchQuery,
                onValueChange = { searchQuery = it },
                label = { Text("جستجو با نام یا شماره") },
                leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                singleLine = true,
                colors = jluxeTextFieldColors(),
                modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp)
            )
            Row(
                modifier = Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                FilterChip(selected = segment == null, onClick = { segment = null }, label = { Text("همه") })
                FilterChip(
                    selected = segment == "vip",
                    onClick = { segment = if (segment == "vip") null else "vip" },
                    label = { Text("VIP (${customers.count { it.phone in vipPhones }})") }
                )
                FilterChip(
                    selected = segment == "at_risk",
                    onClick = { segment = if (segment == "at_risk") null else "at_risk" },
                    label = { Text("در معرض ریزش (${customers.count { it.isAtRisk() }})") }
                )
                FilterChip(
                    selected = segment == "returning",
                    onClick = { segment = if (segment == "returning") null else "returning" },
                    label = { Text("بازگشتی (${customers.count { it.isReturning() }})") }
                )
                FilterChip(
                    selected = segment == "new",
                    onClick = { segment = if (segment == "new") null else "new" },
                    label = { Text("جدید (${customers.count { it.isNew() }})") }
                )
            }
            Spacer(modifier = Modifier.height(8.dp))
            if (filtered.isEmpty()) {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text("مشتری‌ای پیدا نشد", color = JLuxeColors.TextSecondary)
                }
            } else {
                LazyColumn(
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(filtered, key = { it.phone }) { customer ->
                        CustomerRow(customer = customer, isVip = customer.phone in vipPhones, onClick = { openedPhone = customer.phone })
                    }
                }
            }
        }
    }

    val openedCustomer = customers.firstOrNull { it.phone == openedPhone }
    if (openedCustomer != null) {
        CustomerProfileSheet(
            customer = openedCustomer,
            orders = uiState.orders.filter { it.phone.trim() == openedCustomer.phone },
            viewModel = viewModel,
            onOpenOrder = onOpenOrder,
            onDismiss = { openedPhone = null }
        )
    }
}

@Composable
private fun CustomerRow(customer: CustomerProfile, isVip: Boolean, onClick: () -> Unit) {
    JLuxeCard(onClick = onClick, contentPadding = PaddingValues(14.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
            Box(
                modifier = Modifier.size(44.dp).clip(CircleShape).background(JLuxeColors.PrimaryContainer),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    customer.name.trim().take(1).ifBlank { "?" },
                    color = JLuxeColors.Primary,
                    fontWeight = FontWeight.Bold,
                    style = MaterialTheme.typography.titleMedium
                )
            }
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Text(
                        customer.name.ifBlank { "بدون نام" },
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.Medium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (isVip) {
                        Icon(Icons.Default.Star, contentDescription = "مشتری VIP", tint = JLuxeColors.Gold, modifier = Modifier.size(16.dp))
                    }
                }
                Text(
                    "${UiFormatters.formatPhoneNumber(customer.phone)} · ${customer.orderCount} خرید",
                    style = MaterialTheme.typography.labelSmall,
                    color = JLuxeColors.TextTertiary
                )
            }
            Column(horizontalAlignment = Alignment.End) {
                Text(UiFormatters.formatPrice(customer.totalSpent), style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold, color = JLuxeColors.Primary)
                Text(stageLabel(customer.stage), style = MaterialTheme.typography.labelSmall, color = JLuxeColors.TextTertiary)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun CustomerProfileSheet(
    customer: CustomerProfile,
    orders: List<OrderSummary>,
    viewModel: MainViewModel,
    onOpenOrder: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    var stageMenuExpanded by remember { mutableStateOf(false) }
    var noteText by remember(customer.phone) { mutableStateOf(customer.note) }
    var tagInput by remember { mutableStateOf("") }
    var tags by remember(customer.phone) { mutableStateOf(customer.tags) }

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text(customer.name.ifBlank { "بدون نام" }, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
            Text(UiFormatters.formatPhoneNumber(customer.phone), color = JLuxeColors.TextSecondary)
            if (customer.email.isNotBlank()) Text(customer.email, color = JLuxeColors.TextSecondary)

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
                CustomerStatBox(label = "تعداد خرید", value = customer.orderCount.toString(), modifier = Modifier.weight(1f))
                CustomerStatBox(label = "مجموع خرید", value = UiFormatters.formatPrice(customer.totalSpent), modifier = Modifier.weight(1f))
            }
            Text(
                "اولین خرید: ${UiFormatters.formatDate(UiFormatters.parseWooDate(customer.firstPurchaseAt))}  ·  آخرین خرید: ${UiFormatters.formatDate(UiFormatters.parseWooDate(customer.lastPurchaseAt))}",
                style = MaterialTheme.typography.labelSmall,
                color = JLuxeColors.TextTertiary
            )

            HorizontalDivider(color = JLuxeColors.Divider)

            Text("مرحله‌ی پیگیری", style = MaterialTheme.typography.labelLarge, color = JLuxeColors.TextSecondary)
            Box(modifier = Modifier.fillMaxWidth()) {
                OutlinedButton(onClick = { stageMenuExpanded = true }, modifier = Modifier.fillMaxWidth()) {
                    Text(stageLabel(customer.stage), modifier = Modifier.weight(1f))
                    Icon(Icons.Default.ArrowDropDown, contentDescription = null)
                }
                DropdownMenu(expanded = stageMenuExpanded, onDismissRequest = { stageMenuExpanded = false }) {
                    STAGE_OPTIONS.forEach { stage ->
                        DropdownMenuItem(
                            text = { Text(stageLabel(stage)) },
                            leadingIcon = if (stage == customer.stage) {
                                { Icon(Icons.Default.Check, contentDescription = null, tint = JLuxeColors.Primary) }
                            } else null,
                            onClick = {
                                stageMenuExpanded = false
                                if (stage != customer.stage) viewModel.updateCustomerCrm(customer.phone, stage = stage)
                            }
                        )
                    }
                }
            }

            Text("برچسب‌ها", style = MaterialTheme.typography.labelLarge, color = JLuxeColors.TextSecondary)
            FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                tags.forEach { tag ->
                    AssistChip(
                        onClick = {
                            tags = tags - tag
                            viewModel.updateCustomerCrm(customer.phone, tags = tags)
                        },
                        label = { Text(tag) },
                        trailingIcon = { Icon(Icons.Default.Close, contentDescription = "حذف برچسب «$tag»", modifier = Modifier.size(14.dp)) }
                    )
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                SelectAllOutlinedTextField(
                    value = tagInput,
                    onValueChange = { tagInput = it },
                    label = { Text("برچسب تازه") },
                    singleLine = true,
                    colors = jluxeTextFieldColors(),
                    modifier = Modifier.weight(1f)
                )
                IconButton(onClick = {
                    val newTag = tagInput.trim()
                    if (newTag.isNotBlank() && newTag !in tags) {
                        tags = tags + newTag
                        viewModel.updateCustomerCrm(customer.phone, tags = tags)
                    }
                    tagInput = ""
                }) { Icon(Icons.Default.Add, contentDescription = "افزودن برچسب") }
            }

            Text("یادداشت", style = MaterialTheme.typography.labelLarge, color = JLuxeColors.TextSecondary)
            OutlinedTextField(
                value = noteText,
                onValueChange = { noteText = it },
                modifier = Modifier.fillMaxWidth(),
                minLines = 2,
                maxLines = 5,
                colors = jluxeTextFieldColors()
            )
            JLuxeButton(
                text = "ذخیره یادداشت",
                onClick = { viewModel.updateCustomerCrm(customer.phone, note = noteText) },
                fullWidth = true,
                style = JLuxeButtonStyle.OUTLINED
            )

            HorizontalDivider(color = JLuxeColors.Divider)
            Text("تاریخچه‌ی سفارش‌ها (${orders.size})", style = MaterialTheme.typography.labelLarge, color = JLuxeColors.TextSecondary)
            orders.sortedByDescending { UiFormatters.parseWooDate(it.dateCreated) }.forEach { order ->
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clickable {
                            onDismiss()
                            onOpenOrder(order.id)
                        }
                        .padding(vertical = 8.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column {
                        Text("#${order.number}", fontWeight = FontWeight.Medium)
                        Text(
                            UiFormatters.formatDate(UiFormatters.parseWooDate(order.dateCreated)),
                            style = MaterialTheme.typography.labelSmall,
                            color = JLuxeColors.TextTertiary
                        )
                    }
                    Text(UiFormatters.formatPrice(order.total.toDoubleOrNull() ?: 0.0), fontWeight = FontWeight.Bold)
                }
            }
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun CustomerStatBox(label: String, value: String, modifier: Modifier = Modifier) {
    JLuxeCard(modifier = modifier, contentPadding = PaddingValues(12.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = JLuxeColors.TextSecondary)
        Text(value, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, color = JLuxeColors.TextPrimary)
    }
}
