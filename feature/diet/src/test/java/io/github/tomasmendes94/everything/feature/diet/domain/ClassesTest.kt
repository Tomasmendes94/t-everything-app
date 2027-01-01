package io.github.tomasmendes94.everything.feature.diet.domain

import io.github.tomasmendes94.everything.feature.diet.data.ActivityDay
import io.github.tomasmendes94.everything.feature.diet.data.DietSettings
import io.github.tomasmendes94.everything.feature.diet.data.PlannedClass
import io.github.tomasmendes94.everything.feature.diet.data.fields
import io.github.tomasmendes94.everything.feature.diet.ui.cancelText
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime

class ClassesTest {
    private val monday = LocalDate.parse("2027-01-04")
    private val saturday = LocalDate.parse("2027-01-09")

    // A road of about 8.7 km from west to east; the places are made up.
    private val commute = Commute("Home", "Work", listOf(Point(38.70, -9.20), Point(38.70, -9.10)))

    private fun sport(id: String, start: String, place: String = "1", plans: Set<Int> = setOf(2, 3, 6), name: String = "Yoga") =
        SportClass(id, place, name, "Yoga", "Studio", LocalTime.parse(start), LocalTime.parse(start).plusHours(1), plans)

    private fun find(classes: List<SportClass>, date: LocalDate, places: Map<String, Point>) =
        find(classes, usualSearch(date), places)

    private fun find(classes: List<SportClass>, search: Search, places: Map<String, Point>) =
        reachable(classes, search, Membership.M, commute, places).map { it.sport.id }

    @Test
    fun distanceIsToTheNearestPointOfTheRoad() {
        assertEquals(1.11, kmFrom(Point(38.71, -9.15), commute.line), 0.01)
        assertEquals(1.74, kmFrom(Point(38.70, -9.22), commute.line), 0.01)
        assertEquals(0.0, kmFrom(Point(38.70, -9.20), commute.line.take(1)), 0.001)
    }

    @Test
    fun thinnedKeepsTheShape() {
        val line = (0..100).map { Point(38.70, -9.20 + it * 0.0001) }
        val thin = thinned(line)
        assertTrue(thin.size in 7..12)
        assertEquals(line.first(), thin.first())
    }

    @Test
    fun leavesOutWhatIsTooFarTooEarlyOrNotInYourMembership() {
        val places = mapOf("near" to Point(38.71, -9.15), "edge" to Point(38.729, -9.15), "far" to Point(38.74, -9.15))
        val classes = listOf(
            sport("late", "19:00", "near"), sport("early", "16:00", "near"), sport("too early", "15:59", "near"), sport("edge", "18:00", "edge"),
            sport("far", "18:00", "far"), sport("lost", "18:00", "unknown"), sport("dear", "18:00", "near", plans = setOf(3, 6)),
        )
        assertEquals(listOf("early", "edge", "late"), find(classes, monday, places))
        assertTrue(reachable(classes, usualSearch(monday), Membership.M, commute, places).single { it.sport.id == "edge" }.further)
    }

    @Test
    fun weekendIsNearHomeAtAnyHour() {
        val places = mapOf("home" to Point(38.70, -9.21), "work" to Point(38.70, -9.10))
        assertEquals(listOf("a"), find(listOf(sport("a", "09:00", "home"), sport("b", "09:00", "work")), saturday, places))
    }

    @Test
    fun anotherSearchFindsMoreOnAWorkingDay() {
        val places = mapOf("home" to Point(38.70, -9.21), "work" to Point(38.70, -9.10), "far" to Point(38.76, -9.15))
        val classes = listOf(
            sport("morning", "09:00", "home"), sport("noon", "12:00", "work"), sport("early", "16:00", "home"), sport("evening", "17:00", "work"), sport("far", "18:00", "far"),
        )
        fun ids(change: Search.() -> Search) = find(classes, usualSearch(monday).change(), places)
        assertEquals(listOf("early", "evening"), ids { this })
        assertEquals(listOf("morning", "noon", "early", "evening"), ids { copy(hours = Hours.ANY) })
        assertEquals(listOf("morning"), ids { copy(hours = Hours.MORNING) })
        assertEquals(listOf("noon", "early"), ids { copy(hours = Hours.AFTERNOON) })
        assertEquals(listOf("early", "evening", "far"), ids { copy(km = 8.0) })
        assertEquals(listOf("early"), ids { copy(fromHome = true) })
        assertEquals(classes.map { it.id }, ids { Search(Hours.ANY, fromHome = true, Double.POSITIVE_INFINITY) })
    }

