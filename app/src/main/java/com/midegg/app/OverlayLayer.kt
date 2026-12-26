package com.midegg.app

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.os.Build
import android.view.Gravity
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView

@SuppressLint("ClickableViewAccessibility")
class OverlayLayer(private val context: Context) {

    var onPick: ((x: Float, y: Float, nx: Float, ny: Float) -> Unit)? = null

    private val wm = context.getSystemService(Context.WINDOW_SERVICE) as WindowManager
    private var root: FrameLayout? = null
    private var hint: TextView? = null

    private val params = WindowManager.LayoutParams(
        WindowManager.LayoutParams.MATCH_PARENT,
        WindowManager.LayoutParams.MATCH_PARENT,
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        else
            WindowManager.LayoutParams.TYPE_PHONE,
        WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
            WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
            WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS,
        PixelFormat.TRANSLUCENT
    ).apply {
        gravity = Gravity.TOP or Gravity.START
    }

    fun isShowing(): Boolean = root != null

    fun show() {
        if (isShowing()) return
        val frame = FrameLayout(context).apply {
            setBackgroundColor(Color.argb(40, 255, 255, 255))
            setOnTouchListener { v, ev ->
                if (ev.action == MotionEvent.ACTION_UP) {
                    val x = ev.rawX
                    val y = ev.rawY
                    val size = screenSize()
                    val nx = x / size.x
                    val ny = y / size.y
                    onPick?.invoke(x, y, nx, ny)
                }
                true
            }
        }
        hint = TextView(context).apply {
            text = "👆 点击屏幕上的目标按键位置\n（点击后自动关闭）"
            setTextColor(Color.BLACK)
            textSize = 16f
            setBackgroundColor(Color.argb(200, 255, 255, 255))
            setPadding(24, 16, 24, 16)
        }
        frame.addView(hint, FrameLayout.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            Gravity.TOP or Gravity.CENTER_HORIZONTAL
        ))
        hint?.y = 200f
        root = frame
        try {
            wm.addView(frame, params)
        } catch (_: Throwable) { }
    }

    fun hide() {
        root?.let {
            try { wm.removeView(it) } catch (_: Throwable) { }
        }
        root = null
        hint = null
    }

    fun dismiss() = hide()

    private fun screenSize(): Point {
        val size = Point()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val b = wm.currentWindowMetrics.bounds
            size.set(b.width(), b.height())
        } else {
            @Suppress("DEPRECATION")
            wm.defaultDisplay.getRealSize(size)
        }
        return size
    }
}
