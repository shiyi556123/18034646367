package com.midegg.app.util

import android.app.Activity
import rikka.shizuku.Shizuku

object ShizukuHelper {
    const val REQUEST_CODE = 11235

    private val listener = object : Shizuku.OnRequestPermissionResultListener {
        override fun onRequestPermissionResult(requestCode: Int, grantResult: Int) {
            if (requestCode == REQUEST_CODE) {
                callback?.invoke(grantResult == android.content.pm.PackageManager.PERMISSION_GRANTED)
            }
        }
    }
    private var callback: ((Boolean) -> Unit)? = null
    private var registered = false

    fun ensureRuntime() {
        if (!registered) {
            Shizuku.addRequestPermissionResultListener(listener)
            registered = true
        }
    }

    fun isGranted(): Boolean {
        return try {
            Shizuku.pingBinder() && Shizuku.checkSelfPermission() == android.content.pm.PackageManager.PERMISSION_GRANTED
        } catch (_: Throwable) { false }
    }

    fun request(activity: Activity, onResult: ((Boolean) -> Unit)? = null) {
        callback = onResult
        ensureRuntime()
        if (Shizuku.pingBinder()) {
            if (!isGranted()) {
                Shizuku.requestPermission(REQUEST_CODE)
            } else {
                onResult?.invoke(true)
            }
        } else {
            onResult?.invoke(false)
        }
    }
}
