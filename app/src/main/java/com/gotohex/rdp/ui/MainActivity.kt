package com.gotohex.rdp.ui

import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.tween
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.gotohex.rdp.ui.screens.HomeScreen
import com.gotohex.rdp.ui.screens.SettingsScreen
import com.gotohex.rdp.ui.theme.HexRDPTheme
import dagger.hilt.android.AndroidEntryPoint
import java.util.Locale

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            val settings = uiState.settings

            // ── Dark mode (issue #2 fix) ──────────────────────────────────────
            // Previously this checked `settings.language` instead of the actual
            // dark-mode setting, so toggling the switch in Settings never had any
            // effect. The dark-mode toggle is a direct on/off, so just use it.
            val isDark = settings.isDarkMode

            // ── Language (issues #3 and #9 fix) ───────────────────────────────
            // Wrap the content in a Context whose Configuration locale matches the
            // user's chosen language, and provide the matching layout direction.
            // This makes string resources (stringResource) and RTL/LTR layout
            // update immediately when the language is changed, and — because the
            // language choice is persisted in DataStore via AppSettingsRepository —
            // it is restored automatically the next time the app is launched.
            val baseContext = LocalContext.current
            val targetLocale = when (settings.language) {
                "ar" -> Locale("ar")
                "en" -> Locale("en")
                else -> null // "system" -> keep device locale, no override
            }

            val localizedContext = remember(targetLocale) {
                if (targetLocale == null) {
                    baseContext
                } else {
                    val config = Configuration(baseContext.resources.configuration)
                    config.setLocale(targetLocale)
                    baseContext.createConfigurationContext(config)
                }
            }

            val layoutDirection = when {
                targetLocale != null -> if (targetLocale.language == "ar") LayoutDirection.Rtl else LayoutDirection.Ltr
                else -> LocalLayoutDirection.current
            }

            CompositionLocalProvider(
                LocalContext provides localizedContext,
                LocalConfiguration provides localizedContext.resources.configuration,
                LocalLayoutDirection provides layoutDirection,
            ) {
                HexRDPTheme(darkTheme = isDark, themeVariant = settings.themeVariant) {
                    val navController = rememberNavController()
                    NavHost(
                        navController = navController,
                        startDestination = "home",
                        enterTransition = {
                            slideInHorizontally(animationSpec = tween(320)) { it / 4 } + fadeIn(tween(320))
                        },
                        exitTransition = {
                            slideOutHorizontally(animationSpec = tween(320)) { -it / 4 } + fadeOut(tween(320))
                        },
                        popEnterTransition = {
                            slideInHorizontally(animationSpec = tween(320)) { -it / 4 } + fadeIn(tween(320))
                        },
                        popExitTransition = {
                            slideOutHorizontally(animationSpec = tween(320)) { it / 4 } + fadeOut(tween(320))
                        }
                    ) {
                        composable("home") {
                            HomeScreen(navController = navController, viewModel = viewModel)
                        }
                        composable("settings") {
                            SettingsScreen(navController = navController, viewModel = viewModel)
                        }
                    }
                }
            }
        }
    }
}
