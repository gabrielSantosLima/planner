package com.planner.app.ai

import com.planner.app.domain.CategoryCatalog
import com.planner.app.domain.DateUtils
import com.planner.app.domain.ExtractionKind
import com.planner.app.domain.ExtractionResult
import com.planner.app.domain.MoneyFormat
import com.planner.app.domain.NotificationInput
import com.planner.app.domain.Provider
import com.planner.app.domain.TextNormalizer
import com.planner.app.domain.TxType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonArray
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlin.random.Random
import javax.inject.Inject
import javax.inject.Singleton

sealed class DeepSeekResult {
    data class Success(
        val extraction: ExtractionResult,
        val requestTokens: Int?,
        val responseTokens: Int?,
        val estimatedCostUsd: Double?,
    ) : DeepSeekResult()

    data class Failure(
        val reason: String,
        val retryable: Boolean,
        val authError: Boolean,
    ) : DeepSeekResult()
}

data class KeyTestResult(val ok: Boolean, val message: String)

@Singleton
class DeepSeekClient @Inject constructor() {
    private val json = Json { ignoreUnknownKeys = true }
    private val client = OkHttpClient.Builder()
        .connectTimeout(5, TimeUnit.SECONDS)
        .readTimeout(12, TimeUnit.SECONDS)
        .callTimeout(15, TimeUnit.SECONDS)
        .build()

    suspend fun extract(
        input: NotificationInput,
        apiKey: String,
        model: String,
    ): DeepSeekResult = withContext(Dispatchers.IO) {
        val body = buildJsonObject {
            put("model", model)
            put("temperature", 0)
            put("max_tokens", 200)
            put("response_format", buildJsonObject { put("type", "json_object") })
            put(
                "messages",
                buildJsonArray {
                    add(
                        buildJsonObject {
                            put("role", "system")
                            put("content", PromptBuilder.systemPrompt)
                        },
                    )
                    add(
                        buildJsonObject {
                            put("role", "user")
                            put("content", PromptBuilder.userPrompt(input))
                        },
                    )
                },
            )
        }.toString()

        var lastReason = "NETWORK"
        for (attempt in 0..2) {
            try {
                val request = Request.Builder()
                    .url(ENDPOINT)
                    .header("Authorization", "Bearer $apiKey")
                    .header("Content-Type", "application/json")
                    .post(body.toRequestBody(JSON_MEDIA))
                    .build()
                client.newCall(request).execute().use { response ->
                    val code = response.code
                    val text = response.body?.string().orEmpty()
                    if (code == 401 || code == 403) {
                        return@withContext DeepSeekResult.Failure("HTTP_$code", retryable = false, authError = true)
                    }
                    if (code == 429 || code >= 500 || code == 408) {
                        lastReason = "HTTP_$code"
                        if (attempt < 2) {
                            val retryAfter = response.header("Retry-After")?.toLongOrNull()?.times(1000L)
                            val backoff = minOf(retryAfter ?: (500L * (1L shl attempt)), 10_000L)
                            delay(backoff + Random.nextLong(0L, 250L))
                            continue
                        }
                        return@withContext DeepSeekResult.Failure(lastReason, retryable = true, authError = false)
                    }
                    if (!response.isSuccessful) {
                        return@withContext DeepSeekResult.Failure("HTTP_$code", retryable = true, authError = false)
                    }
                    val content = extractContent(text)
                    val extraction = DeepSeekNormalizer.normalize(content, input.referenceEpochDay, model)
                        ?: return@withContext DeepSeekResult.Failure("INVALID_RESPONSE", retryable = true, authError = false)
                    val usage = runCatching { json.parseToJsonElement(text).jsonObject["usage"]?.jsonObject }.getOrNull()
                    val requestTokens = usage?.get("prompt_tokens")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    val responseTokens = usage?.get("completion_tokens")?.jsonPrimitive?.contentOrNull?.toIntOrNull()
                    val cost = usage?.get("estimated_cost")?.jsonPrimitive?.contentOrNull?.toDoubleOrNull()
                    return@withContext DeepSeekResult.Success(extraction, requestTokens, responseTokens, cost)
                }
            } catch (e: Exception) {
                lastReason = when (e) {
                    is java.net.SocketTimeoutException -> "TIMEOUT"
                    is java.net.UnknownHostException -> "NETWORK"
                    else -> "NETWORK"
                }
                if (attempt < 2) {
                    val backoff = minOf(500L * (1L shl attempt), 5_000L)
                    delay(backoff + Random.nextLong(0L, 250L))
                    continue
                }
            }
        }
        DeepSeekResult.Failure(lastReason, retryable = true, authError = false)
    }

