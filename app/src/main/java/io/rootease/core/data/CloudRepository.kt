package io.rootease.core.data

import android.content.Context
import io.rootease.BuildConfig
import io.rootease.core.model.BanksCatalog
import io.rootease.core.model.CloudSyncStatus
import io.rootease.core.model.PluginsCatalog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.serialization.json.Json
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.concurrent.TimeUnit
import java.util.zip.ZipInputStream

data class BundledPluginZip(
    val fileName: String,
    val sizeBytes: Long,
    val moduleId: String?,
    val name: String?,
    val version: String?,
    val author: String?,
    val description: String?
)

/**
 * Управляет загрузкой и кэшированием облачных баз banks.json и plugins.json,
 * а также сканированием встроенных .zip модулей из app/src/main/assets/plugins/.
 */
class CloudRepository(
    private val context: Context
) {
    private val json = Json {
        ignoreUnknownKeys = true
        isLenient = false
    }

    private val client = OkHttpClient.Builder()
        .connectTimeout(10, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val banksCacheFile: File
        get() = File(context.filesDir, "banks.json")

    private val pluginsCacheFile: File
        get() = File(context.filesDir, "plugins.json")

    suspend fun loadBanksCatalog(): Pair<BanksCatalog, String> = withContext(Dispatchers.IO) {
        if (banksCacheFile.exists()) {
            runCatching {
                val parsed = json.decodeFromString<BanksCatalog>(banksCacheFile.readText())
                return@withContext parsed to "cache"
            }
        }
        val assetText = context.assets.open("banks.json").bufferedReader().use { it.readText() }
        json.decodeFromString<BanksCatalog>(assetText) to "bundled"
    }

    suspend fun loadPluginsCatalog(): Pair<PluginsCatalog, String> = withContext(Dispatchers.IO) {
        if (pluginsCacheFile.exists()) {
            runCatching {
                val parsed = json.decodeFromString<PluginsCatalog>(pluginsCacheFile.readText())
                return@withContext parsed to "cache"
            }
        }
        val assetText = context.assets.open("plugins.json").bufferedReader().use { it.readText() }
        json.decodeFromString<PluginsCatalog>(assetText) to "bundled"
    }

    /**
     * Сканирует папку assets/plugins/ на наличие .zip архивов модулей и считывает их module.prop.
     */
    suspend fun scanBundledPluginZips(): List<BundledPluginZip> = withContext(Dispatchers.IO) {
        val files = context.assets.list("plugins")
            ?.filter { it.endsWith(".zip", ignoreCase = true) }
            ?.sorted()
            .orEmpty()

        files.map { fileName ->
            val assetPath = "plugins/$fileName"
            val sizeBytes = runCatching {
                context.assets.openFd(assetPath).use { it.length }
            }.getOrElse {
                runCatching {
                    context.assets.open(assetPath).use { stream ->
                        val buf = ByteArray(8192)
                        var total = 0L
                        while (true) {
                            val r = stream.read(buf)
                            if (r < 0) break
                            total += r
                        }
                        total
                    }
                }.getOrDefault(0L)
            }

            val props = readModulePropFromAssetZip(assetPath)
            BundledPluginZip(
                fileName = fileName,
                sizeBytes = sizeBytes,
                moduleId = props["id"],
                name = props["name"],
                version = props["version"],
                author = props["author"],
                description = props["description"]
            )
        }
    }

    private fun readModulePropFromAssetZip(assetPath: String): Map<String, String> {
        return runCatching {
            context.assets.open(assetPath).use { raw ->
                ZipInputStream(raw).use { zis ->
                    var entry = zis.nextEntry
                    while (entry != null) {
                        if (entry.name == "module.prop" && !entry.isDirectory) {
                            val text = zis.bufferedReader().use { it.readText() }
                            return@runCatching parseSimpleProps(text)
                        }
                        entry = zis.nextEntry
                    }
                    emptyMap()
                }
            }
        }.getOrDefault(emptyMap())
    }

    private fun parseSimpleProps(raw: String): Map<String, String> {
        val map = mutableMapOf<String, String>()
        raw.lineSequence().forEach { line ->
            val trimmed = line.trim()
            if (trimmed.isEmpty() || trimmed.startsWith("#")) return@forEach
            val idx = trimmed.indexOf('=')
            if (idx > 0) {
                map[trimmed.substring(0, idx).trim()] = trimmed.substring(idx + 1).trim()
            }
        }
        return map
    }

    suspend fun syncFromCloud(): CloudSyncStatus = withContext(Dispatchers.IO) {
        val baseUrl = BuildConfig.CLOUD_BASE_URL.trimEnd('/')
        val errors = mutableListOf<String>()

        var banksUpdated = ""
        var pluginsUpdated = ""

        runCatching {
            val rawBanks = fetchText("$baseUrl/banks.json")
            val parsed = json.decodeFromString<BanksCatalog>(rawBanks)
            banksCacheFile.writeText(rawBanks)
            banksUpdated = parsed.updatedAt
        }.onFailure { errors += "banks.json: ${it.message}" }

        runCatching {
            val rawPlugins = fetchText("$baseUrl/plugins.json")
            val parsed = json.decodeFromString<PluginsCatalog>(rawPlugins)
            pluginsCacheFile.writeText(rawPlugins)
            pluginsUpdated = parsed.updatedAt
        }.onFailure { errors += "plugins.json: ${it.message}" }

        if (banksUpdated.isBlank()) {
            banksUpdated = loadBanksCatalog().first.updatedAt
        }
        if (pluginsUpdated.isBlank()) {
            pluginsUpdated = loadPluginsCatalog().first.updatedAt
        }

        CloudSyncStatus(
            banksUpdatedAt = banksUpdated,
            pluginsUpdatedAt = pluginsUpdated,
            sourceLabel = if (errors.isEmpty()) "GitHub Cloud" else "Local Fallback",
            isSyncing = false,
            lastError = errors.takeIf { it.isNotEmpty() }?.joinToString("; ")
        )
    }

    private fun fetchText(url: String): String {
        val request = Request.Builder()
            .url(url)
            .header("Accept", "application/json")
            .header("User-Agent", "RootEase/${BuildConfig.VERSION_NAME}")
            .build()

        client.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                error("HTTP ${response.code}")
            }
            return response.body?.string() ?: error("Empty response body")
        }
    }
}
