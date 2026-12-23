package com.planner.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planner.app.R
import com.planner.app.domain.BillStatus
import com.planner.app.domain.DateUtils
import com.planner.app.domain.MoneyFormat
import com.planner.app.domain.PurchaseSimulator
import com.planner.app.domain.SimulatedBill
import com.planner.app.domain.SimulationResult
import com.planner.app.domain.TxType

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
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                title = stringResource(R.string.nav_planning),
                subtitle = stringResource(R.string.planning_subtitle),
            )
        }
        item {
            PlannerCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.simulator_title), style = MaterialTheme.typography.titleMedium)
                    OutlinedTextField(
                        value = description,
                        onValueChange = { description = it },
                        label = { Text(stringResource(R.string.simulator_item)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                    )
                    OutlinedTextField(
                        value = priceText,
                        onValueChange = { priceText = it },
                        label = { Text(stringResource(R.string.simulator_price)) },
                        singleLine = true,
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                    )
                    Text(
                        stringResource(R.string.simulator_installments),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp, bottom = 6.dp),
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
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
                Column(Modifier.padding(16.dp)) {
                    Text(stringResource(R.string.simulator_available_title), style = MaterialTheme.typography.titleMedium)
                    SimulatorSummaryRow(
                        label = stringResource(R.string.current_balance),
                        value = MoneyFormat.format(balance),
                    )
                    SimulatorSummaryRow(
                        label = stringResource(R.string.simulator_upcoming_bills),
                        value = "− ${MoneyFormat.format(upcomingBills)}",
                    )
                    AdvisorDivider()
                    SimulatorSummaryRow(
                        label = stringResource(R.string.simulator_available),
                        value = MoneyFormat.format(available),
                        bold = true,
                        color = if (available >= 0) colors.income else colors.danger,
                    )
                }
            }
        }
        if (result != null) {
            item {
                PlannerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            stringResource(if (result.fits) R.string.simulator_fits else R.string.simulator_does_not_fit),
                            style = MaterialTheme.typography.titleLarge,
                            color = if (result.fits) colors.income else colors.danger,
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
                            color = if (result.fits && !result.tight) MaterialTheme.colorScheme.onSurfaceVariant else colors.warning,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                        if (description.isNotBlank()) {
                            Text(
                                description.trim(),
                                style = MaterialTheme.typography.bodyMedium,
                                modifier = Modifier.padding(top = 8.dp),
                            )
                        }
                        SimulatorSummaryRow(
                            label = stringResource(R.string.simulator_available_before),
                            value = MoneyFormat.format(result.availableCents),
                        )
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
                        if (result.fits) {
                            Text(
                                stringResource(R.string.simulator_fits_note),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 8.dp),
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
            .padding(vertical = 5.dp),
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(
            value,
            style = if (bold) MaterialTheme.typography.titleMedium else MaterialTheme.typography.bodyMedium,
            fontWeight = if (bold) FontWeight.Bold else FontWeight.Normal,
            color = color ?: MaterialTheme.colorScheme.onSurface,
        )
    }
}

@Composable
private fun AdvisorDivider() {
    androidx.compose.material3.HorizontalDivider(
        modifier = Modifier.padding(vertical = 6.dp),
        color = MaterialTheme.colorScheme.outlineVariant,
    )
}

@Composable
private fun SurfaceNote(text: String) {
    androidx.compose.material3.Surface(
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
