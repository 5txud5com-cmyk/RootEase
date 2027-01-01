package io.rootease.core.backup

import io.rootease.core.root.RootShellExecutor

/** Пути вынесены сюда, чтобы те же shell-команды проверялись тестом на обычной папке. */
data class BackupPaths(
    val media: String = "/data/media/0",
    val adb: String = "/data/adb",
    val temp: String = "/data/local/tmp/rootease",
    val removable: String = "/mnt/media_rw",
    val pm: String = "pm"
)

data class BackupParts(val modules: Boolean, val files: Boolean, val apps: Boolean) {
    val any: Boolean get() = modules || files || apps
}

data class BackupEntry(
    /** null: внутренняя память, иначе id SD-карты или USB-накопителя. */
    val storage: String?,
    val name: String,
    val sizeKb: Long,
    val parts: BackupParts
)

enum class CreateResult { SUCCESS, NO_SPACE, FAILED }

data class RestoreReport(val done: List<String>, val failed: List<String>)

// Эти значения попадают в shell-команды
private val NAME = Regex("^[0-9]{8}-[0-9]{6}$")
private val STORAGE = Regex("^[A-Za-z0-9-]+$")

/** Все команды выполняются в подоболочке: `exit` не должен закрыть общий root-shell. */
class FullBackup(
    private val shell: RootShellExecutor,
    private val paths: BackupPaths = BackupPaths()
) {
    private fun base(storage: String?): String {
        if (storage == null) return "${paths.media}/RootEase/backups"
        require(STORAGE.matches(storage))
        return "${paths.removable}/$storage/RootEase/backups"
    }

    private fun dir(storage: String?, name: String): String {
        require(NAME.matches(name))
        return "${base(storage)}/$name"
    }

    suspend fun removableStorages(): List<String> =
        shell.exec("ls ${paths.removable} 2>/dev/null || true").out
            .map { it.trim() }.filter { STORAGE.matches(it) }

    suspend fun create(storage: String?, name: String, parts: BackupParts): CreateResult {
        require(parts.any)
        val destination = dir(storage, name)
        val partial = "$destination.partial"
        val script = """
            (
            set -e
            M='${paths.media}'
            P='$partial'
            mkdir -p "$partial"
            F=""
            for x in DCIM Pictures Movies Documents Download Music; do
              if [ ${flag(parts.files)} = 1 ] && [ -d "${'$'}M/${'$'}x" ]; then F="${'$'}F ${'$'}x"; fi
            done
            NEED=0
            add() { set -- ${'$'}(du -sk "${'$'}1"); NEED=${'$'}((NEED + ${'$'}1)); }
            for x in ${'$'}F; do add "${'$'}M/${'$'}x"; done
            if [ ${flag(parts.modules)} = 1 ] && [ -d '${paths.adb}/modules' ]; then add '${paths.adb}/modules'; fi
            APPS=""
            if [ ${flag(parts.apps)} = 1 ]; then
              APPS=${'$'}(${paths.pm} list packages -3 | sed 's/^package://')
              for p in ${'$'}APPS; do
                for f in ${'$'}(${paths.pm} path "${'$'}p" | sed 's/^package://'); do add "${'$'}f"; done
              done
            fi
            set -- ${'$'}(df -k "${'$'}P" | tail -n 1)
            if [ "${'$'}4" -le "${'$'}NEED" ]; then exit 3; fi
            if [ ${flag(parts.modules)} = 1 ] && [ -d '${paths.adb}/modules' ]; then
              tar -czf "${'$'}P/modules.tar.gz" -C '${paths.adb}' modules
            fi
            if [ -n "${'$'}F" ]; then tar -cf "${'$'}P/files.tar" -C "${'$'}M" ${'$'}F; fi
            for p in ${'$'}APPS; do
              mkdir -p "${'$'}P/apps/${'$'}p"
              for f in ${'$'}(${paths.pm} path "${'$'}p" | sed 's/^package://'); do cp "${'$'}f" "${'$'}P/apps/${'$'}p/"; done
            done
            cd "${'$'}P"
            if [ -z "${'$'}(ls)" ]; then exit 4; fi
            find . -type f ! -name SHA256SUMS -exec sha256sum {} + > SHA256SUMS
            cd /
            mv "${'$'}P" '$destination'
            )
        """.trimIndent()
        val result = shell.exec(script)
        if (result.isSuccess) return CreateResult.SUCCESS
        // удаляется только собственная незаконченная папка
        shell.exec("rm -rf '$partial'")
        return if (result.code == 3) CreateResult.NO_SPACE else CreateResult.FAILED
    }

    suspend fun list(storage: String?): List<BackupEntry> {
        val script = "for d in '${base(storage)}'/*; do if [ -f \"\$d/SHA256SUMS\" ]; then " +
            "set -- \$(du -sk \"\$d\"); echo \"\${d##*/}|\$1|\$(ls \"\$d\" | tr '\\n' ',')\"; fi; done; true"
        return shell.exec(script).out.mapNotNull { line ->
            val fields = line.split('|')
            if (fields.size != 3 || !NAME.matches(fields[0])) return@mapNotNull null
            val content = fields[2].split(',')
            BackupEntry(
                storage = storage,
                name = fields[0],
                sizeKb = fields[1].toLongOrNull() ?: 0,
                parts = BackupParts(
                    modules = "modules.tar.gz" in content,
                    files = "files.tar" in content,
                    apps = "apps" in content
                )
            )
        }.sortedByDescending { it.name }
    }

    suspend fun verify(entry: BackupEntry): Boolean =
        shell.exec(
            "( cd '${dir(entry.storage, entry.name)}' && sha256sum -c SHA256SUMS >/dev/null 2>&1 )"
        ).isSuccess

    /**
     * Добавляет только отсутствующие модули и сразу отключает их,
     * чтобы после перезагрузки они не включились все разом.
     */
    suspend fun restoreModules(entry: BackupEntry): RestoreReport {
        val source = "${dir(entry.storage, entry.name)}/modules.tar.gz"
        val script = """
            (
            set -e
            T='${paths.temp}/modules'
            D='${paths.adb}/modules'
            rm -rf "${'$'}T"
            mkdir -p "${'$'}T" "${'$'}D"
            tar -xzf '$source' -C "${'$'}T"
            for m in "${'$'}T"/modules/*; do
              [ -d "${'$'}m" ] || continue
              n="${'$'}{m##*/}"
              [ -e "${'$'}D/${'$'}n" ] && continue
              cp -a "${'$'}m" "${'$'}D/${'$'}n"
              touch "${'$'}D/${'$'}n/disable"
              if [ -d "${'$'}D/${'$'}n/system" ]; then chcon -R u:object_r:system_file:s0 "${'$'}D/${'$'}n/system" || true; fi
              echo "${'$'}n"
            done
            rm -rf "${'$'}T"
            )
        """.trimIndent()
        val result = shell.exec(script)
        return RestoreReport(result.out, if (result.isSuccess) emptyList() else listOf("modules"))
    }

    /** Файлы распаковываются в отдельную папку и ничего не перезаписывают. */
    suspend fun restoreFiles(entry: BackupEntry): RestoreReport {
        val source = "${dir(entry.storage, entry.name)}/files.tar"
        val target = "${paths.media}/RootEase/restored/${entry.name}"
        val result = shell.exec("mkdir -p '$target' && tar -xf '$source' -C '$target'")
        return if (result.isSuccess) RestoreReport(listOf("RootEase/restored/${entry.name}"), emptyList())
        else RestoreReport(emptyList(), listOf("files"))
    }

    /** Ставит только те приложения, которых нет на телефоне. Данные приложений не восстанавливаются. */
    suspend fun restoreApps(entry: BackupEntry): RestoreReport {
        val source = "${dir(entry.storage, entry.name)}/apps"
        val script = """
            (
            T='${paths.temp}/app'
            for a in '$source'/*; do
              [ -d "${'$'}a" ] || continue
              p="${'$'}{a##*/}"
              ${paths.pm} path "${'$'}p" >/dev/null 2>&1 && continue
              rm -rf "${'$'}T"
              mkdir -p "${'$'}T"
              cp "${'$'}a"/*.apk "${'$'}T"/
              S=${'$'}(${paths.pm} install-create | sed 's/.*\[//;s/\].*//')
              ok=1
              for f in "${'$'}T"/*.apk; do ${paths.pm} install-write "${'$'}S" "${'$'}{f##*/}" "${'$'}f" >/dev/null || ok=0; done
              if [ ${'$'}ok = 1 ] && ${paths.pm} install-commit "${'$'}S" >/dev/null; then
                echo "OK ${'$'}p"
              else
                ${paths.pm} install-abandon "${'$'}S" >/dev/null 2>&1
                echo "FAIL ${'$'}p"
              fi
            done
            rm -rf "${'$'}T"
            true
            )
        """.trimIndent()
        val lines = shell.exec(script).out
        return RestoreReport(
            lines.filter { it.startsWith("OK ") }.map { it.removePrefix("OK ") },
            lines.filter { it.startsWith("FAIL ") }.map { it.removePrefix("FAIL ") }
        )
    }

    private fun flag(value: Boolean) = if (value) 1 else 0
}
