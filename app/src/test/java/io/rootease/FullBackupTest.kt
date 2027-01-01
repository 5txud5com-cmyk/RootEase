package io.rootease

import io.rootease.core.backup.BackupParts
import io.rootease.core.backup.BackupPaths
import io.rootease.core.backup.CreateResult
import io.rootease.core.backup.FullBackup
import io.rootease.core.root.RootShellExecutor
import io.rootease.core.root.ShellResult
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import java.nio.file.Files

/** Выполняет настоящие команды копирования в обычном shell на временной папке. */
class FullBackupTest {

    private class LocalShell : RootShellExecutor {
        override suspend fun requestRootAccess() = true
        override suspend fun retryRootAccess() = true
        override suspend fun isRootAvailable() = true
        override suspend fun exec(vararg commands: String): ShellResult {
            val process = ProcessBuilder("sh", "-c", commands.joinToString("\n")).start()
            val out = process.inputStream.bufferedReader().readLines()
            val err = process.errorStream.bufferedReader().readLines()
            return ShellResult(process.waitFor(), out, err)
        }
    }

    @Test
    fun createsVerifiesAndRestores() = runBlocking {
        val root = Files.createTempDirectory("rootease").toFile()
        fun file(path: String, text: String = path) =
            File(root, path).apply { parentFile!!.mkdirs(); writeText(text) }

        file("media/DCIM/photo.jpg", "photo")
        file("adb/modules/demo/module.prop", "id=demo")
        val apk = file("apk/base.apk")
        // Подделка pm: есть одно приложение, после копии оно «удалено»
        val pm = file(
            "pm.sh",
            """
            case "$1" in
              list) echo package:com.example.app ;;
              path) [ -f '${root.path}/gone' ] && exit 1; echo 'package:${apk.path}' ;;
              install-create) echo 'Success: created install session [7]' ;;
              *) exit 0 ;;
            esac
            """.trimIndent()
        )

        val backup = FullBackup(
            LocalShell(),
            BackupPaths(
                media = "${root.path}/media",
                adb = "${root.path}/adb",
                temp = "${root.path}/temp",
                removable = "${root.path}/removable",
                pm = "sh ${pm.path}"
            )
        )
        val name = "20270101-130000"
        assertEquals(
            CreateResult.SUCCESS,
            backup.create(null, name, BackupParts(modules = true, files = true, apps = true))
        )

        val entry = backup.list(null).single()
        assertEquals(BackupParts(modules = true, files = true, apps = true), entry.parts)
        assertTrue(backup.verify(entry))

        File(root, "adb/modules/demo").deleteRecursively()
        file("gone")
        assertEquals(listOf("demo"), backup.restoreModules(entry).done)
        assertTrue(File(root, "adb/modules/demo/disable").exists())
        assertTrue(backup.restoreFiles(entry).failed.isEmpty())
        assertEquals("photo", File(root, "media/RootEase/restored/$name/DCIM/photo.jpg").readText())
        assertEquals(listOf("com.example.app"), backup.restoreApps(entry).done)

        File(root, "media/RootEase/backups/$name/files.tar").appendText("damage")
        assertFalse(backup.verify(entry))
        root.deleteRecursively()
        Unit
    }
}