    suspend fun testKey(apiKey: String): KeyTestResult = withContext(Dispatchers.IO) {
        try {
            val body = buildJsonObject {
                put("model", DEFAULT_MODEL)
                put("temperature", 0)
                put("max_tokens", 5)
                put(
                    "messages",
                    buildJsonArray {
                        add(buildJsonObject { put("role", "user"); put("content", "Responda apenas: ok") })
                    },
                )
            }.toString()
            val request = Request.Builder()
                .url(ENDPOINT)
                .header("Authorization", "Bearer $apiKey")
                .header("Content-Type", "application/json")
                .post(body.toRequestBody(JSON_MEDIA))
                .build()
            client.newCall(request).execute().use { response ->
                when {
                    response.isSuccessful -> KeyTestResult(true, "OK")
                    response.code == 401 || response.code == 403 -> KeyTestResult(false, "KEY_INVALID")
                    else -> KeyTestResult(false, "HTTP_${response.code}")
                }
            }
        } catch (_: Exception) {
            KeyTestResult(false, "NETWORK")
        }
    }

    private fun extractContent(responseText: String): String? {
        return try {
            val root = json.parseToJsonElement(responseText).jsonObject
            val content = root["choices"]?.jsonArray?.firstOrNull()?.jsonObject
                ?.get("message")?.jsonObject?.get("content")?.jsonPrimitive?.contentOrNull
            content?.trim()
        } catch (_: Exception) {
            null
        }
    }

    companion object {
        const val ENDPOINT = "https://api.deepinfra.com/v1/openai/chat/completions"
        const val DEFAULT_MODEL = "deepseek-ai/DeepSeek-V4.1-Flash-1214"
        private val JSON_MEDIA = "application/json; charset=utf-8".toMediaType()
    }
}

object PromptBuilder {
    const val PROMPT_VERSION = "deepseek-ptbr-v1"

    val systemPrompt: String = """
Você extrai transações financeiras de notificações bancárias em português do Brasil. Responda apenas um JSON válido, sem texto extra.
Exemplos:
Notificação: "Compra aprovada de R$ 76,40 em Padaria Central em 23/12."
Resposta: {"kind":"EXPENSE","amount":"76,40","date":"2026-12-23","description":"Padaria Central","category":"Alimentação"}
Notificação: "Você recebeu um Pix de R$ 250,00 de Maria Souza."
Resposta: {"kind":"INCOME","amount":"250,00","date":"2026-12-23","description":"Maria Souza","category":"Outros"}
Notificação: "Seu código de verificação é 482913."
Resposta: {"kind":"IGNORE","amount":null,"date":null,"description":null,"category":null}
Regras:
- kind=IGNORE para OTP/código, promoção/oferta, limite, fatura disponível/fechada, boleto gerado/vencimento, agendamento, cupom, saldo, cashback acumulado, compra recusada, pagamento pendente.
- amount: número em reais como string com vírgula, ex "76,40".
- date: YYYY-MM-DD; "hoje"=data de referência, "ontem"=dia anterior, dd/mm=data explícita.
- description: nome do estabelecimento, pessoa ou descrição curta (sem o valor).
- Categorias de gasto: Moradia, Alimentação, Transporte, Saúde, Educação, Lazer, Compras, Serviços e assinaturas, Dívidas e empréstimos, Impostos e taxas, Pets, Presentes e doações, Outros.
- Categorias de renda: Salário, Renda extra, Outros.
Campos JSON: kind (EXPENSE|INCOME|IGNORE), amount (string|null), date (YYYY-MM-DD|null), description (string|null), category (string|null).
""".trim()

    fun userPrompt(input: NotificationInput): String {
        val date = LocalDate.ofEpochDay(input.referenceEpochDay)
        return "Data de referência: $date\nApp: ${input.appLabel ?: input.packageName}\nTítulo: ${input.title.orEmpty()}\nTexto: ${input.text}\n"
    }
}

object DeepSeekNormalizer {
    private val json = Json { ignoreUnknownKeys = true }
    private val dateRegex = Regex("\\b(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?\\b")

