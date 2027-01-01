package io.rootease.core.backup

import io.rootease.core.root.RootShellExecutor

data class AppDataPaths(
    val data: String = "/data/data",
    /** Папка доступна только root: в данных приложений лежат токены входа. */
    val store: String = "/data/adb/rootease/appdata",
    val pm: String = "pm",
    val am: String = "am"
)

data class AppDataEntry(val packageName: String, val hasBackup: Boolean, val hasUndo: Boolean)

private val PACKAGE = Regex("^[A-Za-z][A-Za-z0-9_]*(\\.[A-Za-z0-9_]+)+$")

// RootEase и Root-менеджеры копировать нельзя: восстановление может отнять root
private val PROTECTED = listOf(
    "io.rootease", "com.topjohnwu.magisk", "me.weishu.kernelsu", "com.rifsxd.ksunext", "me.bmax.apatch"
)

class AppData(
    private val shell: RootShellExecutor,
    private val paths: AppDataPaths = AppDataPaths()
) {
    private fun allowed(packageName: String) =
        PACKAGE.matches(packageName) && PROTECTED.none { packageName == it || packageName.startsWith("$it.") }

    private fun archive(packageName: String, kind: String): String {
        require(allowed(packageName))
        return "${paths.store}/$packageName.$kind.tar.gz"
    }

    suspend fun list(): List<AppDataEntry> {
        val installed = shell.exec("${paths.pm} list packages -3").out
            .map { it.removePrefix("package:").trim() }.filter { allowed(it) }.sorted()
        val stored = shell.exec("ls '${paths.store}' 2>/dev/null || true").out.map { it.trim() }.toSet()
        return installed.map {
            AppDataEntry(it, "$it.backup.tar.gz" in stored, "$it.undo.tar.gz" in stored)
        }
    }

    // pack пишет во временный файл: неудачная попытка не портит прежнюю копию
    private fun pack(packageName: String, target: String) = """
        tar -czf '$target.partial' -C '${paths.data}/$packageName' --exclude=./cache --exclude=./code_cache --exclude=./lib .
        mv '$target.partial' '$target'
        sha256sum '$target' > '$target.sha256'
    """.trimIndent()

    suspend fun backup(packageName: String): Boolean {
        val target = archive(packageName, "backup")
        return shell.exec(
            """
            (
            set -e
            umask 077
            mkdir -p '${paths.store}'
            ${paths.am} force-stop '$packageName'
            ${pack(packageName, target)}
            )
            """.trimIndent()
        ).isSuccess
    }

    /** Перед заменой сохраняет текущие данные, чтобы их можно было вернуть. */
    suspend fun restore(packageName: String): Boolean =
        unpack(packageName, archive(packageName, "backup"), saveUndo = true)

    suspend fun undo(packageName: String): Boolean =
        unpack(packageName, archive(packageName, "undo"), saveUndo = false)

    private suspend fun unpack(packageName: String, source: String, saveUndo: Boolean): Boolean {
        val target = "${paths.data}/$packageName"
        val undo = archive(packageName, "undo")
        val safety = if (saveUndo) pack(packageName, undo) else ":"
        // если распаковка сорвалась после очистки, сразу возвращаем прежние данные
        val rollback = if (saveUndo) "wipe; tar -xzf '$undo' -C '$target'; fix_owner" else ":"
        return shell.exec(
            """
            (
            set -e
            umask 077
            sha256sum -c '$source.sha256' >/dev/null 2>&1
            tar -tzf '$source' >/dev/null
            ${paths.pm} path '$packageName' >/dev/null
            [ -d '$target' ]
            ${paths.am} force-stop '$packageName'
            $safety
            owner=${'$'}(stat -c '%u:%g' '$target')
            # метка SELinux у каждого приложения своя, restorecon её не восстанавливает
            context=${'$'}(stat -c '%C' '$target' 2>/dev/null || true)
            wipe() { find '$target' -mindepth 1 -maxdepth 1 ! -name lib -exec rm -rf {} +; }
            fix_owner() {
                find '$target' -mindepth 1 -maxdepth 1 ! -name lib -exec chown -R "${'$'}owner" {} +
                case "${'$'}context" in
                    u:object_r:*) find '$target' -mindepth 1 -maxdepth 1 ! -name lib -exec chcon -R "${'$'}context" {} + ;;
                esac
            }
            wipe
            if ! tar -xzf '$source' -C '$target'; then
                $rollback
                exit 1
            fi
            fix_owner
            )
            """.trimIndent()
        ).isSuccess
    }
}
