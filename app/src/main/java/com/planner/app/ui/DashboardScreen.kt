package com.planner.app.ui

import android.content.Context
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.Notifications
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planner.app.R
import com.planner.app.data.BillEntity
import com.planner.app.data.CategoryEntity
import com.planner.app.data.TransactionEntity
import com.planner.app.domain.BillStatus
import com.planner.app.domain.DateUtils
import com.planner.app.domain.MoneyFormat
import com.planner.app.domain.TxType
import androidx.core.app.NotificationManagerCompat

@Composable
fun DashboardScreen(
    viewModel: PlannerViewModel,
    onOpenDrafts: () -> Unit,
    onOpenBills: () -> Unit,
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val bills by viewModel.bills.collectAsStateWithLifecycle()
    val drafts by viewModel.drafts.collectAsStateWithLifecycle()
    val pendingAi by viewModel.pendingAi.collectAsStateWithLifecycle()
    val current = settings ?: return
    val colors = LocalPlannerColors.current
    val today = DateUtils.today()
    val monthRange = DateUtils.monthBounds(today)
    val monthTransactions = transactions.filter { it.date in monthRange.first..monthRange.second }
    val monthExpenses = monthTransactions.filter { it.type == TxType.EXPENSE }.sumOf { it.amountCents }
    val monthIncome = monthTransactions.filter { it.type == TxType.INCOME }.sumOf { it.amountCents }
    val balance = current.initialBalanceCents +
        transactions.filter { it.type == TxType.INCOME }.sumOf { it.amountCents } -
        transactions.filter { it.type == TxType.EXPENSE }.sumOf { it.amountCents }
    val pendingBills = bills.filter { it.status == BillStatus.PENDING }
    val overdue = pendingBills.filter { it.dueDate < today }
    val upcoming = pendingBills.filter { it.dueDate in today..DateUtils.addDays(today, 30) }.sortedBy { it.dueDate }
    val allCategoryTotals = monthTransactions
        .filter { it.type == TxType.EXPENSE }
        .groupBy { it.categoryId }
        .mapValues { entry -> entry.value.sumOf { it.amountCents } }
        .entries
        .sortedByDescending { it.value }
    val categoryTotals = buildList {
        addAll(allCategoryTotals.take(4))
        val rest = allCategoryTotals.drop(4).sumOf { it.value }
        if (rest > 0L) add(java.util.AbstractMap.SimpleEntry<Long?, Long>(-1L, rest))
    }
    val categoryMap = categories.associateBy { it.id }
    val maxCategory = categoryTotals.maxOfOrNull { it.value } ?: 1L

    var showNewTransaction by remember { mutableStateOf(false) }
    var newTransactionType by remember { mutableStateOf(TxType.EXPENSE) }
    var listenerEnabled by remember { mutableStateOf(isListenerEnabled(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                listenerEnabled = isListenerEnabled(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            ScreenHeader(title = stringResource(R.string.nav_home))
        }
        if (!listenerEnabled) {
            item {
                PlannerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            stringResource(R.string.listener_disabled_title),
                            style = MaterialTheme.typography.titleMedium,
                        )
                        Text(
                            stringResource(R.string.listener_disabled_body),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        Spacer(Modifier.height(10.dp))
                        PillButton(
                            text = stringResource(R.string.enable_notifications),
                            onClick = { openNotificationListenerSettings(context) },
                            filled = false,
                        )
                    }
                }
            }
        }
        item {
            PlannerCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text(
                        stringResource(R.string.current_balance),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                    Text(
                        MoneyFormat.format(balance),
                        style = MaterialTheme.typography.headlineLarge.copy(
                            fontSize = 36.sp,
                            fontWeight = FontWeight.Light,
                            fontFeatureSettings = "tnum",
                        ),
                        color = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                    Text(
                        stringResource(R.string.initial_balance_hint, MoneyFormat.format(current.initialBalanceCents)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        }
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceAround,
            ) {
                QuickAction(
                    icon = Icons.Outlined.Add,
                    label = stringResource(R.string.quick_expense),
                    onClick = {
                        newTransactionType = TxType.EXPENSE
                        showNewTransaction = true
                    },
                    primary = true,
                )
                QuickAction(
                    icon = Icons.Outlined.ArrowDownward,
                    label = stringResource(R.string.quick_income),
                    onClick = {
                        newTransactionType = TxType.INCOME
                        showNewTransaction = true
                    },
                )
                QuickAction(
                    icon = Icons.AutoMirrored.Outlined.ReceiptLong,
                    label = stringResource(R.string.quick_bills),
                    onClick = onOpenBills,
                )
                QuickAction(
                    icon = Icons.Outlined.Notifications,
                    label = stringResource(R.string.quick_drafts),
                    onClick = onOpenDrafts,
                )
            }
        }
        if (drafts.isNotEmpty() || pendingAi.isNotEmpty()) {
            item {
                PlannerCard(modifier = Modifier.fillMaxWidth(), onClick = onOpenDrafts) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(14.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(
                                stringResource(R.string.review_drafts_title),
                                style = MaterialTheme.typography.titleMedium,
                            )
                            val parts = buildList {
                                if (drafts.isNotEmpty()) add(stringResource(R.string.drafts_count, drafts.size))
                                if (pendingAi.isNotEmpty()) add(stringResource(R.string.pending_ai_count, pendingAi.size))
                            }
                            Text(
                                parts.joinToString(" · "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            stringResource(R.string.review),
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.primary,
                        )
                    }
                }
            }
        }
        if (overdue.isNotEmpty()) {
            item {
                Surface(
                    onClick = onOpenBills,
                    shape = RoundedCornerShape(16.dp),
                    color = colors.danger.copy(alpha = 0.10f),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        stringResource(R.string.overdue_alert, overdue.size),
                        color = colors.danger,
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        }
        item {
            PlannerCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(
                        stringResource(R.string.month_summary),
                        style = MaterialTheme.typography.titleMedium,
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 10.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        SummaryTile(
                            label = stringResource(R.string.month_expenses),
                            value = MoneyFormat.format(monthExpenses),
                            modifier = Modifier.weight(1f),
                        )
                        SummaryTile(
                            label = stringResource(R.string.month_income),
                            value = MoneyFormat.format(monthIncome),
                            color = colors.income,
                            modifier = Modifier.weight(1f),
                        )
                    }
                }
            }
        }
        if (categoryTotals.isNotEmpty()) {
            item {
                PlannerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            stringResource(R.string.spending_by_category),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(bottom = 10.dp),
                        )
                        categoryTotals.forEach { (categoryId, total) ->
                            val name = if (categoryId == -1L) {
                                stringResource(R.string.other_category)
                            } else {
                                categoryMap[categoryId]?.name ?: stringResource(R.string.uncategorized)
                            }
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 5.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Text(
                                    name,
                                    style = MaterialTheme.typography.bodySmall,
                                    modifier = Modifier.width(100.dp),
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis,
                                )
                                Box(
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(8.dp)
                                        .clip(RoundedCornerShape(999.dp))
                                        .background(MaterialTheme.colorScheme.surfaceVariant),
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .fillMaxWidth((total.toFloat() / maxCategory).coerceIn(0.02f, 1f))
                                            .height(8.dp)
                                            .clip(RoundedCornerShape(999.dp))
                                            .background(MaterialTheme.colorScheme.primary),
                                    )
                                }
                                Text(
                                    MoneyFormat.format(total),
                                    style = MaterialTheme.typography.labelSmall,
                                    modifier = Modifier
                                        .width(86.dp)
                                        .padding(start = 8.dp),
                                    maxLines = 1,
                                )
                            }
                        }
                    }
                }
            }
        }
        item {
            SectionTitle(stringResource(R.string.upcoming_bills), action = stringResource(R.string.view_all))
        }
        if (upcoming.isEmpty()) {
            item {
                PlannerCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.no_upcoming_bills),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        } else {
            items(upcoming.take(5).size) { index ->
                val bill = upcoming[index]
                PlannerCard(modifier = Modifier.fillMaxWidth(), onClick = { }) {
                    BillSummaryRow(bill, categoryMap[bill.categoryId]?.name)
                }
            }
        }
        item {
            SectionTitle(stringResource(R.string.recent_activity))
        }
        if (transactions.isEmpty()) {
            item {
                PlannerCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.no_transactions_yet),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(14.dp),
                    )
                }
            }
        } else {
            items(transactions.take(5).size) { index ->
                val tx = transactions[index]
                PlannerCard(modifier = Modifier.fillMaxWidth()) {
                    TransactionSummaryRow(tx, categoryMap[tx.categoryId]?.name)
                }
            }
        }
        item { Spacer(Modifier.height(80.dp)) }
    }

    if (showNewTransaction) {
        TransactionDialog(
            existing = null,
            categories = categories,
            onDismiss = { showNewTransaction = false },
            onSave = { type, amount, date, description, categoryId ->
                viewModel.addTransaction(type, amount, date, description, categoryId)
                showNewTransaction = false
            },
            initialType = newTransactionType,
        )
    }
}

