package io.rootease

import io.rootease.core.model.LocalizedText
import io.rootease.core.plugins.PluginCatalogItem
import io.rootease.core.plugins.PluginCompatibilityChecker
import io.rootease.core.plugins.PluginMetadataRule
import io.rootease.core.plugins.PluginSource
import io.rootease.core.root.DeviceSummary
import io.rootease.core.root.DiagnosticsSnapshot
import io.rootease.core.root.InstalledModule
import io.rootease.core.root.RootInfo
import io.rootease.core.root.RootManagerType
import io.rootease.core.root.ZygiskImplementation
import io.rootease.core.root.ZygiskInfo
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PluginCompatibilityCheckerTest {

    private val checker = PluginCompatibilityChecker()

    private fun samplePlugin(id: String, name: String) = PluginCatalogItem(
        key = "asset:$id.zip",
        moduleId = id,
        name = name,
        author = "Author",
        category = "zygisk",
        descriptionRu = "Описание",
        descriptionEn = "Description",
        installTipRu = "",
        installTipEn = "",
        source = PluginSource.BundledAsset("$id.zip", 1024L, id)
    )

    private fun sampleSnapshot(
        manager: RootManagerType = RootManagerType.KERNELSU_NEXT,
        rootGranted: Boolean = true,
        sdkInt: Int = 34,
        abis: List<String> = listOf("arm64-v8a"),
        zygiskImpl: ZygiskImplementation = ZygiskImplementation.ZYGISK_NEXT,
        zygiskActive: Boolean = true,
        modules: List<InstalledModule> = emptyList()
    ) = DiagnosticsSnapshot(
        rootInfo = RootInfo(manager = manager, versionName = "1.0", isRootGranted = rootGranted),
        zygiskInfo = ZygiskInfo(implementation = zygiskImpl, isActive = zygiskActive),
        device = DeviceSummary(
            manufacturer = "Xiaomi",
            model = "Test",
            androidRelease = "14",
            sdkInt = sdkInt,
            abiPrimary = abis.first(),
            supportedAbis = abis,
            isSamsung = false,
            verifiedBootState = "orange",
            flashLocked = "0",
            isAdbEnabled = false,
            isDevOptionsEnabled = false
        ),
        installedModules = modules,
        visibleRootTraces = emptyList()
    )

    @Test
    fun blocksReZygiskWhenZygiskNextInstalled() {
        val snapshot = sampleSnapshot(
            modules = listOf(
                InstalledModule("zygisksu", "Zygisk Next", "1.2", "1", "Dr-TSNG", "", true, false)
            )
        )
        val res = checker.check(
            item = samplePlugin("rezygisk", "ReZygisk"),
            snapshot = snapshot,
            meta = PluginMetadataRule(),
            isRussian = true
        )
        assertTrue(res.isBlocked)
        assertTrue(res.reasons.any { it.contains("Zygisk Next") })
    }

    @Test
    fun blocksZygiskNextWhenReZygiskInstalled() {
        val snapshot = sampleSnapshot(
            modules = listOf(
                InstalledModule("rezygisk", "ReZygisk", "1.0", "1", "PerformanC", "", true, false)
            )
        )
        val res = checker.check(
            item = samplePlugin("zygisksu", "Zygisk Next"),
            snapshot = snapshot,
            meta = PluginMetadataRule(providesZygisk = true),
            isRussian = true
        )
        assertTrue(res.isBlocked)
        assertTrue(res.reasons.any { it.contains("ReZygisk") })
    }

    @Test
    fun warnsWhenMagiskBuiltinZygiskEnabledAndInstallingZygiskNext() {
        val snapshot = sampleSnapshot(
            manager = RootManagerType.MAGISK,
            zygiskImpl = ZygiskImplementation.MAGISK_BUILTIN,
            zygiskActive = true
        )
        val res = checker.check(
            item = samplePlugin("zygisksu", "Zygisk Next"),
            snapshot = snapshot,
            meta = PluginMetadataRule(providesZygisk = true),
            isRussian = true
        )
        assertFalse(res.isBlocked)
        assertTrue(res.hasWarnings)
        assertTrue(res.warnings.any { it.contains("встроенный Zygisk") })
    }

    @Test
    fun blocksWhenRootNotGranted() {
        val snapshot = sampleSnapshot(rootGranted = false)
        val res = checker.check(
            item = samplePlugin("play_integrity_fix", "Play Integrity Fix"),
            snapshot = snapshot,
            meta = PluginMetadataRule(),
            isRussian = true
        )
        assertTrue(res.isBlocked)
    }

    @Test
    fun blocksIncompatibleAbi() {
        val snapshot = sampleSnapshot(abis = listOf("x86"))
        val res = checker.check(
            item = samplePlugin("tricky_store", "TrickyStore"),
            snapshot = snapshot,
            meta = PluginMetadataRule(supportedAbis = listOf("arm64-v8a")),
            isRussian = true
        )
        assertTrue(res.isBlocked)
    }
}
