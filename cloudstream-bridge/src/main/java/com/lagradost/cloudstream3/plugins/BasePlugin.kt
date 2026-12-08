package com.lagradost.cloudstream3.plugins

import android.content.Context
import android.content.res.Resources
import com.keyif.tv.cloudstream.BridgeLog
import com.keyif.tv.cloudstream.CloudStreamExtractorRegistry
import com.keyif.tv.cloudstream.CloudStreamProviderRegistry
import com.lagradost.cloudstream3.MainAPI
import com.lagradost.cloudstream3.utils.ExtractorApi

@Retention(AnnotationRetention.RUNTIME)
@Target(AnnotationTarget.CLASS)
annotation class CloudstreamPlugin

abstract class BasePlugin {
    internal var registeredPluginId: String = ""
    internal var pluginFilename: String? = null

    @Suppress("PropertyName")
    open var __filename: String? = null
    open var resources: Resources? = null
    open var openSettings: ((context: Context) -> Unit)? = null

    open fun load() = Unit

    open fun load(context: Context) {
        load()
    }

    open fun beforeUnload() = Unit

    open fun reload(context: Context) {
        load(context)
    }

    fun registerMainAPI(api: MainAPI) {
        val ownerPluginId = registeredPluginId.ifBlank { api.name }
        CloudStreamProviderRegistry.registerProvider(
            pluginId = ownerPluginId,
            provider = api
        )
        BridgeLog.d(
            "CloudStreamPlugin",
            "registerMainAPI: plugin=$ownerPluginId api=${api.name} lang=${api.lang} types=${api.supportedTypes.map { it.name }}"
        )
    }

    fun registerExtractorAPI(extractor: ExtractorApi) {
        val ownerPluginId = registeredPluginId.ifBlank { extractor.name }
        CloudStreamExtractorRegistry.registerExtractor(
            pluginId = ownerPluginId,
            extractor = extractor
        )
        BridgeLog.d(
            "CloudStreamPlugin",
            "registerExtractorAPI: plugin=$ownerPluginId extractor=${extractor.name}"
        )
    }
}

abstract class Plugin : BasePlugin()
