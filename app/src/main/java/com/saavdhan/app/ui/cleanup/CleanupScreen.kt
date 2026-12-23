package com.saavdhan.app.ui.cleanup

import android.content.BroadcastReceiver
import android.content.Intent
import android.content.IntentFilter
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.saavdhan.app.R
import com.saavdhan.app.domain.cleanup.CleanupStep
import com.saavdhan.app.domain.cleanup.CleanupStepId
import com.saavdhan.app.domain.cleanup.StepStatus
import com.saavdhan.app.domain.cleanup.UninstallPhase
import com.saavdhan.app.domain.model.RiskLevel
import com.saavdhan.app.system.deeplink.SettingsDeepLinks
import com.saavdhan.app.system.overlay.OverlayCoach
import com.saavdhan.app.ui.color
import com.saavdhan.app.ui.components.BackTopBar
import com.saavdhan.app.ui.components.EmergencyCard
import com.saavdhan.app.ui.components.ExpandRow
import com.saavdhan.app.ui.components.InfoCard
import com.saavdhan.app.ui.components.NumberBadge
import com.saavdhan.app.ui.components.PrimaryButton
import com.saavdhan.app.ui.components.SecondaryButton

/** From this font size on, side notes ("Step 1 of 4", "Done") get a line of their own. */
private const val LARGE_TEXT = 1.5f

/**
 * The guided-cleanup checklist. It re-reads the phone's live state every time the screen resumes
 * (e.g. when the user comes back from a system Settings screen), so steps tick themselves off as
 * the user actually does them — no "mark complete" button to get wrong. The reactive logic lives
 * in the pure [com.saavdhan.app.domain.cleanup.CleanupEngine]; this file only renders it.
 */
