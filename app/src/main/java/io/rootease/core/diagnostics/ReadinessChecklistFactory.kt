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
                if (isRussian) "Включена — Сбер, Т-Банк, Альфа и ВТБ часто блокируют запуск"
                else "Enabled — many banking apps block launch when ADB is ON"
            } else {
                adbOffLabel
            },
            status = if (data.device.isAdbEnabled) CheckStatus.FAIL else CheckStatus.PASS,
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
                if (isRussian) "Нескрытые менеджеры не найдены (не забудьте скрыть сам RootEase через HMA-OSS)"
                else "No third-party root managers exposed (remember to hide RootEase via HMA-OSS)"
            } else {
                nonSelfTraces.joinToString(", ") { "${it.label} (${it.packageName})" }
            },
            status = if (nonSelfTraces.isEmpty()) CheckStatus.PASS else CheckStatus.WARNING
        )
    )
}
