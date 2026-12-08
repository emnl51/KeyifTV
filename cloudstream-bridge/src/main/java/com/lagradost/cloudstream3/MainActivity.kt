package com.lagradost.cloudstream3

import com.keyif.tv.cloudstream.CloudStreamRuntimeHost
import com.lagradost.nicehttp.Requests

/**
 * Top-level `app` HTTP client entry point matching upstream CloudStream's
 * `MainActivityKt.getApp()` bytecode location for `.cs3` plugins.
 */
val app: Requests
    get() = CloudStreamRuntimeHost.niceHttpClient
