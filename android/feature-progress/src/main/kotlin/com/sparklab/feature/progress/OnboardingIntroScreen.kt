package com.sparklab.feature.progress

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material3.Button
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.sparklab.core.ui.R
import com.sparklab.core.ui.theme.TouchTargets

/**
 * First-run welcome for a new profile. Port of components/OnboardingIntro.tsx:
 * "Let's go" opens the first mission (with coachmarks; finishing it completes
 * onboarding), "Skip the tutorial" completes onboarding immediately.
 */
@Composable
fun OnboardingIntroScreen(name: String, onStart: () -> Unit, onSkip: () -> Unit) {
    Scaffold { padding ->
        Column(
            Modifier.fillMaxSize().padding(padding).padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
        ) {
            Image(painterResource(R.drawable.sparklab_logo), contentDescription = stringResource(R.string.app_name), modifier = Modifier.size(112.dp).clip(RoundedCornerShape(24.dp)))
            Spacer(Modifier.size(24.dp))
            Text(
                stringResource(R.string.onboarding_welcome).uppercase(),
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
            )
            Text(
                stringResource(R.string.onboarding_hi_name, name),
                style = MaterialTheme.typography.displaySmall,
                fontWeight = FontWeight.ExtraBold,
                textAlign = TextAlign.Center,
            )
            Spacer(Modifier.size(12.dp))
            Text(
                stringResource(R.string.onboarding_ready_question),
                style = MaterialTheme.typography.bodyLarge,
                textAlign = TextAlign.Center,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.widthIn(max = 400.dp),
            )
            Spacer(Modifier.size(28.dp))
            Column(Modifier.widthIn(max = 320.dp).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(onClick = onStart, modifier = Modifier.fillMaxWidth().heightIn(min = TouchTargets.Primary)) {
                    Text(stringResource(R.string.onboarding_lets_go), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.size(8.dp))
                    Icon(Icons.AutoMirrored.Filled.ArrowForward, contentDescription = null)
                }
                TextButton(onClick = onSkip, modifier = Modifier.fillMaxWidth().heightIn(min = TouchTargets.Min)) {
                    Icon(Icons.Filled.SkipNext, contentDescription = null)
                    Spacer(Modifier.size(6.dp))
                    Text(stringResource(R.string.onboarding_skip))
                }
            }
        }
    }
}
