package io.github.tomasmendes94.everything

import android.content.Intent
import android.graphics.Point
import android.os.SystemClock
import android.util.Base64
import androidx.health.connect.client.HealthConnectClient
import androidx.health.connect.client.records.ExerciseSessionRecord
import androidx.health.connect.client.records.StepsRecord
import androidx.health.connect.client.records.metadata.Metadata
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import kotlinx.coroutines.runBlocking
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.time.LocalDate
import java.time.ZoneId
import java.util.regex.Pattern

/**
 * Plays the steps it is given, like a person using T. scripts/sync-test.sh runs it on two emulators
 * at the same time. One step per line: `tap Settings`, `see 4 May`, `type Message=Hello`...
 */
@RunWith(AndroidJUnit4::class)
class PlaySteps {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val app = instrumentation.targetContext
    private var code = ""

    @Test
    fun play() {
        val steps = InstrumentationRegistry.getArguments().getString("steps")
        assumeTrue("No steps given", steps != null)
        String(Base64.decode(steps, Base64.DEFAULT)).lines().filter { it.isNotBlank() }.forEach { step ->
            val (verb, rest) = "$step ".split(" ", limit = 2).map { it.trim() }
            try {
                play(verb, rest)
            } catch (e: Throwable) {
                screenshot("failed")
                throw AssertionError("Step failed: $step", e)
            }
        }
    }

    private fun play(verb: String, what: String) {
        when (verb) {
            "open" -> {
                device.executeShellCommand("cmd statusbar collapse")
                app.startActivity(app.packageManager.getLaunchIntentForPackage(app.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK))
            }
            "tap" -> press(what) { it.click() }
            "maybe" -> if (waitUntil(4_000) { device.hasObject(selector(what)) }) press(what) { it.click() } // a screen that comes only once
            "hold" -> press(what) { it.click(1_000) }
            // To a place in percent of the screen: `drag [T bubble]=20 30`
            "drag" -> press(what.substringBefore("=")) {
                val (x, y) = what.substringAfter("=").split(" ").map { part -> part.toInt() }
                it.drag(Point(device.displayWidth * x / 100, device.displayHeight * y / 100), 1_500)
            }
            "left" -> check(waitUntil(PATIENCE) { device.findObject(selector(what))?.let { it.visibleCenter.x < device.displayWidth / 4 && it.visibleCenter.y < device.displayHeight / 2 } == true }) { "Not at the top left" }
            "see" -> find(what)
            "gone" -> check(waitUntil(PATIENCE) { !device.hasObject(selector(what)) }) { "Still there" }
            "once" -> check(waitUntil(5_000) { device.findObjects(selector(what)).size == 1 }) { "Not there exactly once" }
            "never" -> check(!waitUntil(4_000) { device.hasObject(selector(what)) }) { "Appeared" }
            "scroll" -> repeat(8) {
                if (!waitUntil(700) { device.hasObject(selector(what)) }) device.findObject(By.scrollable(true))?.scroll(Direction.DOWN, 0.6f)
            }
            "type" -> retrying {
                val field = what.substringBefore("=").toInt()
                var fields = emptyList<UiObject2>()
                waitUntil(PATIENCE) { device.findObjects(By.clazz("android.widget.EditText")).also { fields = it }.size > field }
                fields[field].text = what.substringAfter("=")
            }
            "code" -> keepCode()
            "groups" -> typeGroups()
            "secure" -> checkSecure(what.toInt())
            "back" -> device.pressBack()
            "home" -> device.pressHome()
            "shade" -> device.openNotification()
            "wait" -> Thread.sleep(what.toLong() * 1_000)
            "shell" -> device.executeShellCommand(what)
            "health" -> writeHealth(what.split(" ").associate { it.substringBefore("=") to it.substringAfter("=").toLong() })
            "shot" -> screenshot(what)
            else -> error("Unknown step")
        }
        device.waitForIdle(500)
    }

    /** The recovery code on the screen: for [typeGroups], and in a file for the script. */
    private fun keepCode() {
        code = find("~([0-9A-Z]{4}[-\\s]){8}[0-9A-Z]{4}").text.replace('\n', '-')
        File(app.getExternalFilesDir(null), "code.txt").writeText(code)
    }

