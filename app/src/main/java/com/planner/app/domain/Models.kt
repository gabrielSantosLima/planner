package com.planner.app.domain

object TxType {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
}

object TxSource {
    const val MANUAL = "MANUAL"
    const val BILL = "BILL"
    const val NOTIFICATION = "NOTIFICATION"
}

object BillStatus {
    const val PENDING = "PENDING"
    const val PAID = "PAID"
}

object SeriesKind {
    const val RECURRING = "RECURRING"
    const val INSTALLMENT = "INSTALLMENT"
}

object Frequency {
    const val NONE = "NONE"
    const val WEEKLY = "WEEKLY"
    const val MONTHLY = "MONTHLY"
    const val YEARLY = "YEARLY"
}

object DraftStatus {
    const val PENDING = "PENDING"
    const val CONFIRMED = "CONFIRMED"
    const val DISCARDED = "DISCARDED"
}

object ExtractionKind {
    const val EXPENSE = "EXPENSE"
    const val INCOME = "INCOME"
    const val IGNORE = "IGNORE"
}

object Provider {
    const val DEEPSEEK = "DEEPSEEK"
    const val RULES = "RULES"
}

object PendingState {
    const val WAITING = "WAITING"
    const val PAUSED_KEY_INVALID = "PAUSED_KEY_INVALID"
}

object FallbackReason {
    const val AI_DISABLED = "AI_DISABLED"
    const val AI_NOT_CONSENTED = "AI_NOT_CONSENTED"
    const val KEY_REMOVED = "KEY_REMOVED"
    const val AI_RETRY_EXHAUSTED = "AI_RETRY_EXHAUSTED"
    const val RULES_MANUAL = "RULES_MANUAL"
}

data class NotificationInput(
    val packageName: String,
    val appLabel: String?,
    val notificationKey: String?,
    val title: String?,
    val text: String,
    val postedAt: Long,
    val capturedAt: Long,
    val referenceEpochDay: Long,
)

data class ExtractionResult(
    val kind: String,
    val amountCents: Long?,
    val dateEpochDay: Long?,
    val description: String?,
    val categoryName: String?,
    val provider: String,
    val extractorVersion: String,
    val fallbackReason: String? = null,
    val requestTokens: Int? = null,
    val responseTokens: Int? = null,
    val estimatedCostUsd: Double? = null,
)

data class CategorySpec(
    val key: String,
    val type: String,
    val ptName: String,
    val enName: String,
    val sortOrder: Int,
)

object CategoryCatalog {
    val defaults: List<CategorySpec> = listOf(
        CategorySpec("housing", TxType.EXPENSE, "Moradia", "Housing", 10),
        CategorySpec("food", TxType.EXPENSE, "Alimentação", "Food", 20),
        CategorySpec("transport", TxType.EXPENSE, "Transporte", "Transport", 30),
        CategorySpec("health", TxType.EXPENSE, "Saúde", "Health", 40),
        CategorySpec("education", TxType.EXPENSE, "Educação", "Education", 50),
        CategorySpec("leisure", TxType.EXPENSE, "Lazer", "Leisure", 60),
        CategorySpec("shopping", TxType.EXPENSE, "Compras", "Shopping", 70),
        CategorySpec("services", TxType.EXPENSE, "Serviços e assinaturas", "Services & subscriptions", 80),
        CategorySpec("debt", TxType.EXPENSE, "Dívidas e empréstimos", "Debts & loans", 90),
        CategorySpec("taxes", TxType.EXPENSE, "Impostos e taxas", "Taxes & fees", 100),
        CategorySpec("pets", TxType.EXPENSE, "Pets", "Pets", 110),
        CategorySpec("gifts", TxType.EXPENSE, "Presentes e doações", "Gifts & donations", 120),
        CategorySpec("other_expense", TxType.EXPENSE, "Outros", "Other", 130),
        CategorySpec("salary", TxType.INCOME, "Salário", "Salary", 10),
        CategorySpec("extra_income", TxType.INCOME, "Renda extra", "Extra income", 20),
        CategorySpec("other_income", TxType.INCOME, "Outros", "Other", 30),
    )

    fun categoryName(name: String?, type: String? = null): String? {
        val normalized = TextNormalizer.normalize(name)
        if (normalized.isBlank()) return null
        return defaults
            .asSequence()
            .filter { type == null || it.type == type }
            .firstOrNull {
                TextNormalizer.normalize(it.ptName) == normalized ||
                    TextNormalizer.normalize(it.enName) == normalized ||
                    it.key == normalized
            }?.key
    }

    fun nameFor(spec: CategorySpec, language: String): String =
        if (language.startsWith("pt")) spec.ptName else spec.enName
}

object TextNormalizer {
    fun normalize(value: String?): String {
        if (value.isNullOrBlank()) return ""
        val decomposed = java.text.Normalizer.normalize(value, java.text.Normalizer.Form.NFD)
        return decomposed
            .replace(Regex("[\\u0300-\\u036f]"), "")
            .lowercase()
            .replace(Regex("\\s+"), " ")
            .trim()
    }
}
