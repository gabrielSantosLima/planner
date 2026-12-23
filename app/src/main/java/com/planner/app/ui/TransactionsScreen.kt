package com.planner.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planner.app.R
import com.planner.app.data.CategoryEntity
import com.planner.app.data.TransactionEntity
import com.planner.app.domain.TxType

@Composable
fun TransactionsScreen(viewModel: PlannerViewModel) {
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    var filter by remember { mutableStateOf("ALL") }
    var showDialog by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<TransactionEntity?>(null) }
    val categoryMap = categories.associateBy { it.id }
    val filtered = transactions.filter {
        filter == "ALL" || (filter == TxType.EXPENSE && it.type == TxType.EXPENSE) ||
            (filter == TxType.INCOME && it.type == TxType.INCOME)
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            ScreenHeader(
                title = stringResource(R.string.nav_transactions),
                subtitle = stringResource(R.string.transactions_subtitle),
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
        item {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PillChip(stringResource(R.string.filter_all), filter == "ALL", { filter = "ALL" })
                PillChip(stringResource(R.string.expense), filter == TxType.EXPENSE, { filter = TxType.EXPENSE })
                PillChip(stringResource(R.string.income), filter == TxType.INCOME, { filter = TxType.INCOME })
            }
        }
        if (filtered.isEmpty()) {
            item {
                PlannerCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.no_transactions_yet),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(filtered, key = { it.id }) { tx ->
                PlannerCard(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = {
                        editing = tx
                        showDialog = true
                    },
                ) {
                    TransactionSummaryRow(tx, categoryMap[tx.categoryId]?.name)
                }
            }
        }
    }

    if (showDialog) {
        TransactionDialog(
            existing = editing,
            categories = categories,
            onDismiss = { showDialog = false },
            onSave = { type, amount, date, description, categoryId ->
                val current = editing
                if (current == null) {
                    viewModel.addTransaction(type, amount, date, description, categoryId)
                } else {
                    viewModel.updateTransaction(current.id, type, amount, date, description, categoryId)
                }
                showDialog = false
            },
            onDelete = editing?.let { current ->
                {
                    viewModel.deleteTransaction(current.id)
                    showDialog = false
                }
            },
        )
    }
}
