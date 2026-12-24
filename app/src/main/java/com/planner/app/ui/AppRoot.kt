package com.planner.app.ui

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.Calculate
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Person
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planner.app.R

@Composable
fun AppRoot(viewModel: PlannerViewModel, initialTab: Int = 0) {
    val settings by viewModel.settings.collectAsStateWithLifecycle()
    val message by viewModel.message.collectAsStateWithLifecycle()
    val snackbarHostState = remember { SnackbarHostState() }
    var overlay by remember { mutableStateOf<String?>(null) }
    var tab by remember(initialTab) { mutableIntStateOf(initialTab.coerceIn(0, 4)) }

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

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding(),
    ) {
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
                            TabItem(2, R.string.nav_bills, Icons.AutoMirrored.Outlined.ReceiptLong),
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
