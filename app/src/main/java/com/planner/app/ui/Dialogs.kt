package com.planner.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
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
import com.planner.app.R
import com.planner.app.data.BillEntity
import com.planner.app.data.CategoryEntity
import com.planner.app.data.NotificationDraftEntity
import com.planner.app.data.TransactionEntity
import com.planner.app.domain.DateUtils
import com.planner.app.domain.Frequency
import com.planner.app.domain.MoneyFormat
import com.planner.app.domain.TxType

@Composable
fun TransactionDialog(
    existing: TransactionEntity?,
    categories: List<CategoryEntity>,
    onDismiss: () -> Unit,
    onSave: (type: String, amountCents: Long, date: Long, description: String, categoryId: Long?) -> Unit,
    onDelete: (() -> Unit)? = null,
    initialType: String = TxType.EXPENSE,
) {
    var type by remember(existing, initialType) { mutableStateOf(existing?.type ?: initialType) }
    var amountText by remember(existing) {
        mutableStateOf(existing?.amountCents?.let { MoneyFormat.formatInput(it) } ?: "")
    }
    var description by remember(existing) { mutableStateOf(existing?.description ?: "") }
    var dateEpochDay by remember(existing) { mutableStateOf(existing?.date ?: DateUtils.today()) }
    val typedCategories = categories.filter { it.type == type }
    var categoryId by remember(existing, type) {
        mutableStateOf(
            existing?.categoryId?.takeIf { id -> categories.any { it.id == id && it.type == type } }
                ?: typedCategories.firstOrNull()?.id,
        )
    }
    var error by remember { mutableStateOf<String?>(null) }
    val errorAmount = stringResource(R.string.error_amount_positive)
    val errorDescription = stringResource(R.string.error_description_required)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.new_transaction else R.string.edit_transaction)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PillChip(stringResource(R.string.expense), type == TxType.EXPENSE, {
                        type = TxType.EXPENSE
                        categoryId = categories.firstOrNull { it.type == TxType.EXPENSE }?.id
                    })
                    PillChip(stringResource(R.string.income), type == TxType.INCOME, {
                        type = TxType.INCOME
                        categoryId = categories.firstOrNull { it.type == TxType.INCOME }?.id
                    })
                }
                PlannerTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = stringResource(R.string.amount_brl),
                    modifier = Modifier.fillMaxWidth(),
                )
                PlannerTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = stringResource(R.string.description),
                    modifier = Modifier.fillMaxWidth(),
                )
                PlannerDateField(
                    label = stringResource(R.string.date_format_label),
                    epochDay = dateEpochDay,
                    onChange = { dateEpochDay = it ?: dateEpochDay },
                    modifier = Modifier.fillMaxWidth(),
                )
                CategoryPicker(
                    categories = typedCategories,
                    selectedId = categoryId,
                    onSelect = { categoryId = it },
                    label = stringResource(R.string.category),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cents = MoneyFormat.parseToCents(amountText)
                error = when {
                    cents == null || cents <= 0 -> errorAmount
                    description.isBlank() -> errorDescription
                    else -> null
                }
                if (error == null) {
                    onSave(type, cents!!, dateEpochDay, description.trim(), categoryId)
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BillDialog(
    existing: BillEntity?,
    categories: List<CategoryEntity>,
    onDismiss: () -> Unit,
    onSaveNew: (
        description: String,
        amountCents: Long,
        dueDate: Long,
        categoryId: Long?,
        frequency: String,
        interval: Int,
        endDate: Long?,
        installmentCount: Int?,
    ) -> Unit,
    onSaveExisting: (description: String, amountCents: Long, dueDate: Long, categoryId: Long?) -> Unit,
    onDelete: (() -> Unit)? = null,
) {
    var description by remember(existing) { mutableStateOf(existing?.description ?: "") }
    var amountText by remember(existing) {
        mutableStateOf(existing?.amountCents?.let { MoneyFormat.formatInput(it) } ?: "")
    }
    var dueDateEpochDay by remember(existing) { mutableStateOf(existing?.dueDate ?: DateUtils.today()) }
    var kind by remember { mutableStateOf("ONE_OFF") }
    var frequency by remember { mutableStateOf(Frequency.MONTHLY) }
    var installmentText by remember { mutableStateOf("3") }
    var endDateEpochDay by remember { mutableStateOf<Long?>(null) }
    var categoryId by remember(existing) {
        mutableStateOf(existing?.categoryId ?: categories.firstOrNull()?.id)
    }
    var error by remember { mutableStateOf<String?>(null) }
    val errorAmount = stringResource(R.string.error_amount_positive)
    val errorDescription = stringResource(R.string.error_description_required)
    val errorCount = stringResource(R.string.error_invalid_installments)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(if (existing == null) R.string.new_bill else R.string.edit_bill)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                if (existing == null) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PillChip(stringResource(R.string.one_off), kind == "ONE_OFF", { kind = "ONE_OFF" })
                        PillChip(stringResource(R.string.recurring), kind == "RECURRING", { kind = "RECURRING" })
                        PillChip(stringResource(R.string.installments), kind == "INSTALLMENT", { kind = "INSTALLMENT" })
                    }
                }
                PlannerTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = stringResource(R.string.description),
                    modifier = Modifier.fillMaxWidth(),
                )
                PlannerTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = stringResource(if (kind == "INSTALLMENT") R.string.total_amount_brl else R.string.amount_brl),
                    modifier = Modifier.fillMaxWidth(),
                )
                PlannerDateField(
                    label = stringResource(if (kind == "INSTALLMENT") R.string.first_due_date else R.string.due_date_format),
                    epochDay = dueDateEpochDay,
                    onChange = { dueDateEpochDay = it ?: dueDateEpochDay },
                    modifier = Modifier.fillMaxWidth(),
                )
                CategoryPicker(
                    categories = categories.filter { it.type == TxType.EXPENSE },
                    selectedId = categoryId,
                    onSelect = { categoryId = it },
                    label = stringResource(R.string.category),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (existing == null && kind == "RECURRING") {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PillChip(stringResource(R.string.weekly), frequency == Frequency.WEEKLY, { frequency = Frequency.WEEKLY })
                        PillChip(stringResource(R.string.monthly), frequency == Frequency.MONTHLY, { frequency = Frequency.MONTHLY })
                        PillChip(stringResource(R.string.yearly), frequency == Frequency.YEARLY, { frequency = Frequency.YEARLY })
                    }
                    PlannerDateField(
                        label = stringResource(R.string.optional_end_date),
                        epochDay = endDateEpochDay,
                        onChange = { endDateEpochDay = it },
                        optional = true,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (existing == null && kind == "INSTALLMENT") {
                    PlannerTextField(
                        value = installmentText,
                        onValueChange = { installmentText = it },
                        label = stringResource(R.string.installment_count),
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
                if (onDelete != null) {
                    TextButton(onClick = onDelete) {
                        Text(stringResource(R.string.delete), color = MaterialTheme.colorScheme.error)
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cents = MoneyFormat.parseToCents(amountText)
                val count = installmentText.toIntOrNull()
                error = when {
                    cents == null || cents <= 0 -> errorAmount
                    description.isBlank() -> errorDescription
                    existing == null && kind == "INSTALLMENT" && (count == null || count < 2 || count > 36) -> errorCount
                    else -> null
                }
                if (error == null) {
                    if (existing != null) {
                        onSaveExisting(description.trim(), cents!!, dueDateEpochDay, categoryId)
                    } else {
                        onSaveNew(
                            description.trim(),
                            cents!!,
                            dueDateEpochDay,
                            categoryId,
                            when (kind) {
                                "RECURRING" -> frequency
                                "INSTALLMENT" -> Frequency.MONTHLY
                                else -> Frequency.NONE
                            },
                            1,
                            if (kind == "RECURRING") endDateEpochDay else null,
                            if (kind == "INSTALLMENT") count else null,
                        )
                    }
                }
            }) { Text(stringResource(R.string.save)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}

@Composable
fun DraftEditDialog(
    draft: NotificationDraftEntity,
    categories: List<CategoryEntity>,
    onDismiss: () -> Unit,
    onSave: (type: String, amountCents: Long, date: Long, description: String, categoryId: Long?) -> Unit,
) {
    var type by remember(draft) { mutableStateOf(draft.type ?: TxType.EXPENSE) }
    var amountText by remember(draft) {
        mutableStateOf(draft.amountCents?.let { MoneyFormat.formatInput(it) } ?: "")
    }
    var description by remember(draft) { mutableStateOf(draft.description ?: "") }
    var dateEpochDay by remember(draft) { mutableStateOf(draft.date ?: DateUtils.today()) }
    val typedCategories = categories.filter { it.type == type }
    var categoryId by remember(draft, type) {
        mutableStateOf(
            draft.suggestedCategoryId?.takeIf { id -> categories.any { it.id == id && it.type == type } }
                ?: typedCategories.firstOrNull()?.id,
        )
    }
    var error by remember { mutableStateOf<String?>(null) }
    val errorAmount = stringResource(R.string.error_amount_positive)
    val errorDescription = stringResource(R.string.error_description_required)

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.edit_draft)) },
        text = {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(14.dp),
            ) {
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PillChip(stringResource(R.string.expense), type == TxType.EXPENSE, {
                        type = TxType.EXPENSE
                        categoryId = categories.firstOrNull { it.type == TxType.EXPENSE }?.id
                    })
                    PillChip(stringResource(R.string.income), type == TxType.INCOME, {
                        type = TxType.INCOME
                        categoryId = categories.firstOrNull { it.type == TxType.INCOME }?.id
                    })
                }
                PlannerTextField(
                    value = amountText,
                    onValueChange = { amountText = it },
                    label = stringResource(R.string.amount_brl),
                    modifier = Modifier.fillMaxWidth(),
                )
                PlannerTextField(
                    value = description,
                    onValueChange = { description = it },
                    label = stringResource(R.string.description),
                    modifier = Modifier.fillMaxWidth(),
                )
                PlannerDateField(
                    label = stringResource(R.string.date_format_label),
                    epochDay = dateEpochDay,
                    onChange = { dateEpochDay = it ?: dateEpochDay },
                    modifier = Modifier.fillMaxWidth(),
                )
                CategoryPicker(
                    categories = typedCategories,
                    selectedId = categoryId,
                    onSelect = { categoryId = it },
                    label = stringResource(R.string.category),
                    modifier = Modifier.fillMaxWidth(),
                )
                if (error != null) {
                    Text(error!!, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val cents = MoneyFormat.parseToCents(amountText)
                error = when {
                    cents == null || cents <= 0 -> errorAmount
                    description.isBlank() -> errorDescription
                    else -> null
                }
                if (error == null) {
                    onSave(type, cents!!, dateEpochDay, description.trim(), categoryId)
                }
            }) { Text(stringResource(R.string.save_and_confirm)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) }
        },
    )
}
