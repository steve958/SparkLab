package com.sparklab.app

import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.platform.LocalConfiguration
import com.sparklab.engine.content.ContentLocalizer
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.sparklab.app.navigation.SparkLabNavHost
import com.sparklab.core.ui.R
import com.sparklab.core.ui.components.LoadingBox
import com.sparklab.core.ui.theme.LocalReducedMotion
import com.sparklab.core.ui.theme.SparkLabTheme
import dagger.hilt.android.AndroidEntryPoint

@AndroidEntryPoint
/**
 * AppCompatActivity (not plain ComponentActivity) so per-app language
 * changes via AppCompatDelegate.setApplicationLocales also work below Android 13.
 */
class MainActivity : AppCompatActivity() {

    private val appViewModel: AppViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        appViewModel.setLocale(resources.configuration.locales[0])
        enableEdgeToEdge()
        setContent {
            val settings by appViewModel.settings.collectAsStateWithLifecycle()
            SparkLabTheme(highContrast = settings?.highContrast == true) {
              CompositionLocalProvider(LocalReducedMotion provides (settings?.reducedMotion == true)) {
                val contentState by appViewModel.content.collectAsStateWithLifecycle()
                when (val state = contentState) {
                    ContentState.Loading -> LoadingBox()
                    is ContentState.Failed -> Column(
                        Modifier.fillMaxSize().padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        Text(state.message, style = MaterialTheme.typography.bodyMedium)
                        Button(onClick = appViewModel::loadContent) { Text(stringResource(R.string.common_retry)) }
                    }
                    is ContentState.Ready -> {
                        // Re-resolves when the device or per-app language changes.
                        val locale = LocalConfiguration.current.locales[0]
                        val localizer by produceState(ContentLocalizer.NONE, locale) {
                            value = appViewModel.localizer(locale)
                        }
                        SparkLabNavHost(content = state.content, localizer = localizer)
                    }
                }
              }
            }
        }
    }
}
