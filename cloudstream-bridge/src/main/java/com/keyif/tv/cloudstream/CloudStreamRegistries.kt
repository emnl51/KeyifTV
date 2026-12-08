package com.keyif.tv.cloudstream

import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.utils.ExtractorApi
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

object CloudStreamProviderRegistry {
    private val providersByPlugin = ConcurrentHashMap<String, CopyOnWriteArrayList<MainAPI>>()

    @Synchronized
    fun registerProvider(pluginId: String, provider: MainAPI) {
        val list = providersByPlugin.getOrPut(pluginId) { CopyOnWriteArrayList() }
        val existingIdx = list.indexOfFirst { it.name.equals(provider.name, ignoreCase = true) }
        if (existingIdx >= 0) {
            list[existingIdx] = provider
        } else {
            list.add(provider)
        }
    }

    @Synchronized
    fun unregisterPlugin(pluginId: String): List<MainAPI> {
        return providersByPlugin.remove(pluginId)?.toList().orEmpty()
    }

    @Synchronized
    fun clearAll() {
        providersByPlugin.clear()
    }

    fun allApis(): List<MainAPI> =
        providersByPlugin.values.flatten().distinctBy { it.name.lowercase() }

    fun allEntries(): List<Pair<String, MainAPI>> =
        providersByPlugin.entries.flatMap { (pluginId, list) ->
            list.map { pluginId to it }
        }

    fun getProvidersForPlugin(pluginId: String): List<MainAPI> =
        providersByPlugin[pluginId]?.toList().orEmpty()

    fun getApiByName(name: String?): MainAPI? {
        val clean = name?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return allApis().firstOrNull { it.name.equals(clean, ignoreCase = true) }
    }

    fun getApiByUrl(url: String?): MainAPI? {
        val clean = url?.trim()?.takeIf { it.isNotEmpty() } ?: return null
        return allApis().firstOrNull {
            it.mainUrl.isNotBlank() &&
                it.mainUrl != "NONE" &&
                clean.startsWith(it.mainUrl, ignoreCase = true)
        }
    }
}

object CloudStreamExtractorRegistry {
    private val extractorsByPlugin = ConcurrentHashMap<String, CopyOnWriteArrayList<ExtractorApi>>()

    @Synchronized
    fun registerExtractor(pluginId: String, extractor: ExtractorApi) {
        val list = extractorsByPlugin.getOrPut(pluginId) { CopyOnWriteArrayList() }
        val existingIdx = list.indexOfFirst {
            it.name.equals(extractor.name, ignoreCase = true) &&
                it.mainUrl.equals(extractor.mainUrl, ignoreCase = true)
        }
        if (existingIdx >= 0) {
            list[existingIdx] = extractor
        } else {
            list.add(extractor)
        }
    }

    @Synchronized
    fun unregisterPlugin(pluginId: String): List<ExtractorApi> {
        return extractorsByPlugin.remove(pluginId)?.toList().orEmpty()
    }

    @Synchronized
    fun clearAll() {
        extractorsByPlugin.clear()
    }

    fun allExtractors(): List<ExtractorApi> =
        extractorsByPlugin.values.flatten()

    fun getExtractorsForPlugin(pluginId: String): List<ExtractorApi> =
        extractorsByPlugin[pluginId]?.toList().orEmpty()

    fun mutableView(): MutableList<ExtractorApi> = allExtractors().toMutableList()
}
