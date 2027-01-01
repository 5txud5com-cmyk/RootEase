package io.rootease

import io.rootease.core.recovery.Backup
import io.rootease.core.recovery.ModuleChange
import io.rootease.core.recovery.decodeBackup
import io.rootease.core.recovery.encodeBackup
import io.rootease.core.recovery.planRestore
import io.rootease.core.root.InstalledModule
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class BackupTest {

    private fun module(id: String, enabled: Boolean) =
        InstalledModule(id, id, "", "", "", "", enabled, false)

    @Test
    fun roundTrip() {
        val backup = Backup("DARK", false, mapOf("zygisksu" to true, "playintegrityfix" to false))
        assertEquals(backup, decodeBackup(encodeBackup(backup)))
    }

    @Test
    fun rejectsForeignAndUnsafeFiles() {
        assertNull(decodeBackup("hello"))
        assertNull(decodeBackup("RootEaseBackup 1\nmodule=a; rm -rf /;1"))
        assertNull(decodeBackup("RootEaseBackup 1\nmodule=../x;1"))
    }

    @Test
    fun plansOnlyDifferences() {
        val plan = planRestore(
            Backup("SYSTEM", true, mapOf("aa" to true, "bb" to false, "cc" to true)),
            listOf(module("aa", true), module("bb", true))
        )
        assertEquals(listOf(ModuleChange("bb", false)), plan.changes)
        assertEquals(listOf("cc"), plan.missing)
    }
}
