package com.planner.app.domain

import java.security.MessageDigest

object NotificationFilter {
    private val ignorePatterns = listOf(
        Regex("\\bcodigo (de verificacao|pix)\\b"),
        Regex("\\botp\\b"),
        Regex("\\bsenha\\b"),
        Regex("\\bpromocao\\b"),
        Regex("\\boferta\\b"),
        Regex("\\blimite\\b"),
        Regex("\\bfatura (fechou|fechada|disponivel)\\b"),
        Regex("\\bcartao\\b.*\\bbloqueado\\b"),
        Regex("\\bboleto\\b.*\\b(gerado|vence|vencimento)\\b"),
        Regex("\\bdisponiveis para emprestimo\\b"),
        Regex("\\bagendad[oa]\\b"),
        Regex("\\bcupom\\b"),
        Regex("\\bsaldo e de\\b"),
        Regex("\\bacumulou\\b"),
        Regex("\\brecusada\\b"),
        Regex("\\bpendente de aprovacao\\b"),
    )

    private val amountPatterns = listOf(
        Regex("r\\$\\s*[\\d.]+,\\d{2}"),
        Regex("\\b\\d{1,3}(?:\\.\\d{3})*,\\d{2}\\b"),
    )

    private val transactionKeywords = listOf(
        "compra", "pagamento", "pago", "pagou", "pix", "recebido", "recebeu",
        "recebida", "enviado", "enviada", "enviou", "transferencia", "transferiu",
        "debito", "credito", "deposito", "estorno", "rendimento", "salario",
        "renda extra", "boleto", "debito automatico", "fatura", "emprestimo",
    )

    fun isCandidate(input: NotificationInput): Boolean {
        val normalized = TextNormalizer.normalize("${input.title.orEmpty()} ${input.text}")
        if (normalized.isBlank()) return false
        if (ignorePatterns.any { it.containsMatchIn(normalized) }) return false
        if (transactionKeywords.none { normalized.contains(it) }) return false
        if (amountPatterns.none { it.containsMatchIn(normalized) } && !normalized.contains("r$")) return false
        return true
    }
}

object NotificationHash {
    fun compute(input: NotificationInput): String {
        val normalized = TextNormalizer.normalize(
            "${input.packageName}|${input.title.orEmpty()}|${input.text}",
        )
        val digest = MessageDigest.getInstance("SHA-256").digest(normalized.toByteArray(Charsets.UTF_8))
        return digest.joinToString("") { "%02x".format(it) }
    }
}

object RulesExtractor {
    private val amountRegex = Regex("r\\$\\s*([\\d.]+),(\\d{2})")

    private val ignorePatterns = listOf(
        Regex("\\bcodigo (de verificacao|pix)\\b"),
        Regex("\\botp\\b"),
        Regex("\\bsenha\\b"),
        Regex("\\bpromocao\\b"),
        Regex("\\boferta\\b"),
        Regex("\\blimite\\b"),
        Regex("\\bfatura (fechou|fechada|disponivel)\\b"),
        Regex("\\bcartao\\b.*\\bbloqueado\\b"),
        Regex("\\bboleto\\b.*\\b(gerado|vence|vencimento)\\b"),
        Regex("\\bdisponiveis para emprestimo\\b"),
        Regex("\\bagendad[oa]\\b"),
        Regex("\\bcupom\\b"),
        Regex("\\bsaldo e de\\b"),
        Regex("\\bacumulou\\b"),
        Regex("\\brecusada\\b"),
        Regex("\\bpendente de aprovacao\\b"),
    )

    private val incomePatterns = listOf(
        Regex("\\brecebeu\\b"), Regex("\\brecebido\\b"), Regex("\\brecebida\\b"),
        Regex("\\bcreditado\\b"), Regex("\\bcreditada\\b"), Regex("\\bestorno\\b"),
        Regex("\\brendimento\\b"), Regex("\\bdeposito\\b"), Regex("\\bsalario\\b"),
        Regex("\\brenda extra\\b"),
    )

