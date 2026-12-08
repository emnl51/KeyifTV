package com.keyif.tv.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.SavedStateHandle
import androidx.navigation.NavBackStackEntry
import kotlinx.coroutines.delay
import kotlinx.coroutines.yield

internal const val SAVED_RETURN_FOCUS_KEY = "tv_return_focus_key"

@Stable
class TvFocusReturnController(
    private val savedStateHandle: SavedStateHandle?
) {
    var pendingRestoreKey by mutableStateOf<String?>(
        savedStateHandle?.get<String>(SAVED_RETURN_FOCUS_KEY)
    )
        private set

    fun saveReturnKey(key: String?) {
        if (key.isNullOrBlank()) return
        savedStateHandle?.set(SAVED_RETURN_FOCUS_KEY, key)
    }

    fun syncFromSavedState() {
        pendingRestoreKey = savedStateHandle?.get<String>(SAVED_RETURN_FOCUS_KEY)
    }

    fun consumeIfMatches(key: String) {
        if (pendingRestoreKey == key) {
            pendingRestoreKey = null
        }
        if (savedStateHandle?.get<String>(SAVED_RETURN_FOCUS_KEY) == key) {
            savedStateHandle.remove<String>(SAVED_RETURN_FOCUS_KEY)
        }
    }

    fun clear() {
        pendingRestoreKey = null
        savedStateHandle?.remove<String>(SAVED_RETURN_FOCUS_KEY)
    }
}

val LocalTvFocusReturnController = compositionLocalOf<TvFocusReturnController?> { null }

@Composable
fun ProvideTvFocusReturnHost(
    backStackEntry: NavBackStackEntry,
    content: @Composable () -> Unit
) {
    val controller = remember(backStackEntry) {
        TvFocusReturnController(backStackEntry.savedStateHandle)
    }

    DisposableEffect(backStackEntry, controller) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_START || event == Lifecycle.Event.ON_RESUME) {
                controller.syncFromSavedState()
            }
        }
        backStackEntry.lifecycle.addObserver(observer)
        onDispose {
            backStackEntry.lifecycle.removeObserver(observer)
        }
    }

    LaunchedEffect(controller, controller.pendingRestoreKey) {
        if (controller.pendingRestoreKey != null) {
            delay(900L)
            if (controller.pendingRestoreKey != null) {
                controller.clear()
            }
        }
    }

    CompositionLocalProvider(
        LocalTvFocusReturnController provides controller,
        content = content
    )
}

@Composable
internal fun rememberFocusRestoreClick(
    restoreKey: String?,
    onClick: () -> Unit
): () -> Unit {
    val controller = LocalTvFocusReturnController.current
    return remember(controller, restoreKey, onClick) {
        {
            controller?.saveReturnKey(restoreKey)
            onClick()
        }
    }
}

fun Modifier.tvFocusRestoreTarget(restoreKey: String?): Modifier = composed {
    if (restoreKey.isNullOrBlank()) {
        return@composed this
    }
    val controller = LocalTvFocusReturnController.current
    val focusRequester = remember(restoreKey) { FocusRequester() }
    var hasFocus by remember(restoreKey) { mutableStateOf(false) }

    LaunchedEffect(controller, restoreKey, controller?.pendingRestoreKey) {
        if (controller != null && controller.pendingRestoreKey == restoreKey) {
            yield()
            runCatching { focusRequester.requestFocus() }
            if (!hasFocus) {
                delay(60L)
                runCatching { focusRequester.requestFocus() }
            }
            controller.consumeIfMatches(restoreKey)
        }
    }

    this
        .focusRequester(focusRequester)
        .onFocusChanged { hasFocus = it.hasFocus }
}
