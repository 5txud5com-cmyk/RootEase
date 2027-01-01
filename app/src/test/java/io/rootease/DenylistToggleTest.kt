package io.rootease

import io.rootease.core.root.DenylistToggleResult
import io.rootease.core.root.DeviceSummary
import io.rootease.core.root.DiagnosticsSnapshot
import io.rootease.core.root.RootInfo
import io.rootease.core.root.RootManagerType
import io.rootease.core.root.RootShellExecutor
import io.rootease.core.root.RootStrategy
import io.rootease.core.root.ShellResult
import io.rootease.core.root.ZygiskInfo
import io.rootease.core.root.toggleEnforceDenylist
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Test

class DenylistToggleTest {

    private class FakeShell(
        private val code: Int = 0,
        private val applies: Boolean = true
    ) : RootShellExecutor {
        var enforced = false
        val commands = mutableListOf<String>()

        override suspend fun requestRootAccess() = true
        override suspend fun retryRootAccess() = true
        override suspend fun isRootAvailable() = true
        override suspend fun exec(vararg commands: String): ShellResult {
            this.commands += commands
            if (code == 0 && applies) enforced = commands.last().endsWith("enable")
            return ShellResult(code, emptyList(), if (code == 0) emptyList() else listOf("boom"))
        }
    }

    private fun snapshot(manager: RootManagerType, version: Int, enforced: Boolean) =
        DiagnosticsSnapshot(
            rootInfo = RootInfo(manager = manager, versionCode = version, isRootGranted = true),
            zygiskInfo = ZygiskInfo(
                isMagiskEnforceDenylistOn = enforced,
                isDenylistStateKnown = true
            ),
            device = DeviceSummary(
                "a", "b", "15", 35, "arm64-v8a", emptyList(), false, "", "", false, false
            ),
            installedModules = emptyList(),
            visibleRootTraces = emptyList()
        )

    private fun run(
        shell: FakeShell,
        manager: RootManagerType = RootManagerType.MAGISK,
        version: Int = 28100
    ) = runBlocking {
        toggleEnforceDenylist(
            enabled = true,
            refresh = { snapshot(manager, version, shell.enforced) },
            strategyFor = { RootStrategy(shell, it) }
        )
    }

    @Test
    fun enablesAndConfirms() {
        val shell = FakeShell()
        assertEquals(DenylistToggleResult.Success, run(shell))
        assertEquals(listOf("magisk --denylist enable"), shell.commands)
    }

    @Test
    fun reportsCommandError() {
        assertEquals(DenylistToggleResult.CommandFailed("boom"), run(FakeShell(code = 1)))
    }

    @Test
    fun detectsUnchangedState() {
        assertEquals(DenylistToggleResult.NotConfirmed, run(FakeShell(applies = false)))
    }

    @Test
    fun refusesOtherManagersAndOldMagisk() {
        val shell = FakeShell()
        assertEquals(DenylistToggleResult.NotMagisk, run(shell, manager = RootManagerType.APATCH))
        assertEquals(DenylistToggleResult.UnsupportedVersion, run(shell, version = 23000))
        assertEquals(emptyList<String>(), shell.commands)
    }

    @Test
    fun reportsMissingRoot() = runBlocking {
        val result = toggleEnforceDenylist(true, { null }) { RootStrategy(FakeShell(), it) }
        assertEquals(DenylistToggleResult.NoRoot, result)
    }
}
