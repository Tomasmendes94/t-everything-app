package io.github.tomasmendes94.everything.feature.diet.data

import android.content.Context
import android.location.Geocoder
import android.util.Log
import androidx.core.content.edit
import io.github.tomasmendes94.everything.feature.diet.domain.ClassDetails
import io.github.tomasmendes94.everything.feature.diet.domain.Commute
import io.github.tomasmendes94.everything.feature.diet.domain.Membership
import io.github.tomasmendes94.everything.feature.diet.domain.NearbyClass
import io.github.tomasmendes94.everything.feature.diet.domain.Point
import io.github.tomasmendes94.everything.feature.diet.domain.Search
import io.github.tomasmendes94.everything.feature.diet.domain.SportClass
import io.github.tomasmendes94.everything.feature.diet.domain.UnreadablePage
import io.github.tomasmendes94.everything.feature.diet.domain.classesFrom
import io.github.tomasmendes94.everything.feature.diet.domain.detailsFrom
import io.github.tomasmendes94.everything.feature.diet.domain.reachable
import io.github.tomasmendes94.everything.feature.diet.domain.thinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.sync.withPermit
import kotlinx.coroutines.withContext
import org.json.JSONException
import org.json.JSONObject
import java.io.IOException
import java.net.URL
import java.time.LocalDate
import java.util.Locale
import java.util.concurrent.ConcurrentHashMap
import javax.net.ssl.HttpsURLConnection
import javax.net.ssl.SSLContext

/** [message] can be shown as it is. */
internal class ClassesException(message: String, cause: Throwable? = null) : Exception(message, cause)

/** A timetable and where its studios are, as far as T knows. */
internal class FoundClasses(private val timetable: Timetable, private val places: Map<String, Point>) {
    /** When the timetable was read, in milliseconds. */
    val at: Long get() = timetable.at

    fun classes(search: Search, membership: Membership, commute: Commute): List<NearbyClass> = reachable(timetable.classes, search, membership, commute, places)

    /** How many studios have classes that you could go to, but T does not know where they are. */
    fun unplaced(membership: Membership): Int = timetable.classes.filter { membership.plan in it.plans }.map { it.placeId }.distinct().count { it !in places }
}

/**
 * The public timetable of Urban Sports Club. It has no official interface, so this can stop working. T asks without your
 * account, only for the days and classes that it shows you, and cannot book. Where the studios are stays on this device.
 */
internal class UrbanSports(private val context: Context) {
    private val saved = context.getSharedPreferences("diet_studios", Context.MODE_PRIVATE)
    private val one = Mutex()
    private val few = Semaphore(4)

    /** Fewer than [few], so that the class you tap does not wait for a long list of others. */
    private val inBackground = Semaphore(3)

    /** The route planner takes nothing older, and the Google Play services leave it out unless you ask for it. */
    private val tls13 by lazy { SSLContext.getInstance("TLSv1.3").apply { init(null, null, null) }.socketFactory }

    /** By day and first hour. */
    private val days = HashMap<Pair<LocalDate, Int>, Timetable>()

    private class Page(val at: Long, val details: ClassDetails)

    private val pages = ConcurrentHashMap<String, Page>()

    /** The classes of [date] from the hour [from]. Throws [ClassesException]. */
    suspend fun find(date: LocalDate, from: Int, membership: Membership): FoundClasses = asking {
        one.withLock {
            val timetable = timetable(date, from)
            FoundClasses(timetable, places(timetable.classes.filter { membership.plan in it.plans }))
        }
    }

    /** Throws [ClassesException]. */
    suspend fun details(id: String): ClassDetails = asking { page(id) }

    private suspend fun page(id: String) = detailsFrom(read("$SITE/class-details/$id")).also { pages[id] = Page(System.currentTimeMillis(), it) }

    /** How many places are free in a class, at most some minutes ago. Null when T cannot tell. */
    suspend fun spots(id: String): Int? = try {
        fun known() = pages[id]?.takeIf { System.currentTimeMillis() - it.at in 0 until SPOTS_FRESH }?.details
        (known() ?: inBackground.withPermit { known() ?: details(id) }).spots
    } catch (_: ClassesException) {
        null
    }

    suspend fun withSpots(classes: List<NearbyClass>): List<NearbyClass> = coroutineScope {
        classes.map { async { it.copy(sport = it.sport.copy(spots = spots(it.sport.id))) } }.awaitAll()
    }

    /** Forgets the timetable of [date] and all free places, because they change. */
    suspend fun forget(date: LocalDate) = one.withLock {
        days.keys.removeAll { it.first == date }
        pages.clear()
    }

