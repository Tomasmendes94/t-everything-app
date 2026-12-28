package io.github.tomasmendes94.everything.feature.passwords.autofill

import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import io.github.tomasmendes94.everything.core.vault.VaultState
import io.github.tomasmendes94.everything.feature.passwords.PasswordsModule
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.time.Duration.Companion.seconds

/** Android asks here for suggestions when you tap a field in another app. Nothing about that goes into a log, also not when something fails. */
class TAutofillService : AutofillService() {
    private val module by lazy { PasswordsModule.current() }
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    override fun onDestroy() {
        super.onDestroy()
        scope.cancel()
    }

    override fun onFillRequest(request: FillRequest, cancellationSignal: CancellationSignal, callback: FillCallback) {
        val work = scope.launch {
            val answer = try {
                answer(request)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            callback.onSuccess(answer)
        }
        cancellationSignal.setOnCancelListener { work.cancel() }
    }

    private suspend fun answer(request: FillRequest): FillResponse? {
        val structure = request.fillContexts.last().structure
        val app = structure.activityComponent.packageName
        if (app == packageName) return null
        val screen = structure.read()
        // The address bar of a browser is not on any site.
        val fields = screen.fields.filter { app !in BROWSERS || it.origin != null || it.focused }
        val form = formIn(fields) ?: return null
        val target = Target(
            asker(app, form.fields.first().origin) ?: return null,
            form.username?.let(screen::id), form.password?.let(screen::id), form.new.map(screen::id),
        )
        val offers = Offers(this, target, request.inlineSuggestionsRequest)

        val vault = module.vault
        // T may have been started for this, and a busy phone takes a while. Android waits five seconds.
        val state = withTimeoutOrNull(3.seconds) { vault.state.first { it != VaultState.Looking } }
        if (state !is VaultState.Open && state !is VaultState.Locked) return null
        val found = if (state is VaultState.Open) {
            module.autofill.sync(WHEN_OPEN)
            module.autofill.matches(target.asker, WHEN_OPEN)
        } else null
        // It can have locked in the meantime.
        if (found == null || vault.state.value !is VaultState.Open) offers.unlock()
        else {
            // One with two versions is not offered: T does not know which is right.
            val good = found.mapNotNull { saved -> saved.versions.singleOrNull()?.login?.let { saved to it } }.filter { (_, login) -> target.valuesOf(login).isNotEmpty() }
            val (count, choose) = roomFor(good.size, offers.chips)
            good.take(count).forEach { (saved, login) -> offers.login(saved, login) }
            if (choose) offers.choose()
        }
        if (target.asker.known) offers.newPassword()
        return offers.build()
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val typed = try {
            typed(request)
        } catch (_: Exception) {
            null
        }
        // Android has asked already, so from here on it is T's own screen that says what happens.
        if (typed == null) callback.onSuccess() else callback.onSuccess(errand(Errand.SAVE, null) { putString("typed", module.autofill.keep(typed)) }.intentSender)
    }

    private fun typed(request: SaveRequest): Typed? {
        val structures = request.fillContexts.map { it.structure }
        structures.indices.reversed().forEach { i ->
            val app = structures[i].activityComponent.packageName
            if (app == packageName) return null
            val form = typedIn(structures[i].read().fields) ?: return@forEach
            val origin = form.fields.first().origin
            val asker = asker(app, origin)?.takeIf { it.known } ?: return null
            // In a login of two pages the username is on the one before.
            val username = form.username?.value?.ifBlank { null } ?: structures.take(i).reversed().filter { it.activityComponent.packageName == app }
                .firstNotNullOfOrNull { usernameIn(it.read().fields, origin) }
            return Typed(asker, username.orEmpty().trim(), form.typedPassword ?: return null)
        }
        return null
    }
}

/** How long to wait for news while a field waits. */
internal val WHEN_OPEN = 1.5.seconds
internal val WHEN_UNLOCKED = 3.seconds
