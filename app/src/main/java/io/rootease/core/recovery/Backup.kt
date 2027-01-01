package io.rootease.core.recovery

import io.rootease.core.root.InstalledModule
import io.rootease.core.root.RootShellExecutor

data class Backup(
    val theme: String,
    val historyEnabled: Boolean,
    /** id модуля -> был ли он включён. */
    val modules: Map<String, Boolean>
)

data class ModuleChange(val id: String, val enable: Boolean)

data class RestorePlan(
    val changes: List<ModuleChange>,
    /** Модули из копии, которых на телефоне нет: приложение их не устанавливает. */
    val missing: List<String>
)

private const val HEADER = "RootEaseBackup 1"

// id попадает в shell-команду, а файл копии можно отредактировать, поэтому набор символов ограничен
private val MODULE_ID = Regex("^[A-Za-z][A-Za-z0-9._-]+$")

fun encodeBackup(backup: Backup): String = buildString {
    appendLine(HEADER)
    appendLine("theme=${backup.theme}")
    appendLine("history=${backup.historyEnabled}")
    backup.modules.forEach { (id, enabled) -> appendLine("module=$id;${if (enabled) 1 else 0}") }
}

/** null, если это не файл копии RootEase или он повреждён. */
fun decodeBackup(text: String): Backup? {
    val lines = text.lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.firstOrNull() != HEADER) return null
    var theme = "SYSTEM"
    var history = true
    val modules = linkedMapOf<String, Boolean>()
    for (line in lines.drop(1)) {
        val value = line.substringAfter('=', "")
        when (line.substringBefore('=')) {
            "theme" -> theme = value
            "history" -> history = value == "true"
            "module" -> {
                val id = value.substringBefore(';')
                val flag = value.substringAfter(';', "")
                if (!MODULE_ID.matches(id) || (flag != "0" && flag != "1")) return null
                modules[id] = flag == "1"
            }
        }
    }
    return Backup(theme, history, modules)
}

fun modulesForBackup(installed: List<InstalledModule>): Map<String, Boolean> =
    installed.filter { !it.isPendingRemove && MODULE_ID.matches(it.id) }
        .associate { it.id to it.isEnabled }

fun planRestore(backup: Backup, installed: List<InstalledModule>): RestorePlan {
    val current = installed.filter { !it.isPendingRemove }.associateBy { it.id }
    val changes = backup.modules.mapNotNull { (id, enabled) ->
        val module = current[id]
        if (module == null || module.isEnabled == enabled) null else ModuleChange(id, enabled)
    }
    return RestorePlan(changes, backup.modules.keys.filter { it !in current })
}

/** Возвращает id модулей, которые переключить не удалось. */
suspend fun applyRestore(plan: RestorePlan, shell: RootShellExecutor): List<String> =
    plan.changes.filterNot { change ->
        require(MODULE_ID.matches(change.id))
        val dir = "/data/adb/modules/${change.id}"
        val action = if (change.enable) "rm -f $dir/disable" else "touch $dir/disable"
        shell.exec("if [ -d $dir ]; then $action; else false; fi").isSuccess
    }.map { it.id }
