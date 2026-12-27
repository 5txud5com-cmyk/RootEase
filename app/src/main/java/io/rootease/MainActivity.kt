package io.rootease

import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.appcompat.app.AppCompatDelegate
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.os.LocaleListCompat
import io.rootease.ui.navigation.RootEaseNavHost
import io.rootease.ui.theme.RootEaseTheme
import io.rootease.ui.theme.ThemeMode
import java.util.Locale

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as RootEaseApp).container

        setContent {
            var isRussian by remember {
                mutableStateOf(
                    !Locale.getDefault().language.equals("en", ignoreCase = true)
                )
            }
            var themeMode by remember {
                mutableStateOf(appContainer.themePreferences.loadThemeMode())
            }

            RootEaseTheme(themeMode = themeMode) {
                RootEaseNavHost(
                    container = appContainer,
                    themeMode = themeMode,
                    onSelectThemeMode = { selected ->
                        themeMode = selected
                        appContainer.themePreferences.saveThemeMode(selected)
                    },
                    isRussian = isRussian,
                    onToggleLanguage = {
                        val nextLang = if (isRussian) "en" else "ru"
                        isRussian = !isRussian
                        AppCompatDelegate.setApplicationLocales(
                            LocaleListCompat.forLanguageTags(nextLang)
                        )
                    }
                )
            }
        }
    }

    override fun onResume() {
        super.onResume()
        (application as RootEaseApp).container.recheckRootAuthorizationAsync()
    }
}
