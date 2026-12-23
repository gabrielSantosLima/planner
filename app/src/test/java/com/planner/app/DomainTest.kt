package com.planner.app

import com.planner.app.ai.DeepSeekNormalizer
import com.planner.app.ai.PromptBuilder
import com.planner.app.domain.CategoryCatalog
import com.planner.app.domain.DateUtils
import com.planner.app.domain.ExtractionKind
import com.planner.app.domain.Frequency
import com.planner.app.domain.MoneyFormat
import com.planner.app.domain.NotificationFilter
import com.planner.app.domain.NotificationHash
import com.planner.app.domain.NotificationInput
import com.planner.app.domain.Provider
import com.planner.app.domain.RecurrenceCalculator
import com.planner.app.domain.RulesExtractor
import com.planner.app.domain.TxType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class DomainTest {
    private val referenceDay = LocalDate.parse("2026-12-23").toEpochDay()

    @Test
    fun moneyFormattingAndParsing() {
        assertEquals(123456L, MoneyFormat.parseToCents("1.234,56"))
        assertEquals(1290L, MoneyFormat.parseToCents("R$ 12,90"))
        assertEquals(123400L, MoneyFormat.parseToCents("1234"))
        assertEquals(123456L, MoneyFormat.parseToCents("1234.56"))
        assertNull(MoneyFormat.parseToCents("abc"))
        assertEquals("12,90", MoneyFormat.formatInput(1290))
        assertTrue(MoneyFormat.format(123456).contains("1.234,56"))
    }

    @Test
    fun dateParsingAndMonthBounds() {
        assertEquals(referenceDay, DateUtils.parse("23/12/2026"))
        assertEquals(LocalDate.parse("2026-12-23").toEpochDay(), DateUtils.parse("2026-12-23"))
        val (start, end) = DateUtils.monthBounds(LocalDate.parse("2026-02-15").toEpochDay())
        assertEquals(LocalDate.parse("2026-02-01").toEpochDay(), start)
        assertEquals(LocalDate.parse("2026-02-28").toEpochDay(), end)
    }

    @Test
    fun recurrencePreservesMonthEndAnchorAndClampsLeapYear() {
        val jan31 = LocalDate.parse("2026-01-31").toEpochDay()
        val feb = RecurrenceCalculator.nextDate(jan31, Frequency.MONTHLY, 1, 1)
        val mar = RecurrenceCalculator.nextDate(jan31, Frequency.MONTHLY, 1, 2)
        assertEquals(LocalDate.parse("2026-02-28"), LocalDate.ofEpochDay(feb))
        assertEquals(LocalDate.parse("2026-03-31"), LocalDate.ofEpochDay(mar))

        val leapDay = LocalDate.parse("2024-02-29").toEpochDay()
        val nextYear = RecurrenceCalculator.nextDate(leapDay, Frequency.YEARLY, 1, 1)
        assertEquals(LocalDate.parse("2025-02-28"), LocalDate.ofEpochDay(nextYear))

        val weekly = RecurrenceCalculator.nextDate(referenceDay, Frequency.WEEKLY, 2, 3)
        assertEquals(LocalDate.parse("2026-12-23").plusWeeks(6).toEpochDay(), weekly)
    }

    @Test
    fun installmentSplitAndDates() {
        val parts = RecurrenceCalculator.splitInstallments(1000, 3)
        assertEquals(listOf(334L, 333L, 333L), parts)
        assertEquals(1000L, parts.sum())
        val dates = RecurrenceCalculator.installmentDates(LocalDate.parse("2026-01-31").toEpochDay(), 3)
        assertEquals(LocalDate.parse("2026-01-31").toEpochDay(), dates[0])
        assertEquals(LocalDate.parse("2026-02-28").toEpochDay(), dates[1])
        assertEquals(LocalDate.parse("2026-03-31").toEpochDay(), dates[2])
    }

    @Test
    fun rulesExtractorHandlesPurchasePixSalaryAndIgnore() {
        val purchase = input("Nubank", "Compra aprovada", "Compra aprovada de R$ 76,40 em Padaria Central em 23/12 às 09:14.")
        val result = RulesExtractor.extract(purchase)
        assertEquals(ExtractionKind.EXPENSE, result.kind)
        assertEquals(7640L, result.amountCents)
        assertEquals(referenceDay, result.dateEpochDay)
        assertEquals("Padaria Central", result.description)
        assertEquals(Provider.RULES, result.provider)
        assertEquals("food", CategoryCatalog.categoryName(result.categoryName, TxType.EXPENSE))

        val pix = RulesExtractor.extract(
            input("Inter", "Pix recebido", "Você recebeu um Pix de R$ 250,00 de Maria Souza."),
        )
        assertEquals(ExtractionKind.INCOME, pix.kind)
        assertEquals(25000L, pix.amountCents)
        assertEquals("Maria Souza", pix.description)
        assertEquals("other_income", CategoryCatalog.categoryName(pix.categoryName, TxType.INCOME))

        val salary = RulesExtractor.extract(
            input("Itaú", "Salário creditado", "Salário de dezembro creditado: R$ 3.500,00."),
        )
        assertEquals(ExtractionKind.INCOME, salary.kind)
        assertEquals(350000L, salary.amountCents)
        assertEquals("salary", CategoryCatalog.categoryName(salary.categoryName, TxType.INCOME))

        val otp = RulesExtractor.extract(
            input("Nubank", "Código de verificação", "Seu código de verificação é 482913. Nunca compartilhe."),
        )
        assertEquals(ExtractionKind.IGNORE, otp.kind)

        val yesterday = RulesExtractor.extract(
            input("C6", "Compra aprovada", "Compra de R$ 12,90 em Padaria Pão Quente ontem."),
        )
        assertEquals(referenceDay - 1, yesterday.dateEpochDay)
    }

    @Test
    fun filterRejectsNegativeNotificationsAndAcceptsCandidates() {
        assertTrue(NotificationFilter.isCandidate(input("Nubank", "Compra aprovada", "Compra aprovada de R$ 76,40 em Padaria Central.")))
        assertFalse(NotificationFilter.isCandidate(input("Nubank", "Código", "Seu código de verificação é 482913.")))
        assertFalse(NotificationFilter.isCandidate(input("Nubank", "Fatura", "Sua fatura fechou em R$ 1.234,56.")))
        assertFalse(NotificationFilter.isCandidate(input("Nubank", "Pix agendado", "Pix agendado de R$ 120,00 para 26/12.")))
    }

    @Test
    fun notificationHashIsStableAndSensitiveToText() {
        val a = input("Nubank", "Compra aprovada", "Compra aprovada de R$ 76,40 em Padaria Central.")
        val b = input("Nubank", "Compra aprovada", "Compra aprovada de R$ 76,40 em Padaria Central.")
        val c = input("Nubank", "Compra aprovada", "Compra aprovada de R$ 76,41 em Padaria Central.")
        assertEquals(NotificationHash.compute(a), NotificationHash.compute(b))
        assertTrue(NotificationHash.compute(a) != NotificationHash.compute(c))
    }

    @Test
    fun deepSeekNormalizerParsesValidJsonAndRejectsMalformed() {
        val json = """{"kind":"EXPENSE","amount":"1.299,00","date":"2026-12-23","description":"Magazine Luiza","category":"Compras"}"""
        val result = DeepSeekNormalizer.normalize(json, referenceDay, "deepseek-ai/DeepSeek-V4.1-Flash-1214")
        assertNotNull(result)
        assertEquals(ExtractionKind.EXPENSE, result!!.kind)
        assertEquals(129900L, result.amountCents)
        assertEquals(referenceDay, result.dateEpochDay)
        assertEquals("Magazine Luiza", result.description)
        assertEquals(Provider.DEEPSEEK, result.provider)
        assertEquals("Compras", result.categoryName)

        val fenced = DeepSeekNormalizer.normalize(
            "```json\n{\"kind\":\"INCOME\",\"amount\":\"250,00\",\"date\":\"2026-12-23\",\"description\":\"Maria\",\"category\":\"Outros\"}\n```",
            referenceDay,
            "model",
        )
        assertEquals(ExtractionKind.INCOME, fenced?.kind)
        assertEquals(25000L, fenced?.amountCents)
        assertTrue(DeepSeekNormalizer.normalize("not json", referenceDay, "model") == null)
        val ignore = DeepSeekNormalizer.normalize(
            """{"kind":"IGNORE","amount":null,"date":null,"description":null,"category":null}""",
            referenceDay,
            "model",
        )
        assertEquals(ExtractionKind.IGNORE, ignore?.kind)
    }

    @Test
    fun promptVersionIsStable() {
        assertEquals("deepseek-ptbr-v1", PromptBuilder.PROMPT_VERSION)
        assertTrue(PromptBuilder.systemPrompt.contains("IGNORE"))
        assertTrue(PromptBuilder.userPrompt(input("Nubank", "T", "x")).contains("2026-12-23"))
    }

    @Test
    fun purchaseSimulatorUses30DayWindowIncludingOverdueAndExcludesPaidOrLaterBills() {
        val today = referenceDay
        val bills = listOf(
            com.planner.app.domain.SimulatedBill(10_000L, today - 1, com.planner.app.domain.BillStatus.PENDING),
            com.planner.app.domain.SimulatedBill(20_000L, today + 30, com.planner.app.domain.BillStatus.PENDING),
            com.planner.app.domain.SimulatedBill(30_000L, today + 31, com.planner.app.domain.BillStatus.PENDING),
            com.planner.app.domain.SimulatedBill(5_000L, today + 2, com.planner.app.domain.BillStatus.PAID),
        )
        assertEquals(30_000L, com.planner.app.domain.PurchaseSimulator.upcomingBillsTotal(bills, today))
    }

    @Test
    fun purchaseSimulatorCashAndInstallments() {
        val simulator = com.planner.app.domain.PurchaseSimulator
        val availableAfterBills = simulator.calculate(
            balanceCents = 100_000L,
            upcomingBillsCents = 30_000L,
            priceCents = 60_000L,
            installments = 1,
        )
        assertEquals(70_000L, availableAfterBills.availableCents)
        assertEquals(10_000L, availableAfterBills.afterPurchaseCents)
        assertTrue(availableAfterBills.fits)
        assertFalse(availableAfterBills.tight)

        val tight = simulator.calculate(100_000L, 30_000L, 60_001L, 1)
        assertTrue(tight.fits)
        assertTrue(tight.tight)

        val doesNotFit = simulator.calculate(100_000L, 30_000L, 80_000L, 1)
        assertFalse(doesNotFit.fits)
        assertEquals(-10_000L, doesNotFit.afterPurchaseCents)

        val installments = simulator.calculate(100_000L, 30_000L, 90_000L, 3)
        assertEquals(listOf(30_000L, 30_000L, 30_000L), installments.installmentAmountsCents)
        assertEquals(30_000L, installments.upfrontCommitmentCents)
        assertEquals(40_000L, installments.afterPurchaseCents)
        assertEquals(90_000L, installments.totalCommitmentCents)
        assertTrue(installments.fits)

        val withRemainder = simulator.calculate(100_000L, 30_000L, 100_000L, 3)
        assertEquals(listOf(33_334L, 33_333L, 33_333L), withRemainder.installmentAmountsCents)
        assertEquals(33_334L, withRemainder.upfrontCommitmentCents)
        assertEquals(36_666L, withRemainder.afterPurchaseCents)
        assertTrue(withRemainder.fits)
    }

    private fun input(app: String, title: String, text: String) = NotificationInput(
        packageName = "com.example.bank",
        appLabel = app,
        notificationKey = "key",
        title = title,
        text = text,
        postedAt = 1_700_000_000_000,
        capturedAt = 1_700_000_000_000,
        referenceEpochDay = referenceDay,
    )
}
