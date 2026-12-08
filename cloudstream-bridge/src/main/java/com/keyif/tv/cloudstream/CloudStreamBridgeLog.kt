package com.keyif.tv.cloudstream

import android.util.Log

/**
 * Safe logging wrapper so diagnostic logs work under Android/Robolectric Logcat
 * while remaining non-fatal in plain JVM unit tests.
 */
internal object BridgeLog {
    fun d(tag: String, message: String) {
        try {
            Log.d(tag, message)
        } catch (_: Throwable) {
        }
    }

    fun w(tag: String, message: String, tr: Throwable? = null) {
        try {
            if (tr != null) Log.w(tag, message, tr) else Log.w(tag, message)
        } catch (_: Throwable) {
        }
    }

    fun e(tag: String, message: String, tr: Throwable? = null) {
        try {
            if (tr != null) Log.e(tag, message, tr) else Log.e(tag, message)
        } catch (_: Throwable) {
        }
    }
}
