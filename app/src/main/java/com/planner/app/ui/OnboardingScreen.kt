package com.planner.app.ui

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ReceiptLong
import androidx.compose.material.icons.outlined.AccountBalanceWallet
import androidx.compose.material.icons.outlined.AutoAwesome
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.NotificationsActive
import androidx.compose.material.icons.outlined.VpnKey
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.planner.app.R

private enum class OnboardingArt { WELCOME, PERMISSIONS, PRIVACY }

@Composable
fun OnboardingScreen(viewModel: PlannerViewModel) {
    val context = LocalContext.current
    val colors = LocalPlannerColors.current
    val message by viewModel.message.collectAsStateWithLifecycle()
    var step by rememberSaveable { mutableIntStateOf(0) }
    var keyInput by rememberSaveable { mutableStateOf("") }
    var consent by rememberSaveable { mutableStateOf(false) }
    var askedNotifications by rememberSaveable { mutableStateOf(false) }
    var listenerEnabled by remember { mutableStateOf(isListenerEnabled(context)) }
    var notificationsGranted by remember { mutableStateOf(hasNotificationPermission(context)) }

    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                listenerEnabled = isListenerEnabled(context)
                notificationsGranted = hasNotificationPermission(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission(),
    ) { granted ->
        notificationsGranted = granted || hasNotificationPermission(context)
    }

    fun finishLocal() {
        viewModel.answerOnboarding(false, null)
    }

    fun requestNotifications() {
        if (notificationsGranted) return
        if (Build.VERSION.SDK_INT < 33) {
            notificationsGranted = true
            return
        }
        if (askedNotifications) {
            openAppNotificationSettings(context)
        } else {
            askedNotifications = true
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    BackHandler(enabled = step > 0) {
        step -= 1
    }

    Surface(
        modifier = Modifier.fillMaxSize(),
        color = MaterialTheme.colorScheme.background,
        contentColor = MaterialTheme.colorScheme.onBackground,
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .navigationBarsPadding()
                .imePadding()
                .padding(horizontal = 24.dp, vertical = 10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                if (step > 0) {
                    IconButton(onClick = { step -= 1 }) {
                        Icon(
                            Icons.AutoMirrored.Outlined.ArrowBack,
                            contentDescription = stringResource(R.string.back),
                            tint = MaterialTheme.colorScheme.onSurface,
                        )
                    }
                } else {
                    PlannerLogo(size = 30)
                }
                Spacer(Modifier.weight(1f))
                if (step < 3) {
                    TextButton(onClick = { finishLocal() }) {
                        Text(stringResource(R.string.onboarding_skip), color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 6.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                repeat(4) { index ->
                    Box(
                        modifier = Modifier
                            .weight(1f)
                            .height(5.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(
                                if (index <= step) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant,
                            ),
                    )
                }
            }

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(top = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                when (step) {
                    0 -> WelcomeStep()
                    1 -> PermissionsStep(
                        notificationsGranted = notificationsGranted,
                        listenerEnabled = listenerEnabled,
                        onRequestNotifications = { requestNotifications() },
                        onOpenListener = { openNotificationListenerSettings(context) },
                    )
                    2 -> PrivacyStep(
                        showAiSetup = false,
                        keyInput = keyInput,
                        onKeyChange = { keyInput = it },
                        consent = consent,
                        onConsentChange = { consent = it },
                        message = message,
                    )
                    else -> PrivacyStep(
                        showAiSetup = true,
                        keyInput = keyInput,
                        onKeyChange = { keyInput = it },
                        consent = consent,
                        onConsentChange = { consent = it },
                        message = message,
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                when (step) {
                    0 -> {
                        PillButton(
                            text = stringResource(R.string.onboarding_start),
                            onClick = { step = 1 },
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    1 -> {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            PillButton(
                                text = stringResource(R.string.back),
                                onClick = { step = 0 },
                                filled = false,
                                modifier = Modifier.weight(1f),
                            )
                            PillButton(
                                text = stringResource(R.string.continue_label),
                                onClick = { step = 2 },
                                modifier = Modifier.weight(1f),
                            )
                        }
                    }
                    2 -> {
                        PillButton(
                            text = stringResource(R.string.onboarding_enable_ai),
                            onClick = { step = 3 },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        PillButton(
                            text = stringResource(R.string.onboarding_skip_ai),
                            onClick = { finishLocal() },
                            filled = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                    else -> {
                        PillButton(
                            text = stringResource(R.string.enable_ai),
                            enabled = consent && keyInput.isNotBlank(),
                            onClick = { viewModel.answerOnboarding(true, keyInput) },
                            modifier = Modifier.fillMaxWidth(),
                        )
                        PillButton(
                            text = stringResource(R.string.onboarding_skip_ai),
                            onClick = { finishLocal() },
                            filled = false,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun WelcomeStep() {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OnboardingIllustration(kind = OnboardingArt.WELCOME, modifier = Modifier.padding(top = 8.dp))
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineLarge,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.padding(top = 14.dp),
        )
        Text(
            text = stringResource(R.string.onboarding_welcome_body),
            style = MaterialTheme.typography.bodyLarge,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp, start = 8.dp, end = 8.dp),
        )
    }
}

@Composable
private fun PermissionsStep(
    notificationsGranted: Boolean,
    listenerEnabled: Boolean,
    onRequestNotifications: () -> Unit,
    onOpenListener: () -> Unit,
) {
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OnboardingIllustration(kind = OnboardingArt.PERMISSIONS, modifier = Modifier.padding(top = 4.dp))
        Text(
            text = stringResource(R.string.onboarding_perm_title),
            style = MaterialTheme.typography.headlineMedium,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 8.dp),
        )
        Text(
            text = stringResource(R.string.onboarding_perm_body),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.padding(top = 6.dp, bottom = 14.dp),
        )
        PermissionCard(
            icon = Icons.Outlined.NotificationsActive,
            title = stringResource(R.string.onboarding_notif_title),
            body = stringResource(R.string.onboarding_notif_body),
            granted = notificationsGranted,
            grantedLabel = stringResource(R.string.onboarding_notif_granted),
            pendingLabel = stringResource(R.string.onboarding_notif_denied),
            action = stringResource(R.string.onboarding_notif_action),
            onAction = onRequestNotifications,
        )
        Spacer(Modifier.height(10.dp))
        PermissionCard(
            icon = Icons.AutoMirrored.Outlined.ReceiptLong,
            title = stringResource(R.string.onboarding_listener_title),
            body = stringResource(R.string.onboarding_listener_body),
            granted = listenerEnabled,
            grantedLabel = stringResource(R.string.onboarding_listener_granted),
            pendingLabel = stringResource(R.string.onboarding_listener_denied),
            action = stringResource(R.string.onboarding_listener_action),
            onAction = onOpenListener,
        )
    }
}

@Composable
private fun PermissionCard(
    icon: ImageVector,
    title: String,
    body: String,
    granted: Boolean,
    grantedLabel: String,
    pendingLabel: String,
    action: String,
    onAction: () -> Unit,
) {
    val colors = LocalPlannerColors.current
    PlannerCard(modifier = Modifier.fillMaxWidth()) {
        Column(Modifier.padding(14.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(12.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(42.dp)
                        .clip(CircleShape)
                        .background(if (granted) colors.income.copy(alpha = 0.16f) else MaterialTheme.colorScheme.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(
                        icon,
                        contentDescription = null,
                        tint = if (granted) colors.income else MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(22.dp),
                    )
                }
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleMedium)
                    Text(
                        body,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 2.dp),
                    )
                }
                StatusBadge(
                    text = if (granted) grantedLabel else pendingLabel,
                    color = if (granted) colors.income else colors.warning,
                )
            }
            if (!granted) {
                PillButton(
                    text = action,
                    onClick = onAction,
                    filled = false,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun PrivacyStep(
    showAiSetup: Boolean,
    keyInput: String,
    onKeyChange: (String) -> Unit,
    consent: Boolean,
    onConsentChange: (Boolean) -> Unit,
    message: String?,
) {
    val colors = LocalPlannerColors.current
    Column(
        modifier = Modifier.fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        OnboardingIllustration(kind = OnboardingArt.PRIVACY, modifier = Modifier.padding(top = 4.dp))
        if (!showAiSetup) {
            Text(
                text = stringResource(R.string.onboarding_privacy_title),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                text = stringResource(R.string.onboarding_privacy_body),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 6.dp),
            )
            PlannerCard(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 16.dp),
            ) {
                Column(Modifier.padding(14.dp)) {
                    Text(stringResource(R.string.onboarding_ai_title), style = MaterialTheme.typography.titleMedium)
                    Text(
                        stringResource(R.string.onboarding_ai_body),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(top = 4.dp),
                    )
                }
            }
        } else {
            Text(
                text = stringResource(R.string.onboarding_ai_title),
                style = MaterialTheme.typography.headlineMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
            Text(
                text = stringResource(R.string.ai_consent_body),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(top = 8.dp),
            )
            PlannerTextField(
                value = keyInput,
                onValueChange = onKeyChange,
                label = stringResource(R.string.api_key_label),
                visualTransformation = PasswordVisualTransformation(),
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 14.dp),
            )
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = consent, onCheckedChange = onConsentChange)
                Text(
                    stringResource(R.string.ai_consent_checkbox),
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(start = 4.dp),
                )
            }
            if (message != null) {
                Text(
                    message,
                    color = colors.warning,
                    style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 6.dp),
                )
            }
        }
    }
}

@Composable
private fun OnboardingIllustration(kind: OnboardingArt, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val extra = LocalPlannerColors.current
    Box(
        modifier = modifier
            .fillMaxWidth()
            .height(200.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(176.dp)
                .clip(RoundedCornerShape(48.dp))
                .background(colors.primaryContainer),
        )
        Box(
            modifier = Modifier
                .align(Alignment.TopStart)
                .offset(x = 34.dp, y = 14.dp)
                .size(46.dp)
                .clip(CircleShape)
                .background(colors.primary.copy(alpha = 0.14f)),
        )
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .offset(x = (-30).dp, y = (-16).dp)
                .size(34.dp)
                .clip(CircleShape)
                .background(extra.income.copy(alpha = 0.18f)),
        )
        when (kind) {
            OnboardingArt.WELCOME -> WelcomeArt()
            OnboardingArt.PERMISSIONS -> PermissionsArt()
            OnboardingArt.PRIVACY -> PrivacyArt()
        }
    }
}

@Composable
private fun WelcomeArt() {
    val colors = MaterialTheme.colorScheme
    val extra = LocalPlannerColors.current
    Box(contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.size(width = 122.dp, height = 158.dp),
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
            shadowElevation = 5.dp,
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    PlannerLogo(size = 18)
                    Box(
                        Modifier
                            .height(6.dp)
                            .width(40.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.outline),
                    )
                }
                Box(
                    Modifier
                        .padding(top = 14.dp)
                        .height(10.dp)
                        .width(62.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.primary),
                )
                Box(
                    Modifier
                        .padding(top = 6.dp)
                        .height(6.dp)
                        .width(44.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.surfaceVariant),
                )
                Spacer(Modifier.height(14.dp))
                repeat(2) { index ->
                    Row(
                        modifier = Modifier.padding(bottom = 9.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Box(
                            Modifier
                                .size(22.dp)
                                .clip(CircleShape)
                                .background(if (index == 0) extra.income.copy(alpha = 0.18f) else colors.primaryContainer),
                        )
                        Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Box(
                                Modifier
                                    .height(5.dp)
                                    .width(if (index == 0) 42.dp else 30.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.outline),
                            )
                            Box(
                                Modifier
                                    .height(5.dp)
                                    .width(24.dp)
                                    .clip(RoundedCornerShape(999.dp))
                                    .background(colors.surfaceVariant),
                            )
                        }
                    }
                }
            }
        }
        FloatingBadge(
            icon = Icons.Outlined.CheckCircle,
            color = extra.income,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-6).dp, y = 4.dp),
        )
        Surface(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = 2.dp, y = (-2).dp)
                .size(42.dp),
            shape = CircleShape,
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
            shadowElevation = 3.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.AccountBalanceWallet, contentDescription = null, tint = colors.primary, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun PermissionsArt() {
    val colors = MaterialTheme.colorScheme
    val extra = LocalPlannerColors.current
    Box(contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.size(width = 112.dp, height = 150.dp),
            shape = RoundedCornerShape(24.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
            shadowElevation = 5.dp,
        ) {
            Column(
                modifier = Modifier.padding(14.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(
                    Modifier
                        .size(48.dp)
                        .clip(CircleShape)
                        .background(colors.primaryContainer),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.NotificationsActive, contentDescription = null, tint = colors.primary, modifier = Modifier.size(24.dp))
                }
                Spacer(Modifier.height(12.dp))
                Box(
                    Modifier
                        .height(6.dp)
                        .width(58.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.outline),
                )
                Spacer(Modifier.height(6.dp))
                Box(
                    Modifier
                        .height(6.dp)
                        .width(40.dp)
                        .clip(RoundedCornerShape(999.dp))
                        .background(colors.surfaceVariant),
                )
            }
        }
        Surface(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-14).dp, y = 18.dp)
                .size(width = 88.dp, height = 38.dp),
            shape = RoundedCornerShape(14.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
            shadowElevation = 4.dp,
        ) {
            Row(
                modifier = Modifier.padding(horizontal = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(7.dp),
            ) {
                Icon(Icons.AutoMirrored.Outlined.ReceiptLong, contentDescription = null, tint = colors.primary, modifier = Modifier.size(16.dp))
                Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Box(
                        Modifier
                            .height(5.dp)
                            .width(40.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.outline),
                    )
                    Box(
                        Modifier
                            .height(5.dp)
                            .width(24.dp)
                            .clip(RoundedCornerShape(999.dp))
                            .background(colors.surfaceVariant),
                    )
                }
            }
        }
        FloatingBadge(
            icon = Icons.Outlined.CheckCircle,
            color = extra.income,
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = 14.dp, y = (-12).dp),
        )
    }
}

@Composable
private fun PrivacyArt() {
    val colors = MaterialTheme.colorScheme
    val extra = LocalPlannerColors.current
    Box(contentAlignment = Alignment.Center) {
        Surface(
            modifier = Modifier.size(122.dp),
            shape = RoundedCornerShape(34.dp),
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
            shadowElevation = 5.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.Lock, contentDescription = null, tint = colors.primary, modifier = Modifier.size(48.dp))
            }
        }
        FloatingBadge(
            icon = Icons.Outlined.AutoAwesome,
            color = colors.primary,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .offset(x = (-18).dp, y = 22.dp),
        )
        Surface(
            modifier = Modifier
                .align(Alignment.BottomStart)
                .offset(x = 18.dp, y = (-18).dp)
                .size(42.dp),
            shape = CircleShape,
            color = colors.surface,
            border = BorderStroke(1.dp, colors.outlineVariant),
            shadowElevation = 3.dp,
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(Icons.Outlined.VpnKey, contentDescription = null, tint = extra.income, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun FloatingBadge(icon: ImageVector, color: Color, modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier.size(38.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        shadowElevation = 3.dp,
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(icon, contentDescription = null, tint = color, modifier = Modifier.size(20.dp))
        }
    }
}

private fun hasNotificationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT < 33 ||
        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED

private fun openAppNotificationSettings(context: Context) {
    val intent = if (Build.VERSION.SDK_INT >= 26) {
        Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, context.packageName)
    } else {
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${context.packageName}"))
    }
    context.startActivity(intent)
}
