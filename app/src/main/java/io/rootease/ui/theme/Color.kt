package io.rootease.ui.theme

import androidx.compose.ui.graphics.Color

// Единая зелёная палитра RootEase (Light + OLED Dark)
val PrimaryLight = Color(0xFF15803D)
val OnPrimaryLight = Color(0xFFFFFFFF)
val PrimaryContainerLight = Color(0xFFDCFCE7)
val OnPrimaryContainerLight = Color(0xFF052E16)
val SecondaryLight = Color(0xFF0F766E)
val OnSecondaryLight = Color(0xFFFFFFFF)
val SecondaryContainerLight = Color(0xFFCCFBF1)
val OnSecondaryContainerLight = Color(0xFF042F2E)
val BackgroundLight = Color(0xFFF6FAF7)
val SurfaceLight = Color(0xFFFFFFFF)
val SurfaceVariantLight = Color(0xFFE7F2EB)
val OnSurfaceLight = Color(0xFF0F1A14)
val OnSurfaceVariantLight = Color(0xFF415449)

// Глубокий OLED Dark фон + мягкие изумрудно-зелёные акценты
val PrimaryDark = Color(0xFF4ADE80)
val OnPrimaryDark = Color(0xFF052E16)
val PrimaryContainerDark = Color(0xFF133522)
val OnPrimaryContainerDark = Color(0xFFBBF7D0)
val SecondaryDark = Color(0xFF5EEAD4)
val OnSecondaryDark = Color(0xFF042F2E)
val SecondaryContainerDark = Color(0xFF113733)
val OnSecondaryContainerDark = Color(0xFF99F6E4)
val OledBackgroundDark = Color(0xFF050806)
val OledSurfaceDark = Color(0xFF0C120E)
val OledSurfaceVariantDark = Color(0xFF141E18)
val OnSurfaceDark = Color(0xFFE6F1EA)
val OnSurfaceVariantDark = Color(0xFF9BB0A3)

// Семантические цвета статусов (яркие для Light, мягкие для Dark OLED)
val StatusPassLight = Color(0xFF16A34A)
val StatusWarningLight = Color(0xFFD97706)
val StatusFailLight = Color(0xFFDC2626)
val StatusInfoLight = Color(0xFF0284C7)

val StatusPassDark = Color(0xFF4ADE80)
val StatusWarningDark = Color(0xFFFBBF24)
val StatusFailDark = Color(0xFFF87171)
val StatusInfoDark = Color(0xFF38BDF8)

// Обратная совместимость для компонентов
val StatusPass = StatusPassLight
val StatusWarning = StatusWarningLight
val StatusFail = StatusFailLight
val StatusInfo = StatusInfoLight