@Composable
fun CleanupScreen(
    viewModel: CleanupViewModel,
    packageName: String,
    otherThreatsRemain: Boolean,
    onBack: () -> Unit,
    onFinish: () -> Unit,
    onOpenHelp: () -> Unit
) {
    val context = LocalContext.current

    // Start once for this package…
    LaunchedEffect(packageName, otherThreatsRemain) { viewModel.start(packageName, otherThreatsRemain) }

    // …and re-check on every ON_RESUME so returning from Settings updates the checklist.
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) viewModel.refresh()
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // …and hear the system's "app removed" news the moment it happens (removal often finishes a
    // second or two after we're back on screen, so ON_RESUME alone can miss it).
    DisposableEffect(context, packageName) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: android.content.Context, intent: Intent) {
                if (intent.getBooleanExtra(Intent.EXTRA_REPLACING, false)) return // an update, not a removal
                intent.data?.schemeSpecificPart?.let { viewModel.onPackageRemoved(it) }
            }
        }
        val filter = IntentFilter(Intent.ACTION_PACKAGE_REMOVED).apply { addDataScheme("package") }
        ContextCompat.registerReceiver(context, receiver, filter, ContextCompat.RECEIVER_NOT_EXPORTED)
        onDispose { context.unregisterReceiver(receiver) }
    }

    val plan = viewModel.plan
    val label = viewModel.appLabel
    val currentStep = plan?.steps?.firstOrNull { it.status == StepStatus.CURRENT }?.id

    // A finished step moves the next one up the list: bring it into view instead of leaving the
    // user looking at the bottom of the page.
    val scrollState = rememberScrollState()
    LaunchedEffect(currentStep) { scrollState.animateScrollTo(0) }

    // Coach messages must be resolved in composable scope, then used inside click lambdas.
    val coachAccessibility = stringResource(R.string.coach_accessibility, label)
    val coachDeviceAdmin = stringResource(R.string.coach_device_admin, label)

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.cleanup_title), onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(scrollState)
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            if (plan == null) return@Column // first frame, before the live state is read

            if (label.isNotEmpty() && !plan.threatRemoved) {
                Text(label, style = MaterialTheme.typography.headlineSmall)
            }

            // Celebrate the moment the threat is gone, before the "secure your accounts" step.
            if (plan.threatRemoved) {
                Text(
                    if (label.isEmpty()) {
                        stringResource(R.string.cleanup_done_title)
                    } else {
                        stringResource(R.string.cleanup_gone_title, label)
                    },
                    style = MaterialTheme.typography.headlineSmall,
                    color = RiskLevel.LOW.color()
                )
                if (viewModel.otherThreatsRemain) {
                    // Said first, and loudly: a relieved user stops reading right here.
                    WarningCard(
                        title = stringResource(R.string.cleanup_more_title),
                        body = stringResource(R.string.cleanup_more_body)
                    )
                    PrimaryButton(text = stringResource(R.string.cleanup_other_app), onClick = onFinish)
                } else {
                    InfoCard(text = stringResource(R.string.cleanup_done_desc))
                }
                Spacer(Modifier.height(4.dp))
            }

            // The reactive checklist. Steps are numbered so the order is visible at a glance.
            plan.steps.forEachIndexed { index, step ->
                StepCard(
                    step = step,
                    number = index + 1,
                    total = plan.steps.size,
                    onAction = actionFor(step.id, packageName, context, coachAccessibility, coachDeviceAdmin, viewModel),
                    onSkip = if (step.id == CleanupStepId.ISOLATE) viewModel::skipIsolation else null,
                    skipped = step.id == CleanupStepId.ISOLATE && viewModel.isolationSkipped,
                    // Offered only on the steps the helper can float over, and never pushed.
                    onEnableHelper = if (coachesStep(step.id) && !OverlayCoach.isAvailable(context)) {
                        { OverlayCoach.requestPermission(context) }
                    } else {
                        null
                    },
                    onFallback = fallbackFor(step.id, packageName, context, viewModel::onUninstallRequested),
                    uninstallPhase = if (step.id == CleanupStepId.UNINSTALL) viewModel.uninstallPhase else UninstallPhase.IDLE,
                    appLabel = label,
                    otherThreatsRemain = viewModel.otherThreatsRemain
                )
            }

            if (plan.threatRemoved) {
                Spacer(Modifier.height(4.dp))
                if (!viewModel.otherThreatsRemain) {
                    PrimaryButton(text = stringResource(R.string.cleanup_finish), onClick = onFinish)
                }
                // This is when people discover the missing money.
                EmergencyCard(onClick = onOpenHelp)
            } else {
                // Safe Mode and factory reset are frightening to read next to step 1, so they stay
                // behind one row, which opens itself only once the user has tried and the app is still in the way.
                // Spyware that slams Settings shut leaves no trace we can detect, so the row is
                // always there for the user to open.
                val resists = (plan.showSafeModeEscalation && viewModel.adminStillOn) ||
                    viewModel.uninstallPhase == UninstallPhase.NOT_REMOVED
                var opened by rememberSaveable { mutableStateOf(false) }
                val showTrouble = opened || resists
                Spacer(Modifier.height(4.dp))
                if (!resists) {
                    ExpandRow(
                        title = stringResource(R.string.cleanup_trouble),
                        expanded = opened,
                        onToggle = { opened = !opened }
                    )
                }
                if (showTrouble) {
                    // The mildest way out comes first. The uninstall step already has this button.
                    if (currentStep != CleanupStepId.UNINSTALL) {
                        SecondaryButton(
                            text = stringResource(R.string.action_app_info),
                            // Not an uninstall attempt, so nothing later says "it wasn't removed".
                            // If the app is removed there, the check on return notices.
                            onClick = { SettingsDeepLinks.launch(context, SettingsDeepLinks.appInfo(packageName)) }
                        )
                        Text(
                            stringResource(R.string.action_app_info_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    WarningCard(
                        title = stringResource(R.string.safe_mode_title),
                        body = stringResource(R.string.safe_mode_desc)
                    )
                    WarningCard(
                        title = stringResource(R.string.factory_reset_title),
                        body = stringResource(R.string.factory_reset_desc),
                        actionLabel = stringResource(R.string.factory_reset_action),
                        onAction = { SettingsDeepLinks.launch(context, SettingsDeepLinks.mainSettings()) }
                    )
                }
                Spacer(Modifier.height(8.dp))
                SecondaryButton(
                    text = stringResource(R.string.cleanup_recheck),
                    onClick = { viewModel.refresh() }
                )
                EmergencyCard(onClick = onOpenHelp)
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

/** One step row. DONE = compact + green check; CURRENT = expanded card with its action; PENDING = dimmed. */
@Composable
private fun StepCard(
    step: CleanupStep,
    number: Int,
    total: Int,
    onAction: (() -> Unit)?,
    onSkip: (() -> Unit)?,
    skipped: Boolean,
    onEnableHelper: (() -> Unit)?,
    onFallback: (() -> Unit)?,
    uninstallPhase: UninstallPhase,
    appLabel: String,
    otherThreatsRemain: Boolean
) {
    val title = stringResource(step.id.titleRes())
    val largeText = LocalDensity.current.fontScale >= LARGE_TEXT
    when (step.status) {
        // Never claim something was done when the user passed over it.
        StepStatus.DONE -> if (skipped) {
            StepHeader(
                icon = {
                    NumberBadge(
                        number,
                        container = MaterialTheme.colorScheme.surfaceVariant,
                        content = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                },
                title = title,
                trailing = stringResource(R.string.status_skipped),
                dimmed = true
            )
        } else {
            StepHeader(
                icon = { Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = RiskLevel.LOW.color()) },
                title = title,
                trailing = stringResource(R.string.status_done)
            )
        }

        StepStatus.PENDING -> StepHeader(
            icon = {
                NumberBadge(
                    number,
                    container = MaterialTheme.colorScheme.surfaceVariant,
                    content = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            title = title,
            dimmed = true
        )

        StepStatus.CURRENT -> Card(
            modifier = Modifier.fillMaxWidth(),
            colors = CardDefaults.cardColors(
                containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.08f)
            )
        ) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    NumberBadge(number)
                    Text(
                        stringResource(R.string.status_current),
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.weight(1f)
                    )
                    if (!largeText) StepCounter(number, total)
                }
                if (largeText) StepCounter(number, total)
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(stringResource(step.id.descRes()), style = MaterialTheme.typography.bodyLarge)
                // What to do on the next screen has to be read before it opens.
                step.id.instructionRes()?.let {
                    Text(stringResource(it), style = MaterialTheme.typography.bodyLarge)
                }
                when (uninstallPhase) {
                    UninstallPhase.REMOVED -> RemovedConfirmation(appLabel, otherThreatsRemain)

                    // Waited long enough: App info becomes the main way forward, Uninstall a retry.
                    UninstallPhase.NOT_REMOVED -> {
                        StatusLine(
                            text = stringResource(R.string.uninstall_not_removed),
                            icon = { Icon(Icons.Filled.Warning, contentDescription = null, tint = RiskLevel.HIGH.color()) }
                        )
                        onFallback?.let { PrimaryButton(text = stringResource(R.string.action_app_info), onClick = it) }
                        onAction?.let { SecondaryButton(text = stringResource(R.string.uninstall_try_again), onClick = it) }
                    }

                    else -> {
                        // Buttons pause only for the short CHECKING moment, never longer.
                        val busy = uninstallPhase == UninstallPhase.CHECKING
                        onAction?.let {
                            val actionLabelRes = step.id.actionRes()
                            if (actionLabelRes != null) {
                                // The one thing to do right now — the only filled button on this screen.
                                PrimaryButton(text = stringResource(actionLabelRes), onClick = it, enabled = !busy)
                            }
                        }
                        when (uninstallPhase) {
                            UninstallPhase.CHECKING -> StatusLine(
                                text = stringResource(R.string.uninstall_checking),
                                icon = { SmallSpinner() }
                            )
                            UninstallPhase.NOT_YET -> {
                                StatusLine(
                                    text = stringResource(R.string.uninstall_not_yet),
                                    icon = { Icon(Icons.Filled.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary) }
                                )
                                StatusLine(
                                    text = stringResource(R.string.uninstall_still_checking),
                                    icon = { SmallSpinner() },
                                    announce = false
                                )
                            }
                            else -> step.id.hintRes()?.let { hint ->
                                Text(
                                    stringResource(hint),
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        onSkip?.let {
                            TextButton(onClick = it, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                Text(stringResource(R.string.step_isolate_skip), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        onEnableHelper?.let {
                            TextButton(onClick = it, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                                Text(stringResource(R.string.enable_helper), style = MaterialTheme.typography.labelLarge)
                            }
                        }
                        // Plan B when the one-tap screen doesn't open (some phones ignore it silently).
                        onFallback?.let {
                            SecondaryButton(text = stringResource(R.string.action_app_info), onClick = it, enabled = !busy)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StepCounter(number: Int, total: Int) {
    Text(
        stringResource(R.string.cleanup_step_counter, number, total),
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

/** Icon + words (never colour alone), announced politely to TalkBack when it changes. */
@Composable
private fun StatusLine(text: String, icon: @Composable () -> Unit, announce: Boolean = true) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .then(if (announce) Modifier.semantics { liveRegion = LiveRegionMode.Polite } else Modifier),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        icon()
        Text(text, style = MaterialTheme.typography.bodyMedium, modifier = Modifier.weight(1f))
    }
}

@Composable
private fun SmallSpinner() {
    CircularProgressIndicator(modifier = Modifier.size(24.dp), strokeWidth = 3.dp)
}

/** The calm win: a check that grows in, one haptic tick, and a spoken confirmation. */
@Composable
private fun RemovedConfirmation(appLabel: String, otherThreatsRemain: Boolean) {
    val haptic = LocalHapticFeedback.current
    val grow = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) {
        haptic.performHapticFeedback(HapticFeedbackType.LongPress)
        grow.animateTo(1f, tween(durationMillis = 250)) // Compose honours the system "remove animations" setting
    }
    val announce = stringResource(
        if (otherThreatsRemain) R.string.uninstall_removed_announce_more else R.string.uninstall_removed_announce,
        appLabel
    )
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .semantics {
                liveRegion = LiveRegionMode.Polite
                contentDescription = announce
            },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(
            Icons.Filled.CheckCircle,
            contentDescription = null,
            tint = RiskLevel.LOW.color(),
            modifier = Modifier.size(32.dp).scale(grow.value)
        )
        Text(
            stringResource(R.string.uninstall_removed, appLabel),
            style = MaterialTheme.typography.titleMedium,
            color = RiskLevel.LOW.color(),
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.weight(1f)
        )
    }
}

/** Compact one-line row for DONE / PENDING steps. */
@Composable
private fun StepHeader(
    icon: @Composable () -> Unit,
    title: String,
    trailing: String? = null,
    dimmed: Boolean = false
) {
    Row(
        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        icon()
        val titleColor = if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant else Color.Unspecified
        val largeText = LocalDensity.current.fontScale >= LARGE_TEXT
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = titleColor)
            if (trailing != null && largeText) StepStatusText(trailing, dimmed)
        }
        if (trailing != null && !largeText) StepStatusText(trailing, dimmed)
    }
}

@Composable
private fun StepStatusText(text: String, dimmed: Boolean) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = if (dimmed) MaterialTheme.colorScheme.onSurfaceVariant else RiskLevel.LOW.color(),
        fontWeight = FontWeight.SemiBold
    )
}

/** A prominent warning/escalation card (Safe Mode, factory reset). */
@Composable
private fun WarningCard(
    title: String,
    body: String,
    actionLabel: String? = null,
    onAction: (() -> Unit)? = null
) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = RiskLevel.HIGH.color().copy(alpha = 0.10f))
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Icon(
                    Icons.Filled.Warning,
                    contentDescription = null,
                    tint = RiskLevel.HIGH.color(),
                    modifier = Modifier.size(20.dp)
                )
                Text(title, style = MaterialTheme.typography.titleLarge)
            }
            Text(body, style = MaterialTheme.typography.bodyLarge)
            if (actionLabel != null && onAction != null) {
                SecondaryButton(text = actionLabel, onClick = onAction)
            }
        }
    }
}

// --- Step → string/action mappings (kept here, in the UI layer) ---

private fun CleanupStepId.titleRes(): Int = when (this) {
    CleanupStepId.ISOLATE -> R.string.step_isolate_title
    CleanupStepId.DISABLE_ACCESSIBILITY -> R.string.step_accessibility_title
    CleanupStepId.REMOVE_ADMIN -> R.string.step_admin_title
    CleanupStepId.UNINSTALL -> R.string.step_uninstall_title
    CleanupStepId.RECONNECT -> R.string.step_reconnect_title
    CleanupStepId.SECURE_ACCOUNTS -> R.string.step_secure_title
}

private fun CleanupStepId.descRes(): Int = when (this) {
    CleanupStepId.ISOLATE -> R.string.step_isolate_desc
    CleanupStepId.DISABLE_ACCESSIBILITY -> R.string.step_accessibility_desc
    CleanupStepId.REMOVE_ADMIN -> R.string.step_admin_desc
    CleanupStepId.UNINSTALL -> R.string.step_uninstall_desc
    CleanupStepId.RECONNECT -> R.string.step_reconnect_desc
    CleanupStepId.SECURE_ACCOUNTS -> R.string.step_secure_desc
}

/** The deep-link action button label, or null for steps the user does without leaving the app. */
private fun CleanupStepId.actionRes(): Int? = when (this) {
    CleanupStepId.ISOLATE, CleanupStepId.RECONNECT -> R.string.step_isolate_action
    CleanupStepId.DISABLE_ACCESSIBILITY -> R.string.action_accessibility
    CleanupStepId.REMOVE_ADMIN -> R.string.action_device_admin
    CleanupStepId.UNINSTALL -> R.string.action_uninstall
    CleanupStepId.SECURE_ACCOUNTS -> null
}

/** For the steps that end in a long Settings list: which row to tap, and to come back afterwards. */
private fun CleanupStepId.instructionRes(): Int? = when (this) {
    CleanupStepId.DISABLE_ACCESSIBILITY -> R.string.action_accessibility_hint
    CleanupStepId.REMOVE_ADMIN -> R.string.action_device_admin_hint
    else -> null
}

private fun CleanupStepId.hintRes(): Int? = when (this) {
    CleanupStepId.ISOLATE, CleanupStepId.RECONNECT -> R.string.step_isolate_hint
    CleanupStepId.UNINSTALL -> R.string.step_uninstall_hint
    else -> null
}

/** The steps where a floating reminder of "which switch?" helps, because they happen in Settings. */
private fun coachesStep(id: CleanupStepId): Boolean =
    id == CleanupStepId.DISABLE_ACCESSIBILITY || id == CleanupStepId.REMOVE_ADMIN

/** Builds the click action for a step's button (the one-tap deep link, plus the overlay coach). */
private fun actionFor(
    id: CleanupStepId,
    packageName: String,
    context: android.content.Context,
    coachAccessibility: String,
    coachDeviceAdmin: String,
    viewModel: CleanupViewModel
): (() -> Unit)? = when (id) {
    CleanupStepId.ISOLATE, CleanupStepId.RECONNECT -> {
        { SettingsDeepLinks.launch(context, SettingsDeepLinks.airplaneSettings(), SettingsDeepLinks.mainSettings()) }
    }
    CleanupStepId.DISABLE_ACCESSIBILITY -> {
        {
            OverlayCoach.show(context, coachAccessibility) // shows only if permission granted
            SettingsDeepLinks.launch(context, SettingsDeepLinks.accessibilitySettings(), SettingsDeepLinks.mainSettings())
        }
    }
    CleanupStepId.REMOVE_ADMIN -> {
        {
            viewModel.onAdminSettingsOpened() // so coming back with it still on is noticed
            OverlayCoach.show(context, coachDeviceAdmin)
            SettingsDeepLinks.launch(context, SettingsDeepLinks.deviceAdminSettings(), R.string.deeplink_degraded_device_admin)
        }
    }
    CleanupStepId.UNINSTALL -> {
        {
            viewModel.onUninstallRequested() // so the return is watched for the removal to finish
            SettingsDeepLinks.launch(context, SettingsDeepLinks.uninstall(packageName))
        }
    }
    CleanupStepId.SECURE_ACCOUNTS -> null
}

/**
 * A second, always-available route for steps whose one-tap screen can fail silently: App info
 * exists on every phone and carries the maker's own Uninstall (or Disable) button.
 */
private fun fallbackFor(
    id: CleanupStepId,
    packageName: String,
    context: android.content.Context,
    onUninstallRequested: () -> Unit
): (() -> Unit)? =
    when (id) {
        CleanupStepId.UNINSTALL -> {
            {
                onUninstallRequested() // uninstalling from App info is watched the same way
                SettingsDeepLinks.launch(context, SettingsDeepLinks.appInfo(packageName))
            }
        }
        else -> null
    }