    @Test
    fun aPublicHolidayIsLikeTheWeekend() {
        // Good Friday and Corpus Christi, in an early, a late and a leap year.
        val off = listOf("2027-01-01", "2027-03-26", "2027-05-27", "2038-04-23", "2038-06-24", "2028-04-14", "2028-06-15", "2027-06-10", "2027-12-08")
        assertEquals(emptyList<String>(), off.filter { usualSearch(LocalDate.parse(it)) != usualSearch(saturday) })
        val working = listOf("2027-01-04", "2027-03-25", "2027-03-29", "2027-05-28", "2027-12-24")
        assertEquals(emptyList<String>(), working.filter { usualSearch(LocalDate.parse(it)) != usualSearch(monday) })
        assertEquals(5, firstHour(LocalDate.parse("2027-01-01"), Hours.AFTER))
    }

    @Test
    fun readsTheWholeDayOnlyWhenNeeded() {
        assertEquals(listOf(5, 5, 5, 16), Hours.entries.map { firstHour(monday, it) })
        assertEquals(listOf(5, 5, 5, 5), Hours.entries.map { firstHour(saturday, it) })
    }

    @Test
    fun todayShowsWhatYouCanStillGoTo() {
        val places = mapOf("full" to 0, "b" to null)
        val asked = ArrayList<String>()
        fun near(id: String, start: String) = NearbyClass(sport(id, start), 1.0, Point(38.70, -9.15))
        fun ids(now: LocalDateTime, planned: Set<LocalDate> = emptySet(), most: Int = 3) = runBlocking {
            asked.clear()
            nextClasses(
                listOf(monday, monday.plusDays(1)), planned, now, most,
                find = { if (it == monday) listOf(near("early", "16:30"), near("a", "17:30"), near("full", "18:00"), near("b", "19:00")) else listOf(near("c", "18:00")) },
                withSpots = { classes -> classes.map { it.copy(sport = it.sport.copy(spots = places.getOrDefault(it.sport.id, 5))) }.onEach { asked += it.sport.id } },
            )?.let { (day, classes) -> day to classes.map { it.sport.id } }
        }
        assertEquals(monday to listOf("a", "b"), ids(monday.atTime(9, 0)))
        assertEquals(monday to listOf("a", "b"), ids(monday.atTime(9, 0), most = 2))
        assertEquals(monday to listOf("a"), ids(monday.atTime(9, 0), most = 1))
        assertEquals(listOf("a"), asked)
        assertEquals(monday to listOf("b"), ids(monday.atTime(17, 30)))
        assertEquals(monday.plusDays(1) to listOf("c"), ids(monday.atTime(19, 0)))
        assertEquals(monday.plusDays(1) to listOf("c"), ids(monday.atTime(9, 0), setOf(monday)))
        assertEquals(null, ids(monday.atTime(19, 0), setOf(monday.plusDays(1))))
    }

    @Test
    fun theSameClassTwiceIsOne() {
        val twice = listOf(sport("a", "18:00"), sport("b", "18:00"), sport("c", "18:00", name = "Pilates"))
        assertEquals(setOf("a", "c"), find(twice, monday, mapOf("1" to Point(38.70, -9.15))).toSet())
    }

