package io.rootease

import io.rootease.core.diagnostics.FixAction
import io.rootease.core.diagnostics.buildFixPlan
import io.rootease.core.model.CheckStatus
import io.rootease.core.model.ReadinessCheckItem
import io.rootease.core.root.DeviceSummary
import io.rootease.core.root.DiagnosticsSnapshot
import io.rootease.core.root.RootInfo
import io.rootease.core.root.RootManagerType
import io.rootease.core.root.ZygiskInfo
import org.junit.Assert.assertEquals
import org.junit.Test

class FixPlanTest {

    private val data = DiagnosticsSnapshot(
        rootInfo = RootInfo(manager = RootManagerType.KERNELSU_NEXT, isRootGranted = true),
        zygiskInfo = ZygiskInfo(),
        device = DeviceSummary(
            "a", "b", "12", 31, "arm64-v8a", emptyList(), true, "", "", true, true
        ),
        installedModules = emptyList(),
        visibleRootTraces = emptyList()
    )

    private fun item(id: String, status: CheckStatus) = ReadinessCheckItem(id, id, "", status)

    @Test
    fun skipsPassAndInfoAndPicksActions() {
        val plan = buildFixPlan(
            listOf(
                item("root", CheckStatus.PASS),
                item("zygisk", CheckStatus.WARNING),
                item("adb", CheckStatus.WARNING),
                item("traces", CheckStatus.WARNING),
                item("verified_boot", CheckStatus.INFO)
            ),
            data,
            isRussian = true
        )
        assertEquals(listOf("zygisk", "adb", "traces"), plan.map { it.id })
        assertEquals(
            listOf(FixAction.NONE, FixAction.DISABLE_ADB, FixAction.OPEN_ROOT_MANAGER),
            plan.map { it.action }
        )
    }
}
