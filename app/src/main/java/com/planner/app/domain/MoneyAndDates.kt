package com.planner.app.domain

import java.text.NumberFormat
import java.time.Instant
import java.time.LocalDate
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.util.Locale
import kotlin.math.min

object MoneyFormat {
    private val brl: Locale = Locale("pt", "BR")

    fun format(cents: Long): String {
        val formatter = NumberFormat.getCurrencyInstance(brl)
        return formatter.format(cents / 100.0).replace('\u00A0', ' ')
    }

    fun formatInput(cents: Long): String {
        val negative = cents < 0
        val abs = kotlin.math.abs(cents)
        val whole = abs / 100
        val frac = abs % 100
        return (if (negative) "-" else "") + "$whole," + frac.toString().padStart(2, '0')
    }

    fun parseToCents(text: String?): Long? {
        val raw = text?.trim().orEmpty().replace("R$", "").replace(" ", "")
        if (raw.isEmpty()) return null
        val negative = raw.startsWith("-")
        val cleaned = raw.removePrefix("-").removePrefix("+")
        if (!Regex("^[0-9.,]+$").matches(cleaned)) return null

        val hasComma = cleaned.contains(',')
        val hasDot = cleaned.contains('.')
        val normalized = when {
            hasComma && hasDot -> {
                if (cleaned.lastIndexOf(',') > cleaned.lastIndexOf('.')) {
                    cleaned.replace(".", "").replace(",", ".")
                } else {
                    cleaned.replace(",", "")
                }
            }
            hasComma -> cleaned.replace(',', '.')
            hasDot -> {
                val parts = cleaned.split('.')
                if (parts.size == 2 && parts[1].length == 2) cleaned
                else if (parts.drop(1).all { it.length == 3 }) cleaned.replace(".", "")
                else cleaned
            }
            else -> cleaned
        }
        val value = normalized.toDoubleOrNull() ?: return null
        val cents = kotlin.math.round(value * 100).toLong()
        return if (negative) -cents else cents
    }
}

object DateUtils {
    private val brFormatter = DateTimeFormatter.ofPattern("dd/MM/yyyy")
    private val brShortFormatter = DateTimeFormatter.ofPattern("dd/MM")

    fun today(): Long = LocalDate.now().toEpochDay()

    fun format(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(brFormatter)

    fun formatShort(epochDay: Long): String = LocalDate.ofEpochDay(epochDay).format(brShortFormatter)

    fun toUtcMillis(epochDay: Long): Long =
        LocalDate.ofEpochDay(epochDay).atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

    fun fromUtcMillis(millis: Long): Long =
        Instant.ofEpochMilli(millis).atZone(ZoneOffset.UTC).toLocalDate().toEpochDay()

    fun parse(text: String?): Long? {
        val raw = text?.trim().orEmpty()
        if (raw.isEmpty()) return null
        return try {
            LocalDate.parse(raw, brFormatter).toEpochDay()
        } catch (_: Exception) {
            try {
                LocalDate.parse(raw).toEpochDay()
            } catch (_: Exception) {
                try {
                    val year = LocalDate.now().year
                    val withYear = "$raw/${year}"
                    LocalDate.parse(withYear, brFormatter).toEpochDay()
                } catch (_: Exception) {
                    null
                }
            }
        }
    }

    fun monthBounds(epochDay: Long): Pair<Long, Long> {
        val date = LocalDate.ofEpochDay(epochDay)
        val ym = YearMonth.from(date)
        return ym.atDay(1).toEpochDay() to ym.atEndOfMonth().toEpochDay()
    }

    fun addDays(epochDay: Long, days: Long): Long = LocalDate.ofEpochDay(epochDay).plusDays(days).toEpochDay()

    fun clampDay(year: Int, month: Int, desiredDay: Int): LocalDate {
        val length = YearMonth.of(year, month).lengthOfMonth()
        return LocalDate.of(year, month, min(desiredDay, length))
    }
}

object RecurrenceCalculator {
    fun nextDate(anchorEpochDay: Long, frequency: String, interval: Int, occurrenceIndex: Int): Long {
        val step = interval.coerceAtLeast(1) * occurrenceIndex
        val anchor = LocalDate.ofEpochDay(anchorEpochDay)
        val date = when (frequency) {
            Frequency.WEEKLY -> anchor.plusWeeks(step.toLong())
            Frequency.MONTHLY -> {
                val ym = YearMonth.from(anchor).plusMonths(step.toLong())
                DateUtils.clampDay(ym.year, ym.monthValue, anchor.dayOfMonth)
            }
            Frequency.YEARLY -> {
                val year = anchor.year + step
                val month = anchor.monthValue
                DateUtils.clampDay(year, month, anchor.dayOfMonth)
            }
            else -> anchor
        }
        return date.toEpochDay()
    }

    fun splitInstallments(totalCents: Long, count: Int): List<Long> {
        require(count > 0) { "count must be positive" }
        val base = totalCents / count
        val remainder = (totalCents % count).toInt()
        return List(count) { index -> base + if (index < remainder) 1 else 0 }
    }

    fun installmentDates(anchorEpochDay: Long, count: Int): List<Long> =
        List(count) { index -> nextDate(anchorEpochDay, Frequency.MONTHLY, 1, index) }
}