    @Test
    fun findsBookedClassesInTheCalendar() {
        val at = monday.atTime(17, 30)
        val booked = bookedClass("Fitboxing - The Box - Lisboa", "https://urbansportsclub.com/activities?class=123", at)!!
        assertEquals(PlannedClass(monday, "123", "Fitboxing", "The Box - Lisboa", LocalTime.of(17, 30), booked = true), booked)
        assertEquals("123", bookedClass("Yoga", "See https://urbansportsclub.com/en/activities?a=1&amp;class=123\nBye", at)?.id)
        assertEquals("Urban Sports Club", bookedClass("Yoga", "urbansportsclub.com/activities?class=1", at)?.studio)
        assertNull(bookedClass("Membership", "https://urbansportsclub.com/en/prices", at))
        assertNull(bookedClass("Lunch", "https://example.com/?class=5", at))
    }

    @Test
    fun aBookedClassReplacesItsPlan() {
        val booked = planned.copy(booked = true)
        val other = planned.copy(id = "2", date = monday.minusDays(1))
        assertEquals(listOf(other, booked), together(listOf(booked), listOf(planned, other)))
        assertEquals(
            "The Box, today at 18:35. You can cancel for free until 17:25. After that it costs 5 Euros.",
            classReminders(listOf(booked), monday, monday) { "" }.single().text,
        )
        assertEquals(planned, PlannedClass.from(monday, booked.fields()))
    }

    @Test
    fun readsTheTimetable() {
        val found = classesFrom(card("17:25", "18:25") + card("bad", "18:25"))
        assertEquals(
            SportClass(
                "111", "22", "Yoga & Tea", "Yoga", "Café Studio",
                LocalTime.of(17, 25), LocalTime.of(18, 25), setOf(2, 6),
            ),
            found.single(),
        )
        assertEquals(emptyList<SportClass>(), classesFrom("<p>Nothing found</p>"))
        assertThrows(UnreadablePage::class.java) { classesFrom(card("bad", "bad")) }
    }

    @Test
    fun readsTheDetails() {
        val details = detailsFrom(DETAILS)
        assertEquals("Rua das Flores 8D, 1000-001 Lisbon", details.address)
        assertEquals(mapOf(Membership.M to "4 / month", Membership.XL to "1 / day"), details.limits)
        assertEquals(LocalDateTime.parse("2027-02-01T17:25"), details.cancelBy)
        assertEquals("5 Euros", details.fee)
        assertEquals(0, details.spots)
        assertEquals(ClassDetails(null, emptyMap(), null, null), detailsFrom("<p>Other</p>"))
    }

    @Test
    fun remindsTwoHoursBeforeButNotAtNight() {
        fun at(cancelBy: String) = cancelReminderAt(LocalDateTime.parse(cancelBy)).toString()
        assertEquals("2027-01-04T15:25", at("2027-01-04T17:25"))
        assertEquals("2027-01-03T20:00", at("2027-01-04T09:59"))
        assertEquals("2027-01-04T08:00", at("2027-01-04T10:00"))
        assertEquals("2027-01-03T20:00", at("2027-01-04T00:30"))
        assertEquals("2027-01-03T20:00", at("2027-01-04T03:00"))
    }

    private val planned = PlannedClass(
        monday, "111", "CrossFit", "The Box", LocalTime.of(18, 35), LocalDateTime.parse("2027-01-04T17:25"), "5 Euros",
    )

    @Test
    fun reminderSaysUntilWhen() {
        val reminder = classReminders(listOf(planned, planned.copy(id = "2", cancelBy = null)), monday, monday) { "r/$it" }.single()
        assertEquals("Still going to CrossFit?", reminder.title)
        assertEquals("The Box, today at 18:35. If you booked it, you can cancel for free until 17:25. After that it costs 5 Euros.", reminder.text)
        assertEquals(planned.cancelBy, reminder.until)
        assertEquals("r/2027-01-04", reminder.route)
        assertEquals(emptyList<Any>(), classReminders(listOf(planned), monday.plusDays(1), monday.plusDays(9)) { "" })
        val morning = planned.copy(start = LocalTime.of(10, 0), cancelBy = LocalDateTime.parse("2027-01-04T08:00"), fee = null)
        assertEquals(
            "The Box, tomorrow at 10:00. If you booked it, you can cancel for free until tomorrow 08:00.",
            classReminders(listOf(morning), monday.minusDays(1), monday) { "" }.single().text,
        )
    }

