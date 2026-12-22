package com.saavdhan.app.ui.settings

import android.content.Context
import android.text.format.DateUtils
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.saavdhan.app.BuildConfig
import com.saavdhan.app.R
import com.saavdhan.app.i18n.LocaleManager
import com.saavdhan.app.system.battery.BatteryStatus
import com.saavdhan.app.system.deeplink.SettingsDeepLinks
import com.saavdhan.app.system.watchdog.InstalledAppsSnapshot
import com.saavdhan.app.system.watchdog.ThreatNotifier
import com.saavdhan.app.ui.components.BackTopBar
import com.saavdhan.app.ui.components.InfoCard
import com.saavdhan.app.ui.components.PrimaryButton
import com.saavdhan.app.ui.components.SecondaryButton

@Composable
fun SettingsScreen(
    currentLanguage: String,
    onChooseLanguage: (String) -> Unit,
    onTurnOnAlerts: () -> Unit,
    onBack: () -> Unit
) {
    val context = LocalContext.current
    val batteryExempt = remember { mutableStateOf(BatteryStatus.isExempt(context)) }
    val alertsAllowed = remember { mutableStateOf(ThreatNotifier.alertsAllowed(context)) }
    val lastRunMillis = remember { mutableStateOf(InstalledAppsSnapshot.getLastRunMillis(context)) }

    // Check battery status every time the screen resumes (user returns from system Settings)
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                batteryExempt.value = BatteryStatus.isExempt(context)
                alertsAllowed.value = ThreatNotifier.alertsAllowed(context)
                lastRunMillis.value = InstalledAppsSnapshot.getLastRunMillis(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    Scaffold(
        topBar = { BackTopBar(stringResource(R.string.settings_title), onBack) }
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(stringResource(R.string.settings_language), style = MaterialTheme.typography.titleLarge)

            LanguageOption(
                label = stringResource(R.string.lang_english),
                selected = currentLanguage == LocaleManager.ENGLISH,
                onClick = { onChooseLanguage(LocaleManager.ENGLISH) }
            )
            LanguageOption(
                label = stringResource(R.string.lang_hindi),
                selected = currentLanguage == LocaleManager.HINDI,
                onClick = { onChooseLanguage(LocaleManager.HINDI) }
            )

            Spacer(Modifier.height(12.dp))
            HorizontalDivider()
            Spacer(Modifier.height(12.dp))

            Text(stringResource(R.string.settings_protection_title), style = MaterialTheme.typography.titleLarge)
            AlertsCard(allowed = alertsAllowed.value, onTurnOnAlerts = onTurnOnAlerts, context = context)
            Spacer(Modifier.height(8.dp))
            BatteryOptimizationCard(
                isExempt = batteryExempt.value,
                lastRunMillis = lastRunMillis.value,
                context = context
            )

            val oemIntents = SettingsDeepLinks.oemAutoStartSettings()
            if (oemIntents != null) {
                Spacer(Modifier.height(12.dp))
                OemWarningCard(context = context, intents = oemIntents)
            }

            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.settings_about), style = MaterialTheme.typography.titleLarge)
            InfoCard(text = stringResource(R.string.settings_offline_note))
            Text(
                stringResource(R.string.settings_version, BuildConfig.VERSION_NAME),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

/** Are warnings able to arrive? A test alert proves it, which matters most on phones we can't test. */
@Composable
private fun AlertsCard(allowed: Boolean, onTurnOnAlerts: () -> Unit, context: Context) {
    if (allowed) {
        InfoCard(text = stringResource(R.string.settings_alerts_on))
        SecondaryButton(
            text = stringResource(R.string.test_alert_button),
            onClick = { ThreatNotifier.notifyTest(context) }
        )
    } else {
        Text(stringResource(R.string.prot_alerts_title), style = MaterialTheme.typography.titleMedium)
        InfoCard(text = stringResource(R.string.prot_alerts_body))
        PrimaryButton(text = stringResource(R.string.alerts_turn_on), onClick = onTurnOnAlerts)
    }
}

@Composable
private fun LanguageOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RadioButton(selected = selected, onClick = null) // the whole row is the button
        Spacer(Modifier.width(12.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge)
    }
}

@Composable
private fun BatteryOptimizationCard(isExempt: Boolean, lastRunMillis: Long, context: Context) {
    if (isExempt) {
        // Battery optimization is disabled; the app can run in the background.
        InfoCard(text = stringResource(R.string.battery_ok))
    } else {
        // Battery optimization is enabled; warn the user.
        Column {
            InfoCard(text = stringResource(R.string.battery_blocked))
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = stringResource(R.string.battery_fix_button),
                onClick = {
                    SettingsDeepLinks.launch(
                        context,
                        BatteryStatus.settingsIntent(),
                        SettingsDeepLinks.mainSettings()
                    )
                }
            )
        }
    }

    // Last-check timestamp (shown regardless of exempt status)
    Spacer(Modifier.height(8.dp))
    val lastCheckText = if (lastRunMillis == 0L) {
        stringResource(R.string.watchdog_never_run)
    } else {
        val relative = DateUtils.getRelativeTimeSpanString(lastRunMillis)
        stringResource(R.string.watchdog_last_run, relative)
    }
    Text(
        lastCheckText,
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
}

@Composable
private fun OemWarningCard(context: Context, intents: List<android.content.Intent>) {
    val manufacturer = android.os.Build.MANUFACTURER.uppercase()
    Column {
        Text(
            stringResource(R.string.settings_oem_warning_title),
            style = MaterialTheme.typography.titleMedium
        )
        Spacer(Modifier.height(4.dp))
        InfoCard(text = stringResource(R.string.settings_oem_warning_body, manufacturer))
        Spacer(Modifier.height(8.dp))
        PrimaryButton(
            text = stringResource(R.string.settings_oem_fix_button),
            onClick = {
                SettingsDeepLinks.launch(context, intents, R.string.deeplink_degraded_autostart)
            }
        )
    }
}
