package io.rootease.core.root

import android.util.Log
import com.topjohnwu.superuser.Shell
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlin.coroutines.resume

interface RootShellExecutor {
    suspend fun requestRootAccess(): Boolean
    suspend fun retryRootAccess(): Boolean
    suspend fun isRootAvailable(): Boolean
    suspend fun exec(vararg commands: String): ShellResult
}

class LibSuShellExecutor : RootShellExecutor {

    override suspend fun requestRootAccess(): Boolean =
        withContext(Dispatchers.IO) {
            Log.i(TAG, "Root request started; appGrantedRoot=${Shell.isAppGrantedRoot()}")
            try {
                val shell = acquireMainShell()
                Log.i(TAG, "Root shell received; isRoot=${shell.isRoot}; isAlive=${shell.isAlive}; appGrantedRoot=${Shell.isAppGrantedRoot()}")
                shell.isRoot
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Log.w(TAG, "Root authorization failed", error)
                false
            }
        }
    override suspend fun retryRootAccess(): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val cachedShell = Shell.getCachedShell()
                val permission = Shell.isAppGrantedRoot()

                if (cachedShell != null &&
                    (permission == false || !cachedShell.isAlive || !cachedShell.isRoot)
                ) {
                    cachedShell.waitAndClose()
                }

                acquireMainShell().isRoot
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Log.w(TAG, "Root authorization retry failed: ${error.message}")
                false
            }
        }

    override suspend fun isRootAvailable(): Boolean =
        withContext(Dispatchers.IO) {
            try {
                if (Shell.isAppGrantedRoot() != true) {
                    return@withContext false
                }

                val cachedShell = Shell.getCachedShell()
                    ?: return@withContext false

                if (!cachedShell.isAlive || !cachedShell.isRoot) {
                    return@withContext false
                }

                val result = Shell.cmd("id").exec()
                result.isSuccess && result.out.any { it.contains("uid=0") }
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                Log.w(TAG, "Root availability check failed: ${error.message}")
                false
            }
        }

    private fun hasCachedRootShell(): Boolean {
        if (Shell.isAppGrantedRoot() != true) return false

        val cachedShell = Shell.getCachedShell() ?: return false
        return cachedShell.isAlive && cachedShell.isRoot
    }

    private suspend fun acquireMainShell(): Shell =
        suspendCancellableCoroutine { continuation ->
            Shell.getShell { shell ->
                if (continuation.isActive) {
                    continuation.resume(shell)
                }
            }
        }

    override suspend fun exec(vararg commands: String): ShellResult =
        withContext(Dispatchers.IO) {
            try {
                if (!hasCachedRootShell()) {
                    return@withContext ShellResult(
                        code = -1,
                        out = emptyList(),
                        err = listOf("Root access is unavailable.")
                    )
                }

                val result = Shell.cmd(*commands).exec()
                ShellResult(
                    code = result.code,
                    out = result.out,
                    err = result.err
                )
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (error: Throwable) {
                ShellResult(
                    code = -1,
                    out = emptyList(),
                    err = listOf(error.message ?: "Shell execution error")
                )
            }
        }

    private companion object {
        const val TAG = "RootEaseShell"
    }
}
