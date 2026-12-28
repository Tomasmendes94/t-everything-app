package io.github.tomasmendes94.everything.feature.diet.data

import android.content.Context
import android.util.Log
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.OutOfQuotaPolicy
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import io.github.tomasmendes94.everything.core.ai.AiException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.withTimeoutOrNull
import java.time.LocalDate
import java.util.concurrent.TimeUnit
import kotlin.time.Duration.Companion.seconds

/** Estimates meals that were saved without waiting for the AI, also when T is closed. */
class Estimates(private val context: Context, private val repository: DietRepository, private val photos: MealPhotos, private val coach: Coach) {
    init {
        EstimateWorker.connected.complete(this)
    }

    /** Asks what [meal], which is saved already, still waits for. Harmless when that is being asked already. */
    fun start(meal: Meal) {
        val ask = meal.ask?.takeIf { !it.failed } ?: return
        // The photo is on the device that took it, so only that one can ask.
        if (ask.photo && !photos.has(meal.id)) return
        WorkManager.getInstance(context).enqueueUniqueWork(
            "estimate-${ask.id}",
            ExistingWorkPolicy.KEEP,
            OneTimeWorkRequestBuilder<EstimateWorker>()
                .setInputData(workDataOf(EstimateWorker.DATE to meal.date.toString(), EstimateWorker.MEAL to meal.id, EstimateWorker.ASK to ask.id))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .setExpedited(OutOfQuotaPolicy.RUN_AS_NON_EXPEDITED_WORK_REQUEST)
                .setBackoffCriteria(BackoffPolicy.EXPONENTIAL, 15, TimeUnit.SECONDS)
                .build(),
        )
    }

    /** False when it is worth another try. After the [lastTry] the meal says that it did not work. */
    internal suspend fun answer(date: LocalDate, mealId: String, askId: String, lastTry: Boolean): Boolean {
        // Null when signed out, or when the meals do not load.
        val waiting = withTimeoutOrNull(10.seconds) { repository.waiting(date, mealId, askId) } ?: return lastTry
        // Deleted, or changed so that this answer no longer counts.
        val ask = waiting.firstOrNull()?.ask ?: return true
        val foods = try {
            if (ask.photo) photos.jpeg(mealId)?.let { coach.estimateMeal(it, ask.typed, ask.note) } else coach.estimateMeal(ask.typed)
        } catch (e: AiException) {
            Log.i("Estimates", "No estimate yet", e)
            if (!lastTry) return false
            null
        }
        // Read again, because you may have changed the meal while the AI was busy.
        withTimeoutOrNull(10.seconds) { repository.saveEstimate(date, mealId, askId, foods) } ?: return lastTry
        // Android may stop T after this, and the other device should not have to wait until it is opened again.
        withTimeoutOrNull(20.seconds) { repository.sendChanges() }
        return true
    }
}

internal class EstimateWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {
    override suspend fun doWork(): Result {
        val done = connected.await().answer(
            LocalDate.parse(inputData.getString(DATE)), checkNotNull(inputData.getString(MEAL)), checkNotNull(inputData.getString(ASK)),
            lastTry = runAttemptCount >= TRIES - 1,
        )
        return if (done) Result.success() else Result.retry()
    }

    companion object {
        const val DATE = "date"
        const val MEAL = "meal"
        const val ASK = "ask"

        /** The waits in between double from 15 seconds, so this is about half an hour with a connection. */
        const val TRIES = 8

        /** Android can start the worker before T has made its modules. */
        val connected = CompletableDeferred<Estimates>()
    }
}
