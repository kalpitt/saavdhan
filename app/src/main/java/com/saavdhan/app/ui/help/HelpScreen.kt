package com.saavdhan.app.ui.help

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.saavdhan.app.R
import com.saavdhan.app.system.deeplink.SettingsDeepLinks
import com.saavdhan.app.ui.components.BackTopBar
import com.saavdhan.app.ui.components.DangerButton
import com.saavdhan.app.ui.components.InfoCard
import com.saavdhan.app.ui.components.NumberBadge
import com.saavdhan.app.ui.components.SecondaryButton

/** India's national cyber crime helpline. */
private const val CYBER_CRIME_HELPLINE = "1930"

/**
 * What to do in the middle of a scam, or just after one. Plain numbered steps, most urgent first,
 * with one loud button: 1930. Works offline, because calling needs no internet.
 */
@Composable
fun HelpScreen(onBack: () -> Unit, onCheckPhone: () -> Unit) {
    val context = LocalContext.current
    // Guided cleanup asks people to turn Airplane mode on, which would make calling 1930 fail.
    var airplaneOn by remember { mutableStateOf(SettingsDeepLinks.isAirplaneModeOn(context)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { airplaneOn = SettingsDeepLinks.isAirplaneModeOn(context) }

    Scaffold(topBar = { BackTopBar(stringResource(R.string.help_title), onBack) }) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding)
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(24.dp)
        ) {
            HelpStep(1, stringResource(R.string.help_hangup_title), stringResource(R.string.help_hangup_body))
            HelpStep(2, stringResource(R.string.help_1930_title), stringResource(R.string.help_1930_body)) {
                if (airplaneOn) {
                    InfoCard(stringResource(R.string.help_airplane_note))
                    SecondaryButton(
                        text = stringResource(R.string.step_isolate_action),
                        onClick = { SettingsDeepLinks.launch(context, SettingsDeepLinks.airplaneSettings(), SettingsDeepLinks.mainSettings()) }
                    )
                }
                DangerButton(
                    text = stringResource(R.string.help_1930_button),
                    onClick = { SettingsDeepLinks.dial(context, CYBER_CRIME_HELPLINE) }
                )
            }
            HelpStep(3, stringResource(R.string.help_bank_title), stringResource(R.string.help_bank_body))
            HelpStep(4, stringResource(R.string.help_app_title), stringResource(R.string.help_app_body)) {
                SecondaryButton(text = stringResource(R.string.welcome_start), onClick = onCheckPhone)
            }
            HelpStep(5, stringResource(R.string.help_report_title), stringResource(R.string.help_report_body))
            Spacer(Modifier.height(8.dp))
        }
    }
}

@Composable
private fun HelpStep(number: Int, title: String, body: String, actions: @Composable () -> Unit = {}) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(14.dp)) {
        NumberBadge(number)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Column(
                Modifier.semantics(mergeDescendants = true) {},
                verticalArrangement = Arrangement.spacedBy(4.dp),
                horizontalAlignment = Alignment.Start
            ) {
                Text(title, style = MaterialTheme.typography.titleLarge)
                Text(body, style = MaterialTheme.typography.bodyLarge)
            }
            actions()
        }
    }
}
