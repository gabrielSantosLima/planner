package com.planner.app.domain

data class SimulatedBill(
    val amountCents: Long,
    val dueEpochDay: Long,
    val status: String,
)

data class SimulationResult(
    val balanceCents: Long,
    val upcomingBillsCents: Long,
    val availableCents: Long,
    val priceCents: Long,
    val installments: Int,
    val installmentAmountsCents: List<Long>,
    val upfrontCommitmentCents: Long,
    val afterPurchaseCents: Long,
    val totalCommitmentCents: Long,
    val fits: Boolean,
    val tight: Boolean,
)

object PurchaseSimulator {
    const val UPCOMING_WINDOW_DAYS = 30L
    const val TIGHT_THRESHOLD_CENTS = 10_000L

    fun upcomingBillsTotal(bills: List<SimulatedBill>, todayEpochDay: Long): Long {
        val cutoff = todayEpochDay + UPCOMING_WINDOW_DAYS
        return bills
            .filter { it.status == BillStatus.PENDING && it.dueEpochDay <= cutoff }
            .sumOf { it.amountCents }
    }

    fun calculate(
        balanceCents: Long,
        upcomingBillsCents: Long,
        priceCents: Long,
        installments: Int,
    ): SimulationResult {
        require(priceCents > 0) { "price must be positive" }
        val count = installments.coerceIn(1, 36)
        val available = balanceCents - upcomingBillsCents
        val amounts = if (count == 1) {
            listOf(priceCents)
        } else {
            RecurrenceCalculator.splitInstallments(priceCents, count)
        }
        val upfront = amounts.first()
        val after = available - upfront
        val fits = after >= 0
        return SimulationResult(
            balanceCents = balanceCents,
            upcomingBillsCents = upcomingBillsCents,
            availableCents = available,
            priceCents = priceCents,
            installments = count,
            installmentAmountsCents = amounts,
            upfrontCommitmentCents = upfront,
            afterPurchaseCents = after,
            totalCommitmentCents = priceCents,
            fits = fits,
            tight = fits && after < TIGHT_THRESHOLD_CENTS,
        )
    }
}
