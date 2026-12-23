package com.saavdhan.app.ui.detail

import android.text.format.DateUtils
import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.saavdhan.app.R
import com.saavdhan.app.domain.model.RiskLevel
import com.saavdhan.app.domain.model.RiskSignal
import com.saavdhan.app.domain.risk.RiskEngine
import com.saavdhan.app.domain.trust.TrustPolicy
import com.saavdhan.app.system.deeplink.SettingsDeepLinks
import com.saavdhan.app.system.overlay.OverlayCoach
import com.saavdhan.app.ui.color
import com.saavdhan.app.ui.components.BackTopBar
import com.saavdhan.app.ui.components.DangerButton
import com.saavdhan.app.ui.components.EmergencyCard
import com.saavdhan.app.ui.components.ExpandRow
import com.saavdhan.app.ui.components.HeroActionCard
import com.saavdhan.app.ui.components.InfoCard
import com.saavdhan.app.ui.components.NumberedStep
import com.saavdhan.app.ui.components.PrimaryButton
import com.saavdhan.app.ui.components.RiskChip
import com.saavdhan.app.ui.components.SecondaryButton
import com.saavdhan.app.ui.components.SignalRow
import com.saavdhan.app.ui.explanationRes
import com.saavdhan.app.ui.labelRes
import com.saavdhan.app.ui.onColor
import com.saavdhan.app.ui.scan.DetailState
import com.saavdhan.app.ui.scan.ScanViewModel

/**
 * Signals worth at least this many points are decisive evidence — a dangerous capability the app
 * holds (Accessibility, Device Admin, hidden icon, reads SMS/notifications), an impersonation, or a
 * sideloaded origin. Below it sit the soft circumstantial clues (a recent install, an as-yet-ungranted
 * SMS request) shown under "Also noticed". Matches the weight tiers in RiskEngine.
 */
private const val KEY_EVIDENCE_MIN_WEIGHT = 20

