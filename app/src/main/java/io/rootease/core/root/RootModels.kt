package io.rootease.core.root

enum class RootManagerType(val displayName: String) {
    MAGISK("Magisk"),
    KERNELSU("KernelSU"),
    KERNELSU_NEXT("KernelSU-Next"),
    APATCH("APatch"),
    UNKNOWN("Unknown / None")
}

enum class ZygiskImplementation(val displayName: String) {
    MAGISK_BUILTIN("Magisk Built-in Zygisk"),
    ZYGISK_NEXT("Zygisk Next"),
    REZYGISK("ReZygisk"),
    NONE("Disabled / Not Installed")
}

data class RootInfo(
    val manager: RootManagerType = RootManagerType.UNKNOWN,
    val versionName: String = "",
    val versionCode: Int = 0,
    val isRootGranted: Boolean = false,
    val hasConflictingRootTraces: Boolean = false,
    val conflictingNotes: List<String> = emptyList()
)

data class ZygiskInfo(
    val implementation: ZygiskImplementation = ZygiskImplementation.NONE,
    val isActive: Boolean = false,
    val hasShamikoInstalled: Boolean = false,
    val isMagiskEnforceDenylistOn: Boolean = false,
    /** false, если состояние DenyList прочитать не удалось или это не Magisk. */
    val isDenylistStateKnown: Boolean = false
)

data class InstalledModule(
    val id: String,
    val name: String,
    val version: String,
    val versionCode: String,
    val author: String,
    val description: String,
    val isEnabled: Boolean,
    val isPendingRemove: Boolean
)

data class RootTrace(
    val packageName: String,
    val label: String,
    val isSelf: Boolean = false
)

data class DeviceSummary(
    val manufacturer: String,
    val model: String,
    val androidRelease: String,
    val sdkInt: Int,
    val abiPrimary: String,
    val supportedAbis: List<String>,
    val isSamsung: Boolean,
    val verifiedBootState: String,
    val flashLocked: String,
    val isAdbEnabled: Boolean,
    val isDevOptionsEnabled: Boolean
)

data class DiagnosticsSnapshot(
    val rootInfo: RootInfo,
    val zygiskInfo: ZygiskInfo,
    val device: DeviceSummary,
    val installedModules: List<InstalledModule>,
    val visibleRootTraces: List<RootTrace>
)

data class ShellResult(
    val code: Int,
    val out: List<String>,
    val err: List<String>
) {
    val isSuccess: Boolean get() = code == 0
    val outputText: String get() = out.joinToString("\n").trim()
}
