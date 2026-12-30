package io.github.tomasmendes94.everything.bubble

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.PixelFormat
import android.graphics.Point
import android.graphics.Rect
import android.hardware.display.DisplayManager
import android.provider.Settings
import android.util.Log
import android.view.Display
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowInsets
import android.view.WindowManager
import android.view.WindowManager.LayoutParams
import android.widget.FrameLayout
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.ComposeView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleRegistry
import androidx.lifecycle.setViewTreeLifecycleOwner
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import androidx.savedstate.setViewTreeSavedStateRegistryOwner
import io.github.tomasmendes94.everything.TApp
import io.github.tomasmendes94.everything.core.ui.TTheme
import io.github.tomasmendes94.everything.layout.BubbleWhere
import kotlin.math.hypot
import kotlin.math.roundToInt

/**
 * The bubble over other apps. It has no service and so no notification of its own: Android keeps an app that shows a window
 * like this. If T does stop, the bubble comes back the next time that T does something, at the latest with its hourly check.
 * Only used on the main thread.
 */
class BubbleOverlay(private val app: TApp) {
    private val place = BubblePlace(app)
    private var context: Context = app
    private var bubble: Pane? = null
    private var menu: Pane? = null

    /** Shows it or takes it away, after a change of the layout, the permission or the screen. */
    fun refresh() {
        close(menu)
        close(bubble)
        menu = null
        bubble = null
        if (app.layout.layout.value.bubble != BubbleWhere.EVERYWHERE || !Settings.canDrawOverlays(app)) return
        val display = app.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
        context = app.createWindowContext(display, LayoutParams.TYPE_APPLICATION_OVERLAY, null)
        bubble = face()
    }

    private val manager get() = context.getSystemService(WindowManager::class.java)
    private val size get() = (BUBBLE.value * context.resources.displayMetrics.density).roundToInt()

    /** How far the bubble can move, without the bars of Android. */
    private fun room(): Point {
        val metrics = manager.currentWindowMetrics
        val bars = metrics.windowInsets.getInsetsIgnoringVisibility(WindowInsets.Type.systemBars() or WindowInsets.Type.displayCutout())
        val screen = Rect(metrics.bounds)
        return Point(screen.width() - bars.left - bars.right - size, (screen.height() - bars.top - bars.bottom - size).coerceAtLeast(1))
    }

    private fun face(): Pane? {
        val params = params(size, size)
        val pane = Pane(context) { BubbleFace() }
        pane.contentDescription = "T bubble"
        pane.setOnClickListener { open() }
        fun settle() = room().let { room ->
            params.x = if (place.atLeft) 0 else room.x
            params.y = (place.down * room.y).roundToInt()
        }
        settle()
        pane.setOnTouchListener(Drag(pane, params, ::settle))
        return pane.takeIf { show(it, params) }
    }

    private fun open() {
        if (menu != null) return
        val choices = app.layout.layout.value.chosenForBubble(app.placed)
        val pane = Pane(context) {
            Box(Modifier.background(Color.Black.copy(alpha = 0.3f))) {
                OpenBubble(place, choices, onChoose = { closeMenu(); it.choose(context) }, onClose = ::closeMenu)
            }
        }
        if (show(pane, params(MATCH_PARENT, MATCH_PARENT))) {
            menu = pane
            bubble?.visibility = View.INVISIBLE
        }
    }

    private fun closeMenu() {
        close(menu)
        menu = null
        bubble?.visibility = View.VISIBLE
    }

    /** It never takes the keyboard from the app below. */
    private fun params(width: Int, height: Int) = LayoutParams(width, height, LayoutParams.TYPE_APPLICATION_OVERLAY, LayoutParams.FLAG_NOT_FOCUSABLE, PixelFormat.TRANSLUCENT).apply {
        gravity = Gravity.TOP or Gravity.LEFT
        title = "T bubble"
    }

    /** Android can take the permission back at any moment. */
    private fun show(pane: Pane, params: LayoutParams): Boolean = try {
        manager.addView(pane, params)
        pane.start()
        true
    } catch (e: RuntimeException) {
        Log.w("Bubble", "Not shown", e)
        false
    }

    private fun close(pane: Pane?) {
        if (pane == null) return
        pane.stop()
        if (pane.isAttachedToWindow) manager.removeView(pane)
    }

    /** Follows the finger in the screen and not in the window, because the window moves with it. */
    private inner class Drag(private val pane: Pane, private val params: LayoutParams, private val settle: () -> Unit) : View.OnTouchListener {
        private val slop = ViewConfiguration.get(context).scaledTouchSlop
        private var downX = 0f
        private var downY = 0f
        private var startX = 0
        private var startY = 0
        private var moved = false

        @SuppressLint("ClickableViewAccessibility") // performClick is called for a tap
        override fun onTouch(view: View, event: MotionEvent): Boolean {
            when (event.actionMasked) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX
                    downY = event.rawY
                    startX = params.x
                    startY = params.y
                    moved = false
                }
                MotionEvent.ACTION_MOVE -> {
                    val x = event.rawX - downX
                    val y = event.rawY - downY
                    if (hypot(x, y) > slop) moved = true
                    if (moved) {
                        val room = room()
                        params.x = (startX + x.roundToInt()).coerceIn(0, room.x)
                        params.y = (startY + y.roundToInt()).coerceIn(0, room.y)
                        update()
                    }
                }
                MotionEvent.ACTION_UP -> if (moved) {
                    val room = room()
                    place.save(params.x < room.x / 2, params.y.toFloat() / room.y)
                    settle()
                    update()
                } else {
                    view.performClick()
                }
                MotionEvent.ACTION_CANCEL -> {
                    settle()
                    update()
                }
            }
            return true
        }

        private fun update() {
            if (pane.isAttachedToWindow) manager.updateViewLayout(pane, params)
        }
    }
}

/** Compose in a window without an activity. It needs somebody who says that it is on the screen. */
@SuppressLint("ViewConstructor")
private class Pane(context: Context, content: @Composable () -> Unit) : FrameLayout(context), SavedStateRegistryOwner {
    private val registry = LifecycleRegistry(this)
    private val states = SavedStateRegistryController.create(this).apply { performRestore(null) }
    override val lifecycle: Lifecycle get() = registry
    override val savedStateRegistry get() = states.savedStateRegistry

    init {
        setViewTreeLifecycleOwner(this)
        setViewTreeSavedStateRegistryOwner(this)
        addView(ComposeView(context).apply { setContent { TTheme(content) } })
    }

    fun start() {
        registry.currentState = Lifecycle.State.RESUMED
    }

    fun stop() {
        registry.currentState = Lifecycle.State.DESTROYED
    }

    /** The bubble itself gets the finger, its Compose content does not. */
    override fun onInterceptTouchEvent(event: MotionEvent) = hasOnClickListeners()
}
