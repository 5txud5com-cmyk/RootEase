package io.rootease.core.root

/** Итог переключения Enforce DenyList. */
sealed interface DenylistToggleResult {
    data object Success : DenylistToggleResult
    data object NoRoot : DenylistToggleResult
    data object NotMagisk : DenylistToggleResult
    data object UnsupportedVersion : DenylistToggleResult
    data class CommandFailed(val reason: String) : DenylistToggleResult

    /** Команда выполнилась, но повторная проверка не подтвердила новое состояние. */
    data object NotConfirmed : DenylistToggleResult
}

/** Команды `magisk --denylist` появились в Magisk 24.0. */
private const val MIN_DENYLIST_VERSION_CODE = 24000

suspend fun toggleEnforceDenylist(
    enabled: Boolean,
    refresh: suspend () -> DiagnosticsSnapshot?,
    strategyFor: (RootManagerType) -> RootStrategy
): DenylistToggleResult {
    val before = refresh() ?: return DenylistToggleResult.NoRoot
    val root = before.rootInfo
    if (root.manager != RootManagerType.MAGISK) return DenylistToggleResult.NotMagisk
    // versionCode == 0 означает «версию определить не удалось»: тогда решает сама команда
    if (root.versionCode in 1 until MIN_DENYLIST_VERSION_CODE) {
        return DenylistToggleResult.UnsupportedVersion
    }

    val result = strategyFor(root.manager).setMagiskEnforceDenylist(enabled)
    // Обновляем снимок в любом случае, чтобы экран показывал фактическое состояние
    val after = refresh()

    if (!result.isSuccess) {
        val reason = (result.err + result.out).firstOrNull { it.isNotBlank() }
        return DenylistToggleResult.CommandFailed(reason ?: "exit code ${result.code}")
    }

    val zygisk = after?.zygiskInfo
    return if (zygisk != null && zygisk.isDenylistStateKnown && zygisk.isMagiskEnforceDenylistOn == enabled) {
        DenylistToggleResult.Success
    } else {
        DenylistToggleResult.NotConfirmed
    }
}
