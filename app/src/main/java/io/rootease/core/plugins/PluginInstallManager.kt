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
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.util.Collections
import java.util.Locale
import java.util.concurrent.TimeUnit
import java.util.zip.ZipFile
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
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
                    executeShellStreaming(installCommand, liveLogs)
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

        val buffer = ByteArray(BUFFER_SIZE)
        val startTimeNs = System.nanoTime()
        var bytesCopied = 0L
        var lastEmitTimeMs = 0L

        context.assets.open("plugins/$assetFileName").use { input ->
            FileOutputStream(targetFile).use { output ->
                while (true) {
                    val read = input.read(buffer)
                    if (read < 0) break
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
            val buffer = ByteArray(BUFFER_SIZE)
            val startTimeNs = System.nanoTime()
            var bytesReadTotal = 0L
            var lastEmitTimeMs = 0L

            BufferedInputStream(body.byteStream()).use { input ->
                FileOutputStream(targetFile).use { output ->
                    while (true) {
                        val read = input.read(buffer)
                        if (read < 0) break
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
    fun verifyZipArchive(zipFile: File, isRussian: Boolean): String {
        if (!zipFile.exists() || zipFile.length() == 0L) {
            error(if (isRussian) "Временный архив пуст или не существует." else "Staged archive is empty or missing.")
        }

        val canonicalTargetDir = File(zipFile.parentFile ?: context.cacheDir, "verify_root").canonicalPath
        var modulePropContent: String? = null

        ZipFile(zipFile).use { zf ->
            val entries = zf.entries()
            while (entries.hasMoreElements()) {
                val entry = entries.nextElement()
                val name = entry.name

                // Защита от Zip Slip: запрещаем `..`, обратные слеши и ведущий `/`
                if (name.contains("..") || name.contains("\\") || name.startsWith("/")) {
                    error(
                        if (isRussian) "Защита Zip Slip: обнаружен опасный путь в архиве: $name"
                        else "Zip Slip protection: unsafe entry path detected: $name"
                    )
                }
                val resolvedPath = File(canonicalTargetDir, name).canonicalPath
                if (!resolvedPath.startsWith(canonicalTargetDir + File.separator) && resolvedPath != canonicalTargetDir) {
                    error(
                        if (isRussian) "Защита Zip Slip: путь выходит за пределы архива: $name"
                        else "Zip Slip protection: path escapes target directory: $name"
                    )
                }

                if (name == "module.prop" && !entry.isDirectory) {
                    modulePropContent = zf.getInputStream(entry).bufferedReader().use { it.readText() }
                }
            }
        }

        val propText = modulePropContent?.takeIf { it.isNotBlank() }
            ?: error(
                if (isRussian) "В корне архива отсутствует обязательный файл module.prop."
                else "Mandatory module.prop file is missing at the root of the archive."
            )

        val props = parseModuleProp(propText)
        val id = props["id"]?.takeIf { it.isNotBlank() }
            ?: error(
                if (isRussian) "В module.prop не указано поле id."
                else "module.prop is missing the required 'id' property."
            )

        if (!SAFE_MODULE_ID_REGEX.matches(id)) {
            error(
                if (isRussian) "Некорректный id модуля в module.prop: $id"
                else "Invalid module id in module.prop: $id"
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
        liveLogs: MutableList<String>
    ): com.topjohnwu.superuser.Shell.Result = withContext(Dispatchers.IO) {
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
            } catch (t: Throwable) {
                if (continuation.isActive) {
                    continuation.resumeWithException(t)
                }
            }
        }
    }

    companion object {
        private const val BUFFER_SIZE = 16 * 1024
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
