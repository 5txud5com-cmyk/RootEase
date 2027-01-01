package io.rootease

import io.rootease.core.diagnostics.CheckChange
import io.rootease.core.diagnostics.compareChecks
import io.rootease.core.model.CheckStatus
import io.rootease.core.model.ReadinessCheckItem
import org.junit.Assert.assertEquals
import org.junit.Test

class CheckComparisonTest {

    private fun item(id: String, status: CheckStatus, title: String = id) =
        ReadinessCheckItem(id, title, "", status)

    @Test
    fun reportsChangedAddedAndRemoved() {
        val changes = compareChecks(
            listOf(item("a", CheckStatus.PASS), item("b", CheckStatus.FAIL)),
            listOf(item("a", CheckStatus.WARNING), item("c", CheckStatus.PASS))
        )
        assertEquals(
            listOf(
                CheckChange("a", CheckStatus.PASS, CheckStatus.WARNING),
                CheckChange("c", null, CheckStatus.PASS),
                CheckChange("b", CheckStatus.FAIL, null)
            ),
            changes
        )
    }

    @Test
    fun ignoresTitleLanguage() {
        assertEquals(
            emptyList<CheckChange>(),
            compareChecks(
                listOf(item("a", CheckStatus.PASS, "Отладка")),
                listOf(item("a", CheckStatus.PASS, "Debugging"))
            )
        )
    }
}
