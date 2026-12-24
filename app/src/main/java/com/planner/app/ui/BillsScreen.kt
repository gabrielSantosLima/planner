package com.planner.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planner.app.R
import com.planner.app.data.BillEntity
import com.planner.app.domain.BillStatus
import com.planner.app.domain.DateUtils
import com.planner.app.domain.MoneyFormat

@Composable
fun BillsScreen(viewModel: PlannerViewModel) {
    val bills by viewModel.bills.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<BillEntity?>(null) }
    val categoryMap = categories.associateBy { it.id }
    val today = DateUtils.today()

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                title = stringResource(R.string.nav_bills),
                trailing = {
                    PillButton(
                        text = stringResource(R.string.add),
                        onClick = {
                            editing = null
                            showDialog = true
                        },
                        icon = Icons.Outlined.Add,
                    )
                },
            )
        }
        if (bills.isEmpty()) {
            item {
                PlannerCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.no_bills_yet),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(bills, key = { it.id }) { bill ->
                BillCard(
                    bill = bill,
                    categoryName = categoryMap[bill.categoryId]?.name,
                    today = today,
                    onClick = {
                        editing = bill
                        showDialog = true
                    },
                    onTogglePaid = {
                        if (bill.status == BillStatus.PAID) viewModel.unmarkBillPaid(bill.id) else viewModel.markBillPaid(bill.id)
                    },
                )
            }
        }
    }

    if (showDialog) {
        BillDialog(
            existing = editing,
            categories = categories,
            onDismiss = { showDialog = false },
            onSaveNew = { description, amount, dueDate, categoryId, frequency, interval, endDate, installmentCount ->
                viewModel.saveBill(description, amount, dueDate, categoryId, frequency, interval, endDate, installmentCount)
                showDialog = false
            },
            onSaveExisting = { description, amount, dueDate, categoryId ->
                editing?.let { bill ->
                    viewModel.updateBill(
                        bill.copy(
                            description = description,
                            amountCents = amount,
                            dueDate = dueDate,
                            categoryId = categoryId,
                        ),
                    )
                }
                showDialog = false
            },
            onDelete = editing?.let { bill ->
                {
                    viewModel.deleteBill(bill.id)
                    showDialog = false
                }
            },
        )
    }
}

@Composable
private fun BillCard(
    bill: BillEntity,
    categoryName: String?,
    today: Long,
    onClick: () -> Unit,
    onTogglePaid: () -> Unit,
) {
    val colors = LocalPlannerColors.current
    val paid = bill.status == BillStatus.PAID
    val overdue = !paid && bill.dueDate < today
    PlannerCard(modifier = Modifier.fillMaxWidth(), onClick = onClick) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            CategoryBadge(name = bill.description)
            Column(Modifier.weight(1f)) {
                Text(
                    text = bill.description + (bill.installmentIndex?.let { i -> " (#$i)" } ?: ""),
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                )
                val meta = buildList {
                    categoryName?.let { add(it) }
                    add(stringResource(R.string.due_on, DateUtils.format(bill.dueDate)))
                }.joinToString(" · ")
                Text(meta, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    modifier = Modifier.padding(top = 4.dp),
                ) {
                    Text(
                        MoneyFormat.format(bill.amountCents),
                        style = MaterialTheme.typography.titleMedium.copy(fontFeatureSettings = "tnum"),
                        fontWeight = FontWeight.Bold,
                        color = when {
                            paid -> MaterialTheme.colorScheme.onSurfaceVariant
                            overdue -> colors.danger
                            else -> MaterialTheme.colorScheme.onSurface
                        },
                    )
                    StatusBadge(
                        text = stringResource(
                            when {
                                paid -> R.string.paid
                                overdue -> R.string.overdue
                                else -> R.string.pending
                            },
                        ),
                        color = when {
                            paid -> colors.income
                            overdue -> colors.danger
                            else -> colors.warning
                        },
                    )
                }
            }
            IconButton(onClick = onTogglePaid) {
                Icon(
                    imageVector = if (paid) Icons.AutoMirrored.Outlined.Undo else Icons.Outlined.CheckCircle,
                    contentDescription = stringResource(if (paid) R.string.mark_unpaid else R.string.mark_paid),
                    tint = if (paid) MaterialTheme.colorScheme.onSurfaceVariant else colors.income,
                    modifier = Modifier.size(24.dp),
                )
            }
        }
    }
}
