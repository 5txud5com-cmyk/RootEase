package io.rootease

import io.rootease.core.backup.AppData
import io.rootease.core.backup.AppDataPaths
import io.rootease.core.root.RootShellExecutor
import io.rootease.core.root.ShellResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

class AppDataTest {

    private class LocalShell(private val setup: String = "") : RootShellExecutor {
        override suspend fun requestRootAccess() = true
        override suspend fun retryRootAccess() = true
        override suspend fun isRootAvailable() = true
        override suspend fun exec(vararg commands: String): ShellResult {
            val process = ProcessBuilder("sh", "-c", setup + commands.joinToString("\n")).start()
            val out = process.inputStream.bufferedReader().readLines()
            val err = process.errorStream.bufferedReader().readLines()
            return ShellResult(process.waitFor(), out, err)
        }
    }

    @Test
    fun backsUpRestoresAndUndoes() = runBlocking {
        val root = Files.createTempDirectory("appdata").toFile()
        val file = File(root, "data/com.example.app/files/note.txt")
        file.parentFile!!.mkdirs()
        file.writeText("old")
        val pm = File(root, "pm.sh")
        pm.writeText("if [ \"\$1\" = list ]; then echo package:com.example.app; echo package:io.rootease.debug; fi\n")

        val appData = AppData(
            LocalShell(),
            AppDataPaths("${root.path}/data", "${root.path}/store", "sh ${pm.path}", "true")
        )
        assertEquals(listOf("com.example.app"), appData.list().map { it.packageName })
        assertTrue(appData.backup("com.example.app"))

        file.writeText("new")
        assertTrue(appData.restore("com.example.app"))
        assertEquals("old", file.readText())

        assertTrue(appData.undo("com.example.app"))
        assertEquals("new", file.readText())

        // сбой распаковки после очистки: прежние данные возвращаются сами
        val failingTar = "tar() { case \"\$*\" in \"-xzf \"*backup.tar.gz*) return 1 ;; esac; command tar \"\$@\"; }\n"
        val broken = AppData(
            LocalShell(failingTar),
            AppDataPaths("${root.path}/data", "${root.path}/store", "sh ${pm.path}", "true")
        )
        assertFalse(broken.restore("com.example.app"))
        assertEquals("new", file.readText())

        // повреждённая копия не должна трогать данные
        File(root, "store/com.example.app.backup.tar.gz").appendText("damage")
        assertFalse(appData.restore("com.example.app"))
        assertEquals("new", file.readText())
        root.deleteRecursively()
        Unit
    }
}
