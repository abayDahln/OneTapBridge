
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
     * Ciri tombol One-Tap: scan code Linux yang TIDAK ter-map ke key Android normal
     * (bukan volume/power/home/nav/camera, dsb). Karena nomor device & scan code bisa
     * berbeda antar model TECNO, kita:
     *   1. Selalu terima code yang ada di TARGET_CODES (dikenal, mis. 605).
     *   2. Tolak code sistem yang diketahui (SYSTEM_KEY_CODES).
     *   3. Auto-learn: code EV_KEY pertama yang belum dikenal dianggap tombol One-Tap
     *      dan ditambahkan ke himpunan.
     */
    private fun isOneTapCode(code: Int): Boolean {
        if (code in TARGET_CODES) return true
        if (code in SYSTEM_KEY_CODES) return false

        // Auto-learn: hanya sekali per code.
        if (learnedCodes.add(code)) {
            Log.i(TAG, "isOneTapCode: auto-learned One-Tap code=$code (0x${code.toString(16)})")
        }
        return true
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
         * CAMON 40 Pro 5G). Tambahkan kode model lain di sini bila perlu.
         */
        private val TARGET_CODES = setOf(605)

        /**
         * Scan code Linux untuk tombol sistem yang ter-map ke Android. Ini diabaikan
         * agar volume/power/nav tidak dianggap sebagai tombol One-Tap.
         * Nilai = KEY_* dari linux/input-event-codes.h yang umum pada perangkat.
         */
        private val SYSTEM_KEY_CODES = setOf(
            1,   // KEY_ESC
            2, 3, 4, 5, 6, 7, 8, 9, 10, 11, // 1..0
            14,  // KEY_BACKSPACE
            15,  // KEY_TAB
            16, 17, 18, 19, 20, 21, 22, 23, 24, 25, 26, 27, 28, // Q..ENTER
            29,  // KEY_LEFTCTRL
            42,  // KEY_LEFTSHIFT
            56,  // KEY_LEFTALT
            57,  // KEY_SPACE
            58, 59, 60, 61, 62, 63, 64, 65, 66, 67, 68, // F1..F10
            71,  // KEY_KP7 (num row)
            80,  // KEY_KP8
            81,  // KEY_KP9
            86,  // KEY_KP0? (varies)
            87,  // KEY_F11
            96,  // KEY_KPENTER
            102, // KEY_HOME
            103, // KEY_UP
            104, // KEY_PAGEUP
            105, // KEY_LEFT
            106, // KEY_RIGHT
            107, // KEY_END
            108, // KEY_DOWN
            109, // KEY_PAGEDOWN
            110, // KEY_INSERT
            111, // KEY_DELETE
            113, // KEY_MUTE
            114, // KEY_VOLUMEDOWN
            115, // KEY_VOLUMEUP
            116, // KEY_POWER
            119, // KEY_PAUSE
            121, // KEY_KPCOMMA
            122, // KEY_HANGEUL
            125, // KEY_LEFTMETA
            126, // KEY_RIGHTMETA
            127, // KEY_COMPOSE
            139, // KEY_MENU
            142, // KEY_SLEEP
            143, // KEY_WAKEUP
            158, // KEY_BACK
            163, // KEY_NEXTSONG
            164, // KEY_PLAYPAUSE
            165, // KEY_PREVIOUSSONG
            166, // KEY_STOPCD
            167, // KEY_RECORD
            168, // KEY_REWIND
            169, // KEY_PHONE
            172, // KEY_HOMEPAGE
            173, // KEY_REFRESH
            174, // KEY_EXIT
            183, // KEY_F13
            184, // KEY_F14
            185, // KEY_F15
            186, // KEY_F16
            187, // KEY_F17
            188, // KEY_F18
            190, // KEY_F20
            191, // KEY_F21
            217, // KEY_SEARCH
            212, // KEY_CAMERA
            224, // KEY_BRIGHTNESSDOWN
            225, // KEY_BRIGHTNESSUP
            226, // KEY_MEDIA
            227, // KEY_SWITCHVIDEOMODE
            240, // KEY_UNKNOWN
            248, // KEY_MICMUTE
            278, // KEY_... (vendor)
        )

        @Volatile private var running = false
        @Volatile private var pressStart = 0L
        @Volatile private var pendingTaps = 0
        @Volatile private var lastTapTime = 0L
        @Volatile private var tapGeneration = 0

        private val readerThreads = mutableListOf<Thread>()
        private var tapThread: Thread? = null
        @Volatile private var currentListener: IGestureListener? = null

        private val learnedCodes = java.util.Collections.synchronizedSet(mutableSetOf<Int>())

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
