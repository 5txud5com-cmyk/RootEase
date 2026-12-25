package io.rootease.core.root

import android.util.Log
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

interface RootShellExecutor {
    suspend fun isRootAvailable(): Boolean
    suspend fun exec(vararg commands: String): ShellResult
}

/**
 * Боевой исполнитель Root-команд поверх libsu (поддерживает Magisk, KernelSU, KernelSU-Next, APatch).
 */
class LibSuShellExecutor : RootShellExecutor {

    override suspend fun isRootAvailable(): Boolean = withContext(Dispatchers.IO) {
        runCatching {
            val granted = Shell.isAppGrantedRoot()
            if (granted == true) return@withContext true
            val result = Shell.cmd("id").exec()
            result.isSuccess && result.out.any { it.contains("uid=0") }
        }.getOrElse { err ->
            Log.w(TAG, "Root check failed: ${err.message}")
            false
        }
    }

    override suspend fun exec(vararg commands: String): ShellResult = withContext(Dispatchers.IO) {
        runCatching {
            val result = Shell.cmd(*commands).exec()
            ShellResult(
                code = result.code,
                out = result.out,
                err = result.err
            )
        }.getOrElse { err ->
            ShellResult(
                code = -1,
                out = emptyList(),
                err = listOf(err.message ?: "Shell execution error")
            )
        }
    }

    private companion object {
        const val TAG = "RootEaseShell"
    }
}
