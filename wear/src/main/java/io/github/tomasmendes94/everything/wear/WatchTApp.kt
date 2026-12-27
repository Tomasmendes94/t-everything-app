package io.github.tomasmendes94.everything.wear

import android.app.Application
import android.content.Context
import android.util.Log
import kotlinx.coroutines.CoroutineExceptionHandler
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob

class WatchTApp : Application() {
    /** A failure is logged and does not close T: if it crashed on every start, no update could fix it. */
    private val scope = CoroutineScope(
        SupervisorJob() + Dispatchers.Default + CoroutineExceptionHandler { _, e -> Log.e("T", "Background work failed", e) },
    )

    val phone by lazy { Phone(this, scope) }
    val updates by lazy { Updates(this, scope, phone) }

    override fun onCreate() {
        super.onCreate()
        phone.hello()
    }
}

val Context.watchT: WatchTApp get() = applicationContext as WatchTApp
