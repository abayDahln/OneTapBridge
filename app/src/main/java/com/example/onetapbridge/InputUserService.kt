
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

        val result = StringBuilder()
        result.appendLine("=== OneTap Input Access Test ===")
        result.appendLine("Service UID: ${Process.myUid()}")
        result.appendLine("Detected devices:")

        var openable = 0
        for (path in candidateDevicePaths()) {
            val device = File(path)
            if (!device.exists()) continue
            val canRead = device.canRead()
            var openResult = "-"
            try {
                FileInputStream(device).use { openResult = "OPEN OK" ; openable++ }
            } catch (e: Exception) {
                openResult = "OPEN FAIL: ${e.javaClass.simpleName}"
            }
            result.appendLine("  $path exists=${device.exists()} readable=$canRead $openResult")
        }

        result.appendLine("Openable devices: $openable")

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
    // Input reading + gesture detection (auto-detect across all devices)
    // ---------------------------------------------------------------------

    override fun startListening(listener: IGestureListener?) {
        Log.i(TAG, "startListening called")
        stopListening()

        if (listener == null) {
            Log.w(TAG, "startListening: null listener")
            return
        }
        currentListener = listener
        running = true

        val paths = candidateDevicePaths()
        var started = 0
        for (path in paths) {
            val f = File(path)
            if (!f.exists() || !f.canRead()) continue

            val thread = Thread({ readLoop(path, listener) }, "onetap-reader-$path")
            thread.isDaemon = true
            synchronized(readerThreads) { readerThreads.add(thread) }
            thread.start()
            started++
        }
        Log.i(TAG, "startListening: started $started reader thread(s) for $paths")
    }

    override fun stopListening() {
        running = false
        synchronized(readerThreads) {
            for (t in readerThreads) t.interrupt()
            readerThreads.clear()
        }
        tapThread?.interrupt()
        tapThread = null
        Log.i(TAG, "stopListening: readers stopped")
    }

    private fun readLoop(path: String, listener: IGestureListener) {
        try {
            FileInputStream(File(path)).use { input ->
                Log.i(TAG, "readLoop[$path]: opened, waiting for events...")
                val buffer = ByteArray(EVENT_SIZE)

                while (running && !Thread.currentThread().isInterrupted) {
                    val read = readFully(input, buffer)
                    if (read < EVENT_SIZE) {
                        Log.i(TAG, "readLoop[$path]: stream ended (read=$read)")
                        break
                    }

                    val event = parseEvent(buffer)
                    if (event.type != EV_KEY) continue
                    if (!isOneTapCode(event.code)) continue

                    Log.i(TAG, "readLoop[$path]: EV_KEY code=${event.code} value=${event.value}")
                    onKeyEvent(event.value, listener)
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "readLoop[$path] error: ${e.javaClass.simpleName}: ${e.message}")
        }
    }

    /**
     * Baca tepat [buffer].size byte, atau kembalikan apa yang terbaca bila stream habis.
     */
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

    /**
     * Tentukan apakah [code] adalah tombol One-Tap.
     *
     * PENTING: auto-learn membabi buta DIHAPUS. Sebelumnya kode apa pun yang tak
     * dikenal dianggap tombol, sehingga touchscreen (BTN_TOUCH = 330) ikut tertangkap
     * dan setiap sentuhan layar salah dikenali sebagai klik. Sekarang:
     *   - Selalu terima code yang ada di TARGET_CODES (dikenal, mis. 605).
     *   - Tolak code sistem/touch yang diketahui (SYSTEM_KEY_CODES).
     *   - Tolak sisanya; bila sebuah model memakai scan code lain, tambahkan ke
     *     TARGET_CODES (lihat docs/device-compatibility.md).
     */
    private fun isOneTapCode(code: Int): Boolean {
        return code in TARGET_CODES
    }

    private fun onKeyEvent(value: Int, listener: IGestureListener) {
        val now = System.currentTimeMillis()

        when (value) {
            KEY_UP -> {
                if (pressStart == 0L) return
                val duration = now - pressStart
                pressStart = 0L

                if (duration >= LONG_PRESS_MS) {
                    resetTapSequence()
                    emit(listener, "LONG_CLICK")
                } else {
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
     *
     * Memakai nomor generasi [tapGeneration] agar hanya resolver TERBARU yang
     * boleh mengirim gestur. Tanpa ini, resolver lama yang keburu lewat sleep
     * bisa mengirim gestur duplikat saat tap baru datang berdekatan.
     */
    private fun scheduleTapResolution() {
        tapThread?.interrupt()
        val myGeneration = ++tapGeneration

        val worker = Thread({
            try {
                Thread.sleep(MULTI_TAP_MS)
            } catch (_: InterruptedException) {
                return@Thread
            }
            synchronized(this) {
                // Bila sudah ada tap baru, resolver ini usang -> jangan kirim.
                if (myGeneration != tapGeneration) return@Thread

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

        private const val EVENT_SIZE = 24
        private const val EV_KEY = 0x01

        private const val KEY_UP = 0
        private const val KEY_DOWN = 1

        private const val LONG_PRESS_MS = 500L
        private const val MULTI_TAP_MS = 300L

        /** Berapa banyak node /dev/input/event* yang dipindai. */
        private const val MAX_EVENT_NODES = 32

        /**
         * Scan code yang DIKETAHUI sebagai tombol One-Tap. 605 = 0x025d (TECNO
         * CAMON 40 Pro 5G).
         *
         * Tombol One-Tap umumnya memakai scan code yang tidak ter-map ke key Android.
         * Bila model lain memakai scan code berbeda, TAMBAHKAN di sini (lihat
         * docs/device-compatibility.md untuk cara menemukannya via `getevent -lt`).
         * Auto-learn sengaja tidak dipakai agar touchscreen (BTN_TOUCH=330) dan
         * tombol sistem tidak ikut tertangkap.
         */
        private val TARGET_CODES = setOf(605)

        @Volatile private var running = false
        @Volatile private var pressStart = 0L
        @Volatile private var pendingTaps = 0
        @Volatile private var lastTapTime = 0L
        @Volatile private var tapGeneration = 0

        private val readerThreads = mutableListOf<Thread>()
        private var tapThread: Thread? = null
        @Volatile private var currentListener: IGestureListener? = null

        /** Daftar path kandidat: /dev/input/event0 .. eventN yang ada. */
        private fun candidateDevicePaths(): List<String> {
            val dir = File("/dev/input")
            val listed = dir.listFiles { f -> f.name.startsWith("event") }
                ?.map { it.absolutePath }
                ?.sorted()
            if (!listed.isNullOrEmpty()) return listed

            // Fallback bila listing tidak diizinkan: coba event0..eventN.
            return (0 until MAX_EVENT_NODES).map { "/dev/input/event$it" }
        }
    }
}
