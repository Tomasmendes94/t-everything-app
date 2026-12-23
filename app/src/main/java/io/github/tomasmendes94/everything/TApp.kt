package io.github.tomasmendes94.everything

import android.app.Application
import io.github.tomasmendes94.everything.update.UpdateWorker
import io.github.tomasmendes94.everything.update.Updater

class TApp : Application() {
    val updater by lazy { Updater(this) }

    override fun onCreate() {
        super.onCreate()
        // A debug build has another ID and key, so a release could never install over it.
        if (!BuildConfig.DEBUG) UpdateWorker.scheduleDaily(this)
    }
}
