package io.github.tomasmendes94.everything.feature.books.store

import io.github.tomasmendes94.everything.core.data.Fields
import kotlin.math.abs

/** A place, and the newest place of another device that this one knew when it saved it (0 for none). */
internal data class SavedPlace(val place: Place, val seen: Long) {
    fun fields(): Fields = mapOf(
        "locator" to place.locator, "progress" to place.progress, "at" to place.at, "name" to place.deviceName, "seen" to seen,
    )

    companion object {
        fun from(device: String, fields: Map<*, *>): SavedPlace? {
            val place = Place(
                locator = fields["locator"] as? String ?: return null,
                progress = (fields["progress"] as? Number)?.toDouble() ?: return null,
                at = fields["at"].long() ?: return null,
                device = device,
                deviceName = fields["name"] as? String ?: "other device",
            )
            return SavedPlace(place, fields["seen"].long() ?: 0)
        }
    }
}

/** Less than this is the same page, or nearly. */
private const val SAME = 0.005

internal fun List<SavedPlace>.newest(): SavedPlace? = maxByOrNull { it.place.at }

internal fun List<SavedPlace>.ofOthers(device: String) = filter { it.place.device != device }

/** Whether these are [others], or newer ones of the same devices. */
internal fun List<SavedPlace>.include(others: List<SavedPlace>) =
    others.all { other -> any { it.place.device == other.place.device && it.place.at >= other.place.at } }

/**
 * The newest place counts, also when it is the other device's: you read on from there. T only has to ask when each
 * device went on without knowing about the other.
 */
internal fun opening(places: List<SavedPlace>, device: String): Opening {
    val here = places.firstOrNull { it.place.device == device }
    val there = places.ofOthers(device).newest()
    if (here != null && there != null) {
        val neitherKnew = here.seen < there.place.at && there.seen < here.place.at
        if (neitherKnew && abs(here.place.progress - there.place.progress) > SAME) return Opening.Ask(here.place, there.place)
    }
    return Opening.At(places.newest()?.place)
}

/**
 * What to save for this device, or null when nothing changed. After a question your answer is saved even when it is
 * the newest place already, or T would ask again.
 */
internal fun nextPlace(places: List<SavedPlace>, device: String, deviceName: String, locator: String, progress: Double, now: Long): SavedPlace? {
    if (places.newest()?.place?.locator == locator && opening(places, device) is Opening.At) return null
    val seen = places.ofOthers(device).newest()?.place?.at ?: 0
    // Later than every place it follows, also when the clock of the other device is ahead.
    val at = maxOf(now, (places.newest()?.place?.at ?: 0) + 1)
    return SavedPlace(Place(locator, progress, at, device, deviceName), seen)
}
