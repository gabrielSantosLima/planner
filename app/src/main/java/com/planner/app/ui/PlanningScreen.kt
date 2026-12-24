package com.planner.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planner.app.R
import com.planner.app.domain.DateUtils
import com.planner.app.domain.MoneyFormat
import com.planner.app.domain.PurchaseSimulator
import com.planner.app.domain.SimulatedBill
import com.planner.app.domain.TxType

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PlanningScreen(viewModel: PlannerViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val transactions by viewModel.transactions.collectAsStateWithLifecycle()
    val bills by viewModel.bills.collectAsStateWithLifecycle()
    val current = settings ?: return
    val colors = LocalPlannerColors.current
    val today = DateUtils.today()
    val balance = current.initialBalanceCents +
        transactions.filter { it.type == TxType.INCOME }.sumOf { it.amountCents } -
        transactions.filter { it.type == TxType.EXPENSE }.sumOf { it.amountCents }
    val upcomingBills = PurchaseSimulator.upcomingBillsTotal(
        bills.map { SimulatedBill(it.amountCents, it.dueDate, it.status) },
        today,
    )
    val available = balance - upcomingBills

    var description by remember { mutableStateOf("") }
    var priceText by remember { mutableStateOf("") }
    var installments by remember { mutableIntStateOf(1) }
    val priceCents = MoneyFormat.parseToCents(priceText)
    val result = priceCents?.takeIf { it > 0 }?.let {
        PurchaseSimulator.calculate(balance, upcomingBills, it, installments)
    }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            ScreenHeader(title = stringResource(R.string.nav_planning))
        }
        item {
            PlannerCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text(stringResource(R.string.simulator_title), style = MaterialTheme.typography.titleMedium)
                    PlannerTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = stringResource(R.string.simulator_item),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                    )
                    PlannerTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = stringResource(R.string.simulator_price),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                    )
                    Text(
                        stringResource(R.string.simulator_installments),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 16.dp, bottom = 8.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PillChip(stringResource(R.string.cash), installments == 1, { installments = 1 })
                        listOf(2, 3, 6, 12).forEach { count ->
                            PillChip("${count}x", installments == count, { installments = count })
                        }
                    }
                }
            }
        }
        item {
            PlannerCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text(stringResource(R.string.simulator_available_title), style = MaterialTheme.typography.titleMedium)
                    Column(
                        modifier = Modifier.padding(top = 6.dp),
                        verticalArrangement = Arrangement.spacedBy(2.dp),
                    ) {
                        SimulatorSummaryRow(
                            label = stringResource(R.string.current_balance),
                            value = MoneyFormat.format(balance),
                        )
                        SimulatorSummaryRow(
                            label = stringResource(R.string.simulator_upcoming_bills),
                            value = "− ${MoneyFormat.format(upcomingBills)}",
                        )
                        HorizontalDivider(
                            modifier = Modifier.padding(vertical = 6.dp),
                            color = MaterialTheme.colorScheme.outlineVariant,
                        )
                        SimulatorSummaryRow(
                            label = stringResource(R.string.simulator_available),
                            value = MoneyFormat.format(available),
                            bold = true,
                            color = if (available >= 0) colors.income else colors.danger,
                        )
                    }
                }
            }
        }
        if (result != null) {
            item {
                PlannerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(18.dp)) {
                        Text(
                            stringResource(
                                when {
                                    !result.fits -> R.string.simulator_does_not_fit
                                    result.tight -> R.string.simulator_tight_headline
                                    else -> R.string.simulator_fits
                                },
                            ),
                            style = MaterialTheme.typography.titleLarge,
                            color = when {
                                !result.fits -> colors.danger
                                result.tight -> colors.warning
                                else -> colors.income
                            },
                            fontWeight = FontWeight.Bold,
                        )
                        val subtitle = when {
                            !result.fits -> stringResource(
                                R.string.simulator_missing_amount,
                                MoneyFormat.format(-result.afterPurchaseCents),
                            )
                            result.tight -> stringResource(R.string.simulator_tight)
                            else -> stringResource(R.string.simulator_fits_detail)
                        }
                        Text(
                            subtitle,
                            style = MaterialTheme.typography.bodyMedium,
                            color = when {
                                !result.fits -> colors.danger
                                result.tight -> colors.warning
                                else -> MaterialTheme.colorScheme.onSurfaceVariant
                            },
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        if (description.isNotBlank()) {
                            Text(
                                description.trim(),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }
                        Column(modifier = Modifier.padding(top = 8.dp)) {
                            if (result.installments > 1) {
                                SimulatorSummaryRow(
                                    label = stringResource(R.string.simulator_installment_plan, result.installments),
                                    value = MoneyFormat.format(result.installmentAmountsCents.first()),
                                )
                                SimulatorSummaryRow(
                                    label = stringResource(R.string.simulator_installment_note),
                                    value = MoneyFormat.format(result.totalCommitmentCents),
                                )
                            }
                            SimulatorSummaryRow(
                                label = if (result.installments > 1) stringResource(R.string.simulator_after_first) else stringResource(R.string.simulator_after_purchase),
                                value = MoneyFormat.format(result.afterPurchaseCents),
                                bold = true,
                                color = if (result.afterPurchaseCents >= 0) colors.income else colors.danger,
                            )
                        }
                        if (result.fits) {
                            Text(
                                stringResource(if (result.installments > 1) R.string.simulator_fits_note else R.string.simulator_cash_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 10.dp),
                            )
                        }
                    }
                }
            }
        }
        item {
            SurfaceNote(text = stringResource(R.string.simulator_rules_note))
        }
    }
}

@Composable
private fun SimulatorSummaryRow(
    label: String,
    value: String,
    bold: Boolean = false,
    color: androidx.compose.ui.graphics.Color? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.Top,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.weight(1f),
        )
        Text(
            value,
            style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Medium,
            color = color ?: MaterialTheme.colorScheme.onSurface,
            textAlign = TextAlign.End,
            maxLines = 1,
            softWrap = false,
            modifier = Modifier.wrapContentWidth(Alignment.End),
        )
    }
}

@Composable
private fun SurfaceNote(text: String) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surfaceVariant,
    ) {
        Text(
            text = text,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(14.dp),
        )
    }
}
