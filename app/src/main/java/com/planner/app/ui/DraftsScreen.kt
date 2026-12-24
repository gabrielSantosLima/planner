package com.planner.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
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
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planner.app.R
import com.planner.app.data.NotificationDraftEntity
import com.planner.app.data.NotificationPendingEntity
import com.planner.app.domain.DateUtils
import com.planner.app.domain.MoneyFormat
import com.planner.app.domain.Provider
import com.planner.app.domain.TxType

@Composable
fun DraftsScreen(viewModel: PlannerViewModel, onBack: () -> Unit) {
    val drafts by viewModel.drafts.collectAsStateWithLifecycle()
    val pendingAi by viewModel.pendingAi.collectAsStateWithLifecycle()
    val categories by viewModel.categories.collectAsStateWithLifecycle()
    val categoryMap = categories.associateBy { it.id }
    var editing by remember { mutableStateOf<NotificationDraftEntity?>(null) }

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        item {
            ScreenHeader(
                title = stringResource(R.string.review_drafts_title),
                trailing = {
                    TextButton(onClick = onBack) { Text(stringResource(R.string.back)) }
                },
            )
        }
        if (pendingAi.isNotEmpty()) {
            item {
                PendingAiCard(pendingAi = pendingAi, viewModel = viewModel)
            }
        }
        if (drafts.isEmpty()) {
            item {
                PlannerCard(modifier = Modifier.fillMaxWidth()) {
                    Text(
                        stringResource(R.string.no_drafts),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(16.dp),
                    )
                }
            }
        } else {
            items(drafts, key = { it.id }) { draft ->
                val providerLabel = if (draft.extractorProvider == Provider.DEEPSEEK) {
                    stringResource(R.string.provider_deepseek)
                } else if (draft.fallbackReason != null) {
                    stringResource(R.string.provider_rules_fallback)
                } else {
                    stringResource(R.string.provider_rules)
                }
                PlannerCard(modifier = Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Text(
                                (draft.appLabel ?: draft.packageName) + " · " + providerLabel,
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            Text(
                                DateUtils.formatShort(localDateFromMillis(draft.capturedAt)),
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        Text(
                            draft.bodyText,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(top = 6.dp),
                        )
                        val typeLabel = if (draft.type == TxType.INCOME) stringResource(R.string.income) else stringResource(R.string.expense)
                        val category = draft.suggestedCategoryId?.let { categoryMap[it]?.name } ?: stringResource(R.string.uncategorized)
                        val date = draft.date?.let { DateUtils.format(it) } ?: "-"
                        Text(
                            listOfNotNull(
                                typeLabel,
                                draft.amountCents?.let { MoneyFormat.format(it) },
                                date,
                                category,
                            ).joinToString(" · "),
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                        draft.description?.takeIf { it.isNotBlank() }?.let {
                            Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Row(
                            modifier = Modifier.padding(top = 8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val draftAmount = draft.amountCents
                            PillButton(
                                text = stringResource(R.string.confirm),
                                enabled = draftAmount != null && draftAmount > 0,
                                onClick = {
                                    if (draftAmount != null && draftAmount > 0) {
                                        viewModel.confirmDraft(
                                            draft.id,
                                            draft.type ?: TxType.EXPENSE,
                                            draftAmount,
                                            draft.date ?: DateUtils.today(),
                                            draft.description ?: draft.title ?: draft.bodyText.take(80),
                                            draft.suggestedCategoryId,
                                        )
                                    }
                                },
                            )
                            PillButton(
                                text = stringResource(R.string.edit),
                                onClick = { editing = draft },
                                filled = false,
                            )
                            PillButton(
                                text = stringResource(R.string.discard),
                                onClick = { viewModel.discardDraft(draft.id) },
                                filled = false,
                            )
                        }
                    }
                }
            }
        }
    }

    editing?.let { draft ->
        DraftEditDialog(
            draft = draft,
            categories = categories,
            onDismiss = { editing = null },
            onSave = { type, amount, date, description, categoryId ->
                viewModel.confirmDraft(draft.id, type, amount, date, description, categoryId)
                editing = null
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun PendingAiCard(pendingAi: List<NotificationPendingEntity>, viewModel: PlannerViewModel) {
    PlannerCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Text(
                stringResource(R.string.pending_ai_count, pendingAi.size),
                style = MaterialTheme.typography.titleMedium,
            )
            Text(
                stringResource(R.string.pending_ai_explainer),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(top = 4.dp),
            )
            FlowRow(
                modifier = Modifier.padding(top = 12.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                PillButton(
                    text = stringResource(R.string.retry_now),
                    onClick = { viewModel.retryPendingAi() },
                    filled = false,
                )
                PillButton(
                    text = stringResource(R.string.process_with_rules),
                    onClick = { viewModel.processPendingWithRules() },
                    filled = false,
                )
                PillButton(
                    text = stringResource(R.string.discard_pending),
                    onClick = { viewModel.discardPendingAi() },
                    filled = false,
                )
            }
        }
    }
}

fun localDateFromMillis(millis: Long): Long =
    java.time.Instant.ofEpochMilli(millis).atZone(java.time.ZoneId.systemDefault()).toLocalDate().toEpochDay()
