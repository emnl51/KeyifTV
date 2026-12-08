package com.lagradost.cloudstream3

import android.content.Context
import android.content.SharedPreferences
import com.keyif.tv.cloudstream.CloudStreamRuntimeHost
import com.lagradost.cloudstream3.utils.AppUtils

/**
 * Minimal compatibility shim for CloudStream's AcraApplication key-value helpers (`getKey`/`setKey`).
 * Stores per-plugin preferences safely inside a dedicated SharedPreferences file.
 */
open class AcraApplication {
    companion object {
        private const val PREFS_NAME = "cloudstream_plugin_keys"

        val context: Context?
            get() = CloudStreamRuntimeHost.getContextOrNull()

        private fun prefs(): SharedPreferences? {
            return context?.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
        }

        private fun fullKey(folder: String, path: String): String =
            if (folder.isBlank()) path else "$folder/$path"

        fun <T> getKey(path: String, defVal: T? = null): T? =
            getKey(folder = "", path = path, defVal = defVal)

        @Suppress("UNCHECKED_CAST")
        fun <T> getKey(folder: String, path: String, defVal: T? = null): T? {
            val sp = prefs() ?: return defVal
            val key = fullKey(folder, path)
            if (!sp.contains(key)) return defVal
            val all = sp.all
            return when (val raw = all[key]) {
                null -> defVal
                else -> (raw as? T) ?: defVal
            }
        }

        inline fun <reified T : Any> getKey(path: String): T? =
            getKey<T>(folder = "", path = path, defVal = null)

        inline fun <reified T : Any> getKey(folder: String, path: String): T? {
            val sp = prefsForExternal() ?: return null
            val key = if (folder.isBlank()) path else "$folder/$path"
            if (!sp.contains(key)) return null
            val raw = sp.all[key] ?: return null
            if (raw is T) return raw
            if (raw is String) {
                return AppUtils.tryParseJson<T>(raw)
            }
            return null
        }

        @PublishedApi
        internal fun prefsForExternal(): SharedPreferences? = prefs()

        fun <T> setKey(path: String, value: T) {
            setKey(folder = "", path = path, value = value)
        }

        fun <T> setKey(folder: String, path: String, value: T) {
            val sp = prefs() ?: return
            val key = fullKey(folder, path)
            val editor = sp.edit()
            when (value) {
                null -> editor.remove(key)
                is String -> editor.putString(key, value)
                is Int -> editor.putInt(key, value)
                is Long -> editor.putLong(key, value)
                is Float -> editor.putFloat(key, value)
                is Boolean -> editor.putBoolean(key, value)
                else -> editor.putString(key, CloudStreamRuntimeHost.jacksonMapper.writeValueAsString(value))
            }
            editor.apply()
        }

        fun removeKey(path: String) {
            removeKey(folder = "", path = path)
        }

        fun removeKey(folder: String, path: String) {
            prefs()?.edit()?.remove(fullKey(folder, path))?.apply()
        }

        fun removeKeys(folder: String): Int {
            val sp = prefs() ?: return 0
            val prefix = "$folder/"
            val matching = sp.all.keys.filter { it.startsWith(prefix) }
            if (matching.isEmpty()) return 0
            val editor = sp.edit()
            matching.forEach { editor.remove(it) }
            editor.apply()
            return matching.size
        }
    }
}
