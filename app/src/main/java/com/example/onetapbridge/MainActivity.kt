
package com.example.onetapbridge

import android.app.Activity
import android.content.pm.PackageManager
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView
import rikka.shizuku.Shizuku
import android.content.ComponentName
import android.content.ServiceConnection
import android.os.IBinder
import android.widget.Toast
import java.util.concurrent.Executors

class MainActivity : Activity() {

    private var inputService: IInputService? = null

    private val executor = Executors.newSingleThreadExecutor()

    /** Dipanggil UserService (proses terpisah) saat gestur terdeteksi. */
    private val gestureListener = object : IGestureListener.Stub() {
        override fun onGesture(gesture: String?) {
            android.util.Log.i("OneTapBridge", "Gesture received: $gesture")
            runOnUiThread {
                val text = when (gesture) {
                    "SINGLE_CLICK" -> "Single Click"
                    "DOUBLE_CLICK" -> "Double Click"
                    "TRIPLE_CLICK" -> "Triple Click"
                    "LONG_CLICK" -> "Long Click"
                    else -> gesture ?: "Unknown"
                }
                Toast.makeText(
                    this@MainActivity,
                    text,
                    Toast.LENGTH_SHORT
                ).show()
                statusText.text = "Gesture: $text"
            }
        }
    }

    private val inputServiceConnection = object : ServiceConnection {

        override fun onServiceConnected(
            name: ComponentName?,
            binder: IBinder?
        ) {
            android.util.Log.i(
                "OneTapBridge",
                "onServiceConnected: $name, binder=$binder"
            )
            inputService = IInputService.Stub.asInterface(binder)

            // Mulai membaca event tombol; hasilnya dikirim ke gestureListener.
            try {
                inputService?.startListening(gestureListener)
                android.util.Log.i("OneTapBridge", "startListening() called")
            } catch (e: Exception) {
                android.util.Log.e("OneTapBridge", "startListening failed: ${e.message}", e)
            }

            statusText.text = "UserService connected. Waiting for button..."

            executor.execute {
                try {
                    val result = inputService?.testInputAccess()
                        ?: "Service unavailable"

                    android.util.Log.i("OneTapBridge", result)

                    runOnUiThread {
                        statusText.text =
                            "$result\n\nWaiting for One-Tap button..."
                    }
                } catch (e: Exception) {
                    runOnUiThread {
                        statusText.text = "Error: ${e.message}"
                    }
                }
            }
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            inputService = null
            runOnUiThread {
                statusText.text = "UserService disconnected"
            }
        }
    }

    companion object {
        private const val REQUEST_CODE = 1001
    }

    private lateinit var statusText: TextView


    private val binderReceivedListener =
        Shizuku.OnBinderReceivedListener {
            runOnUiThread {
                refreshStatus()
            }
        }

    private val binderDeadListener =
        Shizuku.OnBinderDeadListener {
            runOnUiThread {
                statusText.text = "Shizuku disconnected"
            }
        }


    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener {
                requestCode, grantResult ->

            if (requestCode == REQUEST_CODE) {
                runOnUiThread {
                    if (grantResult == PackageManager.PERMISSION_GRANTED) {
                        refreshStatus()
                    } else {
                        statusText.text = "Permission denied"
                    }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        Shizuku.addBinderReceivedListener(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)

        statusText = TextView(this).apply {
            textSize = 16f
            text = "Checking Shizuku..."
        }

        val authorizeButton = Button(this).apply {
            text = "Authorize Shizuku"

            setOnClickListener {
                requestShizukuPermission()
            }
        }
        val testButton = Button(this).apply {
            text = "Test Hardware Input Access"
            setOnClickListener {
                testInputAccess()
            }
        }


        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setPadding(48, 48, 48, 48)

            addView(statusText)
            addView(authorizeButton)
        }

        layout.addView(testButton)
        setContentView(layout)
        refreshStatus()
    }

    private fun requestShizukuPermission() {
        if (!Shizuku.pingBinder()) {
            statusText.text = "Shizuku is not running"
            return
        }

        if (Shizuku.checkSelfPermission() ==
            PackageManager.PERMISSION_GRANTED
        ) {
            refreshStatus()
            return
        }

        Shizuku.requestPermission(REQUEST_CODE)
    }

    private fun refreshStatus() {
        if (!Shizuku.pingBinder()) {
            statusText.text = "Shizuku unavailable"
            return
        }

        if (Shizuku.checkSelfPermission() !=
            PackageManager.PERMISSION_GRANTED
        ) {
            statusText.text = "Shizuku connected\nAuthorization required"
            return
        }

        val uid = Shizuku.getUid()

        statusText.text = """
            Shizuku connected
            Permission: Granted
            UID: $uid
            Backend: ${if (uid == 2000) "ADB Shell" else "Root/Other"}
        """.trimIndent()
    }

    override fun onResume() {
        super.onResume()
        refreshStatus()
    }

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(
                packageName,
                InputUserService::class.java.name
            )
        )
            .daemon(false)
            .debuggable(true)
            .processNameSuffix("input")
            .tag("onetap-input")
            .version(4)
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionListener)

        try {
            Shizuku.unbindUserService(userServiceArgs, inputServiceConnection, true)
        } catch (_: Exception) {}

        super.onDestroy()
    }

    private fun testInputAccess() {
        if (!Shizuku.pingBinder()) {
            statusText.text = "Shizuku is not running"
            return
        }

        if (Shizuku.checkSelfPermission() !=
            PackageManager.PERMISSION_GRANTED
        ) {
            statusText.text = "Permission required"
            return
        }

        val service = inputService
        if (service != null && service.asBinder().isBinderAlive) {
            statusText.text = "Executing test via existing service..."
            executor.execute {
                try {
                    val result = service.testInputAccess()
                    runOnUiThread { statusText.text = result }
                } catch (e: Exception) {
                    runOnUiThread {
                        statusText.text = "Service call error: ${e.message}"
                        inputService = null
                    }
                }
            }
            return
        }

        statusText.text = "Binding UserService (v4)..."
        android.util.Log.i("OneTapBridge", "Calling Shizuku.bindUserService()")

        try {
            Shizuku.bindUserService(
                userServiceArgs,
                inputServiceConnection
            )
            android.util.Log.i("OneTapBridge", "Shizuku.bindUserService returned without exception")
        } catch (e: Exception) {
            android.util.Log.e("OneTapBridge", "bindUserService exception: ${e.message}", e)
            statusText.text = """
                BIND FAILED
                ${e.javaClass.simpleName}
                ${e.message}
            """.trimIndent()
        }
    }

}