    @Test
    fun cancelTextChangesAtTheDeadline() {
        assertEquals("Cancel for free until Mon 4 Jan, 17:25, then it costs 5 Euros", planned.cancelText(LocalDateTime.parse("2027-01-03T17:24")))
        assertEquals("Cancel for free until today, 17:25, then it costs 5 Euros", planned.cancelText(LocalDateTime.parse("2027-01-04T17:24")))
        assertEquals("Too late to cancel for free: it costs 5 Euros", planned.cancelText(LocalDateTime.parse("2027-01-04T17:25")))
        assertNull(planned.copy(cancelBy = null).cancelText())
    }

    @Test
    fun savedAndReadAgain() {
        val day = ActivityDay.from(mapOf("date" to "2027-01-04", "plan" to planned.plan, "class" to planned.fields()))!!
        assertEquals(planned, day.sport)
        assertEquals("CrossFit, The Box, 18:35", day.plan)
        assertNull(ActivityDay.from(mapOf("date" to "2027-01-04", "class" to mapOf("id" to "1")))!!.sport)
        val settings = DietSettings.from(mapOf("commute" to commute.fields(), "membership" to "L"))
        assertEquals(commute, settings.commute)
        assertEquals(Membership.L, settings.membership)
        assertNull(DietSettings.from(mapOf("commute" to mapOf("home" to "a", "work" to "b"))).commute)
    }

    @Test
    fun aClassThatIsGoneHasNoReminder() {
        val gone = PlannedClass.from(monday, planned.fields() + ("gone" to true))!!
        assertTrue(gone.gone)
        assertEquals(gone, PlannedClass.from(monday, gone.fields()))
        assertEquals(emptyList<Any>(), classReminders(listOf(gone), monday, monday) { "" })
    }

    private fun card(from: String, to: String) = """
        <div class="smm-class-snippet  row"
             data-appointment-id="111"
             data-address-id="22">
            <a href="#modal-class" data-datalayer="{&quot;name&quot;:&quot;Yoga&quot;,&quot;spots_left&quot;:&quot;4&quot;}" class="smm-class-link image"></a>
            <p class="smm-class-snippet__class-time">
                $from&nbsp;&mdash;
                $to                </p>
            <span class="smm-class-snippet__class-plan" data-type="2">
                Classic </span>
            <span class="smm-class-snippet__class-plan" data-type="6">
                Max </span>
            <a href="#modal-class" data-href="/en/class-details/111"
               class="smm-class-link title"
               tabindex="-1"
            >
                Yoga &amp; Tea        </a>

            <p>Yoga, Relaxation</p>
            <a class="smm-studio-link hidden-lg"
               target="_self"
               href="/en/venues/cafe-studio">
                <i class="fa fa-map-marker"></i>
                Caf&#233; Studio            </a>
        </div>
    """

    private companion object {
        const val DETAILS = """
            <div id="panel-private-class"><table><tr class=""><td>Classic</td><td> 9 / month </td></tr></table></div>
            <div id="panel-corporate-class" role="tabpanel">
            <table>
             <tr class="inactive"> <td>S</td> <td> Unavailable here </td> </tr>
             <tr class=""> <td>M</td> <td>
              4 / month </td> </tr>
             <tr class=""> <td>XL</td> <td> 1 / day </td> </tr>
            </table></div>
            If you need to cancel, please cancel your booking by 01/02/2027, 17:25.
            If you cancel after that time, you will be charged a late cancellation fee of 5 Euros. </p>
            <p class="smm-class-details__hint free-spots visible"> Free spots:
                <span class="smm-class-details__free-spots current">
                    0                                </span>
                <span class="smm-class-details__free-spots">
                    of </span>
                <span class="smm-class-details__free-spots maximim">
                    5 </span></p>
            <span class="usc-map-marker" data-full-address="Rua das Flores 8D, 1000-001 Lisbon"></span>
        """
    }
}
