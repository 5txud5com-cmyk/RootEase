package io.rootease.core.root

/**
 * Единый контракт адаптивного управления скрытием Root, модулями и перезагрузкой
 * для всех поддерживаемых Root-менеджеров (Magisk, KernelSU, KernelSU-Next, APatch).
 */
interface RootStrategy {
    val managerType: RootManagerType

    /** Адаптивно скрывает Root для списка пакетов (DenyList для Magisk, проверка App Profile / umount для KSU/APatch). */
    suspend fun hideApps(packages: List<String>, zygiskInfo: ZygiskInfo): ShellResult

    /** Проверяет, скрыт ли пакет от Root-доступа / размонтированы ли модули. */
    suspend fun isAppHidden(packageName: String): Boolean

    /** Сброс кэша и данных «засветившегося» приложения (pm clear). */
    suspend fun clearAppData(packageName: String): ShellResult

    /** Отключает отладку по USB (adb_enabled=0) без Root (через su при необходимости). */
    suspend fun disableUsbDebugging(): ShellResult

    /** Аварийная защита от бутлупа: создаёт флаг disable для всех установленных модулей. */
    suspend fun disableAllModules(): ShellResult

    /** Выполняет расширенную перезагрузку. */
    suspend fun reboot(target: RebootTarget): ShellResult

    /** Включает или выключает Enforce DenyList (только Magisk). */
    suspend fun setMagiskEnforceDenylist(enabled: Boolean): ShellResult =
        ShellResult(-1, emptyList(), listOf("Enforce DenyList is supported only by Magisk"))
}

enum class RebootTarget(val shellCommand: String) {
    SYSTEM("svc power reboot || reboot"),
    RECOVERY("reboot recovery"),
    BOOTLOADER("reboot bootloader"),
    FASTBOOTD("reboot fastboot"),
    DOWNLOAD_SAMSUNG("reboot download"),
    SAFE_MODE("setprop persist.sys.safemode 1 && reboot"),
    POWER_OFF("reboot -p")
}

class MagiskRootStrategy(
    private val shell: RootShellExecutor
) : RootStrategy {
    override val managerType = RootManagerType.MAGISK

    override suspend fun hideApps(packages: List<String>, zygiskInfo: ZygiskInfo): ShellResult {
        if (packages.isEmpty()) {
            return ShellResult(0, listOf("No packages specified"), emptyList())
        }
        val cmds = mutableListOf<String>()
        if (zygiskInfo.hasShamikoInstalled) {
            // ВАЖНО: при активном Shamiko Enforce DenyList должен быть ВЫКЛЮЧЕН!
            cmds += "magisk --denylist disable"
        } else {
            cmds += "magisk --denylist enable"
        }
        packages.distinct().forEach { pkg ->
            cmds += "magisk --denylist add ${shellQuote(pkg)}"
        }
        return shell.exec(*cmds.toTypedArray())
    }

    override suspend fun isAppHidden(packageName: String): Boolean {
        val res = shell.exec("magisk --denylist ls")
        return res.isSuccess && res.out.any { it.contains(packageName) }
    }

    override suspend fun clearAppData(packageName: String): ShellResult =
        shell.exec("pm clear ${shellQuote(packageName)}")

    override suspend fun disableUsbDebugging(): ShellResult =
        shell.exec("settings put global adb_enabled 0")

    override suspend fun disableAllModules(): ShellResult =
        shell.exec(DISABLE_ALL_MODULES_COMMAND)

    override suspend fun reboot(target: RebootTarget): ShellResult =
        shell.exec(target.shellCommand)

    override suspend fun setMagiskEnforceDenylist(enabled: Boolean): ShellResult =
        shell.exec(if (enabled) "magisk --denylist enable" else "magisk --denylist disable")
}

