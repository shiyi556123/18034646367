package com.midegg.app.service

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.graphics.Path
import android.os.Build
import android.view.accessibility.AccessibilityEvent
import com.midegg.app.touch.TouchInjector

class TouchAccessibilityService : AccessibilityService(), TouchInjector.GestureTapListener {

    override fun onServiceConnected() {
        super.onServiceConnected()
        TouchInjectorHolder.register(this)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) { }
    override fun onInterrupt() { }

    override fun onDestroy() {
        TouchInjectorHolder.unregister(this)
        super.onDestroy()
    }

    override fun dispatchTap(x: Float, y: Float): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 60L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    override fun dispatchDown(x: Float, y: Float): Boolean {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.N) return false
        val path = Path().apply { moveTo(x, y) }
        val gesture = GestureDescription.Builder()
            .addStroke(GestureDescription.StrokeDescription(path, 0, 2000L))
            .build()
        return dispatchGesture(gesture, null, null)
    }

    override fun dispatchUp(x: Float, y: Float): Boolean {
        return true
    }

    companion object {
        private object TouchInjectorHolder {
            private var inst: TouchAccessibilityService? = null
            @Synchronized fun register(s: TouchAccessibilityService) { inst = s }
            @Synchronized fun unregister(s: TouchAccessibilityService) { if (inst === s) inst = null }
            @Synchronized fun get(): TouchAccessibilityService? = inst
        }
        fun instance(): TouchAccessibilityService? = TouchInjectorHolder.get()
    }
}
