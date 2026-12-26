
package com.midegg.app.touch

import android.content.Context
import android.graphics.Point
import android.os.Build
import android.util.DisplayMetrics
import android.view.WindowManager

/**
 * 触控注入器：通过无障碍服务的 dispatchGesture 完成点击/长按。
 */
class TouchInjector(private val context: Context) {

    interface GestureTapListener {
        fun dispatchTap(x: Float, y: Float): Boolean
        fun dispatchDown(x: Float, y: Float): Boolean = false
        fun dispatchUp(x: Float, y: Float): Boolean = false
    }

    private var accessibilityFallback: GestureTapListener? = null

    fun setAccessibilityFallback(l: GestureTapListener?) { accessibilityFallback = l }

    fun tap(nx: Float, ny: Float, absolute: Boolean = false): Boolean {
        val (px, py) = toPx(nx, ny, absolute)
        accessibilityFallback?.let { if (it.dispatchTap(px, py)) return true }
        return false
    }

    fun down(nx: Float, ny: Float, absolute: Boolean = false): Boolean {
        val (px, py) = toPx(nx, ny, absolute)
        accessibilityFallback?.let { if (it.dispatchDown(px, py)) return true }
        return false
    }

    fun up(nx: Float, ny: Float, absolute: Boolean = false): Boolean {
        val (px, py) = toPx(nx, ny, absolute)
        accessibilityFallback?.let { if (it.dispatchUp(px, py)) return true }
        return false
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
}
