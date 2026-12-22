
package com.example.onetapbridge

import android.content.ComponentName
import android.content.ServiceConnection
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.IBinder
import android.view.View
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import androidx.recyclerview.widget.LinearLayoutManager
import androidx.recyclerview.widget.RecyclerView
import com.google.android.material.button.MaterialButton
import rikka.shizuku.Shizuku
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.Executors

class MainActivity : AppCompatActivity() {

    private var inputService: IInputService? = null
    private val executor = Executors.newSingleThreadExecutor()
    private val logAdapter = GestureLogAdapter()

    private lateinit var shizukuStatus: TextView
    private lateinit var hardwareStatus: TextView
    private lateinit var emptyLogText: TextView
    private lateinit var gestureLog: RecyclerView

    private val timeFormat = SimpleDateFormat("HH:mm:ss", Locale.getDefault())

    /** Dipanggil UserService (proses terpisah) saat gestur terdeteksi. */
    private val gestureListener = object : IGestureListener.Stub() {
        override fun onGesture(gesture: String?) {
            runOnUiThread { handleGesture(gesture) }
        }
    }

    private val inputServiceConnection = object : ServiceConnection {
        override fun onServiceConnected(name: ComponentName?, binder: IBinder?) {
            android.util.Log.i("OneTapBridge", "onServiceConnected: $name")
            inputService = IInputService.Stub.asInterface(binder)

            try {
                inputService?.startListening(gestureListener)
            } catch (e: Exception) {
                android.util.Log.e("OneTapBridge", "startListening failed: ${e.message}", e)
            }

            hardwareStatus.text = getString(R.string.hw_connected)
            runAccessTest()
        }

        override fun onServiceDisconnected(name: ComponentName?) {
            inputService = null
            runOnUiThread {
                hardwareStatus.text = getString(R.string.hw_disconnected)
            }
        }
    }

    companion object {
        private const val REQUEST_CODE = 1001
    }

    // ---------- Shizuku listeners ----------

    private val binderReceivedListener =
        Shizuku.OnBinderReceivedListener { runOnUiThread { refreshShizukuStatus() } }

    private val binderDeadListener =
        Shizuku.OnBinderDeadListener {
            runOnUiThread { shizukuStatus.text = getString(R.string.shizuku_disconnected) }
        }

    private val permissionListener =
        Shizuku.OnRequestPermissionResultListener { requestCode, grantResult ->
            if (requestCode == REQUEST_CODE) {
                runOnUiThread {
                    if (grantResult == PackageManager.PERMISSION_GRANTED) {
                        refreshShizukuStatus()
                    } else {
                        shizukuStatus.text = getString(R.string.shizuku_permission_denied)
                    }
                }
            }
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        shizukuStatus = findViewById(R.id.shizukuStatus)
        hardwareStatus = findViewById(R.id.hardwareStatus)
        emptyLogText = findViewById(R.id.emptyLogText)
        gestureLog = findViewById(R.id.gestureLog)

        gestureLog.layoutManager = LinearLayoutManager(this)
        gestureLog.adapter = logAdapter

        findViewById<MaterialButton>(R.id.authorizeButton).setOnClickListener {
            requestShizukuPermission()
        }
        findViewById<MaterialButton>(R.id.testButton).setOnClickListener {
            testInputAccess()
        }
        findViewById<MaterialButton>(R.id.clearLogButton).setOnClickListener {
            logAdapter.clear()
            updateEmptyLog()
        }

        Shizuku.addBinderReceivedListener(binderReceivedListener)
        Shizuku.addBinderDeadListener(binderDeadListener)
        Shizuku.addRequestPermissionResultListener(permissionListener)

        refreshShizukuStatus()
        updateEmptyLog()
    }

    override fun onResume() {
        super.onResume()
        refreshShizukuStatus()
    }

    override fun onDestroy() {
        Shizuku.removeBinderReceivedListener(binderReceivedListener)
        Shizuku.removeBinderDeadListener(binderDeadListener)
        Shizuku.removeRequestPermissionResultListener(permissionListener)

        try {
            Shizuku.unbindUserService(userServiceArgs, inputServiceConnection, true)
        } catch (_: Exception) {
        }

        super.onDestroy()
    }

    // ---------- Shizuku lifecycle ----------

    private fun requestShizukuPermission() {
        if (!Shizuku.pingBinder()) {
            shizukuStatus.text = getString(R.string.shizuku_not_running)
            return
        }
        if (Shizuku.checkSelfPermission() == PackageManager.PERMISSION_GRANTED) {
            refreshShizukuStatus()
            return
        }
        Shizuku.requestPermission(REQUEST_CODE)
    }

    private fun refreshShizukuStatus() {
        if (!Shizuku.pingBinder()) {
            shizukuStatus.text = getString(R.string.shizuku_unavailable)
            return
        }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            shizukuStatus.text = getString(R.string.shizuku_need_auth)
            return
        }

        val uid = Shizuku.getUid()
        val backend = if (uid == 2000) "ADB Shell" else "Root/Other"
        shizukuStatus.text = getString(R.string.shizuku_connected_fmt, uid, backend)
    }

    private val userServiceArgs by lazy {
        Shizuku.UserServiceArgs(
            ComponentName(packageName, InputUserService::class.java.name)
        )
            .daemon(false)
            .debuggable(true)
            .processNameSuffix("input")
            .tag("onetap-input")
            .version(4)
    }

    // ---------- Hardware test & binding ----------

    private fun testInputAccess() {
        if (!Shizuku.pingBinder()) {
            shizukuStatus.text = getString(R.string.shizuku_not_running)
            return
        }
        if (Shizuku.checkSelfPermission() != PackageManager.PERMISSION_GRANTED) {
            shizukuStatus.text = getString(R.string.shizuku_need_auth)
            return
        }

        val service = inputService
        if (service != null && service.asBinder().isBinderAlive) {
            runAccessTest()
            return
        }

        hardwareStatus.text = getString(R.string.hw_binding)
        try {
            Shizuku.bindUserService(userServiceArgs, inputServiceConnection)
        } catch (e: Exception) {
            hardwareStatus.text =
                getString(R.string.hw_bind_failed, e.javaClass.simpleName, e.message)
        }
    }

    private fun runAccessTest() {
        val service = inputService ?: return
        executor.execute {
            try {
                val result = service.testInputAccess()
                android.util.Log.i("OneTapBridge", result)
                runOnUiThread { hardwareStatus.text = result }
            } catch (e: Exception) {
                runOnUiThread {
                    hardwareStatus.text = getString(R.string.hw_test_error, e.message)
                }
            }
        }
    }

    // ---------- Gesture handling ----------

    private fun handleGesture(gesture: String?) {
        val label = when (gesture) {
            "SINGLE_CLICK" -> getString(R.string.gesture_single)
            "DOUBLE_CLICK" -> getString(R.string.gesture_double)
            "TRIPLE_CLICK" -> getString(R.string.gesture_triple)
            "LONG_CLICK" -> getString(R.string.gesture_long)
            else -> gesture ?: getString(R.string.gesture_unknown)
        }

        logAdapter.add(GestureLogEntry(timeFormat.format(Date()), label))
        updateEmptyLog()

        Toast.makeText(this, label, Toast.LENGTH_SHORT).show()
    }

    private fun updateEmptyLog() {
        emptyLogText.visibility =
            if (logAdapter.itemCount == 0) View.VISIBLE else View.GONE
    }
}
