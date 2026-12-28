package io.github.tomasmendes94.everything.feature.passwords.ui

import android.view.View
import android.view.Window
import android.view.WindowManager.LayoutParams.FLAG_SECURE
import android.view.inputmethod.EditorInfo
import androidx.activity.compose.LocalActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.imePadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.InterceptPlatformTextInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.PlatformTextInputMethodRequest
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import io.github.tomasmendes94.everything.core.vault.Vault
import io.github.tomasmendes94.everything.core.vault.VaultState
import java.util.WeakHashMap
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.launch

/** To be called when you type: that is use of the vault too, and it does not touch the screen of T. */
internal val LocalUsed = staticCompositionLocalOf<() -> Unit> { {} }

/**
 * Around everything that shows something of the vault. The screen stays out of screenshots and of the list of recent apps (a dialog on it takes that
 * over), no other app can draw over it, another password manager is not offered its fields, and the keyboard is asked not to learn from what you type.
 */
@OptIn(ExperimentalComposeUiApi::class)
@Composable
internal fun Safe(vault: Vault, content: @Composable () -> Unit) {
    val window = LocalActivity.current?.window
    val view = LocalView.current
    DisposableEffect(window, view) {
        if (window != null) hide(window, view)
        onDispose { if (window != null) show(window, view) }
    }
    LaunchedEffect(vault) { vault.used() }
    CompositionLocalProvider(LocalUsed provides vault::used) {
        InterceptPlatformTextInput(
            interceptor = { request, next ->
                next.startInputMethod(
                    PlatformTextInputMethodRequest { info ->
                        request.createInputConnection(info).also { info.imeOptions = info.imeOptions or EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING }
                    },
                )
            },
        ) {
            Box(
                Modifier.imePadding().pointerInput(vault) {
                    awaitPointerEventScope {
                        while (true) if (awaitPointerEvent(PointerEventPass.Initial).type == PointerEventType.Press) vault.used()
                    }
                },
            ) { content() }
        }
    }
}

private class Hidden(val autofill: Int, var screens: Int = 0)

/** Two screens are there at the same time while one slides over the other. Only used on the main thread. */
private val hidden = WeakHashMap<Window, Hidden>()

private fun hide(window: Window, view: View) {
    val now = hidden.getOrPut(window) { Hidden(view.importantForAutofill) }
    if (now.screens++ > 0) return
    if (!screenshotsAllowed()) window.addFlags(FLAG_SECURE)
    window.setHideOverlayWindows(true)
    // For views. Compose does not look at this for its own fields: TApp switches those off, for all of T.
    view.importantForAutofill = View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS
}

private fun show(window: Window, view: View) {
    val now = hidden[window] ?: return
    if (--now.screens > 0) return
    hidden -= window
    window.clearFlags(FLAG_SECURE)
    window.setHideOverlayWindows(false)
    view.importantForAutofill = now.autofill
}

/** Holds something that was typed or opened, in more than one place. */
internal interface Clearable {
    fun clear()
}

/**
 * What you typed or opened on a screen. It survives turning the device, but not the end of T: it is only in memory, because what `rememberSaveable`
 * keeps, Android can write to disk. When the vault is locked or opened, all of it goes, also of a screen that lies under another one.
 */
internal class Kept : ViewModel() {
    private class Value(val value: Any?, val make: () -> Any?)

    private var phase: Any? = null
    private var follower: Job? = null
    private val values = HashMap<String, Value>()
    private val lasting = HashMap<String, Any?>()

    /** Goes up each time that everything was dropped. */
    var round by mutableIntStateOf(0)
        private set

    /** From now on, whether the screen is drawn or not. */
    fun follow(states: StateFlow<VaultState>, scope: CoroutineScope = viewModelScope) {
        enter(phase(states.value))
        if (follower == null) follower = scope.launch { states.collect { enter(phase(it)) } }
    }

    private fun enter(new: Any) {
        if (new == phase) return
        phase = new
        round++
        // Also in the objects themselves: a screen that is not drawn at the moment still holds them, and so does work that goes on.
        values.values.forEach { (it.value as? Clearable)?.clear() ?: (it.value as? MutableState<*>)?.let { state -> reset(state, it.make) } }
        values.clear()
    }

    @Suppress("UNCHECKED_CAST")
    private fun reset(state: MutableState<*>, make: () -> Any?) {
        (state as MutableState<Any?>).value = (make() as MutableState<Any?>).value
    }

    @Suppress("UNCHECKED_CAST")
    fun <T> get(name: String, make: () -> T): T = values.getOrPut(name) { Value(make(), make) }.value as T

    @Suppress("UNCHECKED_CAST")
    fun <T> lasting(name: String, make: () -> T): T = lasting.getOrPut(name, make) as T
}

private fun phase(state: VaultState): Any = state::class

/** Like `remember`, but see [Kept]. */
@Composable
internal fun <T> kept(name: String, make: () -> T): T {
    val kept = viewModel<Kept>()
    return remember(kept.round, name) { kept.get(name, make) }
}

/** Like [kept], but it stays when the vault locks. Never for anything out of the vault. */
@Composable
internal fun <T> keptThroughLock(name: String, make: () -> T): T {
    val kept = viewModel<Kept>()
    return remember(name) { kept.lasting(name, make) }
}

/** For work that has to go on when you turn the device. */
@Composable
internal fun keptScope(): CoroutineScope = viewModel<Kept>().viewModelScope

/** What holds on every screen, for as long as the vault stays open, or stays locked. Only in memory. */
internal class ThisTime(states: Flow<VaultState>, scope: CoroutineScope) {
    /** "Do this later" about the new master password after the recovery code. */
    val later = MutableStateFlow(false)

    /** The fingerprint prompt came by itself. */
    @Volatile var asked = false

    init {
        scope.launch {
            states.collect { state ->
                if (state is VaultState.Open) asked = false else later.value = false
            }
        }
    }
}