@Composable
fun AppDetailScreen(
    viewModel: ScanViewModel,
    packageName: String,
    onBack: () -> Unit,
    onStartCleanup: () -> Unit,
    onOpenHelp: () -> Unit
) {
    // Re-read this one app now and on every return, so the page is right even when a warning
    // notification opened it before any scan, or the user just uninstalled the app.
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { viewModel.refreshDetail(packageName) }
    val state = viewModel.detail(packageName)
    val item = (state as? DetailState.Found)?.item
    val context = LocalContext.current

    Scaffold(
        topBar = { BackTopBar(item?.app?.label ?: stringResource(R.string.app_name), onBack) }
    ) { padding ->
        if (item == null) {
            NoAppContent(
                state = state,
                onBack = onBack,
                onOpenAppInfo = { SettingsDeepLinks.launch(context, SettingsDeepLinks.appInfo(packageName)) },
                modifier = Modifier.padding(padding)
            )
            return@Scaffold
        }

        val assessment = item.assessment
        var showDiy by rememberSaveable { mutableStateOf(false) }
        val levelColor = assessment.level.color()
        val trusted = packageName in viewModel.trusted
        val flagged = assessment.level != RiskLevel.LOW && !trusted
        val mild = TrustPolicy.canTrust(assessment)
        // Coaching messages are built here (composable scope) and used inside click lambdas.
        val coachAccessibility = stringResource(R.string.coach_accessibility, item.app.label)
        val coachDeviceAdmin = stringResource(R.string.coach_device_admin, item.app.label)
        // Screen reader hears the verdict first, then the name — not the package id spelled out.
        val bannerDescription = stringResource(
            R.string.cd_risk_summary,
            stringResource(assessment.level.labelRes()),
            item.app.label
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            // Severity banner — the verdict, name and package in one block tinted by risk colour,
            // so "how bad is this?" is answered before any reading. For TalkBack we collapse it to a
            // single verdict-first announcement (the package id below is visual-only).
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clearAndSetSemantics { contentDescription = bannerDescription },
                colors = CardDefaults.cardColors(containerColor = levelColor.copy(alpha = 0.12f))
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        if (flagged) {
                            Icon(Icons.Filled.Warning, contentDescription = null, tint = levelColor)
                        }
                        RiskChip(
                            text = stringResource(assessment.level.labelRes()),
                            color = levelColor,
                            textColor = assessment.level.onColor()
                        )
                    }
                    Text(item.app.label, style = MaterialTheme.typography.headlineSmall)
                    // "Two hours ago" is what jogs the memory: was that the file someone sent me?
                    if (item.app.firstInstallTimeMillis > 0L) {
                        Text(
                            stringResource(
                                R.string.detail_installed_when,
                                DateUtils.getRelativeTimeSpanString(item.app.firstInstallTimeMillis).toString()
                            ),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            if (assessment.allowlisted) {
                InfoCard(text = stringResource(R.string.detail_allowlisted_note))
            }

            if (trusted) {
                InfoCard(text = stringResource(R.string.detail_known_note))
                SecondaryButton(
                    text = stringResource(R.string.detail_known_undo),
                    onClick = { viewModel.forgetTrust(packageName) }
                )
            }

            // THE one thing to do next — guided cleanup, deliberately louder than everything else
            // on this screen. The do-it-yourself links further down are the quiet alternative.
            // A merely "worth checking" app gets a question instead: only the user knows the answer.
            if (flagged && mild) {
                Spacer(Modifier.height(4.dp))
                DoYouKnowCard(onYes = { viewModel.trust(item) }, onNo = onStartCleanup)
            } else if (flagged) {
                Spacer(Modifier.height(4.dp))
                HeroActionCard(
                    title = stringResource(R.string.detail_do_now_title),
                    body = stringResource(R.string.detail_do_now_body),
                    buttonText = stringResource(R.string.start_cleanup),
                    onClick = onStartCleanup
                )
                // A warning opens this page, often while the scammer is still on the phone.
                EmergencyCard(onClick = onOpenHelp, modifier = Modifier.padding(top = 4.dp))
            }

            // What this app could do
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.detail_what_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(assessment.explanationRes()), style = MaterialTheme.typography.bodyLarge)

            // Why it looks risky (the specific red flags). We lead with the engine's most damning
            // evidence: signals are ranked by the very weights that produced the score
            // (RiskEngine.weightOf), so the explanation can never disagree with the verdict, and the
            // smoking gun is never buried beneath a minor clue. When both decisive powers and soft
            // circumstantial clues are present, we split them so a panicking reader sees the
            // dangerous capabilities first and the contextual notes ("installed recently") below.
            if (assessment.signals.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text(stringResource(R.string.detail_why_title), style = MaterialTheme.typography.titleLarge)
                val ranked = assessment.signals.sortedByDescending { RiskEngine.weightOf(it) }
                val (keyEvidence, alsoNoticed) =
                    ranked.partition { RiskEngine.weightOf(it) >= KEY_EVIDENCE_MIN_WEIGHT }
                val showTiers = keyEvidence.isNotEmpty() && alsoNoticed.isNotEmpty()
                (if (showTiers) keyEvidence else ranked).forEach { signal ->
                    SignalRow(text = stringResource(signal.labelRes()), tint = levelColor)
                }
                if (showTiers) {
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.detail_also_noticed),
                        style = MaterialTheme.typography.titleMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    alsoNoticed.forEach { signal ->
                        SignalRow(
                            text = stringResource(signal.labelRes()),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            prominent = false
                        )
                    }
                }
            }

            // Honest note about what Android lets us do
            Spacer(Modifier.height(12.dp))
            InfoCard(text = stringResource(R.string.honesty_note))

            if (flagged) {
                // The do-it-yourself path: the same fixes the guided cleanup walks through,
                // numbered so the right order is obvious at a glance.
                Spacer(Modifier.height(12.dp))
                // Closed by default: two sets of the same steps on one page is one too many.
                ExpandRow(
                    title = stringResource(R.string.detail_diy_title),
                    expanded = showDiy,
                    onToggle = { showDiy = !showDiy }
                )
            }
            if (flagged && showDiy) {
                // Optional on-screen helper: only offered when a guided action exists and the
                // overlay permission isn't granted yet.
                val hasGuidedAction = RiskSignal.ACCESSIBILITY in assessment.signals ||
                    RiskSignal.DEVICE_ADMIN in assessment.signals
                if (hasGuidedAction && !OverlayCoach.isAvailable(context)) {
                    SecondaryButton(
                        text = stringResource(R.string.enable_helper),
                        onClick = { OverlayCoach.requestPermission(context) }
                    )
                    Text(
                        stringResource(R.string.enable_helper_hint),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(4.dp))
                }

                var stepNumber = 1
                if (RiskSignal.ACCESSIBILITY in assessment.signals) {
                    NumberedStep(
                        number = stepNumber++,
                        hint = stringResource(R.string.action_accessibility_hint)
                    ) {
                        SecondaryButton(
                            text = stringResource(R.string.action_accessibility),
                            onClick = {
                                OverlayCoach.show(context, coachAccessibility) // shows only if permission granted
                                SettingsDeepLinks.launch(context, SettingsDeepLinks.accessibilitySettings(), SettingsDeepLinks.mainSettings())
                            }
                        )
                    }
                }
                if (RiskSignal.DEVICE_ADMIN in assessment.signals) {
                    NumberedStep(
                        number = stepNumber++,
                        hint = stringResource(R.string.action_device_admin_hint)
                    ) {
                        SecondaryButton(
                            text = stringResource(R.string.action_device_admin),
                            onClick = {
                                OverlayCoach.show(context, coachDeviceAdmin) // shows only if permission granted
                                SettingsDeepLinks.launch(context, SettingsDeepLinks.deviceAdminSettings(), R.string.deeplink_degraded_device_admin)
                            }
                        )
                    }
                }
                NumberedStep(number = stepNumber, hint = null) {
                    DangerButton(
                        text = stringResource(R.string.action_uninstall),
                        onClick = { SettingsDeepLinks.launch(context, SettingsDeepLinks.uninstall(packageName)) }
                    )
                }
            }

            // App info — useful at every risk level, but deliberately the quietest action here.
            Spacer(Modifier.height(12.dp))
            SecondaryButton(
                text = stringResource(R.string.action_app_info),
                onClick = { SettingsDeepLinks.launch(context, SettingsDeepLinks.appInfo(packageName)) }
            )
            Text(
                stringResource(R.string.action_app_info_hint),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            // Built-in apps can't be uninstalled, so don't offer a button that would fail.
            if (!flagged && !item.app.isSystemApp) {
                Spacer(Modifier.height(12.dp))
                SecondaryButton(
                    text = stringResource(R.string.action_uninstall),
                    onClick = { SettingsDeepLinks.launch(context, SettingsDeepLinks.uninstall(packageName)) }
                )
            }
            // For whoever helps by phone or in person: the app's exact id.
            Text(
                item.app.packageName,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.clearAndSetSemantics { } // gibberish when read aloud
            )
            Spacer(Modifier.height(24.dp))
        }
    }
}

