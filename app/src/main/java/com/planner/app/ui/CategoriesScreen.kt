package com.planner.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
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
import com.planner.app.domain.TxType

@Composable
fun CategoriesScreen(viewModel: PlannerViewModel, onBack: () -> Unit) {
    val all by viewModel.allCategories.collectAsStateWithLifecycle()
    var showAdd by remember { mutableStateOf(false) }
    var editing by remember { mutableStateOf<CategoryEntity?>(null) }
    val activeExpense = all.filter { it.type == TxType.EXPENSE && !it.isArchived }
    val activeIncome = all.filter { it.type == TxType.INCOME && !it.isArchived }
    val archived = all.filter { it.isArchived }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        item {
            ScreenHeader(
                title = stringResource(R.string.categories),
                subtitle = stringResource(R.string.categories_hint),
                trailing = {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        PillButton(text = stringResource(R.string.add), onClick = { showAdd = true })
                        TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
                    }
                },
            )
        }
        item {
            SectionTitle(stringResource(R.string.expense_categories))
            CategoryList(activeExpense, onEdit = { editing = it }, onRemove = { viewModel.removeCategory(it.id) })
        }
        item {
            SectionTitle(stringResource(R.string.income_categories))
            CategoryList(activeIncome, onEdit = { editing = it }, onRemove = { viewModel.removeCategory(it.id) })
        }
        if (archived.isNotEmpty()) {
            item {
                SectionTitle(stringResource(R.string.archived_categories))
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    archived.forEach { category ->
                        PlannerCard(modifier = Modifier.fillMaxWidth()) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(12.dp),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                            ) {
                                Text(
                                    category.name,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.weight(1f),
                                )
                                TextButton(onClick = { viewModel.restoreCategory(category.id) }) {
                                    Text(stringResource(R.string.restore))
                                }
                            }
                        }
                    }
                }
            }
        }
        item { androidx.compose.foundation.layout.Spacer(Modifier.padding(30.dp)) }
    }

    if (showAdd) {
        var name by remember { mutableStateOf("") }
        var type by remember { mutableStateOf(TxType.EXPENSE) }
        AlertDialog(
            onDismissRequest = { showAdd = false },
            title = { Text(stringResource(R.string.new_category)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it },
                        label = { Text(stringResource(R.string.name)) },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PillChip(stringResource(R.string.expense), type == TxType.EXPENSE, { type = TxType.EXPENSE })
                        PillChip(stringResource(R.string.income), type == TxType.INCOME, { type = TxType.INCOME })
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.addCategory(name, type)
                    showAdd = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { showAdd = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    editing?.let { category ->
        var name by remember(category.id) { mutableStateOf(category.name) }
        AlertDialog(
            onDismissRequest = { editing = null },
            title = { Text(stringResource(R.string.rename_category)) },
            text = {
                OutlinedTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = { Text(stringResource(R.string.name)) },
                    singleLine = true,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.renameCategory(category.id, name)
                    editing = null
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { editing = null }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }
}

@Composable
private fun CategoryList(
    categories: List<CategoryEntity>,
    onEdit: (CategoryEntity) -> Unit,
    onRemove: (CategoryEntity) -> Unit,
) {
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        categories.forEach { category ->
            PlannerCard(modifier = Modifier.fillMaxWidth()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 12.dp, vertical = 8.dp),
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                ) {
                    Text(category.name, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                    TextButton(onClick = { onEdit(category) }) { Text(stringResource(R.string.edit)) }
                    TextButton(onClick = { onRemove(category) }) {
                        Text(stringResource(R.string.remove), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        }
    }
}
