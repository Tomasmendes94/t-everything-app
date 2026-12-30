package io.github.tomasmendes94.everything.feature.passwords.autofill

import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Bundle
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.service.autofill.InlinePresentation
import android.service.autofill.SaveInfo
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.view.inputmethod.InlineSuggestionsRequest
import android.widget.RemoteViews
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import androidx.compose.ui.graphics.toArgb
import androidx.core.net.toUri
import io.github.tomasmendes94.everything.core.ui.Palette
import io.github.tomasmendes94.everything.core.ui.TIcons
import io.github.tomasmendes94.everything.core.vault.Login
import io.github.tomasmendes94.everything.core.vault.Saved
import io.github.tomasmendes94.everything.feature.passwords.R
import io.github.tomasmendes94.everything.feature.passwords.domain.name
import java.util.UUID
import java.util.regex.Pattern

/** What T's own activity has to do. */
internal enum class Errand { UNLOCK, FILL, CHOOSE, NEW_PASSWORD, SAVE }

/**
 * An answer to Android. No password is in it: a suggestion opens T's activity, which looks whether the vault is open and takes the login as it is at
 * that moment. Android keeps an answer for as long as the page is there, also when the vault has locked or the password has changed since.
 */
internal class Offers(private val context: Context, private val target: Target, private val inline: InlineSuggestionsRequest?) {
    private val response = FillResponse.Builder()
    private var count = 0

    fun login(saved: Saved, login: Login) =
        add(target.forLogin, login.username.ifBlank { login.name }, login.name.takeIf { it != login.username } ?: "T", context.errand(Errand.FILL, target) { putString("id", saved.id) })

    fun unlock() = add(target.forLogin, "Unlock T", "To fill in your login", context.errand(Errand.UNLOCK, target))

    fun choose() = add(target.forLogin, "Choose a login", "From all that T has", context.errand(Errand.CHOOSE, target))

    fun newPassword() = add(target.new, "New strong password", "T makes it and keeps it", context.errand(Errand.NEW_PASSWORD, target))

    /** How many suggestions the keyboard has room for. Null when they do not go there, but in a list under the field. */
    val chips get() = inline?.takeIf { it.inlinePresentationSpecs.isNotEmpty() }?.maxSuggestionCount?.takeIf { it > 0 }

    @Suppress("DEPRECATION") // the new way is from API 33
    private fun add(fields: List<AutofillId>, title: String, detail: String, open: PendingIntent) {
        if (fields.isEmpty()) return
        val row = RemoteViews(context.packageName, R.layout.autofill_suggestion).apply {
            setTextViewText(R.id.title, title)
            setTextViewText(R.id.detail, detail)
        }
        val chip = chip(title, detail)
        val dataset = Dataset.Builder()
        // Android leaves out what does not start with what is typed. It does not know what this will be, so it stays.
        fields.forEach { if (chip == null) dataset.setValue(it, null, ANYTHING, row) else dataset.setValue(it, null, ANYTHING, row, chip) }
        response.addDataset(dataset.setAuthentication(open.intentSender).build())
        count++
    }

    /** For above the keyboard, if it can show that. */
    @Suppress("RestrictedApi") // what the documentation says to use
    private fun chip(title: String, detail: String): InlinePresentation? {
        val specs = inline?.inlinePresentationSpecs?.takeIf { it.isNotEmpty() } ?: return null
        val spec = specs[count.coerceAtMost(specs.lastIndex)]
        if (UiVersions.INLINE_UI_VERSION_1 !in UiVersions.getVersions(spec.style)) return null
        val about = PendingIntent.getActivity(context, 0, context.packageManager.getLaunchIntentForPackage(context.packageName) ?: Intent(), PendingIntent.FLAG_IMMUTABLE)
        val content = InlineSuggestionUi.newContentBuilder(about).setTitle(title).setSubtitle(detail).setContentDescription("$title, $detail")
            .setStartIcon(Icon.createWithResource(context, TIcons.Key).setTint(Palette.Navy.toArgb())).build()
        return InlinePresentation(content.slice, spec, false)
    }

    /** Null when there is nothing to offer and nothing to save. */
    fun build(): FillResponse? {
        val save = saveInfo()
        if (count == 0 && save == null) return null
        if (save != null) response.setSaveInfo(save)
        return response.build()
    }

    /** When Android has to ask whether T should save. Not when the owner could never find the login back there: see [Asker.known]. */
    private fun saveInfo(): SaveInfo? {
        if (!target.asker.known) return null
        val password = target.new.firstOrNull() ?: target.password
        if (password == null) {
            // The password comes on the next page. Android then gives T this page too.
            val username = target.username ?: return null
            return SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_USERNAME, arrayOf(username)).setFlags(SaveInfo.FLAG_DELAY_SAVE).build()
        }
        val more = listOfNotNull(target.username) + target.new.drop(1)
        return SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_USERNAME or SaveInfo.SAVE_DATA_TYPE_PASSWORD, arrayOf(password)).apply {
            if (more.isNotEmpty()) setOptionalIds(more.toTypedArray())
            // Many apps have one activity for everything: then the end of the login is that its fields are gone. A browser says it itself.
            if (target.asker is AppAsker) setFlags(SaveInfo.FLAG_SAVE_ON_ALL_VIEWS_INVISIBLE)
        }.build()
    }

    private companion object {
        val ANYTHING: Pattern = Pattern.compile("(?s).*")
    }
}

/** How many of [fitting] logins to offer, best first, and whether "Choose a login" comes after them. [chips]: see [Offers.chips]. */
internal fun roomFor(fitting: Int, chips: Int?): Pair<Int, Boolean> = when {
    chips == null -> fitting.coerceAtMost(MOST_OFFERS) to true
    // Only room for one: what fits is better than a list.
    chips == 1 && fitting > 0 -> 1 to false
    else -> fitting.coerceAtMost(MOST_OFFERS).coerceAtMost(chips - 1) to true
}

private const val MOST_OFFERS = 5

/** Nobody can add anything to it. All that the activity gets to know comes from T itself. */
internal fun Context.errand(errand: Errand, target: Target?, more: Bundle.() -> Unit = {}): PendingIntent {
    val intent = Intent(this, AutofillActivity::class.java).putExtra("errand", errand.name).putExtras(Bundle().apply(more)).apply { if (target != null) putExtra("target", target.bundle()) }
        // Android takes two intents for the same one when they only differ in their extras.
        .setIdentifier(UUID.randomUUID().toString())
    return PendingIntent.getActivity(this, 0, intent, PendingIntent.FLAG_IMMUTABLE)
}

/** What the activity gives back: values for exactly these fields, for once. Otherwise Android would keep them as the new suggestion, password included. Null for no values: Android does not take that. */
internal fun Context.filledIn(values: List<Pair<AutofillId, String>>): Intent? {
    if (values.isEmpty()) return null
    @Suppress("DEPRECATION") // the new one is from API 33
    val dataset = Dataset.Builder(RemoteViews(packageName, R.layout.autofill_suggestion))
    values.forEach { (id, value) -> dataset.setValue(id, AutofillValue.forText(value)) }
    return Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, dataset.build()).putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT_EPHEMERAL_DATASET, true)
}

/** What [login] has for the fields of this target. */
internal fun Target.valuesOf(login: Login): List<Pair<AutofillId, String>> =
    listOfNotNull(username?.to(login.username), password?.to(login.password)).filter { it.second.isNotEmpty() }

/** Android's setting with the apps that can fill in. */
internal fun Context.autofillSetting() = Intent(android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE, "package:$packageName".toUri())
