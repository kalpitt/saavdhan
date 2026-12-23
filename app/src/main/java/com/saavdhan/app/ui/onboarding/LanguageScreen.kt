package com.saavdhan.app.ui.onboarding

import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.saavdhan.app.R
import com.saavdhan.app.i18n.LocaleManager
import com.saavdhan.app.ui.components.PrimaryButton

/**
 * First screen on first launch: pick Hindi or English. Tapping a language saves it and continues.
 * Everything here is written in both languages, and both buttons look the same: we don't know yet
 * which one the reader understands.
 */
@Composable
fun LanguageScreen(onChosen: (String) -> Unit) {
    OnboardingPage {
        Text(
            text = stringResource(R.string.choose_language),
            style = MaterialTheme.typography.titleLarge.copy(lineHeight = MaterialTheme.typography.titleLarge.fontSize * 1.5),
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(28.dp))
        PrimaryButton(
            text = stringResource(R.string.lang_hindi),
            onClick = { onChosen(LocaleManager.HINDI) }
        )
        Spacer(Modifier.height(16.dp))
        PrimaryButton(
            text = stringResource(R.string.lang_english),
            onClick = { onChosen(LocaleManager.ENGLISH) }
        )
        Spacer(Modifier.height(24.dp))
        Text(
            text = stringResource(R.string.choose_language_sub),
            style = MaterialTheme.typography.bodyMedium,
            textAlign = TextAlign.Center,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
