package com.lagradost.cloudstream3.mvvm

import android.util.Log
import kotlinx.coroutines.CancellationException

fun logError(throwable: Throwable) {
    Log.w("CloudStreamMvvm", throwable.message ?: throwable.javaClass.simpleName, throwable)
}

inline fun <T> normalSafeApiCall(work: () -> T?): T? {
    return try {
        work()
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        logError(t)
        null
    }
}

suspend inline fun <T> suspendSafeApiCall(crossinline work: suspend () -> T?): T? {
    return try {
        work()
    } catch (ce: CancellationException) {
        throw ce
    } catch (t: Throwable) {
        logError(t)
        null
    }
}
