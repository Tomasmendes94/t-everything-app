package io.github.tomasmendes94.everything

import android.app.Application
import android.content.res.Configuration
import android.util.Log
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import io.github.tomasmendes94.everything.bubble.BubbleOverlay
import io.github.tomasmendes94.everything.core.data.Cloud
import io.github.tomasmendes94.everything.core.push.PushHost
import io.github.tomasmendes94.everything.core.push.PushReceiver
import io.github.tomasmendes94.everything.core.reminders.Reminders
import io.github.tomasmendes94.everything.core.reminders.RemindersHost
import io.github.tomasmendes94.everything.core.watch.CaloriesForWatch
import io.github.tomasmendes94.everything.core.watch.MoneyForWatch
import io.github.tomasmendes94.everything.feature.audiobooks.AudiobooksModule
import io.github.tomasmendes94.everything.feature.audiobooks.player.AudiobooksHost
import io.github.tomasmendes94.everything.feature.books.BooksModule
import io.github.tomasmendes94.everything.feature.books.reader.BooksHost
import io.github.tomasmendes94.everything.feature.codes.CodesHost
import io.github.tomasmendes94.everything.feature.codes.CodesModule
import io.github.tomasmendes94.everything.feature.money.MoneyHost
import io.github.tomasmendes94.everything.feature.money.MoneyModule
import io.github.tomasmendes94.everything.layout.LayoutStore
import io.github.tomasmendes94.everything.update.UpdateWorker
import io.github.tomasmendes94.everything.update.Updater
import io.github.tomasmendes94.everything.watch.WatchHost
import io.github.tomasmendes94.everything.watch.WatchLink
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class TApp : Application(), RemindersHost, WatchHost, AudiobooksHost, BooksHost, MoneyHost, PushHost, CodesHost {
    /**
     * For work that must outlive a screen. A failure there is logged and does not close T: if T crashed
     * every time it starts, it could not install the update that fixes it.
     */
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.e("T", "Background work failed", e) },
    )

    val updater by lazy { Updater(this) }
    val cloud by lazy { Cloud(this) }
    val modules by lazy { createModules(this, cloud, scope) }
    /** The modules you can arrange: those with a screen. */
    val placed by lazy { modules.filter { it.place != null } }
    val layout by lazy { LayoutStore(this, cloud, scope, placed.map { it.id }) }
    val bubble by lazy { BubbleOverlay(this) }
    override val reminders by lazy { Reminders(this, scope, modules) }
    override val watchLink by lazy { WatchLink(this, scope, modules.filterIsInstance<CaloriesForWatch>().single(), modules.filterIsInstance<MoneyForWatch>().single()) }
    override val audiobookPlayer get() = modules.filterIsInstance<AudiobooksModule>().single().player
    override val bookStore get() = modules.filterIsInstance<BooksModule>().single().store
    override val pushReceivers get() = modules.filterIsInstance<PushReceiver>()
    override val codes get() = modules.filterIsInstance<CodesModule>().single()
    override val money get() = modules.filterIsInstance<MoneyModule>().single()

    override fun onCreate() {
        super.onCreate()
        // Otherwise the password manager of Android hears of every field, also of the master password: Compose tells it, whatever a screen says. Only here,
        // before anything is drawn: when it changes later, TalkBack no longer finds what is on the screen.
        @OptIn(ExperimentalComposeUiApi::class)
        ComposeUiFlags.isSemanticAutofillEnabled = false
        // A debug build has another ID and key, so a release could never install over it.
        if (!BuildConfig.DEBUG) UpdateWorker.scheduleDaily(this)
        reminders.start()
        watchLink.start()
        scope.launch { publishShortcuts(this@TApp, modules) }
        scope.launch(Dispatchers.Main) { layout.layout.map { it.bubble }.distinctUntilChanged().collect { bubble.refresh() } }
    }

    /** The screen was turned, or folded. */
    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        bubble.refresh()
    }
}
