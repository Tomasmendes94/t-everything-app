package io.github.tomasmendes94.everything.layout

import android.content.Context
import androidx.core.content.edit
import io.github.tomasmendes94.everything.core.data.Cloud
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

/**
 * The [Layout] of this device. The phone and the tablet each have their own, because what fits on one does not on the other.
 * Both are in the cloud, so that a new device starts with the one of its kind, and you can copy the other one.
 */
class LayoutStore(context: Context, private val cloud: Cloud, scope: CoroutineScope, modules: List<String>) {
    private val prefs = context.getSharedPreferences("layout", Context.MODE_PRIVATE)
    private val module = cloud.module("home")
    private val isTablet = context.resources.configuration.smallestScreenWidthDp >= 600
    private val mine = if (isTablet) "tablet" else "phone"

    /** What the other device is called. */
    val otherName = if (isTablet) "phone" else "tablet"

    private val saved = prefs.getString(LAYOUT, null)?.let(Layout::from)
    private val _layout = MutableStateFlow(saved ?: Layout.first(modules))
    val layout: StateFlow<Layout> = _layout.asStateFlow()

    private val synced = module.settings.stateIn(scope, SharingStarted.Eagerly, null)

    /** The layout of the other device, when it has one. */
    val other: StateFlow<Layout?> = synced.map { it?.get(otherName).asLayout() }.stateIn(scope, SharingStarted.Eagerly, null)

    init {
        scope.launch {
            // Only for a device that has none: after that, what you do here counts.
            synced.collect { all -> if (!prefs.contains(LAYOUT)) all?.get(mine).asLayout()?.let(::keep) }
        }
    }

    fun change(how: Layout.() -> Layout) {
        val old = layout.value
        val new = old.how()
        if (new == old) return
        keep(new)
        if (cloud.account.email.value != null) module.saveSettings(mine to new.toJson())
    }

    /** The bubble stays as it is here: it needs a permission that each device gives by itself. */
    fun copyOther() = other.value?.let { other -> change { other.copy(bubble = bubble) } }

    private fun keep(new: Layout) {
        prefs.edit { putString(LAYOUT, new.toJson()) }
        _layout.value = new
    }

    private fun Any?.asLayout() = (this as? String)?.let(Layout::from)

    private companion object {
        const val LAYOUT = "layout"
    }
}
