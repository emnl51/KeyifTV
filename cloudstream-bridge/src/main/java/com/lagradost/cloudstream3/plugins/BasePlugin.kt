package com.lagradost.cloudstream3.plugins

import android.content.Context
import android.content.res.Resources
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
        CloudStreamProviderRegistry.registerProvider(
            pluginId = registeredPluginId.ifBlank { api.name },
            provider = api
        )
    }

    fun registerExtractorAPI(extractor: ExtractorApi) {
        CloudStreamExtractorRegistry.registerExtractor(
            pluginId = registeredPluginId.ifBlank { extractor.name },
            extractor = extractor
        )
    }
}

abstract class Plugin : BasePlugin()
