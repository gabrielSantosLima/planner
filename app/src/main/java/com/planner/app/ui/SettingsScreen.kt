package com.planner.app.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planner.app.R
import com.planner.app.domain.MoneyFormat
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    viewModel: PlannerViewModel,
    onOpenCategories: () -> Unit,
    onOpenDrafts: () -> Unit,
) {
    val context = LocalContext.current
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val pendingAi by viewModel.pendingAi.collectAsStateWithLifecycle()
    val drafts by viewModel.drafts.collectAsStateWithLifecycle()
    val keyStatus by viewModel.keyStatus.collectAsStateWithLifecycle()
    val importSucceeded by viewModel.importSucceeded.collectAsStateWithLifecycle()
    val current = settings ?: return
    val colors = LocalPlannerColors.current

    var listenerEnabled by remember { mutableStateOf(isListenerEnabled(context)) }
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) listenerEnabled = isListenerEnabled(context)
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var showBalanceDialog by remember { mutableStateOf(false) }
    var showAiSetup by remember { mutableStateOf(false) }
    var showImportWarning by remember { mutableStateOf(false) }
    var keyInput by remember { mutableStateOf("") }
    var aiConsentChecked by remember { mutableStateOf(false) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/x-sqlite3"),
    ) { uri ->
        if (uri != null) viewModel.exportBackup(uri)
    }
    val importLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri != null) viewModel.importBackup(uri)
    }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { }

    val canUseLock = remember {
        BiometricManager.from(context).canAuthenticate(
            BiometricManager.Authenticators.BIOMETRIC_STRONG or BiometricManager.Authenticators.DEVICE_CREDENTIAL,
        ) == BiometricManager.BIOMETRIC_SUCCESS
    }
    val notificationsGranted = Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            ScreenHeader(title = stringResource(R.string.nav_settings))
        }
        item {
            PlannerCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text(stringResource(R.string.appearance), style = MaterialTheme.typography.titleMedium)
                    FlowRow(
                        modifier = Modifier.padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PillChip(stringResource(R.string.theme_system), current.themeMode == "SYSTEM", { viewModel.setTheme("SYSTEM") })
                        PillChip(stringResource(R.string.theme_light), current.themeMode == "LIGHT", { viewModel.setTheme("LIGHT") })
                        PillChip(stringResource(R.string.theme_dark), current.themeMode == "DARK", { viewModel.setTheme("DARK") })
                    }
                }
            }
        }
        item {
            PlannerCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text(stringResource(R.string.finance), style = MaterialTheme.typography.titleMedium)
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 12.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.initial_balance), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            Text(
                                MoneyFormat.format(current.initialBalanceCents),
                                style = MaterialTheme.typography.titleMedium,
                                fontWeight = FontWeight.Bold,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        PillButton(
                            text = stringResource(R.string.edit),
                            onClick = { showBalanceDialog = true },
                            filled = false,
                        )
                    }
                }
            }
        }
        item {
            PlannerCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text(stringResource(R.string.notifications_section), style = MaterialTheme.typography.titleMedium)
                    Text(
                        if (listenerEnabled) stringResource(R.string.listener_enabled) else stringResource(R.string.listener_disabled),
                        style = MaterialTheme.typography.bodySmall,
                        color = if (listenerEnabled) colors.income else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 8.dp),
                    )
                    if (!listenerEnabled) {
                        Spacer(Modifier.height(12.dp))
                        PillButton(
                            text = stringResource(R.string.enable_notifications),
                            onClick = { openNotificationListenerSettings(context) },
                            filled = false,
                        )
                    }
                    Column(modifier = Modifier.padding(top = 12.dp)) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(R.string.reminder_day_before), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            PlannerSwitch(
                                checked = current.remindDayBefore,
                                onCheckedChange = { viewModel.setReminders(it, current.remindDueDay, current.remindOverdue) },
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(R.string.reminder_due_day), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            PlannerSwitch(
                                checked = current.remindDueDay,
                                onCheckedChange = { viewModel.setReminders(current.remindDayBefore, it, current.remindOverdue) },
                            )
                        }
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 5.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            Text(stringResource(R.string.reminder_overdue), style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
                            PlannerSwitch(
                                checked = current.remindOverdue,
                                onCheckedChange = { viewModel.setReminders(current.remindDayBefore, current.remindDueDay, it) },
                            )
                        }
                    }
                    if (!notificationsGranted) {
                        Spacer(Modifier.height(12.dp))
                        PillButton(
                            text = stringResource(R.string.allow_notifications),
                            onClick = { notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS) },
                            filled = false,
                        )
                    }
                }
            }
        }
        item {
            PlannerCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.ai_section), style = MaterialTheme.typography.titleMedium)
                            Text(
                                when {
                                    current.aiEnabled && current.aiLastError == "KEY_INVALID" -> stringResource(R.string.ai_key_invalid_status)
                                    current.aiEnabled && pendingAi.isNotEmpty() -> stringResource(R.string.ai_enabled_pending_status, pendingAi.size)
                                    current.aiEnabled -> stringResource(R.string.ai_enabled_status)
                                    else -> stringResource(R.string.ai_disabled_status)
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (current.aiEnabled && current.aiLastError != "KEY_INVALID") colors.income else MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        PlannerSwitch(
                            checked = current.aiEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled) {
                                    showAiSetup = true
                                } else {
                                    viewModel.setAiEnabled(false)
                                }
                            },
                        )
                    }
                    Text(
                        stringResource(R.string.ai_model_label, current.aiModel),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 10.dp),
                    )
                    Text(
                        stringResource(R.string.ai_usage, current.aiRequestsCount),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                    if (current.aiLastError != null && current.aiLastError != "KEY_INVALID") {
                        Text(
                            stringResource(R.string.ai_last_error, current.aiLastError),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.warning,
                            modifier = Modifier.padding(top = 4.dp),
                        )
                    }
                    Spacer(Modifier.height(14.dp))
                    Text(stringResource(R.string.api_key_section), style = MaterialTheme.typography.labelLarge)
                    PlannerTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = stringResource(R.string.api_key_label),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 8.dp),
                    )
                    FlowRow(
                        modifier = Modifier.padding(top = 12.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PillButton(text = stringResource(R.string.save_key), onClick = { viewModel.saveApiKey(keyInput) }, filled = false)
                        PillButton(text = stringResource(R.string.test_key), onClick = { viewModel.testApiKey(keyInput) }, filled = false)
                        PillButton(text = stringResource(R.string.remove_key), onClick = {
                            viewModel.removeApiKey()
                            keyInput = ""
                        }, filled = false)
                    }
                    keyStatus?.let {
                        Text(
                            it,
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                    if (pendingAi.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        PendingAiCard(pendingAi, viewModel)
                    }
                    Spacer(Modifier.height(12.dp))
                    PillButton(
                        text = stringResource(R.string.review_drafts_title) + " (${drafts.size})",
                        onClick = onOpenDrafts,
                        filled = false,
                    )
                }
            }
        }
        item {
            PlannerCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(R.string.app_lock), style = MaterialTheme.typography.titleMedium)
                            Text(
                                stringResource(R.string.app_lock_hint),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(top = 4.dp),
                            )
                        }
                        PlannerSwitch(
                            checked = current.appLockEnabled,
                            enabled = canUseLock || current.appLockEnabled,
                            onCheckedChange = { enabled ->
                                if (enabled && !canUseLock) {
                                    viewModel.message.value = context.getString(R.string.no_biometric_available)
                                } else {
                                    viewModel.setAppLock(enabled)
                                }
                            },
                        )
                    }
                    if (!canUseLock) {
                        Text(
                            stringResource(R.string.no_biometric_available),
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.warning,
                            modifier = Modifier.padding(top = 8.dp),
                        )
                    }
                }
            }
        }
        item {
            PlannerCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text(stringResource(R.string.categories), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(12.dp))
                    PillButton(text = stringResource(R.string.manage_categories), onClick = onOpenCategories, filled = false)
                }
            }
        }
        item {
            PlannerCard(modifier = Modifier.fillMaxWidth()) {
                Column(Modifier.padding(18.dp)) {
                    Text(stringResource(R.string.backup_section), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.backup_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 6.dp, bottom = 12.dp),
                    )
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        PillButton(
                            text = stringResource(R.string.export_backup),
                            onClick = {
                                val stamp = LocalDateTime.now().format(DateTimeFormatter.ofPattern("yyyyMMdd-HHmm"))
                                exportLauncher.launch("planner-backup-$stamp.sqlite")
                            },
                            filled = false,
                        )
                        PillButton(
                            text = stringResource(R.string.import_backup),
                            onClick = { showImportWarning = true },
                            filled = false,
                        )
                    }
                }
            }
        }
        item { Spacer(Modifier.height(90.dp)) }
    }

    if (showBalanceDialog) {
        var balanceText by remember(current.initialBalanceCents) {
            mutableStateOf(MoneyFormat.formatInput(current.initialBalanceCents))
        }
        AlertDialog(
            onDismissRequest = { showBalanceDialog = false },
            title = { Text(stringResource(R.string.initial_balance)) },
            text = {
                PlannerTextField(
                    value = balanceText,
                    onValueChange = { balanceText = it },
                    label = stringResource(R.string.amount_brl),
                    modifier = Modifier.fillMaxWidth(),
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    MoneyFormat.parseToCents(balanceText)?.let { viewModel.setInitialBalance(it) }
                    showBalanceDialog = false
                }) { Text(stringResource(R.string.save)) }
            },
            dismissButton = {
                TextButton(onClick = { showBalanceDialog = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (showAiSetup) {
        AlertDialog(
            onDismissRequest = { showAiSetup = false },
            title = { Text(stringResource(R.string.ai_consent_title)) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text(stringResource(R.string.ai_consent_body), style = MaterialTheme.typography.bodySmall)
                    PlannerTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = stringResource(R.string.api_key_label),
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = aiConsentChecked, onCheckedChange = { aiConsentChecked = it })
                        Text(
                            stringResource(R.string.ai_consent_checkbox),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.padding(start = 4.dp),
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(
                    enabled = aiConsentChecked,
                    onClick = {
                        viewModel.setAiEnabled(true, keyInput)
                        showAiSetup = false
                        aiConsentChecked = false
                        keyInput = ""
                    },
                ) { Text(stringResource(R.string.enable_ai)) }
            },
            dismissButton = {
                TextButton(onClick = { showAiSetup = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (showImportWarning) {
        AlertDialog(
            onDismissRequest = { showImportWarning = false },
            title = { Text(stringResource(R.string.import_backup)) },
            text = { Text(stringResource(R.string.import_backup_warning)) },
            confirmButton = {
                TextButton(onClick = {
                    showImportWarning = false
                    importLauncher.launch(arrayOf("*/*"))
                }) { Text(stringResource(R.string.continue_label)) }
            },
            dismissButton = {
                TextButton(onClick = { showImportWarning = false }) { Text(stringResource(R.string.cancel)) }
            },
        )
    }

    if (importSucceeded) {
        AlertDialog(
            onDismissRequest = { },
            title = { Text(stringResource(R.string.restore_complete_title)) },
            text = { Text(stringResource(R.string.restore_complete_body)) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.clearImportSucceeded()
                    restartApp(context)
                }) { Text(stringResource(R.string.restart_app)) }
            },
        )
    }
}

fun restartApp(context: android.content.Context) {
    val intent = context.packageManager.getLaunchIntentForPackage(context.packageName) ?: return
    intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK)
    context.startActivity(intent)
    Runtime.getRuntime().exit(0)
}
