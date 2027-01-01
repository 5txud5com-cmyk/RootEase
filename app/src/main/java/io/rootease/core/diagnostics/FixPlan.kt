package io.rootease.core.diagnostics

import io.rootease.core.model.CheckStatus
import io.rootease.core.model.ReadinessCheckItem
import io.rootease.core.root.DiagnosticsSnapshot
import io.rootease.core.root.RootManagerType

enum class FixAction {
    /** Приложение выполняет само после подтверждения. */
    DISABLE_ADB,
    DISABLE_DENYLIST,

    /** Пользователь делает вручную, приложение только открывает менеджер. */
    OPEN_ROOT_MANAGER,
    NONE
}

data class FixItem(
    val id: String,
    val title: String,
    val steps: String,
    val action: FixAction
)

/** Список найденных проблем с понятными шагами. PASS и INFO проблемами не считаются. */
fun buildFixPlan(
    checklist: List<ReadinessCheckItem>,
    data: DiagnosticsSnapshot,
    isRussian: Boolean
): List<FixItem> = checklist
    .filter { it.status == CheckStatus.FAIL || it.status == CheckStatus.WARNING }
    .map { item ->
        fun tr(ru: String, en: String) = if (isRussian) ru else en
        val manager = data.rootInfo.manager
        val name = manager.displayName
        val (steps, action) = when (item.id) {
            "root" -> tr(
                "Открой своё Root-приложение, разреши RootEase root-доступ и вернись сюда.",
                "Open your root app, grant RootEase root access and come back."
            ) to FixAction.NONE

            "zygisk" -> if (manager == RootManagerType.MAGISK) {
                tr(
                    "Открой настройки Magisk, включи Zygisk и перезагрузи телефон.",
                    "Open Magisk settings, turn on Zygisk and reboot."
                ) to FixAction.OPEN_ROOT_MANAGER
            } else {
                tr(
                    "Нужно, только если твоим модулям требуется Zygisk. Установи Zygisk Next на вкладке «Плагины» и перезагрузи телефон.",
                    "Only needed if your modules require Zygisk. Install Zygisk Next on the Plugins tab and reboot."
                ) to FixAction.NONE
            }

            "shamiko_denylist" -> if (data.zygiskInfo.isDenylistStateKnown) {
                tr(
                    "Shamiko работает только при выключенном Enforce DenyList.",
                    "Shamiko works only while Enforce DenyList is off."
                ) to FixAction.DISABLE_DENYLIST
            } else {
                tr(
                    "Проверь в настройках Magisk, что Enforce DenyList выключен.",
                    "Check in Magisk settings that Enforce DenyList is off."
                ) to FixAction.OPEN_ROOT_MANAGER
            }

            "adb" -> tr(
                "Отключи, если не подключаешь телефон к компьютеру для отладки.",
                "Turn it off unless you use debugging from a computer."
            ) to FixAction.DISABLE_ADB

            "traces" -> if (manager == RootManagerType.MAGISK) {
                tr(
                    "Это не поломка. Если приложение замечает Magisk, в его настройках можно скрыть приложение Magisk под другим именем.",
                    "This is not a fault. If an app detects Magisk, you can hide the Magisk app under another name in its settings."
                ) to FixAction.OPEN_ROOT_MANAGER
            } else {
                tr(
                    "Это не поломка. Некоторые приложения замечают $name по списку установленных программ. Ничего не удаляй. В $name проверь, что у этих приложений нет root-доступа.",
                    "This is not a fault. Some apps may notice $name among installed apps. Do not remove anything. In $name, check that those apps have no root access."
                ) to FixAction.OPEN_ROOT_MANAGER
            }

            else -> item.detail to FixAction.NONE
        }
        FixItem(item.id, item.title, steps, action)
    }