/** Shown instead of the app's details: still loading, already removed, or unreadable. */
@Composable
private fun NoAppContent(state: DetailState, onBack: () -> Unit, onOpenAppInfo: () -> Unit, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(20.dp)
    ) {
        when (state) {
            DetailState.Gone -> {
                Icon(
                    Icons.Filled.CheckCircle,
                    contentDescription = null,
                    tint = RiskLevel.LOW.color(),
                    modifier = Modifier.size(64.dp)
                )
                Text(
                    stringResource(R.string.detail_gone),
                    style = MaterialTheme.typography.titleLarge,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.semantics { liveRegion = LiveRegionMode.Polite }
                )
                PrimaryButton(text = stringResource(R.string.cleanup_finish), onClick = onBack)
            }
            DetailState.Unreadable -> {
                Text(stringResource(R.string.detail_unreadable), style = MaterialTheme.typography.bodyLarge)
                PrimaryButton(text = stringResource(R.string.action_app_info), onClick = onOpenAppInfo)
            }
            else -> {
                CircularProgressIndicator()
                Text(stringResource(R.string.scanning), style = MaterialTheme.typography.bodyLarge)
            }
        }
    }
}

@Composable
private fun DoYouKnowCard(onYes: () -> Unit, onNo: () -> Unit) {
    Card(
        modifier = Modifier.fillMaxWidth(),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.10f)),
        border = BorderStroke(2.dp, MaterialTheme.colorScheme.primary)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.detail_know_title), style = MaterialTheme.typography.titleLarge)
            Text(stringResource(R.string.detail_know_body), style = MaterialTheme.typography.bodyLarge)
            // The safe answer is the loud one.
            PrimaryButton(text = stringResource(R.string.detail_know_no), onClick = onNo)
            SecondaryButton(text = stringResource(R.string.detail_know_yes), onClick = onYes)
        }
    }
}
