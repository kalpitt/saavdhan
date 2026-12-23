package com.saavdhan.app.ui.scan

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import androidx.annotation.StringRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.saavdhan.app.R
import com.saavdhan.app.data.scanner.AssessedApp
import com.saavdhan.app.domain.model.RiskLevel
import com.saavdhan.app.domain.protection.ProtectionHealth
import com.saavdhan.app.domain.protection.ProtectionIssue
import com.saavdhan.app.domain.risk.RiskEngine
import com.saavdhan.app.system.battery.BatteryStatus
import com.saavdhan.app.system.deeplink.SettingsDeepLinks
import com.saavdhan.app.system.watchdog.InstalledAppsSnapshot
import com.saavdhan.app.system.watchdog.ThreatNotifier
import com.saavdhan.app.ui.color
import com.saavdhan.app.ui.components.EmergencyCard
import com.saavdhan.app.ui.components.ExpandRow
import com.saavdhan.app.ui.components.PrimaryButton
import com.saavdhan.app.ui.components.RiskChip
import com.saavdhan.app.ui.components.SecondaryButton
import com.saavdhan.app.ui.labelRes
import com.saavdhan.app.ui.onColor
import com.saavdhan.app.ui.textColor
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/** What the home screen can ask the rest of the app to do. */
data class HomeActions(
    val onAppClick: (String) -> Unit,
    val onOpenSettings: () -> Unit,
    val onOpenHelp: () -> Unit,
    val onTurnOnAlerts: () -> Unit
)

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScanScreen(viewModel: ScanViewModel, actions: HomeActions) {
    val context = LocalContext.current
    var issues by remember { mutableStateOf(readProtectionIssues(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) {
        viewModel.onHomeShown()
        issues = readProtectionIssues(context)
    }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.app_name)) },
                actions = {
                    IconButton(onClick = actions.onOpenSettings) {
                        Icon(Icons.Filled.Settings, contentDescription = stringResource(R.string.settings_title))
                    }
                }
            )
        }
    ) { padding ->
        when (val state = viewModel.state) {
            is ScanState.Idle, is ScanState.Scanning -> ScanningContent(padding, actions.onOpenHelp)
            is ScanState.Done -> ResultsContent(
                padding = padding,
                apps = state.result.apps,
                partial = state.result.partial,
                trusted = viewModel.trusted,
                issue = issues.firstOrNull(), // one problem at a time, the most serious first
                actions = actions,
                onDismissBatteryCard = {
                    InstalledAppsSnapshot.dismissBatteryCard(context)
                    issues = readProtectionIssues(context)
                },
                onScanAgain = viewModel::scan
            )
            is ScanState.Error -> ErrorContent(padding, onRetry = viewModel::scan)
        }
    }
}

private fun readProtectionIssues(context: Context): List<ProtectionIssue> = ProtectionHealth.issues(
    alertsAllowed = ThreatNotifier.alertsAllowed(context),
    batteryExempt = BatteryStatus.isExempt(context),
    checksStopped = InstalledAppsSnapshot.getChecksStopped(context),
    batteryCardDismissed = InstalledAppsSnapshot.isBatteryCardDismissed(context)
)

@Composable
private fun ScanningContent(padding: PaddingValues, onOpenHelp: () -> Unit) {
    // After ~8s, add a calm "this can take a minute" line so a slow scan never feels broken.
    var showSlowNote by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) {
        delay(8_000)
        showSlowNote = true
    }
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        CircularProgressIndicator()
        Spacer(Modifier.height(16.dp))
        Text(stringResource(R.string.scanning), style = MaterialTheme.typography.bodyLarge)
        if (showSlowNote) {
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.scan_slow_note),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
        Spacer(Modifier.height(40.dp))
        EmergencyCard(onClick = onOpenHelp) // help never waits for a scan
    }
}

@Composable
private fun ErrorContent(padding: PaddingValues, onRetry: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding)
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Text(
            text = stringResource(R.string.scan_error_title),
            style = MaterialTheme.typography.titleLarge,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(16.dp))
        Text(
            text = stringResource(R.string.scan_error_body),
            style = MaterialTheme.typography.bodyLarge,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(32.dp))
        PrimaryButton(text = stringResource(R.string.scan_again), onClick = onRetry)
    }
}

