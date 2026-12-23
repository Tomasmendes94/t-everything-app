package io.github.tomasmendes94.everything

import android.content.Intent
import android.os.SystemClock
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.Direction
import androidx.test.uiautomator.StaleObjectException
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/**
 * Plays the steps it is given, like a person using T. scripts/sync-test.sh runs it on two emulators
 * at the same time. One step per line: `tap Settings`, `see 4 May`, `type Message=Hello`...
 */
@RunWith(AndroidJUnit4::class)
class PlaySteps {
    private val instrumentation = InstrumentationRegistry.getInstrumentation()
    private val device = UiDevice.getInstance(instrumentation)
    private val app = instrumentation.targetContext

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
            "open" -> app.startActivity(
                app.packageManager.getLaunchIntentForPackage(app.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_CLEAR_TASK),
            )
            "tap" -> press(what) { it.click() }
            "hold" -> press(what) { it.click(1_000) }
            "see" -> find(what)
            "gone" -> check(waitUntil(PATIENCE) { !device.hasObject(selector(what)) }) { "Still there" }
            "never" -> check(!waitUntil(4_000) { device.hasObject(selector(what)) }) { "Appeared" }
            "scroll" -> repeat(8) {
                if (!device.hasObject(selector(what))) device.findObject(By.scrollable(true))?.scroll(Direction.DOWN, 0.6f)
            }
            "type" -> device.wait(Until.findObjects(By.clazz("android.widget.EditText")), PATIENCE)[what.substringBefore("=").toInt()].text = what.substringAfter("=")
            "back" -> device.pressBack()
            "home" -> device.pressHome()
            "shade" -> device.openNotification()
            "wait" -> Thread.sleep(what.toLong() * 1_000)
            "shell" -> device.executeShellCommand(what)
            "shot" -> screenshot(what)
            else -> error("Unknown step")
        }
        device.waitForIdle(500)
    }

    /** Again when the screen was redrawn just after the text was found, as in a list that is still filling. */
    private fun press(what: String, press: (UiObject2) -> Unit) {
        repeat(5) {
            try {
                return press(find(what))
            } catch (_: StaleObjectException) {
                device.waitForIdle(1_000)
            }
        }
        press(find(what))
    }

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

    /** `Hel` finds a text that starts with it, `*ello` one that contains it, `=Hello` only exactly that, `[Back]` an icon. */
    private fun selector(what: String) = when (what.first()) {
        '=' -> By.text(what.drop(1))
        '[' -> By.desc(what.trim('[', ']'))
        '*' -> By.textContains(what.drop(1))
        else -> By.textStartsWith(what)
    }

    private fun screenshot(name: String) = device.takeScreenshot(File(app.getExternalFilesDir(null), "$name.png"))

    private companion object {
        const val PATIENCE = 30_000L
    }
}
