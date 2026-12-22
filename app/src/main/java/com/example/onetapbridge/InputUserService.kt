
package com.example.onetapbridge

import android.content.Context
import android.os.Process
import android.os.RemoteException
import android.util.Log
import androidx.annotation.Keep
import java.io.File
import java.io.FileInputStream
import java.nio.ByteBuffer
import java.nio.ByteOrder

@Keep
class InputUserService : IInputService.Stub {

    constructor() : super() {
        Log.i(TAG, "Constructor () executed. UID=${Process.myUid()}")
    }

    constructor(context: Context) : super() {
        Log.i(TAG, "Constructor (Context) executed. UID=${Process.myUid()}")
    }

    override fun destroy() {
        Log.i(TAG, "Destroy called")
        stopListening()
        kotlin.system.exitProcess(0)
    }

    override fun testInputAccess(): String {
        Log.i(TAG, "testInputAccess called")

        val path = DEVICE_PATH
        val device = File(path)
        val result = StringBuilder()

        result.appendLine("=== OneTap Input Access Test ===")
        result.appendLine("Service UID: ${Process.myUid()}")
        result.appendLine("Device path: $path")
        result.appendLine("Device exists: ${device.exists()}")
        result.appendLine("Can read: ${device.canRead()}")

        try {
            FileInputStream(device).use {
                result.appendLine("OPEN $path: SUCCESS")
            }
        } catch (e: Exception) {
            result.appendLine("OPEN $path: FAILED")
            result.appendLine("${e.javaClass.simpleName}: ${e.message}")
        }

        try {
            val groups = File("/proc/self/status")
                .readLines()
                .firstOrNull { it.startsWith("Groups:") }
            result.appendLine(groups ?: "Groups: unavailable")

            val selinux = File("/proc/self/attr/current")
                .readText()
                .trim()
            result.appendLine("SELinux: $selinux")
        } catch (e: Exception) {
            result.appendLine("Process info: ${e.message}")
        }

        return result.toString()
    }

    // ---------------------------------------------------------------------
    // Input reading + gesture detection
    // ---------------------------------------------------------------------

    override fun startListening(listener: IGestureListener?) {
        Log.i(TAG, "startListening called")
        stopListening()

        if (listener == null) {
            Log.w(TAG, "startListening: null listener")
            return
        }
        currentListener = listener

        val thread = Thread({ readLoop(listener) }, "onetap-input-reader")
        thread.isDaemon = true
        readerThread = thread
        thread.start()
    }

    override fun stopListening() {
        readerThread?.let {
            running = false
            it.interrupt()
            readerThread = null
            Log.i(TAG, "stopListening: reader stopped")
        }
    }

    private fun readLoop(listener: IGestureListener) {
        running = true
        try {
            FileInputStream(File(DEVICE_PATH)).use { input ->
                Log.i(TAG, "readLoop: device opened, waiting for events...")
                val buffer = ByteArray(EVENT_SIZE)

                while (running && !Thread.currentThread().isInterrupted) {
                    val read = readFully(input, buffer)
                    if (read < EVENT_SIZE) {
                        Log.i(TAG, "readLoop: stream ended (read=$read)")
                        break
                    }

                    val event = parseEvent(buffer)
                    if (event.type != EV_KEY || event.code != TARGET_CODE) {
                        continue
                    }

                    Log.i(TAG, "EV_KEY code=${event.code} value=${event.value}")
                    onKeyEvent(event.value, listener)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "readLoop error: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    /** Baca tepat [len] byte, atau kembalikan apa yang terbaca bila stream habis. */
    private fun readFully(input: FileInputStream, buffer: ByteArray): Int {
        var offset = 0
        while (offset < buffer.size) {
            val n = input.read(buffer, offset, buffer.size - offset)
            if (n < 0) break
            offset += n
        }
        return offset
    }

    /**
     * struct input_event di arm64 (24 byte):
     *   struct timeval { long tv_sec; long tv_usec; }  -> 16 byte
     *   __u16 type; __u16 code; __s32 value;           -> 8 byte
     * Total 24 byte, little-endian.
     */
    private fun parseEvent(buffer: ByteArray): InputEvent {
        val bb = ByteBuffer.wrap(buffer).order(ByteOrder.LITTLE_ENDIAN)
        bb.position(16) // lewati timeval
        val type = bb.short.toInt()
        val code = bb.short.toInt() and 0xFFFF
        val value = bb.int
        return InputEvent(type, code, value)
    }

    private fun onKeyEvent(value: Int, listener: IGestureListener) {
        val now = System.currentTimeMillis()

        when (value) {
            KEY_UP -> {
                // Lepas tombol: ukur durasi tekan.
                if (pressStart == 0L) return
                val duration = now - pressStart
                pressStart = 0L

                if (duration >= LONG_PRESS_MS) {
                    resetTapSequence()
                    emit(listener, "LONG_CLICK")
                } else {
                    // Klik pendek: masuk urutan multi-tap.
                    pendingTaps += 1
                    lastTapTime = now
                    scheduleTapResolution()
                }
            }
            KEY_DOWN -> {
                if (pressStart == 0L) pressStart = now
            }
        }
    }

    /**
     * Tunggu jendela multi-tap. Bila tidak ada klik tambahan dalam
     * [MULTI_TAP_MS], hitung jumlah klik dan kirim gestur final.
     */
    private fun scheduleTapResolution() {
        tapThread?.interrupt()
        val worker = Thread({
            try {
                Thread.sleep(MULTI_TAP_MS)
            } catch (_: InterruptedException) {
                // Ada klik tambahan: thread resolution lama dibatalkan.
                return@Thread
            }
            synchronized(this) {
                val taps = pendingTaps
                resetTapSequence()
                if (taps > 0) {
                    val name = when (taps) {
                        1 -> "SINGLE_CLICK"
                        2 -> "DOUBLE_CLICK"
                        3 -> "TRIPLE_CLICK"
                        else -> "MULTI_CLICK_$taps"
                    }
                    currentListener?.let { emit(it, name) }
                }
            }
        }, "onetap-tap-resolver")
        worker.isDaemon = true
        tapThread = worker
        worker.start()
    }

    private fun resetTapSequence() {
        pendingTaps = 0
        lastTapTime = 0L
    }

    private fun emit(listener: IGestureListener, gesture: String) {
        Log.i(TAG, "Gesture: $gesture")
        try {
            listener.onGesture(gesture)
        } catch (e: RemoteException) {
            Log.e(TAG, "emit failed: ${e.message}")
        }
    }

    private data class InputEvent(val type: Int, val code: Int, val value: Int)

    companion object {
        private const val TAG = "OneTapUserService"
        private const val DEVICE_PATH = "/dev/input/event0"

        private const val EVENT_SIZE = 24
        private const val EV_KEY = 0x01
        private const val TARGET_CODE = 605 // 0x025d, tombol One-Tap TECNO

        private const val KEY_UP = 0
        private const val KEY_DOWN = 1

        private const val LONG_PRESS_MS = 500L
        private const val MULTI_TAP_MS = 300L

        @Volatile private var running = false
        @Volatile private var pressStart = 0L
        @Volatile private var pendingTaps = 0
        @Volatile private var lastTapTime = 0L

        private var readerThread: Thread? = null
        private var tapThread: Thread? = null
        @Volatile private var currentListener: IGestureListener? = null
    }
}
