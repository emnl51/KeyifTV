package com.lagradost.cloudstream3

import android.content.Context

/**
 * Compatibility alias for CloudStream 4.5+ plugins referencing `CloudStreamApp`
 * instead of `AcraApplication`.
 */
open class CloudStreamApp : AcraApplication() {
    companion object {
        val context: Context?
            get() = AcraApplication.context

        fun <T> getKey(path: String, defVal: T? = null): T? =
            AcraApplication.getKey(path = path, defVal = defVal)

        fun <T> getKey(folder: String, path: String, defVal: T? = null): T? =
            AcraApplication.getKey(folder = folder, path = path, defVal = defVal)

        inline fun <reified T : Any> getKey(path: String): T? =
            AcraApplication.getKey<T>(path = path)

        inline fun <reified T : Any> getKey(folder: String, path: String): T? =
            AcraApplication.getKey<T>(folder = folder, path = path)

        fun <T> setKey(path: String, value: T) {
            AcraApplication.setKey(path = path, value = value)
        }

        fun <T> setKey(folder: String, path: String, value: T) {
            AcraApplication.setKey(folder = folder, path = path, value = value)
        }

        fun removeKey(path: String) {
            AcraApplication.removeKey(path = path)
        }

        fun removeKey(folder: String, path: String) {
            AcraApplication.removeKey(folder = folder, path = path)
        }

        fun removeKeys(folder: String): Int =
            AcraApplication.removeKeys(folder = folder)
    }
}
