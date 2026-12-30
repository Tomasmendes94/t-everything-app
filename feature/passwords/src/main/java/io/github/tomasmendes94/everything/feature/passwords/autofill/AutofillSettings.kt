package io.github.tomasmendes94.everything.feature.passwords.autofill

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.view.autofill.AutofillManager
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.net.toUri
import androidx.lifecycle.compose.LifecycleResumeEffect
import io.github.tomasmendes94.everything.core.ui.Rule
import io.github.tomasmendes94.everything.core.ui.StatusRow
import io.github.tomasmendes94.everything.feature.passwords.ui.Section
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

private class Status(val on: Boolean, /** By package: whether it lets another app fill in, or null when it does not say. Only those that are there. */ val chrome: Map<String, Boolean?>)

private val CHROMES = mapOf("com.android.chrome" to "Chrome", "com.chrome.beta" to "Chrome Beta")

/** Whether T can fill in other apps, and in Chrome, which has a setting of its own. */
@Composable
internal fun AutofillSettings() {
    val context = LocalContext.current
    var looks by remember { mutableIntStateOf(0) }
    // Again after you come back from the settings.
    LifecycleResumeEffect(Unit) {
        looks++
        onPauseOrDispose { }
    }
    val status by produceState<Status?>(null, looks) { value = withContext(Dispatchers.IO) { context.autofillStatus() } }
    val now = status ?: return
    Section("Filling in other apps") {
        Rule()
        StatusRow(now.on, "T fills in your logins", "Another app does that now, or none", { context.open(context.autofillSetting()) }, "In apps, and in browsers that allow it")
        now.chrome.forEach { (app, on) ->
            Rule()
            StatusRow(
                on == true, CHROMES.getValue(app), if (on == null) "This version does not say whether it lets T fill in. Is there an update?" else "Choose “Autofill using another service”",
                { context.open(chromeSetting(app)) }, "It lets T fill in",
            )
        }
    }
}

private fun Context.autofillStatus() = Status(
    getSystemService(AutofillManager::class.java)?.hasEnabledAutofillServices() == true,
    CHROMES.keys.filter { packageManager.getLaunchIntentForPackage(it) != null }.associateWith(::letsOthersFillIn),
)

/** See https://developer.android.com/identity/autofill/autofill-services#chrome */
private fun Context.letsOthersFillIn(chrome: String): Boolean? = try {
    val column = "autofill_third_party_state"
    contentResolver.query("content://$chrome.AutofillThirdPartyModeContentProvider/autofill_third_party_mode".toUri(), arrayOf(column), null, null, null)?.use {
        val at = it.getColumnIndex(column)
        if (at >= 0 && it.moveToFirst()) it.getInt(at) != 0 else null
    }
} catch (_: RuntimeException) { // not there, or closed to T
    null
}

private fun chromeSetting(chrome: String) = Intent(Intent.ACTION_APPLICATION_PREFERENCES)
    .addCategory(Intent.CATEGORY_DEFAULT).addCategory(Intent.CATEGORY_APP_BROWSER).addCategory(Intent.CATEGORY_PREFERENCE).setPackage(chrome)

internal fun Context.open(setting: Intent) = try {
    startActivity(setting)
} catch (_: ActivityNotFoundException) { // an older Chrome has no such screen
    setting.`package`?.let(packageManager::getLaunchIntentForPackage)?.let(::startActivity) ?: Unit
}