@Composable
private fun ResultsContent(
    padding: PaddingValues,
    apps: List<AssessedApp>,
    partial: Boolean,
    trusted: Set<String>,
    issue: ProtectionIssue?,
    actions: HomeActions,
    onDismissBatteryCard: () -> Unit,
    onScanAgain: () -> Unit
) {
    val (known, flagged) = apps
        .filter { it.assessment.level != RiskLevel.LOW }
        .partition { it.app.packageName in trusted }
    val (serious, mild) = flagged.partition { it.assessment.level >= RiskLevel.HIGH }
    var showKnown by rememberSaveable { mutableStateOf(false) }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .padding(padding),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item(key = "summary") {
            SummaryCard(
                serious = serious,
                hasMild = mild.isNotEmpty(),
                partial = partial,
                checkedCount = apps.size,
                onFixWorst = { serious.firstOrNull()?.let { actions.onAppClick(it.app.packageName) } }
            )
        }
        // Above the list: more dangerous apps must never push help further away.
        item(key = "help") { EmergencyCard(onClick = actions.onOpenHelp) }
        items(serious, key = { it.app.packageName }) { item ->
            AppRiskCard(item, onClick = { actions.onAppClick(item.app.packageName) })
        }
        if (issue != null) {
            item(key = "protection") {
                ProtectionCard(issue, onTurnOnAlerts = actions.onTurnOnAlerts, onLater = onDismissBatteryCard)
            }
        }
        if (mild.isNotEmpty()) {
            item(key = "mild-title") {
                Text(
                    stringResource(R.string.result_mild_section),
                    style = MaterialTheme.typography.titleLarge,
                    modifier = Modifier.padding(top = 8.dp)
                )
            }
            items(mild, key = { it.app.packageName }) { item ->
                AppRiskCard(item, onClick = { actions.onAppClick(item.app.packageName) })
            }
        }
        if (known.isNotEmpty()) {
            item(key = "known-title") {
                ExpandRow(
                    title = stringResource(R.string.known_section, known.size),
                    expanded = showKnown,
                    onToggle = { showKnown = !showKnown }
                )
            }
            if (showKnown) {
                items(known, key = { it.app.packageName }) { item ->
                    AppRiskCard(item, onClick = { actions.onAppClick(item.app.packageName) })
                }
            }
        }

        item(key = "actions") {
            Column(Modifier.padding(top = 8.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // With a dangerous app on screen, "fix it" must be the only loud button.
                if (serious.isEmpty()) {
                    PrimaryButton(text = stringResource(R.string.scan_again), onClick = onScanAgain)
                } else {
                    SecondaryButton(text = stringResource(R.string.scan_again), onClick = onScanAgain)
                }
                ShareResultButton(flagged, partial)
            }
        }
    }
}

