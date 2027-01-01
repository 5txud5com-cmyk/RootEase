package io.rootease.ui.navigation

import io.rootease.ui.components.OnboardingDialog
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.BrightnessAuto
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.DarkMode
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Button
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import io.rootease.di.RootAuthorizationState
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import io.rootease.R
import io.rootease.di.AppContainer
import io.rootease.ui.banks.BanksScreen
import io.rootease.ui.components.RebootMenuSheet
import io.rootease.ui.components.isSamsungDevice
import io.rootease.ui.diagnostics.DiagnosticsScreen
import io.rootease.ui.plugins.PluginsScreen
import io.rootease.ui.theme.ThemeMode
import io.rootease.ui.tools.ToolsScreen
import io.rootease.ui.settings.SettingsScreen
import kotlinx.coroutines.launch

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun RootEaseNavHost(
    container: AppContainer,
    themeMode: ThemeMode,
    onSelectThemeMode: (ThemeMode) -> Unit,
    isRussian: Boolean,
    onToggleLanguage: () -> Unit
) {
    val authorizationState by container.rootAuthorizationState.collectAsState()

    if (authorizationState != RootAuthorizationState.GRANTED) {
        RootAuthorizationScreen(
            state = authorizationState,
            container = container,
            isRussian = isRussian
        )
        return
    }

    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: RootEaseDestination.DIAGNOSTICS.route
    val snackbarHostState = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()

    var showRebootSheet by remember { mutableStateOf(false) }
    var showThemeMenu by remember { mutableStateOf(false) }
    var showOnboarding by remember {
        mutableStateOf(!container.themePreferences.loadOnboardingDone())
    }

    val isSamsung = isSamsungDevice()

    Scaffold(
        topBar = {
            TopAppBar(
                title = {
                    Text(text = stringResource(R.string.app_name))
                },
                navigationIcon = {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        modifier = Modifier.padding(start = 16.dp, end = 8.dp)
                    )
                },
                actions = {
                    // Кнопка переключения темы (Системная / Светлая / Тёмная)
                    IconButton(onClick = { showThemeMenu = true }) {
                        Icon(
                            imageVector = when (themeMode) {
                                ThemeMode.SYSTEM -> Icons.Outlined.BrightnessAuto
                                ThemeMode.LIGHT -> Icons.Outlined.LightMode
                                ThemeMode.DARK -> Icons.Outlined.DarkMode
                            },
                            contentDescription = stringResource(R.string.action_theme_menu)
                        )
                    }
                    DropdownMenu(
                        expanded = showThemeMenu,
                        onDismissRequest = { showThemeMenu = false }
                    ) {
                        val options = listOf(
                            ThemeMode.SYSTEM to stringResource(R.string.theme_system),
                            ThemeMode.LIGHT to stringResource(R.string.theme_light),
                            ThemeMode.DARK to stringResource(R.string.theme_dark)
                        )
                        options.forEach { (mode, label) ->
                            DropdownMenuItem(
                                text = { Text(label) },
                                onClick = {
                                    showThemeMenu = false
                                    onSelectThemeMode(mode)
                                },
                                trailingIcon = if (themeMode == mode) {
                                    {
                                        Icon(
                                            imageVector = Icons.Outlined.Check,
                                            contentDescription = null
                                        )
                                    }
                                } else null
                            )
                        }
                    }

                    // Кнопка смены языка RU / EN
                    IconButton(onClick = onToggleLanguage) {
                        Icon(
                            imageVector = Icons.Outlined.Translate,
                            contentDescription = stringResource(R.string.action_switch_language)
                        )
                    }

                    // Обновление диагностики
                    IconButton(
                        onClick = {
                            scope.launch {
                                container.refreshDiagnostics()
                                snackbarHostState.showSnackbar(
                                    if (isRussian) "Диагностика обновлена" else "Diagnostics refreshed"
                                )
                            }
                        }
                    ) {
                        Icon(
                            imageVector = Icons.Outlined.Refresh,
                            contentDescription = stringResource(R.string.action_refresh)
                        )
                    }

                    // Умное меню расширенной перезагрузки
                    IconButton(onClick = { showRebootSheet = true }) {
                        Icon(
                            imageVector = Icons.Outlined.PowerSettingsNew,
                            contentDescription = stringResource(R.string.action_reboot_menu)
                        )
                    }
                }
            )
        },
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        bottomBar = {
            NavigationBar {
                RootEaseDestination.entries.forEach { destination ->
                    NavigationBarItem(
                        selected = currentRoute == destination.route,
                        onClick = {
                            navController.navigate(destination.route) {
                                popUpTo(RootEaseDestination.DIAGNOSTICS.route) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        },
                        icon = {
                            Icon(
                                imageVector = destination.icon,
                                contentDescription = stringResource(destination.labelRes)
                            )
                        },
                        label = {
                            // Пять вкладок: фиксированный размер в dp, чтобы слова не переносились
                            Text(
                                text = stringResource(destination.labelRes),
                                fontSize = with(LocalDensity.current) { 10.dp.toSp() },
                                letterSpacing = 0.sp,
                                maxLines = 1,
                                softWrap = false
                            )
                        }
                    )
                }
            }
        }
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = RootEaseDestination.DIAGNOSTICS.route,
            modifier = Modifier.padding(innerPadding)
        ) {
            composable(RootEaseDestination.DIAGNOSTICS.route) {
                DiagnosticsScreen(
                    container = container,
                    isRussian = isRussian,
                    onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                )
            }
            composable(RootEaseDestination.BANKS.route) {
                BanksScreen(
                    container = container,
                    isRussian = isRussian,
                    onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                )
            }
            composable(RootEaseDestination.PLUGINS.route) {
                PluginsScreen(
                    container = container,
                    isRussian = isRussian,
                    onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                )
            }
            composable(RootEaseDestination.TOOLS.route) {
                ToolsScreen(
                    container = container,
                    isRussian = isRussian,
                    onMessage = { msg -> scope.launch { snackbarHostState.showSnackbar(msg) } }
                )
            }
            composable(RootEaseDestination.SETTINGS.route) {
                SettingsScreen(
                    container = container,
                    isRussian = isRussian
                )
            }
        }
    }

    if (showOnboarding) {
        OnboardingDialog(
            isRussian = isRussian,
            onFinish = {
                container.themePreferences.saveOnboardingDone()
                showOnboarding = false
            }
        )
    }

    if (showRebootSheet) {
        RebootMenuSheet(
            isRussian = isRussian,
            onDismiss = { showRebootSheet = false },
            samsungOverride = isSamsung,
            onExecuteReboot = { target ->
                scope.launch {
                    val res = container.reboot(target)
                    if (!res.isSuccess) {
                        snackbarHostState.showSnackbar(
                            if (isRussian) {
                                "Не удалось выполнить перезагрузку (проверьте Root)"
                            } else {
                                "Reboot command failed (verify Root access)"
                            }
                        )
                    }
                }
            }
        )
    }

}

