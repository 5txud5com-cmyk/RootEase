package io.rootease.core.plugins

import android.content.Context
import com.topjohnwu.superuser.Shell
import io.rootease.core.root.RootManagerType
import io.rootease.core.root.RootShellExecutor
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.BufferedInputStream
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.util.Collections
import java.util.Locale
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Управляет подготовкой (копирование из assets/plugins/ или скачивание),
 * проверкой безопасности ZIP (module.prop + Zip Slip) и установкой модуля через libsu.
 */
class PluginInstallManager(
    private val context: Context,
    private val shell: RootShellExecutor
) {
    private val httpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(30, TimeUnit.SECONDS)
        .followRedirects(true)
        .build()

    suspend fun installPlugin(
        item: PluginCatalogItem,
        rootManager: RootManagerType,
        isRussian: Boolean,
        onProgress: (InstallProgressState) -> Unit
    ) {
        val cacheDir = File(context.cacheDir, "plugin_staging").apply { mkdirs() }
        val safePrefix = item.moduleId.ifBlank { "module" }.replace(Regex("[^a-zA-Z0-9_-]"), "_")
        val tempZip = File(cacheDir, "${safePrefix}_${System.currentTimeMillis()}.zip")

        try {
            // 1. Копирование из assets/plugins/ или скачивание по сети с прогрессом и скоростью
            when (val source = item.source) {
                is PluginSource.BundledAsset -> {
                    copyAssetWithProgress(
                        assetFileName = source.assetFileName,
                        knownSizeBytes = source.sizeBytes,
                        targetFile = tempZip,
                        moduleName = item.name,
                        onProgress = onProgress
                    )
                }
                is PluginSource.RemoteUrl -> {
                    downloadWithProgress(
                        url = source.url,
                        targetFile = tempZip,
                        moduleName = item.name,
                        onProgress = onProgress
                    )
                }
                is PluginSource.InfoOnly -> {
                    error(
                        if (isRussian) "Нет доступного .zip архива для установки."
                        else "No installable .zip archive available."
                    )
                }
            }

            // 2. Проверка безопасности архива: отсутствие Zip Slip (../) и наличие module.prop
            onProgress(InstallProgressState.Verifying(moduleName = item.name))
            val verifiedPropId = withContext(Dispatchers.IO) {
                verifyZipArchive(tempZip, isRussian)
            }
            val expectedPropId = (
                (item.source as? PluginSource.BundledAsset)
                    ?.detectedModulePropId
                    ?.takeIf { it.isNotBlank() }
                    ?: item.moduleId
                ).trim()

            if (!verifiedPropId.equals(expectedPropId, ignoreCase = true)) {
                error(
                    if (isRussian) "ID архива ($verifiedPropId) не совпадает с ожидаемым ID ($expectedPropId)."
                    else "Archive ID ($verifiedPropId) does not match the expected ID ($expectedPropId)."
                )
            }

            // Повторная проверка непосредственно перед установкой.
            if (!shell.isRootAvailable()) {
                error(
                    if (isRussian)
                        "Root-доступ отсутствует или был отозван. Установка остановлена."
                    else
                        "Root access is missing or was revoked. Installation stopped."
                )
            }

            // 3. Запуск прошивки через соответствующий CLI Root-менеджера
            val installCommand = buildInstallCommand(rootManager, tempZip.absolutePath, isRussian)
            val liveLogs = Collections.synchronizedList(mutableListOf<String>())
            liveLogs += if (isRussian) {
                "[RootEase] Проверка пройдена (module.prop: $verifiedPropId)"
            } else {
                "[RootEase] Archive verified (module.prop: $verifiedPropId)"
            }
            liveLogs += "[RootEase] $ $installCommand"
            onProgress(InstallProgressState.Installing(item.name, liveLogs.toList()))

            val result = coroutineScope {
                val logPoller = launch(Dispatchers.IO) {
                    var lastSize = 0
                    while (isActive) {
                        delay(120)
                        val snapshot = synchronized(liveLogs) { liveLogs.toList() }
                        if (snapshot.size != lastSize) {
                            lastSize = snapshot.size
                            onProgress(InstallProgressState.Installing(item.name, snapshot))
                        }
                    }
                }
                try {
                    executeShellStreaming(installCommand, liveLogs, isRussian)
                } finally {
                    logPoller.cancelAndJoin()
                }
            }

            // Финальный снимок stdout/stderr
            val finalLogs = synchronized(liveLogs) { liveLogs.toList() }
            onProgress(InstallProgressState.Installing(item.name, finalLogs))

            val success = result.isSuccess
            val errorMsg = if (success) {
                null
            } else {
                val errText = result.err.joinToString("\n").trim()
                errText.ifBlank {
                    result.out.lastOrNull()?.takeIf { it.isNotBlank() }
                        ?: if (isRussian) "Код возврата: ${result.code}" else "Exit code: ${result.code}"
                }
            }

            onProgress(
                InstallProgressState.Finished(
                    moduleName = item.name,
                    success = success,
                    logLines = finalLogs,
                    errorMessage = errorMsg
                )
            )
        } catch (cancel: CancellationException) {
            throw cancel
        } catch (err: Throwable) {
            onProgress(
                InstallProgressState.Finished(
                    moduleName = item.name,
                    success = false,
                    logLines = emptyList(),
                    errorMessage = err.message ?: if (isRussian) "Неизвестная ошибка установки" else "Unknown installation error"
                )
            )
        } finally {
            // Гарантированное удаление временного .zip из кэша
            runCatching {
                if (tempZip.exists()) tempZip.delete()
            }
        }
    }

    private suspend fun copyAssetWithProgress(
        assetFileName: String,
        knownSizeBytes: Long,
        targetFile: File,
        moduleName: String,
        onProgress: (InstallProgressState) -> Unit
    ) = withContext(Dispatchers.IO) {
        val rawSize = runCatching {
            context.assets.openFd("plugins/$assetFileName").use { it.length }
        }.getOrDefault(knownSizeBytes)
        ensureArchiveCanStart(targetFile, rawSize)

        val buffer = ByteArray(BUFFER_SIZE)
        val startTimeNs = System.nanoTime()
        var bytesCopied = 0L
        var lastEmitTimeMs = 0L

        context.assets.open("plugins/$assetFileName").use { input ->
            FileOutputStream(targetFile).use { output ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
                    ensureArchiveWriteAllowed(targetFile, bytesCopied, read.toLong())
                    output.write(buffer, 0, read)
                    bytesCopied += read

                    val nowMs = System.currentTimeMillis()
                    if (nowMs - lastEmitTimeMs >= 40 || (rawSize > 0 && bytesCopied >= rawSize)) {
                        lastEmitTimeMs = nowMs
                        val elapsedNs = (System.nanoTime() - startTimeNs).coerceAtLeast(1L)
                        val speedBps = bytesCopied * 1_000_000_000.0 / elapsedNs
                        val percent = if (rawSize > 0L) {
                            ((bytesCopied * 100L) / rawSize).toInt().coerceIn(0, 100)
                        } else {
                            50
                        }
                        onProgress(
                            InstallProgressState.Transferring(
                                moduleName = moduleName,
                                isNetworkDownload = false,
                                progressPercent = percent,
                                bytesTransferred = bytesCopied,
                                totalBytes = rawSize,
                                speedBytesPerSec = speedBps
                            )
                        )
                    }
                }
                output.flush()
            }
        }

        // Финальное обновление до 100% после завершения копирования
        val elapsedNs = (System.nanoTime() - startTimeNs).coerceAtLeast(1L)
        val finalSpeed = bytesCopied * 1_000_000_000.0 / elapsedNs
        onProgress(
            InstallProgressState.Transferring(
                moduleName = moduleName,
                isNetworkDownload = false,
                progressPercent = 100,
                bytesTransferred = bytesCopied,
                totalBytes = if (rawSize > 0L) rawSize else bytesCopied,
                speedBytesPerSec = finalSpeed
            )
        )
    }

    private suspend fun downloadWithProgress(
        url: String,
        targetFile: File,
        moduleName: String,
        onProgress: (InstallProgressState) -> Unit
    ) = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url(url)
            .header("User-Agent", "RootEase")
            .build()

        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                throw IOException("HTTP ${response.code}: ${response.message}")
            }
            val body = response.body ?: throw IOException("Empty response body")
            val totalBytes = body.contentLength()
            ensureArchiveCanStart(targetFile, totalBytes)
            val buffer = ByteArray(BUFFER_SIZE)
            val startTimeNs = System.nanoTime()
            var bytesReadTotal = 0L
            var lastEmitTimeMs = 0L

            BufferedInputStream(body.byteStream()).use { input ->
                FileOutputStream(targetFile).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
                        ensureArchiveWriteAllowed(targetFile, bytesReadTotal, read.toLong())
                        output.write(buffer, 0, read)
                        bytesReadTotal += read

                        val nowMs = System.currentTimeMillis()
                        if (nowMs - lastEmitTimeMs >= 60 || (totalBytes > 0L && bytesReadTotal >= totalBytes)) {
                            lastEmitTimeMs = nowMs
                            val elapsedNs = (System.nanoTime() - startTimeNs).coerceAtLeast(1L)
                            val speedBps = bytesReadTotal * 1_000_000_000.0 / elapsedNs
                            val percent = if (totalBytes > 0L) {
                                ((bytesReadTotal * 100L) / totalBytes).toInt().coerceIn(0, 100)
                            } else {
                                0
                            }
                            onProgress(
                                InstallProgressState.Transferring(
                                    moduleName = moduleName,
                                    isNetworkDownload = true,
                                    progressPercent = percent,
                                    bytesTransferred = bytesReadTotal,
                                    totalBytes = totalBytes,
                                    speedBytesPerSec = speedBps
                                )
                            )
                        }
                    }
                    output.flush()
                }
            }
        }
    }

    /**
     * Проверяет .zip архив на Zip Slip (наличие `../` или абсолютных путей)
     * и наличие корректного файла `module.prop` в корне архива.
     */
    private fun ensureArchiveCanStart(targetFile: File, expectedBytes: Long) {
        if (expectedBytes > MAX_ARCHIVE_BYTES) {
            throw IOException("ZIP archive exceeds the 200 MB limit.")
        }
        val required = expectedBytes.coerceAtLeast(1L)
        val available = targetFile.parentFile?.usableSpace ?: 0L
        if (available < required) {
            throw IOException("Not enough free space for the ZIP archive.")
        }
    }

    private fun ensureArchiveWriteAllowed(
        targetFile: File,
        currentBytes: Long,
        nextBytes: Long
    ) {
        if (nextBytes < 0L || currentBytes > MAX_ARCHIVE_BYTES - nextBytes) {
            throw IOException("ZIP archive exceeds the 200 MB limit.")
        }
        val available = targetFile.parentFile?.usableSpace ?: 0L
        if (available < nextBytes) {
            throw IOException("Not enough free space while writing the ZIP archive.")
        }
    }

    private suspend fun verifyZipArchive(zipFile: File, isRussian: Boolean): String {
        fun fail(ru: String, en: String): Nothing =
            error(if (isRussian) ru else en)

        if (!zipFile.exists() || zipFile.length() == 0L) {
            fail("Временный архив пуст или не существует.", "Staged archive is empty or missing.")
        }

        fun quote(value: String): String =
            "'" + value.replace("'", "'\\''") + "'"

        val archive = quote(zipFile.absolutePath)

        data class ZipTool(val prefix: String)

        val tools = listOf(
            ZipTool("/data/adb/ksu/bin/busybox unzip"),
            ZipTool("/data/adb/magisk/busybox unzip"),
            ZipTool("unzip")
        )

        var selectedTool: String? = null
        var entries: List<String> = emptyList()

        for (tool in tools) {
            val test = shell.exec("${tool.prefix} -t $archive")
            if (!test.isSuccess) continue

            val listing = shell.exec("${tool.prefix} -l $archive")
            if (!listing.isSuccess) continue

            val rowPattern = Regex("^\\s*\\d+\\s+\\S+\\s+\\S+\\s+(.+?)\\s*$")
            val names = listing.out.mapNotNull { line ->
                rowPattern.find(line)?.groupValues?.get(1)
            }

            if (names.isEmpty()) continue

            selectedTool = tool.prefix
            entries = names
            break
        }

        val unzipCommand = selectedTool ?: fail(
            "Не удалось проверить ZIP: распаковщик недоступен или архив повреждён.",
            "Could not verify ZIP: extractor unavailable or archive is invalid."
        )

        for (name in entries) {
            val unsafe = name.startsWith("/") ||
                name.startsWith("\\") ||
                name.contains('\\') ||
                name.contains('\u0000') ||
                Regex("^[A-Za-z]:").containsMatchIn(name) ||
                name.split('/').any { it == ".." || it == "." }

            if (unsafe) {
                fail(
                    "Защита Zip Slip: опасный путь в архиве: $name",
                    "Zip Slip protection: unsafe archive path: $name"
                )
            }
        }

        if (entries.count { it == "module.prop" } != 1) {
            fail(
                "В корне архива должен находиться ровно один module.prop.",
                "Archive must contain exactly one root-level module.prop."
            )
        }

        val propResult = shell.exec("$unzipCommand -p $archive module.prop")
        if (!propResult.isSuccess || propResult.outputText.isBlank()) {
            fail(
                "Не удалось прочитать module.prop из архива.",
                "Could not read module.prop from archive."
            )
        }

        val props = parseModuleProp(propResult.outputText)
        val id = props["id"]?.takeIf { it.isNotBlank() }
            ?: fail(
                "В module.prop не указано поле id.",
                "module.prop is missing the required 'id' property."
            )

        if (!SAFE_MODULE_ID_REGEX.matches(id)) {
            fail(
                "Некорректный id модуля в module.prop: $id",
                "Invalid module id in module.prop: $id"
            )
        }

        return id
    }
    private fun buildInstallCommand(
        rootManager: RootManagerType,
        zipPath: String,
        isRussian: Boolean
    ): String {
        val escaped = "'${zipPath.replace("'", "'\\''")}'"
        return when (rootManager) {
            RootManagerType.KERNELSU,
            RootManagerType.KERNELSU_NEXT -> "ksud module install $escaped"
            RootManagerType.MAGISK -> "magisk --install-module $escaped"
            RootManagerType.APATCH -> "apd module install $escaped"
            RootManagerType.UNKNOWN -> error(
                if (isRussian) "Неподдерживаемый Root-менеджер для установки модуля."
                else "Unsupported Root manager for module installation."
            )
        }
    }

    private suspend fun executeShellStreaming(
        command: String,
        liveLogs: MutableList<String>,
        isRussian: Boolean
    ): com.topjohnwu.superuser.Shell.Result = withContext(Dispatchers.IO) {
        if (!shell.isRootAvailable()) {
            throw IllegalStateException(
                if (isRussian)
                    "Root-доступ отозван. Запуск установки остановлен."
                else
                    "Root access was revoked. Installation was stopped."
            )
        }

        suspendCancellableCoroutine { continuation ->
            val stdout = mutableListOf<String>()
            val stderr = mutableListOf<String>()
            val future = Shell.cmd(command).to(stdout, stderr).enqueue()
            continuation.invokeOnCancellation {
                future.cancel(true)
            }
            try {
                val result = future.get()
                synchronized(liveLogs) {
                    stdout.forEach { line -> liveLogs += line }
                    stderr.forEach { line -> liveLogs += "[stderr] $line" }
                }
                if (continuation.isActive) {
                    continuation.resume(result)
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (interrupted: InterruptedException) {
                Thread.currentThread().interrupt()
                throw CancellationException(
                    "Plugin installation was interrupted."
                ).also { it.initCause(interrupted) }
            } catch (t: Throwable) {
                if (continuation.isActive) {
                    continuation.resumeWithException(t)
                }
            }
        }
    }

    companion object {
        private const val BUFFER_SIZE = 16 * 1024
        private const val MAX_ARCHIVE_BYTES = 200L * 1024L * 1024L
        private val SAFE_MODULE_ID_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9._-]+$")

        fun parseModuleProp(raw: String): Map<String, String> {
            val map = mutableMapOf<String, String>()
            raw.lineSequence().forEach { line ->
                val trimmed = line.trim()
                if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
                val idx = trimmed.indexOf('=')
                if (idx > 0) {
                    val key = trimmed.substring(0, idx).trim()
                    val value = trimmed.substring(idx + 1).trim()
                    map[key] = value
                }
            }
            return map
        }

        fun formatSpeed(bytesPerSec: Double, isRussian: Boolean): String {
            val kb = bytesPerSec / 1024.0
            val mb = kb / 1024.0
            return when {
                mb >= 1.0 -> String.format(Locale.US, "%.2f %s", mb, if (isRussian) "МБ/с" else "MB/s")
                kb >= 1.0 -> String.format(Locale.US, "%.1f %s", kb, if (isRussian) "КБ/с" else "KB/s")
                else -> String.format(Locale.US, "%.0f %s", bytesPerSec.coerceAtLeast(0.0), if (isRussian) "Б/с" else "B/s")
            }
        }

        fun formatBytes(bytes: Long): String {
            if (bytes <= 0L) return "0 B"
            val kb = bytes / 1024.0
            val mb = kb / 1024.0
            return if (mb >= 1.0) {
                String.format(Locale.US, "%.2f MB", mb)
            } else {
                String.format(Locale.US, "%.1f KB", kb)
            }
        }
    }
}
