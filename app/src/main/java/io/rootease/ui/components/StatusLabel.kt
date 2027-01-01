package io.rootease.ui.components

import io.rootease.core.model.CheckStatus

fun statusLabel(status: CheckStatus?, isRussian: Boolean): String = when (status) {
    CheckStatus.PASS -> if (isRussian) "ОК" else "OK"
    CheckStatus.WARNING -> if (isRussian) "ВНИМАНИЕ" else "WARNING"
    CheckStatus.FAIL -> if (isRussian) "ПРОБЛЕМА" else "PROBLEM"
    CheckStatus.INFO -> if (isRussian) "СПРАВКА" else "INFO"
    null -> "—"
}
