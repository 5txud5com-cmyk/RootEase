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

/**
 * Управляет загрузкой и кэшированием облачных баз banks.json и plugins.json.
 * При первом запуске или отсутствии сети использует встроенный fallback из assets/.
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