    /** Types the groups of the code that T asks for, such as "Group 3". */
    private fun typeGroups() {
        find("Group ")
        // The label of a field is a text of its own, inside the field.
        val asked = device.findObjects(By.text(Pattern.compile("Group \\d"))).map { it.text.last().digitToInt() }
        asked.forEachIndexed { i, group -> play("type", "$i=${code.split("-")[group - 1]}") }
    }

    /** `secure 2`: T shows two windows, such as a screen and a dialog, and Android keeps both out of screenshots and recent apps, and other apps from drawing over them. */
    private fun checkSecure(windows: Int) {
        val mine = device.executeShellCommand("dumpsys window windows").split("  Window #").filter { "${app.packageName}/" in it.lineSequence().first() }
        check(mine.size == windows && mine.all { Regex("\\bSECURE\\b").containsMatchIn(it) }) { "${mine.size} windows, not all of them secure" }
        check(mine.any { "HIDE_NON_SYSTEM_OVERLAY_WINDOWS" in it }) { "Other apps can draw over it" }
    }

    /** `health steps=8000 minutes=35`: what a step counter and a watch would have saved yesterday. */
    private fun writeHealth(values: Map<String, Long>) = runBlocking {
        val zone = ZoneId.systemDefault()
        val start = LocalDate.now().minusDays(1).atTime(10, 0).atZone(zone).toInstant()
        val end = start.plusSeconds(60 * values.getValue("minutes"))
        val offset = zone.rules.getOffset(start)
        HealthConnectClient.getOrCreate(app).insertRecords(
            listOf(
                StepsRecord(start, offset, end, offset, values.getValue("steps"), Metadata.manualEntry()),
                ExerciseSessionRecord(start, offset, end, offset, Metadata.manualEntry(), ExerciseSessionRecord.EXERCISE_TYPE_RUNNING),
            ),
        )
    }

    /** Again when the screen was redrawn just after the text was found, as in a list that is still filling. */
    private fun retrying(action: () -> Unit) {
        repeat(5) {
            try {
                return action()
            } catch (_: StaleObjectException) {
                device.waitForIdle(1_000)
            }
        }
        action()
    }

    private fun press(what: String, press: (UiObject2) -> Unit) = retrying { press(find(what)) }

    private fun find(what: String): UiObject2 {
        var found: UiObject2? = null
        waitUntil(PATIENCE) { device.findObject(selector(what)).also { found = it } != null }
        return checkNotNull(found) { "Not on screen" }
    }

    /**
     * Looks at the real screen each time. Android keeps a copy of it for test tools, which can miss a
     * change that T makes by itself, such as one that arrives from the other device.
     */
    private fun waitUntil(patience: Long, condition: () -> Boolean): Boolean {
        val end = SystemClock.uptimeMillis() + patience
        while (true) {
            instrumentation.uiAutomation.run { serviceInfo = serviceInfo } // empties that copy
            if (condition()) return true
            if (SystemClock.uptimeMillis() > end) return false
            Thread.sleep(250)
        }
    }

    /** `Hel` finds a text that starts with it, `*ello` one that contains it, `=Hello` only exactly that, `~[0-9]+` a pattern, `[Back]` an icon, `[Photo` one whose description starts with it, `?User` an empty field by what stands in it. */
    private fun selector(what: String) = when (what.first()) {
        '=' -> By.text(what.drop(1))
        '[' -> if (what.endsWith("]")) By.desc(what.trim('[', ']')) else By.descStartsWith(what.drop(1))
        '*' -> By.textContains(what.drop(1))
        '?' -> By.hint(Pattern.compile(Pattern.quote(what.drop(1)) + ".*"))
        '~' -> By.text(Pattern.compile(what.drop(1)))
        else -> By.textStartsWith(what)
    }

    private fun screenshot(name: String) = device.takeScreenshot(File(app.getExternalFilesDir(null), "$name.png"))

    private companion object {
        const val PATIENCE = 30_000L
    }
}
