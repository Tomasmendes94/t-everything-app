package io.github.tomasmendes94.everything.feature.diet.data

import android.content.Context
import android.os.RemoteException
import android.util.Log
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.HealthConnectFeatures
import androidx.health.connect.client.permission.HealthPermission
import androidx.health.connect.client.records.ActiveCaloriesBurnedRecord
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.TotalCaloriesBurnedRecord
import androidx.health.connect.client.request.AggregateGroupByPeriodRequest
import androidx.health.connect.client.time.TimeRangeFilter
import java.io.IOException
import java.time.LocalDate
import java.time.Period
import kotlin.math.roundToInt

/** Reads Health Connect, Android's store for health data on this device. T only reads. */
class HealthReader(private val context: Context) {
    enum class Access { ALLOWED, NOT_ALLOWED, NOT_INSTALLED }

    private val client by lazy { HealthConnectClient.getOrCreate(context) }

    private val installed get() = HealthConnectClient.getSdkStatus(context) == HealthConnectClient.SDK_AVAILABLE

    /** What to ask for. Reading in the background is not possible on every version. */
    val wanted: Set<String>
        get() = NEEDED + if (
            installed && client.features.getFeatureStatus(HealthConnectFeatures.FEATURE_READ_HEALTH_DATA_IN_BACKGROUND) ==
            HealthConnectFeatures.FEATURE_STATUS_AVAILABLE
        ) setOf(HealthPermission.PERMISSION_READ_HEALTH_DATA_IN_BACKGROUND) else emptySet()

    suspend fun access(): Access = when {
        !installed -> Access.NOT_INSTALLED
        client.permissionController.getGrantedPermissions().containsAll(NEEDED) -> Access.ALLOWED
        else -> Access.NOT_ALLOWED
    }

    /** What was measured on each day from [from] to [to]. Null when T cannot read it now. */
    suspend fun read(from: LocalDate, to: LocalDate): Map<LocalDate, Measured>? = try {
        if (access() != Access.ALLOWED) null else readDays(from, to)
    } catch (e: SecurityException) {
        unavailable(e) // T is in the background and may not read there
    } catch (e: RemoteException) {
        unavailable(e)
    } catch (e: IOException) {
        unavailable(e)
    } catch (e: IllegalStateException) {
        unavailable(e) // asked too often
    }

    private fun unavailable(e: Exception): Map<LocalDate, Measured>? {
        Log.i("HealthReader", "Not read", e)
        return null
    }

    private suspend fun readDays(from: LocalDate, to: LocalDate): Map<LocalDate, Measured> {
        val range = TimeRangeFilter.between(from.atStartOfDay(), to.plusDays(1).atStartOfDay())
        val day = Period.ofDays(1)
        val activity = client.aggregateGroupByPeriod(
            AggregateGroupByPeriodRequest(
                setOf(StepsRecord.COUNT_TOTAL, ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL, ExerciseSessionRecord.EXERCISE_DURATION_TOTAL),
                range, day,
            ),
        ).associate { it.startTime.toLocalDate() to it.result }
        // Asked separately, to see whether any app supplied it: Health Connect makes up a total for an average person if none did.
        val totals = client.aggregateGroupByPeriod(AggregateGroupByPeriodRequest(setOf(TotalCaloriesBurnedRecord.ENERGY_TOTAL), range, day))
            .filter { it.result.dataOrigins.isNotEmpty() }
            .associate { it.startTime.toLocalDate() to it.result[TotalCaloriesBurnedRecord.ENERGY_TOTAL] }

        return (activity.keys + totals.keys).associateWith { date ->
            Measured(
                steps = activity[date]?.get(StepsRecord.COUNT_TOTAL)?.toInt(),
                exerciseMinutes = activity[date]?.get(ExerciseSessionRecord.EXERCISE_DURATION_TOTAL)?.toMinutes()?.toInt(),
                activeKcal = activity[date]?.get(ActiveCaloriesBurnedRecord.ACTIVE_CALORIES_TOTAL)?.inKilocalories?.roundToInt(),
                totalKcal = totals[date]?.inKilocalories?.roundToInt(),
            )
        }.filterValues { it != Measured() }
    }

    companion object {
        /** The app that is Health Connect on Android 13 and older. */
        const val STORE_PAGE = "market://details?id=com.google.android.apps.healthdata"

        private val NEEDED = setOf(
            HealthPermission.getReadPermission(StepsRecord::class),
            HealthPermission.getReadPermission(ExerciseSessionRecord::class),
            HealthPermission.getReadPermission(ActiveCaloriesBurnedRecord::class),
            HealthPermission.getReadPermission(TotalCaloriesBurnedRecord::class),
        )
    }
}