/** The answer to "is my phone okay?" in one card: a colour, a sentence, and the next step if any. */
@Composable
private fun SummaryCard(
    serious: List<AssessedApp>,
    hasMild: Boolean,
    partial: Boolean,
    checkedCount: Int,
    onFixWorst: () -> Unit
) {
    // Never show a green all-clear for a phone we could only partly see.
    val level = when {
        serious.isNotEmpty() -> serious.maxOf { it.assessment.level }
        partial -> RiskLevel.SUSPICIOUS
        else -> RiskLevel.LOW
    }
    val title = when {
        serious.size == 1 -> stringResource(R.string.result_found_title, 1)
        serious.isNotEmpty() -> stringResource(R.string.result_found_title_plural, serious.size)
        partial -> stringResource(R.string.result_partial_title)
        else -> stringResource(R.string.result_safe_title)
    }
    val body = when {
        partial -> stringResource(R.string.partial_scan_note)
        serious.isNotEmpty() -> null
        hasMild -> stringResource(R.string.result_only_mild_body)
        else -> stringResource(R.string.result_safe_body)
    }
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = level.color().copy(alpha = 0.12f))
    ) {
        Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Row(
                Modifier.semantics(mergeDescendants = true) { liveRegion = LiveRegionMode.Polite },
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Icon(
                    if (level == RiskLevel.LOW) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                    contentDescription = null, // decorative — the title beside it says it
                    // Amber on a pale card is too faint to see, so the "partly checked" icon is dark.
                    tint = if (level == RiskLevel.SUSPICIOUS) MaterialTheme.colorScheme.onSurface else level.color(),
                    modifier = Modifier.size(48.dp)
                )
                Column(Modifier.weight(1f)) {
                    Text(title, style = MaterialTheme.typography.titleLarge)
                    Text(
                        stringResource(R.string.result_checked_count, checkedCount),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (serious.isNotEmpty()) PhoneHealthBar(worst = level)
            if (body != null) Text(body, style = MaterialTheme.typography.bodyLarge)
            if (serious.isNotEmpty()) {
                val fixLabel = if (serious.size == 1) R.string.result_fix_one else R.string.result_fix_worst
                PrimaryButton(text = stringResource(fixLabel), onClick = onFixWorst)
            }
        }
    }
}

/** One thing that would stop a warning from reaching the user, with the single tap that fixes it. */
@Composable
private fun ProtectionCard(issue: ProtectionIssue, onTurnOnAlerts: () -> Unit, onLater: () -> Unit) {
    val context = LocalContext.current
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerHighest)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            when (issue) {
                ProtectionIssue.ALERTS_OFF -> {
                    ProtectionText(R.string.prot_alerts_title, R.string.prot_alerts_body)
                    SecondaryButton(text = stringResource(R.string.alerts_turn_on), onClick = onTurnOnAlerts)
                }
                ProtectionIssue.CHECKS_STOPPED -> {
                    ProtectionText(R.string.prot_stopped_title, R.string.prot_stopped_body)
                    SecondaryButton(
                        text = stringResource(R.string.prot_fix),
                        onClick = {
                            // The maker's own auto-start list is the usual culprit; if this phone
                            // has none, Android's battery list is the place.
                            val oem = SettingsDeepLinks.oemAutoStartSettings()
                            if (oem != null) {
                                SettingsDeepLinks.launch(context, oem, R.string.deeplink_degraded_autostart)
                            } else {
                                SettingsDeepLinks.launch(context, BatteryStatus.settingsIntent(), SettingsDeepLinks.mainSettings())
                            }
                        }
                    )
                }
                ProtectionIssue.BATTERY_RESTRICTED -> {
                    ProtectionText(R.string.prot_battery_title, R.string.prot_battery_body)
                    SecondaryButton(
                        text = stringResource(R.string.battery_fix_button),
                        onClick = { SettingsDeepLinks.launch(context, BatteryStatus.settingsIntent(), SettingsDeepLinks.mainSettings()) }
                    )
                    TextButton(onClick = onLater, modifier = Modifier.align(Alignment.CenterHorizontally)) {
                        Text(stringResource(R.string.prot_later), style = MaterialTheme.typography.labelLarge)
                    }
                }
            }
        }
    }
}

@Composable
private fun ProtectionText(@StringRes title: Int, @StringRes body: Int) {
    Text(stringResource(title), style = MaterialTheme.typography.titleMedium)
    Text(stringResource(body), style = MaterialTheme.typography.bodyMedium)
}

/**
 * Offline "send to family": hand the worried adult child who set Saavdhan up a plain summary they
 * can read, via the phone's own share sheet (WhatsApp/SMS). No network.
 */
@Composable
private fun ShareResultButton(flagged: List<AssessedApp>, partial: Boolean) {
    val context = LocalContext.current
    val shareLabel = stringResource(R.string.action_share_result)
    SecondaryButton(
        text = shareLabel,
        onClick = {
            val appLines = flagged.map {
                context.getString(R.string.share_app_line, it.app.label, context.getString(it.assessment.level.labelRes()))
            }
            val report = buildFamilyReport(
                intro = context.getString(R.string.share_intro),
                appLines = appLines,
                safeLine = context.getString(R.string.share_safe),
                foundHeader = context.getString(R.string.share_found_header),
                advice = context.getString(R.string.share_advice),
                footer = context.getString(R.string.share_footer),
                incompleteNote = when {
                    !partial -> null
                    flagged.isEmpty() -> context.getString(R.string.share_partial)
                    else -> context.getString(R.string.share_partial_note)
                }
            )
            val send = Intent(Intent.ACTION_SEND).apply {
                type = "text/plain"
                putExtra(Intent.EXTRA_SUBJECT, context.getString(R.string.share_subject))
                putExtra(Intent.EXTRA_TEXT, report)
            }
            try {
                context.startActivity(Intent.createChooser(send, shareLabel))
            } catch (e: ActivityNotFoundException) {
                // No app can receive shared text (rare — e.g. a locked-down profile). Nothing
                // to share to, so fail quietly rather than crash.
            }
        }
    )
}