    private val expensePatterns = listOf(
        Regex("\\bcompra\\b"), Regex("\\bpagamento\\b"), Regex("\\bpagou\\b"),
        Regex("\\bpix enviado\\b"), Regex("\\benviou\\b"), Regex("\\benviada\\b"),
        Regex("\\btransferencia enviada\\b"), Regex("\\btransferiu\\b"),
        Regex("\\bdebito automatico\\b"), Regex("\\bboleto\\b"),
        Regex("\\bdas\\b.*\\bpago\\b"), Regex("\\bemprestimo\\b"),
    )

    private val expenseCategoryRules = listOf(
        "food" to listOf("padaria", "mercado", "supermercado", "restaurante", "ifood", "sabor caseiro"),
        "transport" to listOf("uber", "estacionamento", "posto", "shell", "auto center", "oficina"),
        "health" to listOf("farmacia", "drogaria", "academia", "smart fit"),
        "education" to listOf("escola", "idiomas", "faculdade", "livraria"),
        "leisure" to listOf("cinema"),
        "shopping" to listOf("magazine", "roupas", "loja de moveis"),
        "services" to listOf("netflix"),
        "pets" to listOf("pet shop", "pets"),
        "housing" to listOf("energia", "internet", "agua", "aluguel", "condominio"),
        "debt" to listOf("emprestimo"),
        "taxes" to listOf("das", "imposto"),
    )

    fun extract(input: NotificationInput): ExtractionResult {
        val raw = input.text.trim()
        val combined = TextNormalizer.normalize("${input.title.orEmpty()}. ${input.text}")
        if (ignorePatterns.any { it.containsMatchIn(combined) }) return ignore(input)
        val kind = when {
            incomePatterns.any { it.containsMatchIn(combined) } -> ExtractionKind.INCOME
            expensePatterns.any { it.containsMatchIn(combined) } -> ExtractionKind.EXPENSE
            else -> return ignore(input)
        }
        val amountMatch = amountRegex.find(combined) ?: return ignore(input)
        val cents = amountMatch.groupValues[1].replace(".", "").toLong() * 100 +
            amountMatch.groupValues[2].toLong()
        val date = parseDate(combined, input.referenceEpochDay)
        val description = inferDescription(raw)
        val categoryKey = inferCategoryKey(kind, "${input.text} ${description.orEmpty()}")
        return ExtractionResult(
            kind = kind,
            amountCents = cents,
            dateEpochDay = date,
            description = description,
            categoryName = CategoryCatalog.defaults.firstOrNull { it.key == categoryKey }?.ptName,
            provider = Provider.RULES,
            extractorVersion = "rules-v1",
        )
    }

    private fun ignore(input: NotificationInput) = ExtractionResult(
        kind = ExtractionKind.IGNORE,
        amountCents = null,
        dateEpochDay = null,
        description = null,
        categoryName = null,
        provider = Provider.RULES,
        extractorVersion = "rules-v1",
    )

    private fun parseDate(normalized: String, referenceEpochDay: Long): Long {
        if (Regex("\\bontem\\b").containsMatchIn(normalized)) return referenceEpochDay - 1
        if (Regex("\\bhoje\\b").containsMatchIn(normalized)) return referenceEpochDay
        val match = Regex("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?\\b").find(normalized)
        if (match != null) {
            val day = match.groupValues[1].toIntOrNull()
            val month = match.groupValues[2].toIntOrNull()
            val refYear = java.time.LocalDate.ofEpochDay(referenceEpochDay).year
            var year = match.groupValues[3].takeIf { it.isNotBlank() }?.toIntOrNull() ?: refYear
            if (year < 100) year += 2000
            if (day != null && month != null && month in 1..12 && day in 1..31) {
                return try {
                    java.time.LocalDate.of(year, month, day).toEpochDay()
                } catch (_: Exception) {
                    referenceEpochDay
                }
            }
        }
        return referenceEpochDay
    }