    /** The way by car between two places you typed. Throws [ClassesException]. */
    suspend fun commute(home: String, work: String): Commute = asking {
        val from = locate("$home, Portugal") ?: throw ClassesException("\"$home\" was not found on the map.")
        val to = locate("$work, Portugal") ?: throw ClassesException("\"$work\" was not found on the map.")
        // The route planner only hears the neighbourhood.
        fun Point.rough() = String.format(Locale.ROOT, "%.2f,%.2f", lon, lat)
        val answer = JSONObject(read("https://router.project-osrm.org/route/v1/driving/${from.rough()};${to.rough()}?overview=full&geometries=geojson"))
        val route = answer.getJSONArray("routes").getJSONObject(0).getJSONObject("geometry").getJSONArray("coordinates")
        val road = (0 until route.length()).map(route::getJSONArray).map { Point(lat = it.getDouble(1), lon = it.getDouble(0)) }
        Commute(home, work, listOf(from) + thinned(road) + to)
    }

    private suspend fun timetable(date: LocalDate, from: Int): Timetable {
        // One that starts earlier has these classes too.
        days.entries.firstOrNull { (key, it) -> key.first == date && key.second <= from && System.currentTimeMillis() - it.at in 0 until FRESH }?.let { return it.value }
        val classes = coroutineScope { CITIES.map { async { city(it, date, from) } }.awaitAll() }.flatten().distinctBy { it.id }
        return Timetable(System.currentTimeMillis(), classes).also { days[date to from] = it }
    }

    private suspend fun city(city: Int, date: LocalDate, from: Int): List<SportClass> {
        val classes = ArrayList<SportClass>()
        for (page in 1..MOST_PAGES) {
            val data = JSONObject(read("$SITE/activities?city_id=$city&date=$date&type%5B%5D=onsite&time-from=$from&time-to=24&page=$page")).getJSONObject("data")
            val more = classesFrom(data.getString("content"))
            classes += more
            if (more.isEmpty() || !data.optBoolean("showMore")) break
        }
        return classes
    }

    private fun knownPlace(placeId: String): Point? =
        saved.getString(placeId, null)?.split(' ')?.takeIf { it.size == 2 }?.let { (lat, lon) -> Point(lat.toDouble(), lon.toDouble()) }

    /** Where the studios of [classes] are, by [SportClass.placeId]. The first time this takes a while. */
    private suspend fun places(classes: List<SportClass>): Map<String, Point> = coroutineScope {
        val today = LocalDate.now().toEpochDay()
        classes.distinctBy { it.placeId }.map { sport ->
            async {
                val point = knownPlace(sport.placeId)
                    // Not found before: once a week is enough.
                    ?: if (saved.getString(sport.placeId, null)?.toLongOrNull()?.let { today - it in 0 until 7 } == true) null else place(sport)
                point?.let { sport.placeId to it }
            }
        }.awaitAll().filterNotNull().toMap()
    }

    private suspend fun place(sport: SportClass): Point? {
        val address = page(sport.id).address
        val point = try {
            address?.let { locate("$it, Portugal") }
        } catch (e: IOException) {
            Log.i(TAG, "No answer for an address", e)
            return null
        }
        saved.edit { putString(sport.placeId, point?.let { "${it.lat} ${it.lon}" } ?: LocalDate.now().toEpochDay().toString()) }
        return point
    }

    private suspend fun locate(address: String): Point? = few.withPermit {
        withContext(Dispatchers.IO) {
            @Suppress("DEPRECATION") // the other one needs Android 13
            Geocoder(context, Locale.ROOT).getFromLocationName(address, 1)?.firstOrNull()?.let { Point(it.latitude, it.longitude) }
        }
    }

    private suspend fun read(url: String): String = few.withPermit {
        withContext(Dispatchers.IO) {
            val connection = URL(url).openConnection() as HttpsURLConnection
            try {
                connection.sslSocketFactory = tls13
                connection.connectTimeout = 10_000
                connection.readTimeout = 20_000
                // Android would send the model of the phone.
                connection.setRequestProperty("User-Agent", "Mozilla/5.0")
                connection.setRequestProperty("X-Requested-With", "XMLHttpRequest")
                if (connection.responseCode != 200) throw ClassesException("${connection.url.host} gave no answer (${connection.responseCode}).")
                connection.inputStream.use { it.readBytes() }.decodeToString()
            } finally {
                connection.disconnect()
            }
        }
    }

    private suspend fun <T> asking(ask: suspend () -> T): T = try {
        ask()
    } catch (e: IOException) {
        Log.i(TAG, "No answer", e)
        throw ClassesException("No connection. Try again later.", e)
    } catch (e: JSONException) {
        throw ClassesException(CHANGED, e)
    } catch (e: UnreadablePage) {
        throw ClassesException(CHANGED, e)
    }

    private companion object {
        const val TAG = "UrbanSports"
        const val SITE = "https://urbansportsclub.com/en"
        const val CHANGED = "T could not read the answer. The website may have changed."
        const val FRESH = 30 * 60_000L
        const val SPOTS_FRESH = 5 * 60_000L
        const val MOST_PAGES = 30

        /** The numbers of Lisbon and the towns around it: Lisboa, Amadora, Odivelas, Oeiras, Loures and Sintra. */
        val CITIES = listOf(37, 3979, 4247, 4237, 4485, 4113)
    }
}
