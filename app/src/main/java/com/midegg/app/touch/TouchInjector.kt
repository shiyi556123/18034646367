package com.midegg.app.touch

import android.content.Context
import android.graphics.Point
import android.os.Build
import android.os.IBinder
import android.os.SystemClock
import android.util.DisplayMetrics
import android.view.MotionEvent
import android.view.WindowManager
import rikka.shizuku.Shizuku

class TouchInjector(private val context: Context) {

    interface GestureTapListener {
        fun dispatchTap(x: Float, y: Float): Boolean
        fun dispatchDown(x: Float, y: Float): Boolean = false
        fun dispatchUp(x: Float, y: Float): Boolean = false
    }

    private var accessibilityFallback: GestureTapListener? = null
    private var inputManagerProxy: Any? = null

    fun setAccessibilityFallback(l: GestureTapListener?) { accessibilityFallback = l }

    private fun ensureShizuku(): Boolean = try {
        Shizuku.pingBinder()
    } catch (_: Throwable) { false }

    fun tap(nx: Float, ny: Float, absolute: Boolean = false): Boolean {
        val (px, py) = toPx(nx, ny, absolute)
        if (ensureShizuku() && injectMetricDnUp(px, py, 30L)) return true
        accessibilityFallback?.let { if (it.dispatchTap(px, py)) return true }
        return injectShell("tap", px, py)
    }

    fun down(nx: Float, ny: Float, absolute: Boolean = false): Boolean {
        val (px, py) = toPx(nx, ny, absolute)
        if (ensureShizuku() && injectDown(px, py)) return true
        accessibilityFallback?.let { if (it.dispatchDown(px, py)) return true }
        return injectShell("motionevent", px, py, action = "DOWN")
    }

    fun up(nx: Float, ny: Float, absolute: Boolean = false): Boolean {
        val (px, py) = toPx(nx, ny, absolute)
        if (ensureShizuku() && injectUp(px, py)) return true
        accessibilityFallback?.let { if (it.dispatchUp(px, py)) return true }
        return injectShell("motionevent", px, py, action = "UP")
    }

    private fun toPx(nx: Float, ny: Float, absolute: Boolean): Pair<Float, Float> {
        val size = screenSize()
        return Pair(if (absolute) nx else nx * size.x, if (absolute) ny else ny * size.y)
    }

    private fun screenSize(): Point {
        val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.currentWindowMetrics.bounds
            Point(b.width(), b.height())
        } else {
            val m = DisplayMetrics()
            @Suppress("DEPRECATION") wm.defaultDisplay.getRealMetrics(m)
            Point(m.widthPixels, m.heightPixels)
        }
    }

    private fun inputManager(): Any? {
        inputManagerProxy?.let { return it }
        return try {
            val binder = Shizuku.bindService(
                android.content.ComponentName("android", "android.hardware.input.InputManager"), null
            ) ?: run {
                val clazz = Class.forName("android.os.ServiceManager")
                clazz.getMethod("getService", String::class.java).invoke(null, "input") as IBinder
            }
            val stub = Class.forName("android.hardware.input.IInputManager\$Stub")
            val proxy = stub.getMethod("asInterface", IBinder::class.java).invoke(null, binder)
            inputManagerProxy = proxy
            proxy
        } catch (t: Throwable) {
            null
        }
    }

    private fun injectEvent(ev: MotionEvent): Boolean {
        return try {
            val proxy = inputManager() ?: return false
            val m = Class.forName("android.hardware.input.IInputManager")
                .getMethod("injectInputEvent", android.view.InputEvent::class.java, Int::class.javaPrimitiveType)
            m.invoke(proxy, ev, 0)
            true
        } catch (t: Throwable) { false }
    }

    private fun makeEvent(down: Long, event: Long, action: Int, x: Float, y: Float): MotionEvent {
        val props = arrayOf(MotionEvent.PointerProperties().apply { id = 0; toolType = MotionEvent.TOOL_TYPE_FINGER })
        val coords = arrayOf(MotionEvent.PointerCoords().apply { this.x = x; this.y = y; pressure = 1f; size = 1f })
        return MotionEvent.obtain(down, event, action, 1, props, coords, 0, 0, 1f, 1f, 0, 0, 0, 0)
    }

    private fun injectDown(x: Float, y: Float): Boolean {
        val now = SystemClock.uptimeMillis()
        return injectEvent(makeEvent(now, now, MotionEvent.ACTION_DOWN, x, y))
    }

    private fun injectUp(x: Float, y: Float): Boolean {
        val now = SystemClock.uptimeMillis()
        return injectEvent(makeEvent(now, now, MotionEvent.ACTION_UP, x, y))
    }

    private fun injectMetricDnUp(x: Float, y: Float, gapMs: Long): Boolean {
        val down = SystemClock.uptimeMillis()
        if (!injectEvent(makeEvent(down, down, MotionEvent.ACTION_DOWN, x, y))) return false
        Thread.sleep(gapMs)
        val up = SystemClock.uptimeMillis()
        return injectEvent(makeEvent(down, up, MotionEvent.ACTION_UP, x, y))
    }

    private fun injectShell(cmd: String, x: Float, y: Float, action: String = ""): Boolean {
        return try {
            val parts = when (cmd) {
                "tap" -> arrayOf("input", "tap", x.toInt().toString(), y.toInt().toString())
                "motionevent" -> arrayOf("input", "motionevent", action, x.toInt().toString(), y.toInt().toString())
                else -> return false
            }
            if (ensureShizuku()) {
                val args = ArrayList<String>()
                parts.forEach { args.add(it) }
                Shizuku.newProcess(args.toTypedArray(), null, null)
                true
            } else {
                Runtime.getRuntime().exec(arrayOf("sh", "-c", parts.joinToString(" "))).waitFor() == 0
            }
        } catch (t: Throwable) { false }
    }
}
