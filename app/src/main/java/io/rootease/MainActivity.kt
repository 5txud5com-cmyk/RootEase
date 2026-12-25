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
import java.util.Locale

class MainActivity : AppCompatActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val appContainer = (application as RootEaseApp).container

        setContent {
            var isRussian by remember {
                mutableStateOf(
                    Locale.getDefault().language.equals("ru", ignoreCase = true)
                )
            }

            RootEaseTheme {
                RootEaseNavHost(
                    container = appContainer,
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
}