    private fun stripMerchant(value: String): String =
        value
            .replace(Regex("\\s+(aprovada|aprovado|realizado|realizada|recebido|recebida|paga|pago)\\b.*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+(em|as|às)\\s+\\d{1,2}/\\d{1,2}.*$", RegexOption.IGNORE_CASE), "")
            .replace(Regex("\\s+(via pix|no credito|no debito)\\b", RegexOption.IGNORE_CASE), "")
            .replace(Regex("[.,;:]+$"), "")
            .trim()

    private fun inferDescription(raw: String): String {
        val normalizedRaw = TextNormalizer.normalize(raw)
        if (normalizedRaw.contains("salario") && Regex("creditado|creditada|recebido").containsMatchIn(normalizedRaw)) {
            return "Salário"
        }
        Regex("\\bem\\s+(.+?)(?=\\s+em\\s+\\d|\\s+às\\s+\\d|\\s+as\\s+\\d|\\s+(?:aprovada|aprovado|realizado|realizada)\\b|[.,]|$)", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val candidate = stripMerchant(match.groupValues[1])
                if (candidate.isNotBlank() && !candidate.startsWith("R$", ignoreCase = true)) return candidate
            }
        Regex("\\bpara\\s+(.+?)(?=\\s+via\\s+Pix\\b|[.,]|$)", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val candidate = stripMerchant(match.groupValues[1])
                if (candidate.isNotBlank() && !candidate.startsWith("R$", ignoreCase = true)) return candidate
            }
        Regex("^(.+?)\\s*:\\s*r\\$\\s*[\\d.,]+", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val candidate = stripMerchant(
                    match.groupValues[1]
                        .replace(Regex("^(pagamento|conta|debito automatico|débito automático)\\s+(de\\s+)?", RegexOption.IGNORE_CASE), "")
                        .replace(Regex("\\s+(realizado|realizada|paga|pago|com sucesso)\\b", RegexOption.IGNORE_CASE), ""),
                )
                if (candidate.isNotBlank() && !candidate.equals("conta", true) && !candidate.equals("pagamento", true)) return candidate
            }
        Regex("\\breferente\\s+(?:a|à)\\s+(.+?)(?=[.,]|$)", RegexOption.IGNORE_CASE)
            .find(raw)?.let { return stripMerchant(it.groupValues[1]) }
        Regex("\\bde\\s+(?!r\\$)(.+?)(?=[.,]|$)", RegexOption.IGNORE_CASE)
            .find(raw)?.let { match ->
                val candidate = stripMerchant(match.groupValues[1])
                if (candidate.isNotBlank() && !candidate.lowercase().matches(Regex("janeiro|fevereiro|marco|março|abril|maio|junho|julho|agosto|setembro|outubro|novembro|dezembro"))) return candidate
            }
        Regex("^(?:pagamento|conta)\\s+de\\s+(.+?)\\s+de\\s+r\\$", RegexOption.IGNORE_CASE)
            .find(raw)?.let { return stripMerchant(it.groupValues[1]) }
        if (normalizedRaw.contains("deposito")) return "Depósito"
        if (normalizedRaw.contains("rendimento")) return "Rendimento"
        if (normalizedRaw.contains("aluguel")) return "Aluguel"
        if (normalizedRaw.contains("emprestimo")) return "empréstimo"
        if (normalizedRaw.contains("das")) return "DAS de MEI"
        if (normalizedRaw.contains("faculdade")) return "Faculdade"
        if (normalizedRaw.contains("internet")) return "internet"
        if (normalizedRaw.contains("energia")) return "Energia elétrica"
        if (normalizedRaw.contains("agua")) return "conta de água"
        return raw.take(80)
    }

    private fun inferCategoryKey(kind: String, text: String): String {
        val normalized = TextNormalizer.normalize(text)
        if (kind == ExtractionKind.INCOME) {
            return when {
                normalized.contains("salario") -> "salary"
                Regex("\\brenda extra\\b|\\bfreelance\\b|\\bvenda\\b|\\baluguel\\b").containsMatchIn(normalized) -> "extra_income"
                else -> "other_income"
            }
        }
        for ((key, keywords) in expenseCategoryRules) {
            if (keywords.any { normalized.contains(it) }) return key
        }
        return "other_expense"
    }
}