/**
 * A glanceable phone-health meter: four segments, filled up to the worst risk found in
 * that risk's colour, with the verdict word beneath it. Answers "how bad is my phone, overall?" in one look,
 * above the card list — for a non-technical user who shouldn't have to count cards to feel the stakes.
 * Reuses the existing risk colours and labels; the bar is decorative (the word carries the meaning to
 * a screen reader).
 */
@Composable
private fun PhoneHealthBar(worst: RiskLevel) {
    val segments = listOf(RiskLevel.LOW, RiskLevel.SUSPICIOUS, RiskLevel.HIGH, RiskLevel.CRITICAL)
    Column(Modifier.fillMaxWidth()) {
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            segments.forEach { level ->
                val filled = level.ordinal <= worst.ordinal
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .height(10.dp)
                        .clip(RoundedCornerShape(50))
                        .background(
                            if (filled) {
                                worst.color()
                            } else {
                                MaterialTheme.colorScheme.onSurface.copy(alpha = 0.12f)
                            }
                        )
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Text(
            text = stringResource(worst.labelRes()),
            color = worst.textColor(),
            style = MaterialTheme.typography.headlineSmall
        )
    }
}

@Composable
private fun AppRiskCard(item: AssessedApp, onClick: () -> Unit) {
    // A screen-reader user should hear the verdict FIRST, then the app name, then what tapping does —
    // not the package id spelled out. We replace the card's merged semantics with one ordered
    // announcement and a labelled tap action. The sighted layout below is unchanged.
    val riskLabel = stringResource(item.assessment.level.labelRes())
    val cardDescription = stringResource(R.string.cd_risk_summary, riskLabel, item.app.label)
    // The single strongest reason, in plain words: worth far more to the reader than a package id.
    val reason = item.assessment.signals.maxByOrNull { RiskEngine.weightOf(it) }?.let { stringResource(it.labelRes()) }
    val seeDetailsLabel = stringResource(R.string.action_see_details)
    // Tint the whole card with the risk colour so a dangerous row never looks like a mild one.
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .clearAndSetSemantics {
                contentDescription = listOfNotNull(cardDescription, reason).joinToString(". ")
                role = Role.Button
                onClick(label = seeDetailsLabel) {
                    onClick()
                    true
                }
            },
        colors = CardDefaults.cardColors(
            containerColor = item.assessment.level.color().copy(alpha = 0.10f)
        )
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            AppAvatar(item)
            Spacer(Modifier.width(14.dp))
            // The chip sits below the name, so neither is squeezed by a long name or a large font.
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Text(item.app.label, style = MaterialTheme.typography.titleLarge)
                RiskChip(
                    text = riskLabel,
                    color = item.assessment.level.color(),
                    textColor = item.assessment.level.onColor()
                )
                if (reason != null) {
                    Text(
                        reason,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            Icon(
                Icons.AutoMirrored.Filled.KeyboardArrowRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/**
 * The app's own launcher icon, so a non-technical user recognises which app this is at a glance (the
 * way Play Protect shows it). When no icon is available (e.g. an app that hides its launcher icon, or
 * a package we can't read), we fall back to a tinted monogram circle — the app's first letter in its
 * risk colour — so the slot always looks deliberate. Decorative: the card's merged semantics already
 * announce the verdict and name to a screen reader.
 */
@Composable
private fun AppAvatar(item: AssessedApp) {
    val context = LocalContext.current
    // Load the icon OFF the main thread (PackageManager IPC + bitmap decode would otherwise jank the
    // list on a budget phone). Until it resolves — and permanently for an icon-less or unreadable
    // package — the monogram fallback below is shown.
    val icon by produceState<ImageBitmap?>(initialValue = null, item.app.packageName) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager.getApplicationIcon(item.app.packageName).toBitmap().asImageBitmap()
            }.getOrNull()
        }
    }
    val loaded = icon
    if (loaded != null) {
        Image(
            bitmap = loaded,
            contentDescription = null,
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
        )
    } else {
        Box(
            modifier = Modifier
                .size(44.dp)
                .clip(CircleShape)
                .background(item.assessment.level.color()),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = item.app.label.firstOrNull()?.uppercase() ?: "?",
                color = item.assessment.level.onColor(),
                style = MaterialTheme.typography.titleLarge
            )
        }
    }
}
