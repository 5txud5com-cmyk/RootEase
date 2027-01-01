package io.rootease.core.plugins

import io.rootease.core.root.DiagnosticsSnapshot
import io.rootease.core.root.InstalledModule
import io.rootease.core.root.RootManagerType
import io.rootease.core.root.ZygiskImplementation

/**
 * Выполняет строгую проверку совместимости модуля с текущим устройством,
 * версией Android, архитектурой CPU, Root-менеджером и уже установленными модулями.
 */
class PluginCompatibilityChecker {

    fun check(
        item: PluginCatalogItem,
        snapshot: DiagnosticsSnapshot?,
        meta: PluginMetadataRule?,
        isRussian: Boolean
    ): CompatibilityResult {
        val reasons = mutableListOf<String>()
        val warnings = mutableListOf<String>()

        if (snapshot == null) {
            reasons += if (isRussian) {
                "Диагностика Root ещё не завершена. Подождите или обновите статус."
            } else {
                "Root diagnostics have not completed yet. Please refresh."
            }
            return CompatibilityResult(isBlocked = true, reasons = reasons, warnings = warnings)
        }

        // 1. Проверка наличия Root-доступа
        if (!snapshot.rootInfo.isRootGranted) {
            reasons += if (isRussian) {
                "Отсутствует Root-доступ. Выдайте Root-права приложению RootEase в менеджере Root."
            } else {
                "Root access is not granted. Grant Root permissions to RootEase in your Root manager."
            }
        }

        // 2. Проверка типа Root-менеджера (Magisk / KernelSU / KernelSU-Next / APatch)
        val currentRoot = snapshot.rootInfo.manager
        if (currentRoot == RootManagerType.UNKNOWN) {
            reasons += if (isRussian) {
                "Не удалось определить поддерживаемый Root-менеджер (Magisk, KernelSU, KernelSU-Next, APatch)."
            } else {
                "Unsupported or undetected Root manager (expected Magisk, KernelSU, KernelSU-Next, or APatch)."
            }
        } else if (meta != null && currentRoot.name !in meta.supportedRoots) {
            reasons += if (isRussian) {
                "Несовместимо с ${currentRoot.displayName}. Поддерживаются: ${meta.supportedRoots.joinToString(", ")}."
            } else {
                "Incompatible with ${currentRoot.displayName}. Supported: ${meta.supportedRoots.joinToString(", ")}."
            }
        }

        // 3. Проверка версии Android (Build.VERSION.SDK_INT)
        val minSdk = meta?.minAndroidSdk ?: 29
        if (snapshot.device.sdkInt < minSdk) {
            reasons += if (isRussian) {
                "Требуется Android API $minSdk+, на устройстве API ${snapshot.device.sdkInt} (Android ${snapshot.device.androidRelease})."
            } else {
                "Requires Android API $minSdk+, device is API ${snapshot.device.sdkInt} (Android ${snapshot.device.androidRelease})."
            }
        }

        // 4. Проверка архитектуры процессора (Build.SUPPORTED_ABIS)
        val allowedAbis = meta?.supportedAbis ?: listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86")
        val deviceAbis = snapshot.device.supportedAbis
        if (deviceAbis.isNotEmpty() && deviceAbis.none { it in allowedAbis }) {
            reasons += if (isRussian) {
                "Неподдерживаемая архитектура CPU (${deviceAbis.joinToString(", ")}). Модуль поддерживает: ${allowedAbis.joinToString(", ")}."
            } else {
                "Unsupported CPU ABI (${deviceAbis.joinToString(", ")}). Module supports: ${allowedAbis.joinToString(", ")}."
            }
        }

        // 5. Проверка конфликтов с уже установленными модулями в /data/adb/modules/
        val activeModules = snapshot.installedModules.filter { !it.isPendingRemove }
        val normalizedTargetId = normalizeId(item.moduleId.ifBlank { item.key })
        val normalizedTargetName = item.name.lowercase()

        // 5a. Явная проверка Zygisk Next <-> ReZygisk (в обе стороны, даже без plugins.json)
        val isTargetZygiskNext = normalizedTargetId == "zygisksu" ||
            normalizedTargetId == "zygisknext" ||
            normalizedTargetName.contains("zygisk next")
        val isTargetReZygisk = normalizedTargetId == "rezygisk" ||
            normalizedTargetName.contains("rezygisk")

        val installedZygiskNext = findInstalled(activeModules, setOf("zygisksu", "zygisk_next", "zygisknext"))
        val installedReZygisk = findInstalled(activeModules, setOf("rezygisk"))

        if (isTargetZygiskNext && installedZygiskNext != null) {
            warnings += if (isRussian) {
                "Zygisk Next (${installedZygiskNext.version.ifBlank { "установлен" }}) уже установлен в /data/adb/modules/ — будет выполнено обновление/переустановка."
            } else {
                "Zygisk Next is already installed — proceeding will update/reinstall it."
            }
        }
        if (isTargetReZygisk && installedReZygisk != null) {
            warnings += if (isRussian) {
                "ReZygisk (${installedReZygisk.version.ifBlank { "установлен" }}) уже установлен в /data/adb/modules/ — будет выполнено обновление/переустановка."
            } else {
                "ReZygisk is already installed — proceeding will update/reinstall it."
            }
        }

        if (isTargetReZygisk && installedZygiskNext != null) {
            reasons += if (isRussian) {
                "Конфликт: уже установлен Zygisk Next (/data/adb/modules/${installedZygiskNext.id}). Удалите его и перезагрузитесь перед установкой ReZygisk."
            } else {
                "Conflict: Zygisk Next (/data/adb/modules/${installedZygiskNext.id}) is already installed. Remove it and reboot before installing ReZygisk."
            }
        }

        if (isTargetZygiskNext && installedReZygisk != null) {
            reasons += if (isRussian) {
                "Конфликт: уже установлен ReZygisk (/data/adb/modules/${installedReZygisk.id}). Удалите его и перезагрузитесь перед установкой Zygisk Next."
            } else {
                "Conflict: ReZygisk (/data/adb/modules/${installedReZygisk.id}) is already installed. Remove it and reboot before installing Zygisk Next."
            }
        }

        // 5b. Предупреждение при включённом встроенном Zygisk в Magisk
        val isProvidesZygisk = meta?.providesZygisk == true || isTargetZygiskNext || isTargetReZygisk
        if (
            snapshot.rootInfo.manager == RootManagerType.MAGISK &&
            snapshot.zygiskInfo.isActive &&
            snapshot.zygiskInfo.implementation == ZygiskImplementation.MAGISK_BUILTIN &&
            isProvidesZygisk
        ) {
            warnings += if (isRussian) {
                "В Magisk включён встроенный Zygisk! Перед использованием ${item.name} обязательно отключите встроенный Zygisk в настройках Magisk, иначе возможен конфликт."
            } else {
                "Magisk built-in Zygisk is currently enabled! Disable built-in Zygisk in Magisk settings before using ${item.name} to avoid conflicts."
            }
        }

        // 5c. Конфликты из матрицы incompatibleWith в plugins.json
        if (meta != null) {
            val targetIncompat = meta.incompatibleWith.map { normalizeId(it) }.toSet()
            for (mod in activeModules) {
                val installedNorm = normalizeId(mod.id)
                if (isTargetZygiskNext && installedNorm == normalizedTargetId) continue
                if (isTargetReZygisk && installedNorm == normalizedTargetId) continue
                if (installedNorm in targetIncompat) {
                    warnings += if (isRussian) {
                        "Возможная несовместимость с модулем «${mod.name}» (/data/adb/modules/${mod.id}). Продолжайте только если понимаете риск."
                    } else {
                        "Potential incompatibility with module \"${mod.name}\" (/data/adb/modules/${mod.id}). Proceed only if you understand the risk."
                    }
                }
            }
        }

        // 5d. Shamiko работает только при выключенном Enforce DenyList
        if (
            normalizedTargetId.contains("shamiko") &&
            currentRoot == RootManagerType.MAGISK &&
            snapshot.zygiskInfo.isMagiskEnforceDenylistOn
        ) {
            warnings += if (isRussian) {
                "Включён Enforce DenyList. Выключите его, иначе Shamiko не будет работать."
            } else {
                "Enforce DenyList is on. Turn it off, otherwise Shamiko will not work."
            }
        }

        // 6. Предупреждение, если модулю требуется активный Zygisk, а он выключен
        if (meta?.requiresZygisk == true && !snapshot.zygiskInfo.isActive) {
            warnings += if (isRussian) {
                "Внимание: для работы модуля требуется активный Zygisk (встроенный Magisk, Zygisk Next или ReZygisk), сейчас он не обнаружен."
            } else {
                "Warning: this module requires active Zygisk (Magisk built-in, Zygisk Next, or ReZygisk), which is currently inactive."
            }
        }

        // 7. Если нет локального .zip и нет прямой ссылки загрузки
        if (item.source is PluginSource.InfoOnly) {
            reasons += if (isRussian) {
                "Архив .zip не встроен в assets/plugins/ и не указана прямая ссылка загрузки."
            } else {
                "No bundled .zip found in assets/plugins/ and no direct download URL configured."
            }
        }

        return CompatibilityResult(
            isBlocked = reasons.isNotEmpty(),
            reasons = reasons.distinct(),
            warnings = warnings.distinct()
        )
    }

    private fun findInstalled(modules: List<InstalledModule>, aliases: Set<String>): InstalledModule? {
        return modules.firstOrNull { normalizeId(it.id) in aliases || normalizeId(it.name) in aliases }
    }

    private fun normalizeId(raw: String): String =
        raw.lowercase().replace("-", "").replace("_", "").replace(" ", "")
}

/**
 * Набор правил совместимости для модуля (из plugins.json или выведенных из module.prop).
 */
data class PluginMetadataRule(
    val supportedRoots: List<String> = listOf("MAGISK", "KERNELSU", "KERNELSU_NEXT", "APATCH"),
    val requiresZygisk: Boolean = false,
    val providesZygisk: Boolean = false,
    val incompatibleWith: List<String> = emptyList(),
    val supportedAbis: List<String> = listOf("arm64-v8a", "armeabi-v7a", "x86_64", "x86"),
    val minAndroidSdk: Int = 29
)
