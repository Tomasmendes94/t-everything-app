package io.github.tomasmendes94.everything.feature.alerts

import io.github.tomasmendes94.everything.core.module.Priority
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

class AlertTest {
    private val now = LocalDateTime.of(2027, 1, 4, 12, 0)
    private val millis = now.toInstant(ZoneOffset.UTC).toEpochMilli()
    private fun reminder(alert: Alert) = alertReminders(listOf(alert), now, ZoneOffset.UTC).single()

    private val alert = Alert.from("a", mapOf("title" to "Build failed", "text" to "See log", "priority" to "alarm", "source" to "CI", "at" to millis))!!

    @Test
    fun `a push message and the database give the same alert`() {
        assertEquals(alert, Alert.from("a", mapOf("title" to "Build failed", "text" to "See log", "priority" to "alarm", "source" to "CI", "at" to "$millis")))
        assertEquals(alert, Alert.from("a", alert.fields()))
        assertEquals("2027-01-04", alert.fields()["date"])
    }

    @Test
    fun `what is not complete is left out, and what is not known does no harm`() {
        assertNull(Alert.from("a", mapOf("seen" to true)))
        assertNull(Alert.from("a", mapOf("title" to "x", "at" to "soon")))
        val odd = Alert.from("a", mapOf("title" to "x", "at" to millis, "priority" to "cosmic", "link" to "javascript:alert(1)"))!!
        assertEquals(Priority.NORMAL, odd.priority)
        assertNull(odd.link)
    }

    @Test
    fun `an alarm rings, but not when it comes an hour late`() {
        assertEquals(Priority.ALARM, reminder(alert).channel.priority)
        assertEquals(Priority.HIGH, reminder(alert.copy(sent = alert.sent.minusSeconds(3_700))).channel.priority)
    }

    @Test
    fun `an alert from a clock that is ahead is shown now`() {
        assertEquals(now, reminder(alert.copy(sent = alert.sent.plusSeconds(90))).at)
    }

    @Test
    fun `an alert you have seen is not shown`() {
        assertEquals(emptyList<Any>(), alertReminders(listOf(alert.copy(seen = true)), now, ZoneOffset.UTC))
    }
}
