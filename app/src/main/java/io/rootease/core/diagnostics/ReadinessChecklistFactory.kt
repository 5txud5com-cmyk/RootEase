package io.rootease.core.diagnostics

import io.rootease.core.model.CheckStatus
import io.rootease.core.model.ReadinessCheckItem
import io.rootease.core.root.DiagnosticsSnapshot
import io.rootease.core.root.RootManagerType

fun buildReadinessChecklist(
    data: DiagnosticsSnapshot,
    isRussian: Boolean,
    adbOffLabel: String
): List<ReadinessCheckItem> = buildList {
    // 1. Root access
    add(
        ReadinessCheckItem(
            id = "root",
            title = if (isRussian) "Root-менеджер" else "Root Manager",
            detail = if (data.rootInfo.isRootGranted) {
                "${data.rootInfo.manager.displayName} ${data.rootInfo.versionName}".trim()
            } else {
                if (isRussian) "Root-доступ не обнаружен (выдан не этому приложению или отсутствует)"
                else "Root access not granted or not detected"
            },
            status = if (data.rootInfo.isRootGranted) CheckStatus.PASS else CheckStatus.FAIL
        )
    )

    // 2. Zygisk
    add(
        ReadinessCheckItem(
            id = "zygisk",
            title = "Zygisk",
            detail = data.zygiskInfo.implementation.displayName,
            status = if (data.zygiskInfo.isActive) CheckStatus.PASS else CheckStatus.WARNING
        )
    )

    // 3. Shamiko + Magisk Enforce DenyList conflict check
    if (data.rootInfo.manager == RootManagerType.MAGISK && data.zygiskInfo.hasShamikoInstalled) {
        add(
            ReadinessCheckItem(
                id = "shamiko_denylist",
                title = if (isRussian) "Конфликт Shamiko + Enforce DenyList" else "Shamiko + Enforce DenyList",
                detail = if (!data.zygiskInfo.isDenylistStateKnown) {
                    if (isRussian) "Не удалось прочитать состояние Enforce DenyList"
                    else "Could not read the Enforce DenyList state"
                } else if (data.zygiskInfo.isMagiskEnforceDenylistOn) {
                    if (isRussian) "Shamiko установлен, но Enforce DenyList ВКЛЮЧЁН — выключите Enforce DenyList!"
                    else "Shamiko is installed, but Enforce DenyList is ON — turn it OFF!"
                } else {
                    if (isRussian) "Shamiko активен, Enforce DenyList корректно выключен"
                    else "Shamiko active, Enforce DenyList properly disabled"
                },
                status = when {
                    !data.zygiskInfo.isDenylistStateKnown -> CheckStatus.WARNING
                    data.zygiskInfo.isMagiskEnforceDenylistOn -> CheckStatus.FAIL
                    else -> CheckStatus.PASS
                }
            )
        )
    }

    // 4. USB Debugging
    add(
        ReadinessCheckItem(
            id = "adb",
            title = if (isRussian) "Отладка по USB (adb_enabled)" else "USB Debugging (adb_enabled)",
            detail = if (data.device.isAdbEnabled) {
                if (isRussian) "Включена — некоторые банковские приложения могут это учитывать"
                else "Enabled — some banking apps may check this setting"
            } else {
                adbOffLabel
            },
            status = if (data.device.isAdbEnabled) CheckStatus.WARNING else CheckStatus.PASS,
            canQuickFix = data.device.isAdbEnabled
        )
    )

    // 5. Visible Root Traces
    val nonSelfTraces = data.visibleRootTraces.filterNot { it.isSelf }
    add(
        ReadinessCheckItem(
            id = "traces",
            title = if (isRussian) "Следы Root-менеджеров" else "Visible Root Traces",
            detail = if (nonSelfTraces.isEmpty()) {
                if (isRussian) "Известные пакеты Root-менеджеров не найдены. Это не гарантирует, что Root не обнаружат"
                else "No known root manager packages found. This does not guarantee that root is undetectable"
            } else {
                nonSelfTraces.joinToString(", ") { "${it.label} (${it.packageName})" }
            },
            status = if (nonSelfTraces.isEmpty()) CheckStatus.PASS else CheckStatus.WARNING
        )
    )

    // 6. Остатки другого Root-менеджера
    if (data.rootInfo.hasConflictingRootTraces) {
        add(
            ReadinessCheckItem(
                id = "root_remnants",
                title = if (isRussian) "Остатки другого Root-менеджера" else "Other root manager leftovers",
                detail = data.rootInfo.conflictingNotes.joinToString("\n"),
                status = CheckStatus.WARNING
            )
        )
    }

    // 7. Состояние загрузчика (только информация)
    val unknown = if (isRussian) "неизвестно" else "unknown"
    add(
        ReadinessCheckItem(
            id = "verified_boot",
            title = "Verified Boot",
            detail = "verifiedbootstate: ${data.device.verifiedBootState.ifBlank { unknown }}, " +
                "flash.locked: ${data.device.flashLocked.ifBlank { unknown }}",
            status = CheckStatus.INFO
        )
    )
}
