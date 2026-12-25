package io.rootease

import io.rootease.core.model.BanksCatalog
import io.rootease.core.model.PluginsCatalog
import kotlinx.serialization.json.Json
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class CloudCatalogParsingTest {

    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun parseBanksCatalogIsValid() {
        val file = File("../cloud-data/banks.json")
        if (!file.exists()) return
        val catalog = json.decodeFromString<BanksCatalog>(file.readText())
        assertTrue(catalog.apps.isNotEmpty())
        assertTrue(catalog.apps.all { it.packageName.contains('.') })
    }

    @Test
    fun parsePluginsCatalogIsValid() {
        val file = File("../cloud-data/plugins.json")
        if (!file.exists()) return
        val catalog = json.decodeFromString<PluginsCatalog>(file.readText())
        assertTrue(catalog.modules.isNotEmpty())
        assertTrue(catalog.modules.all { it.officialRepoUrl.startsWith("https://") })
    }
}
