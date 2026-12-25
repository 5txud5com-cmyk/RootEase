package io.rootease.core.root

import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Выполняет полную диагностику Root-среды, статуса Zygisk, следов менеджеров и параметров устройства.
 */
class RootDetector(
    private val context: Context,
    private val shell: RootShellExecutor
) {
    suspend fun runFullDiagnostics(): DiagnosticsSnapshot = withContext(Dispatchers.IO) {
        val isRootGranted = shell.isRootAvailable()
        val rootInfo = detectRootManager(isRootGranted)
        val installedModules = if (isRootGranted) scanInstalledModules() else emptyList()
        val zygiskInfo = detectZygisk(rootInfo.manager, installedModules)
        val visibleTraces = detectVisibleRootTraces()
        val device = detectDeviceSummary(isRootGranted)

        DiagnosticsSnapshot(
            rootInfo = rootInfo,
            zygiskInfo = zygiskInfo,
            device = device,
            installedModules = installedModules,
            visibleRootTraces = visibleTraces
        )
    }

    private suspend fun detectRootManager(isRootGranted: Boolean): RootInfo {
        if (!isRootGranted) {
            return RootInfo(
                manager = RootManagerType.UNKNOWN,
                isRootGranted = false
            )
        }

        // 1. Проверка APatch (apd)
        val apatchVer = shell.exec("command -v apd >/dev/null 2>&1 && apd -v 2>/dev/null || true")
        if (apatchVer.outputText.isNotBlank()) {
            val code = shell.exec("apd -V 2>/dev/null || echo 0").outputText.toIntOrNull() ?: 0
            return RootInfo(
                manager = RootManagerType.APATCH,
                versionName = apatchVer.outputText.lines().firstOrNull().orEmpty(),
                versionCode = code,
                isRootGranted = true
            )
        }

        // 2. Проверка Magisk
        val magiskVer = shell.exec("command -v magisk >/dev/null 2>&1 && magisk -v 2>/dev/null || true")
        if (magiskVer.outputText.isNotBlank()) {
            val code = shell.exec("magisk -V 2>/dev/null || echo 0").outputText.toIntOrNull() ?: 0
            val hasKsuRemnant = shell.exec("[ -d /data/adb/ksu ] && echo yes || echo no").outputText == "yes"
            return RootInfo(
                manager = RootManagerType.MAGISK,
                versionName = magiskVer.outputText.lines().firstOrNull().orEmpty(),
                versionCode = code,
                isRootGranted = true,
                hasConflictingRootTraces = hasKsuRemnant,
                conflictingNotes = if (hasKsuRemnant) listOf("Found /data/adb/ksu directory alongside Magisk") else emptyList()
            )
        }

        // 3. Проверка KernelSU и KernelSU-Next (ksud)
        val ksuVer = shell.exec("command -v ksud >/dev/null 2>&1 && ksud -v 2>/dev/null || true")
        if (ksuVer.outputText.isNotBlank()) {
            val code = shell.exec("ksud -V 2>/dev/null || echo 0").outputText.toIntOrNull() ?: 0
            val versionText = ksuVer.outputText.lines().firstOrNull().orEmpty()
            val isNext = versionText.contains("next", ignoreCase = true) ||
                isPackageInstalled("com.rifsxd.ksunext")
            return RootInfo(
                manager = if (isNext) RootManagerType.KERNELSU_NEXT else RootManagerType.KERNELSU,
                versionName = versionText,
                versionCode = code,
                isRootGranted = true
            )
        }

        // Fallback: проверяем только по наличию директорий /data/adb/*
        val dirs = shell.exec(
            "for d in magisk ksu ap; do [ -d /data/adb/\$d ] && echo \$d; done"
        ).out.map { it.trim() }

        val manager = when {
            "ap" in dirs -> RootManagerType.APATCH
            "ksu" in dirs -> if (isPackageInstalled("com.rifsxd.ksunext")) {
                RootManagerType.KERNELSU_NEXT
            } else {
                RootManagerType.KERNELSU
            }
            "magisk" in dirs -> RootManagerType.MAGISK
            else -> RootManagerType.UNKNOWN
        }

        return RootInfo(manager = manager, isRootGranted = true)
    }

    private suspend fun scanInstalledModules(): List<InstalledModule> {
        val script = """
            for d in /data/adb/modules/*; do
              [ -d "${'$'}d" ] || continue
              [ -f "${'$'}d/module.prop" ] || continue
              echo "===MODULE_START==="
              basename "${'$'}d"
              [ -f "${'$'}d/disable" ] && echo "DISABLED=1" || echo "DISABLED=0"
              [ -f "${'$'}d/remove" ] && echo "REMOVE=1" || echo "REMOVE=0"
              cat "${'$'}d/module.prop"
              echo "===MODULE_END==="
            done
        """.trimIndent()

        val output = shell.exec(script).out
        val result = mutableListOf<InstalledModule>()
        val block = mutableListOf<String>()
        var collecting = false

        for (line in output) {
            when (line.trim()) {
                "===MODULE_START===" -> {
                    block.clear()
                    collecting = true
                }
                "===MODULE_END===" -> {
                    collecting = false
                    parseModuleBlock(block)?.let { result += it }
                }
                else -> if (collecting) block += line
            }
        }
        return result
    }

    private fun parseModuleBlock(lines: List<String>): InstalledModule? {
        if (lines.isEmpty()) return null
        val dirId = lines.first().trim()
        val props = mutableMapOf<String, String>()
        var disabled = false
        var remove = false

        for (line in lines.drop(1)) {
            when (line.trim()) {
                "DISABLED=1" -> disabled = true
                "DISABLED=0" -> disabled = false
                "REMOVE=1" -> remove = true
                "REMOVE=0" -> remove = false
                else -> {
                    val idx = line.indexOf('=')
                    if (idx > 0) {
                        props[line.substring(0, idx).trim()] = line.substring(idx + 1).trim()
                    }
                }
            }
        }

        val id = props["id"]?.takeIf { it.isNotBlank() } ?: dirId
        return InstalledModule(
            id = id,
            name = props["name"].orEmpty().ifBlank { id },
            version = props["version"].orEmpty(),
            versionCode = props["versionCode"].orEmpty(),
            author = props["author"].orEmpty(),
            description = props["description"].orEmpty(),
            isEnabled = !disabled && !remove,
            isPendingRemove = remove
        )
    }

    private suspend fun detectZygisk(
        manager: RootManagerType,
        modules: List<InstalledModule>
    ): ZygiskInfo {
        val shamikoActive = modules.any {
            (it.id.equals("zygisk_shamiko", true) || it.id.equals("shamiko", true)) && it.isEnabled
        }

        val zygiskNext = modules.any { it.id.equals("zygisksu", true) && it.isEnabled }
        if (zygiskNext) {
            return ZygiskInfo(
                implementation = ZygiskImplementation.ZYGISK_NEXT,
                isActive = true,
                hasShamikoInstalled = shamikoActive
            )
        }

        val reZygisk = modules.any { it.id.equals("rezygisk", true) && it.isEnabled }
        if (reZygisk) {
            return ZygiskInfo(
                implementation = ZygiskImplementation.REZYGISK,
                isActive = true,
                hasShamikoInstalled = shamikoActive
            )
        }

        if (manager == RootManagerType.MAGISK) {
            val zygiskSetting = shell.exec(
                "magisk --sqlite \"SELECT value FROM settings WHERE key='zygisk'\" 2>/dev/null || true"
            ).outputText
            val enforceSetting = shell.exec(
                "magisk --sqlite \"SELECT value FROM settings WHERE key='denylist'\" 2>/dev/null || true"
            ).outputText

            val builtinOn = zygiskSetting.contains("1")
            val enforceOn = enforceSetting.contains("1")
            if (builtinOn) {
                return ZygiskInfo(
                    implementation = ZygiskImplementation.MAGISK_BUILTIN,
                    isActive = true,
                    hasShamikoInstalled = shamikoActive,
                    isMagiskEnforceDenylistOn = enforceOn
                )
            }
        }

        return ZygiskInfo(
            implementation = ZygiskImplementation.NONE,
            isActive = false,
            hasShamikoInstalled = shamikoActive
        )
    }

    private fun detectVisibleRootTraces(): List<RootTrace> {
        val knownPackages = listOf(
            "com.topjohnwu.magisk" to "Magisk Manager",
            "io.github.huskydg.magisk" to "Magisk Delta / Kitsune",
            "io.github.vvb2060.magisk" to "Magisk Alpha",
            "me.weishu.kernelsu" to "KernelSU Manager",
            "com.rifsxd.ksunext" to "KernelSU-Next Manager",
            "me.bmax.apatch" to "APatch Manager",
            "org.lsposed.manager" to "LSPosed Manager",
            "io.github.lsposed.manager" to "LSPosed Manager"
        )

        val traces = mutableListOf<RootTrace>()
        val selfPkg = context.packageName

        if (isPackageInstalled(selfPkg)) {
            traces += RootTrace(
                packageName = selfPkg,
                label = "RootEase (this app)",
                isSelf = true
            )
        }

        for ((pkg, label) in knownPackages) {
            if (isPackageInstalled(pkg)) {
                traces += RootTrace(packageName = pkg, label = label, isSelf = false)
            }
        }
        return traces
    }

    private suspend fun detectDeviceSummary(isRootGranted: Boolean): DeviceSummary {
        val adbEnabled = readGlobalSetting("adb_enabled", isRootGranted) == "1"
        val devEnabled = readGlobalSetting("development_settings_enabled", isRootGranted) == "1"
        val verifiedBoot = readProp("ro.boot.verifiedbootstate", isRootGranted)
        val flashLocked = readProp("ro.boot.flash.locked", isRootGranted)

        val manufacturer = Build.MANUFACTURER.orEmpty().replaceFirstChar { it.uppercase() }
        val model = Build.MODEL.orEmpty()
        val isSamsung = Build.MANUFACTURER.equals("samsung", ignoreCase = true)
        val abis = Build.SUPPORTED_ABIS?.toList().orEmpty()

        return DeviceSummary(
            manufacturer = manufacturer,
            model = model,
            androidRelease = Build.VERSION.RELEASE,
            sdkInt = Build.VERSION.SDK_INT,
            abiPrimary = abis.firstOrNull() ?: "unknown",
            supportedAbis = abis,
            isSamsung = isSamsung,
            verifiedBootState = verifiedBoot,
            flashLocked = flashLocked,
            isAdbEnabled = adbEnabled,
            isDevOptionsEnabled = devEnabled
        )
    }

    private suspend fun readGlobalSetting(key: String, useRoot: Boolean): String {
        if (useRoot) {
            return shell.exec("settings get global $key 2>/dev/null || true").outputText
        }
        return runCatching {
            android.provider.Settings.Global.getString(context.contentResolver, key).orEmpty()
        }.getOrDefault("")
    }

    private suspend fun readProp(prop: String, useRoot: Boolean): String {
        if (!useRoot) return ""
        return shell.exec("getprop $prop 2>/dev/null || true").outputText
    }

    private fun isPackageInstalled(packageName: String): Boolean {
        return runCatching {
            context.packageManager.getPackageInfo(packageName, 0)
            true
        }.getOrElse {
            false
        }
    }
}
