
package com.example.onetapbridge

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityServiceInfo
import android.util.Log
import android.view.KeyEvent
import android.view.accessibility.AccessibilityEvent
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class OneTapAccessibilityService : AccessibilityService() {

    companion object {
        private const val TAG = "OneTapBridge"
        private const val TARGET_SCAN_CODE = 605
    }

    override fun onServiceConnected() {
        super.onServiceConnected()

        val config = serviceInfo
        config.flags = config.flags or
                AccessibilityServiceInfo.FLAG_REQUEST_FILTER_KEY_EVENTS

        serviceInfo = config

        Log.i(TAG, "Accessibility Service connected")
        Log.i(TAG, "Waiting for hardware key events...")
    }

    override fun onKeyEvent(event: KeyEvent): Boolean {

        val action = when (event.action) {
            KeyEvent.ACTION_DOWN -> "DOWN"
            KeyEvent.ACTION_UP -> "UP"
            else -> "UNKNOWN"
        }

        val timestamp = SimpleDateFormat(
            "HH:mm:ss.SSS",
            Locale.getDefault()
        ).format(Date())

        val isTarget = event.scanCode == TARGET_SCAN_CODE

        Log.i(TAG, "--------------------------------")
        Log.i(TAG, "Time      : $timestamp")
        Log.i(TAG, "Action    : $action")
        Log.i(TAG, "KeyCode   : ${event.keyCode}")
        Log.i(TAG, "ScanCode  : ${event.scanCode}")
        Log.i(TAG, "Device ID : ${event.deviceId}")
        Log.i(TAG, "Repeat    : ${event.repeatCount}")
        Log.i(TAG, "Target    : $isTarget")

        // Jangan konsumsi event.
        // Biarkan sistem tetap memproses tombol.
        return false
    }

    override fun onAccessibilityEvent(
        event: AccessibilityEvent?
    ) {
        // Belum digunakan pada prototype.
    }

    override fun onInterrupt() {
        Log.w(TAG, "Accessibility Service interrupted")
    }
}
