package com.planner.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planner.app.R

@Composable
fun AppRoot(viewModel: PlannerViewModel) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var overlay by remember { mutableStateOf<String?>(null) }
    var tab by remember { mutableIntStateOf(0) }

    LaunchedEffect(message) {
        val current = message
        if (current != null) {
            snackbarHostState.showSnackbar(current)
            viewModel.clearMessage()
        }
    }

    val current = settings
    if (current == null) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
        )
        return
    }

    BackHandler(enabled = overlay != null) { overlay = null }

    Box(Modifier.fillMaxSize()) {
        if (!current.aiOnboardingAnswered) {
            OnboardingScreen(viewModel)
        } else if (overlay == "drafts") {
            DraftsScreen(viewModel, onBack = { overlay = null })
        } else if (overlay == "categories") {
            CategoriesScreen(viewModel, onBack = { overlay = null })
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface, tonalElevation = 0.dp) {
                        data class TabItem(val index: Int, val label: Int, val icon: androidx.compose.ui.graphics.vector.ImageVector)
                        val items = listOf(
                            TabItem(0, R.string.nav_home, Icons.Outlined.Home),
                            TabItem(1, R.string.nav_transactions, Icons.Outlined.SwapHoriz),
                            TabItem(2, R.string.nav_bills, Icons.Outlined.ReceiptLong),
                            TabItem(3, R.string.nav_planning, Icons.Outlined.Calculate),
                            TabItem(4, R.string.nav_settings, Icons.Outlined.Person),
                        )
                        items.forEach { item ->
                            NavigationBarItem(
                                selected = tab == item.index,
                                onClick = { tab = item.index },
                                icon = { Icon(item.icon, contentDescription = stringResource(item.label)) },
                                label = { Text(stringResource(item.label), style = MaterialTheme.typography.labelSmall) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer,
                                    unselectedIconColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                    unselectedTextColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                            )
                        }
                    }
                },
            ) { padding ->
                Box(Modifier.padding(padding)) {
                    when (tab) {
                        0 -> DashboardScreen(
                            viewModel = viewModel,
                            onOpenDrafts = { overlay = "drafts" },
                            onOpenBills = { tab = 2 },
                        )
                        1 -> TransactionsScreen(viewModel)
                        2 -> BillsScreen(viewModel)
                        3 -> PlanningScreen(viewModel)
                        else -> SettingsScreen(
                            viewModel = viewModel,
                            onOpenCategories = { overlay = "categories" },
                            onOpenDrafts = { overlay = "drafts" },
                        )
                    }
                }
            }
        }
        SnackbarHost(
            hostState = snackbarHostState,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .padding(16.dp),
        )
    }
}

@Composable
private fun OnboardingScreen(viewModel: PlannerViewModel) {
    val colors = LocalPlannerColors.current
    var showSetup by remember { mutableStateOf(false) }
    var keyInput by remember { mutableStateOf("") }
    var consent by remember { mutableStateOf(false) }
    val message by viewModel.message.collectAsStateWithLifecycle()

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Spacer(Modifier.height(36.dp))
        PlannerLogo(size = 72)
        Text(
            stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 12.dp),
        )
        Text(
            stringResource(R.string.onboarding_tagline),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 6.dp, bottom = 24.dp),
        )
        PlannerCard(modifier = Modifier.fillMaxWidth()) {
            Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(stringResource(R.string.onboarding_ai_title), style = MaterialTheme.typography.titleLarge)
                Text(stringResource(R.string.onboarding_ai_body), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                if (!showSetup) {
                    PillButton(
                        text = stringResource(R.string.onboarding_enable_ai),
                        onClick = { showSetup = true },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PillButton(
                        text = stringResource(R.string.onboarding_skip_ai),
                        onClick = { viewModel.answerOnboarding(false, null) },
                        filled = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                } else {
                    Text(stringResource(R.string.ai_consent_body), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    OutlinedTextField(
                        value = keyInput,
                        onValueChange = { keyInput = it },
                        label = { Text(stringResource(R.string.api_key_label)) },
                        singleLine = true,
                        visualTransformation = PasswordVisualTransformation(),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = consent, onCheckedChange = { consent = it })
                        Text(stringResource(R.string.ai_consent_checkbox), style = MaterialTheme.typography.bodySmall)
                    }
                    if (message != null) {
                        Text(message!!, color = colors.warning, style = MaterialTheme.typography.bodySmall)
                    }
                    PillButton(
                        text = stringResource(R.string.enable_ai),
                        enabled = consent && keyInput.isNotBlank(),
                        onClick = { viewModel.answerOnboarding(true, keyInput) },
                        modifier = Modifier.fillMaxWidth(),
                    )
                    PillButton(
                        text = stringResource(R.string.onboarding_skip_ai),
                        onClick = { viewModel.answerOnboarding(false, null) },
                        filled = false,
                        modifier = Modifier.fillMaxWidth(),
                    )
                }
            }
        }
        Text(
            stringResource(R.string.onboarding_local_note),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 16.dp),
        )
    }
}