@Composable
private fun QuickAction(
    icon: ImageVector,
    label: String,
    onClick: () -> Unit,
    primary: Boolean = false,
) {
    Column(
        horizontalAlignment = Alignment.CenterHorizontally,
        modifier = Modifier
            .width(76.dp)
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 4.dp),
    ) {
        Box(
            modifier = Modifier
                .size(48.dp)
                .clip(CircleShape)
                .background(if (primary) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant),
            contentAlignment = Alignment.Center,
        ) {
            Icon(
                icon,
                contentDescription = label,
                tint = if (primary) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.size(22.dp),
            )
        }
        Text(
            label,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 7.dp),
            maxLines = 1,
        )
    }
}

@Composable
private fun SummaryTile(label: String, value: String, color: Color? = null, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .background(MaterialTheme.colorScheme.surfaceVariant)
            .padding(12.dp),
    ) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = MaterialTheme.typography.titleMedium,
            color = color ?: MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 4.dp),
            maxLines = 1,
        )
    }
}

@Composable
fun BillSummaryRow(bill: BillEntity, categoryName: String?) {
    val today = DateUtils.today()
    val colors = LocalPlannerColors.current
    val overdue = bill.status == BillStatus.PENDING && bill.dueDate < today
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CategoryBadge(name = bill.description)
        Column(Modifier.weight(1f)) {
            Text(bill.description, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(categoryName, stringResource(R.string.due_on, DateUtils.format(bill.dueDate))).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            AmountText(bill.amountCents, color = if (overdue) colors.danger else null)
            if (overdue) {
                Text(
                    stringResource(R.string.overdue),
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.danger,
                    fontWeight = FontWeight.Bold,
                )
            }
        }
    }
}

@Composable
fun TransactionSummaryRow(tx: TransactionEntity, categoryName: String?) {
    val colors = LocalPlannerColors.current
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CategoryBadge(name = categoryName ?: tx.description)
        Column(Modifier.weight(1f)) {
            Text(tx.description, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                listOfNotNull(categoryName, DateUtils.format(tx.date)).joinToString(" · "),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        AmountText(
            tx.amountCents,
            color = if (tx.type == TxType.INCOME) colors.income else MaterialTheme.colorScheme.onSurface,
        )
    }
}

fun isListenerEnabled(context: Context): Boolean =
    NotificationManagerCompat.getEnabledListenerPackages(context).contains(context.packageName)

fun openNotificationListenerSettings(context: Context) {
    context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
}
