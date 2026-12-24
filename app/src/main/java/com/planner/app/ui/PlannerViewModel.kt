package com.planner.app.ui

import android.content.Context
import android.net.Uri
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.planner.app.R
import com.planner.app.ai.KeyTestResult
import com.planner.app.ai.SecretStore
import com.planner.app.data.AppSettingsEntity
import com.planner.app.data.BillEntity
import com.planner.app.data.CategoryEntity
import com.planner.app.data.NotificationDraftEntity
import com.planner.app.data.NotificationPendingEntity
import com.planner.app.data.PlannerRepository
import com.planner.app.data.TransactionEntity
import com.planner.app.domain.FallbackReason
import com.planner.app.notifications.NotificationScheduler
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import javax.inject.Inject

@HiltViewModel
class PlannerViewModel @Inject constructor(
    private val repository: PlannerRepository,
    private val scheduler: NotificationScheduler,
    private val secretStore: SecretStore,
    @ApplicationContext private val context: Context,
) : ViewModel() {
    val settings: StateFlow<AppSettingsEntity?> = repository.observeSettings()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), null)

    val categories: StateFlow<List<CategoryEntity>> = repository.observeCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val allCategories: StateFlow<List<CategoryEntity>> = repository.observeAllCategories()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val transactions: StateFlow<List<TransactionEntity>> = repository.observeTransactions()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val bills: StateFlow<List<BillEntity>> = repository.observeBills()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val drafts: StateFlow<List<NotificationDraftEntity>> = repository.observeDrafts()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val pendingAi: StateFlow<List<NotificationPendingEntity>> = repository.observePendingAi()
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    val message = MutableStateFlow<String?>(null)
    val keyStatus = MutableStateFlow<String?>(null)
    val importSucceeded = MutableStateFlow(false)

    fun clearMessage() {
        message.value = null
    }

    fun clearKeyStatus() {
        keyStatus.value = null
    }

    private fun runAction(block: suspend () -> Unit) {
        viewModelScope.launch {
            try {
                block()
            } catch (e: Exception) {
                message.value = e.message ?: context.getString(R.string.error_generic)
            }
        }
    }

    private suspend fun updateSettings(transform: (AppSettingsEntity) -> AppSettingsEntity) {
        val current = repository.getSettings()
        repository.saveSettings(transform(current))
    }

    fun setTheme(mode: String) = runAction { updateSettings { it.copy(themeMode = mode) } }
    fun setInitialBalance(cents: Long) = runAction { updateSettings { it.copy(initialBalanceCents = cents) } }
    fun setAppLock(enabled: Boolean) = runAction { updateSettings { it.copy(appLockEnabled = enabled) } }
    fun setReminders(dayBefore: Boolean, dueDay: Boolean, overdue: Boolean) = runAction {
        updateSettings {
            it.copy(
                remindDayBefore = dayBefore,
                remindDueDay = dueDay,
                remindOverdue = overdue,
            )
        }
        scheduler.scheduleBillReminders()
    }

    fun answerOnboarding(enableAi: Boolean, apiKey: String?) = runAction {
        if (enableAi) {
            val key = apiKey?.trim().orEmpty()
            if (key.isBlank()) throw IllegalArgumentException(context.getString(R.string.error_key_required))
            secretStore.saveApiKey(key)
            val now = System.currentTimeMillis()
            updateSettings {
                it.copy(
                    aiEnabled = true,
                    aiConsentAt = now,
                    aiOnboardingAnswered = true,
                    aiLastError = null,
                )
            }
            scheduler.scheduleAiRetry(0L)
        } else {
            updateSettings {
                it.copy(
                    aiEnabled = false,
                    aiConsentAt = null,
                    aiOnboardingAnswered = true,
                )
            }
        }
    }

    fun setAiEnabled(enabled: Boolean, apiKey: String? = null) = runAction {
        if (enabled) {
            val existingKey = secretStore.loadApiKey()
            val key = apiKey?.trim()?.takeIf { it.isNotBlank() } ?: existingKey
            if (key.isNullOrBlank()) throw IllegalArgumentException(context.getString(R.string.error_key_required))
            if (key != existingKey) secretStore.saveApiKey(key)
            val now = System.currentTimeMillis()
            updateSettings {
                it.copy(
                    aiEnabled = true,
                    aiConsentAt = it.aiConsentAt ?: now,
                    aiOnboardingAnswered = true,
                    aiLastError = null,
                )
            }
            repository.pendingDaoResumePaused()
            scheduler.scheduleAiRetry(0L)
        } else {
            updateSettings { it.copy(aiEnabled = false) }
            repository.drainPendingWithRules(FallbackReason.AI_DISABLED)
        }
    }

    fun saveApiKey(key: String) = runAction {
        if (key.isBlank()) throw IllegalArgumentException(context.getString(R.string.error_key_required))
        secretStore.saveApiKey(key)
        keyStatus.value = context.getString(R.string.key_saved)
    }

    fun testApiKey(key: String) = runAction {
        val value = key.trim().ifBlank { secretStore.loadApiKey().orEmpty() }
        if (value.isBlank()) throw IllegalArgumentException(context.getString(R.string.error_key_required))
        val result: KeyTestResult = repository.testApiKey(value)
        keyStatus.value = when {
            result.ok -> context.getString(R.string.key_valid)
            result.message == "KEY_INVALID" -> context.getString(R.string.key_invalid)
            result.message == "NETWORK" -> context.getString(R.string.key_network_error)
            else -> context.getString(R.string.key_invalid)
        }
    }

    fun removeApiKey() = runAction {
        secretStore.clear()
        updateSettings { it.copy(aiEnabled = false, aiConsentAt = null, aiLastError = null) }
        repository.drainPendingWithRules(FallbackReason.KEY_REMOVED)
        keyStatus.value = context.getString(R.string.key_removed)
    }

    fun retryPendingAi() = runAction {
        repository.pendingDaoResumePaused()
        scheduler.scheduleAiRetry(0L)
        message.value = context.getString(R.string.pending_retry_scheduled)
    }

    fun processPendingWithRules() = runAction {
        val count = repository.drainPendingWithRules(FallbackReason.RULES_MANUAL)
        message.value = context.getString(R.string.pending_processed_rules, count)
    }

    fun discardPendingAi() = runAction {
        repository.discardPendingAll()
        message.value = context.getString(R.string.pending_discarded)
    }

    fun addTransaction(type: String, amountCents: Long, date: Long, description: String, categoryId: Long?) =
        runAction { repository.saveTransaction(null, type, amountCents, date, description, categoryId) }

    fun updateTransaction(id: Long, type: String, amountCents: Long, date: Long, description: String, categoryId: Long?) =
        runAction { repository.saveTransaction(id, type, amountCents, date, description, categoryId) }

    fun deleteTransaction(id: Long) = runAction { repository.deleteTransaction(id) }

    fun saveBill(
        description: String,
        amountCents: Long,
        dueDate: Long,
        categoryId: Long?,
        frequency: String,
        interval: Int,
        endDate: Long?,
        installmentCount: Int?,
    ) = runAction {
        if (amountCents <= 0) throw IllegalArgumentException(context.getString(R.string.error_amount_positive))
        if (description.isBlank()) throw IllegalArgumentException(context.getString(R.string.error_description_required))
        repository.saveBill(description, amountCents, dueDate, categoryId, frequency, interval, endDate, installmentCount)
    }

    fun updateBill(bill: BillEntity) = runAction { repository.updateBill(bill) }
    fun markBillPaid(billId: Long) = runAction { repository.markBillPaid(billId) }
    fun unmarkBillPaid(billId: Long) = runAction { repository.unmarkBillPaid(billId) }
    fun deleteBill(billId: Long) = runAction { repository.deleteBill(billId) }

    fun confirmDraft(draftId: Long, type: String, amountCents: Long, date: Long, description: String, categoryId: Long?) =
        runAction {
            if (amountCents <= 0) throw IllegalArgumentException(context.getString(R.string.error_amount_positive))
            repository.confirmDraft(draftId, type, amountCents, date, description, categoryId)
        }

    fun updateDraft(draftId: Long, type: String, amountCents: Long, date: Long, description: String, categoryId: Long?) =
        runAction {
            if (amountCents <= 0) throw IllegalArgumentException(context.getString(R.string.error_amount_positive))
            repository.updateDraft(draftId, type, amountCents, date, description, categoryId)
        }

    fun discardDraft(draftId: Long) = runAction { repository.discardDraft(draftId) }

    fun addCategory(name: String, type: String) = runAction {
        if (name.isBlank()) throw IllegalArgumentException(context.getString(R.string.error_name_required))
        repository.addCategory(name, type)
    }

    fun renameCategory(id: Long, name: String) = runAction {
        if (name.isBlank()) throw IllegalArgumentException(context.getString(R.string.error_name_required))
        repository.renameCategory(id, name)
    }

    fun removeCategory(id: Long) = runAction { repository.removeCategory(id) }
    fun restoreCategory(id: Long) = runAction { repository.restoreCategory(id) }

    fun exportBackup(uri: Uri) = runAction {
        repository.exportBackup(uri)
        message.value = context.getString(R.string.backup_exported)
    }

    fun importBackup(uri: Uri) = runAction {
        val ok = repository.importBackup(uri)
        if (ok) {
            importSucceeded.value = true
        } else {
            message.value = context.getString(R.string.backup_invalid)
        }
    }

    fun clearImportSucceeded() {
        importSucceeded.value = false
    }
}