@Composable
private fun RootAuthorizationScreen(
    state: RootAuthorizationState,
    container: AppContainer,
    isRussian: Boolean
) {
    val scope = rememberCoroutineScope()

    Box(
        modifier = Modifier.fillMaxSize(),
        contentAlignment = Alignment.Center
    ) {
        Column(
            modifier = Modifier.padding(24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            when (state) {
                RootAuthorizationState.CHECKING -> {
                    CircularProgressIndicator()
                    Text(
                        text = if (isRussian) "Проверяем Root-доступ..."
                        else "Checking root access...",
                        modifier = Modifier.padding(top = 20.dp)
                    )
                }

                RootAuthorizationState.DENIED -> {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                    Text(
                        text = if (isRussian) "Root-доступ необходим"
                        else "Root access is required",
                        style = MaterialTheme.typography.titleLarge
                    )
                    Text(
                        text = if (isRussian)
                            "RootEase управляет системными модулями и выполняет системные команды. Если вы используете KernelSU Next, откройте его менеджер, найдите RootEase в списке приложений и разрешите ему Root-доступ. Затем вернитесь сюда и нажмите «Проверить снова»."
                        else
                            "RootEase manages system modules and runs system commands. If you use KernelSU Next, open its manager, find RootEase in the app list, and grant it root access. Then return here and tap Check again.",
                        modifier = Modifier.padding(top = 12.dp, bottom = 20.dp)
                    )
                    Button(
                        onClick = {
                            scope.launch {
                                container.retryRootAuthorization()
                            }
                        }
                    ) {
                        Text(if (isRussian) "Повторить запрос" else "Try again")
                    }
                }

                RootAuthorizationState.GRANTED -> Unit
            }
        }
    }
}