    fun normalize(content: String?, referenceEpochDay: Long, model: String): ExtractionResult? {
        if (content.isNullOrBlank()) return null
        var text = content.trim()
        val fence = Regex("```(?:json)?\\s*([\\s\\S]*?)```").find(text)
        if (fence != null) text = fence.groupValues[1].trim()
        val start = text.indexOf('{')
        val end = text.lastIndexOf('}')
        if (start >= 0 && end > start) text = text.substring(start, end + 1)
        val obj: JsonObject = try {
            json.parseToJsonElement(text).jsonObject
        } catch (_: Exception) {
            return null
        }
        val kindRaw = obj["kind"]?.jsonPrimitive?.contentOrNull?.uppercase() ?: return null
        val kind = when (kindRaw) {
            ExtractionKind.EXPENSE, ExtractionKind.INCOME, ExtractionKind.IGNORE -> kindRaw
            else -> return null
        }
        val extractorVersion = "$model/${PromptBuilder.PROMPT_VERSION}"
        if (kind == ExtractionKind.IGNORE) {
            return ExtractionResult(
                kind = kind,
                amountCents = null,
                dateEpochDay = null,
                description = null,
                categoryName = null,
                provider = Provider.DEEPSEEK,
                extractorVersion = extractorVersion,
            )
        }
        val amountRaw = obj["amount"]?.jsonPrimitive?.contentOrNull
        val amountCents = parseAmount(amountRaw)
        if (amountCents == null || amountCents <= 0) return null
        val dateRaw = obj["date"]?.jsonPrimitive?.contentOrNull
        val dateEpoch = parseDate(dateRaw, referenceEpochDay) ?: return null
        val description = obj["description"]?.jsonPrimitive?.contentOrNull?.trim()?.takeIf { it.isNotBlank() }?.take(160)
        val categoryRaw = obj["category"]?.jsonPrimitive?.contentOrNull
        val categoryType = if (kind == ExtractionKind.INCOME) TxType.INCOME else TxType.EXPENSE
        val categoryKey = CategoryCatalog.categoryName(categoryRaw, categoryType)
        val categoryName = CategoryCatalog.defaults.firstOrNull { it.key == categoryKey }?.ptName
        return ExtractionResult(
            kind = kind,
            amountCents = amountCents,
            dateEpochDay = dateEpoch,
            description = description,
            categoryName = categoryName,
            provider = Provider.DEEPSEEK,
            extractorVersion = extractorVersion,
        )
    }

    private fun parseAmount(raw: String?): Long? {
        if (raw.isNullOrBlank()) return null
        val cleaned = TextNormalizer.normalize(raw).replace("r$", "").trim()
        val only = cleaned.filter { it.isDigit() || it == ',' || it == '.' }
        if (only.isEmpty()) return null
        return when {
            Regex("^[\\d.]+,\\d{2}$").matches(only) -> {
                val parts = only.split(',')
                parts[0].replace(".", "").toLongOrNull()?.let { it * 100 + parts[1].toLong() }
            }
            Regex("^\\d+\\.\\d{2}$").matches(only) -> {
                val parts = only.split('.')
                parts[0].toLongOrNull()?.let { it * 100 + parts[1].toLong() }
            }
            Regex("^\\d{1,3}(\\.\\d{3})+$").matches(only) -> only.replace(".", "").toLongOrNull()?.times(100)
            Regex("^\\d+$").matches(only) -> only.toLongOrNull()?.times(100)
            else -> MoneyFormat.parseToCents(raw)
        }
    }

    private fun parseDate(raw: String?, referenceEpochDay: Long): Long? {
        if (raw.isNullOrBlank()) return referenceEpochDay
        val rawTrim = raw.trim()
        if (rawTrim.isEmpty()) return referenceEpochDay
        val normalized = TextNormalizer.normalize(rawTrim)
        if (normalized == "hoje") return referenceEpochDay
        if (normalized == "ontem") return referenceEpochDay - 1
        return try {
            LocalDate.parse(rawTrim).toEpochDay()
        } catch (_: Exception) {
            val match = dateRegex.find(rawTrim)
            if (match != null) {
                val day = match.groupValues[1].toIntOrNull()
                val month = match.groupValues[2].toIntOrNull()
                val refYear = LocalDate.ofEpochDay(referenceEpochDay).year
                var year = match.groupValues[3].takeIf { it.isNotBlank() }?.toIntOrNull() ?: refYear
                if (year < 100) year += 2000
                if (day != null && month != null) {
                    runCatching { LocalDate.of(year, month, day).toEpochDay() }.getOrNull()
                } else null
            } else null
        }
    }
}