class KernelSuRootStrategy(
    private val shell: RootShellExecutor,
    override val managerType: RootManagerType
) : RootStrategy {

    override suspend fun hideApps(packages: List<String>, zygiskInfo: ZygiskInfo): ShellResult {
        // В KernelSU / KernelSU-Next модули размонтируются для всех приложений без SuperUser-профиля (umount).
        // Проверяем, чтобы указанным банкам НЕ был выдан root-профиль через ksud.
        val outputs = mutableListOf<String>()
        var lastCode = 0
        for (pkg in packages.distinct()) {
            val check = shell.exec(
                "ksud profile get-sepolicy ${shellQuote(pkg)} >/dev/null 2>&1; " +
                    "uid=\$(pm list packages -U ${shellQuote(pkg)} | sed -n 's/.*uid://p'); " +
                    "echo \"pkg=$pkg uid=\$uid\""
            )
            if (!check.isSuccess) lastCode = check.code
            outputs += check.outputText
        }
        return ShellResult(
            code = lastCode,
            out = outputs + "Verify in KernelSU Manager -> SuperUser that these apps are NOT granted Root (Default umount active).",
            err = emptyList()
        )
    }

    override suspend fun isAppHidden(packageName: String): Boolean {
        // Для KSU / KSUN приложение считается изолированным, если оно не имеет root-профиля
        val res = shell.exec("ls /data/adb/ksu/profile 2>/dev/null || true")
        return res.out.none { it.trim() == packageName }
    }

    override suspend fun clearAppData(packageName: String): ShellResult =
        shell.exec("pm clear ${shellQuote(packageName)}")

    override suspend fun disableUsbDebugging(): ShellResult =
        shell.exec("settings put global adb_enabled 0")

    override suspend fun disableAllModules(): ShellResult =
        shell.exec("if command -v ksud >/dev/null 2>&1; then $DISABLE_ALL_MODULES_COMMAND; else false; fi")

    override suspend fun reboot(target: RebootTarget): ShellResult =
        shell.exec(target.shellCommand)
}

class APatchRootStrategy(
    private val shell: RootShellExecutor
) : RootStrategy {
    override val managerType = RootManagerType.APATCH

    override suspend fun hideApps(packages: List<String>, zygiskInfo: ZygiskInfo): ShellResult {
        // В APatch модули скрываются через App Profile -> Exclude Modifications (umount) и отсутствие root-прав.
        return ShellResult(
            code = 0,
            out = listOf(
                "APatch: ensure target apps have Root OFF and 'Exclude Modifications (umount)' enabled in APatch AppList.",
                "Packages: ${packages.joinToString(", ")}"
            ),
            err = emptyList()
        )
    }

    override suspend fun isAppHidden(packageName: String): Boolean {
        val res = shell.exec("ls /data/adb/ap/package_config 2>/dev/null || true")
        return !res.outputText.contains(packageName)
    }

    override suspend fun clearAppData(packageName: String): ShellResult =
        shell.exec("pm clear ${shellQuote(packageName)}")

    override suspend fun disableUsbDebugging(): ShellResult =
        shell.exec("settings put global adb_enabled 0")

    override suspend fun disableAllModules(): ShellResult =
        shell.exec(DISABLE_ALL_MODULES_COMMAND)

    override suspend fun reboot(target: RebootTarget): ShellResult =
        shell.exec(target.shellCommand)
}

class FallbackRootStrategy(
    private val shell: RootShellExecutor
) : RootStrategy {
    override val managerType = RootManagerType.UNKNOWN

    override suspend fun hideApps(packages: List<String>, zygiskInfo: ZygiskInfo): ShellResult =
        ShellResult(-1, emptyList(), listOf("Root manager not detected"))

    override suspend fun isAppHidden(packageName: String): Boolean = false

    override suspend fun clearAppData(packageName: String): ShellResult =
        ShellResult(-1, emptyList(), listOf("Root manager not detected. Operation blocked."))

    override suspend fun disableUsbDebugging(): ShellResult =
        ShellResult(-1, emptyList(), listOf("Root manager not detected. Operation blocked."))

    override suspend fun disableAllModules(): ShellResult =
        ShellResult(-1, emptyList(), listOf("Root manager not detected. Operation blocked."))

    override suspend fun reboot(target: RebootTarget): ShellResult =
        ShellResult(-1, emptyList(), listOf("Root manager not detected. Operation blocked."))
}

fun RootStrategy(shell: RootShellExecutor, manager: RootManagerType): RootStrategy = when (manager) {
    RootManagerType.MAGISK -> MagiskRootStrategy(shell)
    RootManagerType.KERNELSU,
    RootManagerType.KERNELSU_NEXT -> KernelSuRootStrategy(shell, manager)
    RootManagerType.APATCH -> APatchRootStrategy(shell)
    RootManagerType.UNKNOWN -> FallbackRootStrategy(shell)
}

/**
 * Без `exit`: команда идёт в общий root-shell, и `exit` закрыл бы его.
 * Пустая папка модулей ошибкой не считается.
 */
internal const val DISABLE_ALL_MODULES_COMMAND =
    "( rc=0; for d in /data/adb/modules/*; do if [ -d \"\$d\" ]; then touch \"\$d/disable\" || rc=1; fi; done; " +
        "[ \$rc -eq 0 ] )"

private fun shellQuote(value: String): String = "'${value.replace("'", "'\\''")}'"
