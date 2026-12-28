package com.billtill.app

import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Bundle
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import android.view.InputDevice
import android.view.MotionEvent
import android.view.accessibility.AccessibilityNodeInfo
import androidx.test.platform.app.InstrumentationRegistry
import java.io.ByteArrayOutputStream

/**
 * Real touches on the real screen, found through accessibility. There is no
 * Compose test clock here, so frames are drawn between two taps as they are by hand.
 */
object Finger {
    private val automation get() = InstrumentationRegistry.getInstrumentation().uiAutomation

    private fun walk(node: AccessibilityNodeInfo?, out: MutableList<AccessibilityNodeInfo>) {
        if (node == null) return
        out.add(node)
        for (i in 0 until node.childCount) walk(node.getChild(i), out)
    }

    private fun nodes(): List<AccessibilityNodeInfo> =
        mutableListOf<AccessibilityNodeInfo>().also { walk(automation.rootInActiveWindow, it) }

    private fun rect(label: String, contains: Boolean): Rect? {
        val node = nodes().firstOrNull { n ->
            val text = n.text?.toString()
            val description = n.contentDescription?.toString()
            n.isVisibleToUser && if (contains) {
                text?.contains(label) == true || description?.contains(label) == true
            } else {
                text == label || description == label
            }
        } ?: return null
        return Rect().also { node.getBoundsInScreen(it) }
    }

    fun has(label: String) = rect(label, false) != null

    fun seen(): String = nodes().mapNotNull { it.text ?: it.contentDescription }.joinToString(" | ")

    private fun find(label: String, contains: Boolean): Rect {
        val end = SystemClock.uptimeMillis() + 15_000
        while (SystemClock.uptimeMillis() < end) {
            rect("Wait", false)?.let {
                if (rect("Close app", false) != null) tapAt(it.exactCenterX(), it.exactCenterY())
            }
            if (rect(label, contains) != null) {
                // Let a dialog or a new screen settle, then read the place again.
                SystemClock.sleep(700)
                rect(label, contains)?.let { return it }
            }
            SystemClock.sleep(150)
        }
        throw AssertionError("Setup: not on screen: $label. Seen: ${seen()}")
    }

    private fun send(action: Int, x: Float, y: Float, down: Long) {
        val event = MotionEvent.obtain(down, SystemClock.uptimeMillis(), action, x, y, 0)
        event.source = InputDevice.SOURCE_TOUCHSCREEN
        automation.injectInputEvent(event, true)
        event.recycle()
    }

    private fun tapAt(x: Float, y: Float) {
        val down = SystemClock.uptimeMillis()
        send(MotionEvent.ACTION_DOWN, x, y, down)
        SystemClock.sleep(15)
        send(MotionEvent.ACTION_UP, x, y, down)
    }

    fun waitFor(label: String) { find(label, false) }

    /** A small screenshot, written to the log in pieces (the job's artifacts can't be downloaded here). */
    fun shot(name: String) {
        SystemClock.sleep(800)
        val full = automation.takeScreenshot() ?: return
        val small = Bitmap.createScaledBitmap(full, 360, full.height * 360 / full.width, true)
        val out = ByteArrayOutputStream()
        small.compress(Bitmap.CompressFormat.JPEG, 55, out)
        Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP).chunked(3000).forEachIndexed { i, part ->
            Log.i("SHOT", "$name $i $part")
            SystemClock.sleep(5)
        }
    }

    fun tap(label: String, contains: Boolean = false) {
        val r = find(label, contains)
        tapAt(r.exactCenterX(), r.exactCenterY())
        SystemClock.sleep(300)
    }

    /** Two taps on the same spot, [gapMs] apart. */
    fun doubleTap(label: String, gapMs: Long) {
        val r = find(label, false)
        tapAt(r.exactCenterX(), r.exactCenterY())
        SystemClock.sleep(gapMs)
        tapAt(r.exactCenterX(), r.exactCenterY())
        SystemClock.sleep(2_000)
    }

    /** Swipes up until [label] is on screen. */
    fun scrollTo(label: String) {
        val metrics = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics
        val x = metrics.widthPixels / 2f
        repeat(8) {
            SystemClock.sleep(500)
            if (has(label)) return
            val down = SystemClock.uptimeMillis()
            val from = metrics.heightPixels * 0.75f
            send(MotionEvent.ACTION_DOWN, x, from, down)
            for (step in 1..12) {
                SystemClock.sleep(25)
                send(MotionEvent.ACTION_MOVE, x, from - metrics.heightPixels * 0.04f * step, down)
            }
            SystemClock.sleep(150)
            send(MotionEvent.ACTION_UP, x, from - metrics.heightPixels * 0.48f, down)
        }
    }

    /** Fills the [index]th text box on screen. */
    fun type(index: Int, text: String) {
        SystemClock.sleep(500)
        val boxes = nodes().filter { it.isEditable }
        if (index >= boxes.size) throw AssertionError("Setup: no text box $index. Seen: ${seen()}")
        val args = Bundle()
        args.putCharSequence(AccessibilityNodeInfo.ACTION_ARGUMENT_SET_TEXT_CHARSEQUENCE, text)
        boxes[index].performAction(AccessibilityNodeInfo.ACTION_SET_TEXT, args)
        SystemClock.sleep(300)
    }
}
