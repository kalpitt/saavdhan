package com.saavdhan.app.ui.onboarding

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Build
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.saavdhan.app.R
import com.saavdhan.app.ui.components.InfoCard
import com.saavdhan.app.ui.components.PrimaryButton

/**
 * Shown once, after the language. Says what the app does in three lines, and explains WHY alerts
 * matter before Android's own permission box appears: people refuse a question they don't
 * understand, and Android stops asking after two refusals.
 */
@Composable
fun WelcomeScreen(alertsAllowed: Boolean, onTurnOnAlerts: () -> Unit, onContinue: () -> Unit) {
    OnboardingPage {
        Text(
            stringResource(R.string.welcome_title),
            style = MaterialTheme.typography.headlineSmall,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(24.dp))
        Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
            Point(Icons.Filled.Search, stringResource(R.string.welcome_point_find))
            Point(Icons.Filled.Build, stringResource(R.string.welcome_point_fix))
            Point(Icons.Filled.Lock, stringResource(R.string.welcome_point_offline))
        }
        Spacer(Modifier.height(20.dp))
        // Said up front, so the permanent notification is not mistaken for something suspicious.
        Text(
            stringResource(R.string.welcome_guard_note),
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(20.dp))
        if (alertsAllowed) {
            PrimaryButton(text = stringResource(R.string.welcome_start), onClick = onContinue)
        } else {
            InfoCard(stringResource(R.string.welcome_alerts_body))
            Spacer(Modifier.height(16.dp))
            PrimaryButton(
                text = stringResource(R.string.alerts_turn_on),
                onClick = {
                    onContinue()
                    onTurnOnAlerts()
                }
            )
            Spacer(Modifier.height(4.dp))
            TextButton(onClick = onContinue) {
                Text(stringResource(R.string.not_now), style = MaterialTheme.typography.labelLarge)
            }
        }
    }
}

@Composable
private fun Point(icon: ImageVector, text: String) {
    Row(
        Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f))
    }
}

/** Centred when it fits, scrollable when it doesn't (small phone, largest font). */
@Composable
internal fun OnboardingPage(content: @Composable ColumnScope.() -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Image(
            painterResource(R.drawable.ic_shield_logo),
            contentDescription = null,
            modifier = Modifier.size(88.dp)
        )
        Spacer(Modifier.height(12.dp))
        Text(
            text = stringResource(R.string.app_name),
            style = MaterialTheme.typography.headlineSmall,
            color = MaterialTheme.colorScheme.primary
        )
        Spacer(Modifier.height(24.dp))
        content()
    }
}
