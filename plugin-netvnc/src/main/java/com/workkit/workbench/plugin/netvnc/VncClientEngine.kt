package com.workkit.workbench.plugin.netvnc

import android.graphics.Bitmap
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicLong
import javax.crypto.Cipher
import javax.crypto.spec.SecretKeySpec

data class VncConnectionConfig(
    val host: String,
    val port: Int = 5900,
    val password: String = "",
    val username: String = "",
    val timeoutMs: Int = 8000,
    val shared: Boolean = true,
)

sealed interface VncSessionState {
    data object Disconnected : VncSessionState
    data class Connecting(val stage: String) : VncSessionState
    data class Connected(
        val desktopName: String,
        val width: Int,
        val height: Int,
        val protocolVersion: String,
        val frameCounter: Long,
        val lastLatencyMs: Long,
    ) : VncSessionState
    data class Error(val message: String) : VncSessionState
}

/**
 * Clean abstraction for VNC client implementations so alternative native/TLS backends can be plugged in.
 */
interface VncClient : Closeable {
    val state: StateFlow<VncSessionState>
    val framebuffer: Bitmap?

    suspend fun connect(config: VncConnectionConfig): Result<Unit>
    suspend fun runFramebufferLoop(onFrame: (Bitmap, Long) -> Unit)
    suspend fun sendPointerEvent(x: Int, y: Int, buttonMask: Int)
    suspend fun sendKeyEvent(keysym: Int, pressed: Boolean)
    suspend fun releaseAllInputs()
    suspend fun requestFullRefresh()
    fun disconnect()
}

/**
 * RFC 6143 §7.2.2 VNC DES challenge-response helpers (pure JVM, unit-testable).
 */
object VncAuthCrypto {
    fun reverseBits(b: Int): Int {
        var v = b and 0xFF
        var r = 0
        repeat(8) {
            r = (r shl 1) or (v and 1)
            v = v ushr 1
        }
        return r
    }

    fun passwordToDesKey(password: String): ByteArray {
        val raw = password.toByteArray(Charsets.ISO_8859_1)
        return ByteArray(8) { idx ->
            val src = if (idx < raw.size) raw[idx].toInt() and 0xFF else 0
            reverseBits(src).toByte()
        }
    }

    fun encryptChallenge(challenge: ByteArray, password: String): ByteArray {
        require(challenge.size == 16) { "VNC auth challenge must be 16 bytes" }
        val keySpec = SecretKeySpec(passwordToDesKey(password), "DES")
        val cipher = Cipher.getInstance("DES/ECB/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, keySpec)
        return cipher.doFinal(challenge)
    }
}

object VncButtonMasks {
    const val NONE = 0
    const val LEFT = 1 shl 0      // 1
    const val MIDDLE = 1 shl 1    // 2
    const val RIGHT = 1 shl 2     // 4
    const val WHEEL_UP = 1 shl 3  // 8
    const val WHEEL_DOWN = 1 shl 4 // 16
}

object VncKeySyms {
    const val BACKSPACE = 0xFF08
    const val TAB = 0xFF09
    const val RETURN = 0xFF0D
    const val ESCAPE = 0xFF1B
    const val DELETE = 0xFFFF
    const val HOME = 0xFF50
    const val LEFT = 0xFF51
    const val UP = 0xFF52
    const val RIGHT = 0xFF53
    const val DOWN = 0xFF54
    const val PAGE_UP = 0xFF55
    const val PAGE_DOWN = 0xFF56
    const val END = 0xFF57
    const val PRINT_SCREEN = 0xFF61
    const val F1 = 0xFFBE
    const val F2 = 0xFFBF
    const val F3 = 0xFFC0
    const val F4 = 0xFFC1
    const val F5 = 0xFFC2
    const val F6 = 0xFFC3
    const val F7 = 0xFFC4
    const val F8 = 0xFFC5
    const val F9 = 0xFFC6
    const val F10 = 0xFFC7
    const val F11 = 0xFFC8
    const val F12 = 0xFFC9
    const val SHIFT_L = 0xFFE1
    const val CONTROL_L = 0xFFE3
    const val ALT_L = 0xFFE9
    const val SUPER_L = 0xFFEB

    fun forSpecialKey(label: String): Int? = when (label) {
        "Esc" -> ESCAPE
        "Tab" -> TAB
        "Enter" -> RETURN
        "Bksp" -> BACKSPACE
        "Del" -> DELETE
        "Home" -> HOME
        "End" -> END
        "PgUp" -> PAGE_UP
        "PgDn" -> PAGE_DOWN
        "PrtSc" -> PRINT_SCREEN
        "←" -> LEFT
        "↑" -> UP
        "↓" -> DOWN
        "→" -> RIGHT
        "F1" -> F1
        "F2" -> F2
        "F3" -> F3
        "F4" -> F4
        "F5" -> F5
        "F6" -> F6
        "F7" -> F7
        "F8" -> F8
        "F9" -> F9
        "F10" -> F10
        "F11" -> F11
        "F12" -> F12
        "CTRL" -> CONTROL_L
        "ALT" -> ALT_L
        "SHIFT" -> SHIFT_L
        "SUPER" -> SUPER_L
        else -> null
    }

    fun forChar(ch: Char): Int = when (ch) {
        '\n', '\r' -> RETURN
        '\t' -> TAB
        '\b' -> BACKSPACE
        else -> {
            val code = ch.code
            if (code in 0x20..0x7E) code else (0x01000000 or code)
        }
    }
}

/**
 * Pure-Kotlin RFB 3.3 / 3.7 / 3.8 client supporting None (type 1) & VNC Auth (type 2),
 * Raw (0), CopyRect (1), and DesktopSize (-223) encodings into an ARGB_8888 Bitmap.
 */
class RfbVncClient : VncClient {
    private val _state = MutableStateFlow<VncSessionState>(VncSessionState.Disconnected)
    override val state: StateFlow<VncSessionState> = _state.asStateFlow()

    @Volatile
    private var _framebuffer: Bitmap? = null
    override val framebuffer: Bitmap?
        get() = _framebuffer

    private var socket: Socket? = null
    private var input: DataInputStream? = null
    private var output: DataOutputStream? = null
    private val writeLock = Any()

    @Volatile
    private var closed = false
    private var desktopName = ""
    private var protocolLabel = "RFB 003.008"
    private var fbWidth = 0
    private var fbHeight = 0
    private val frameCounter = AtomicLong(0L)
    @Volatile
    private var lastPointerX = 0
    @Volatile
    private var lastPointerY = 0
    @Volatile
    private var activeButtonMask = VncButtonMasks.NONE
    private val pressedKeySyms = LinkedHashSet<Int>()

    override suspend fun connect(config: VncConnectionConfig): Result<Unit> = withContext(Dispatchers.IO) {
        disconnect()
        closed = false
        val startMs = System.currentTimeMillis()
        runCatching {
            _state.value = VncSessionState.Connecting("Menghubungkan ke ${config.host}:${config.port}...")
            val s = Socket()
            s.connect(InetSocketAddress(config.host.trim(), config.port), config.timeoutMs.coerceIn(1500, 30000))
            s.tcpNoDelay = true
            s.soTimeout = config.timeoutMs.coerceIn(2000, 30000)
            socket = s
            val inp = DataInputStream(BufferedInputStream(s.getInputStream(), 64 * 1024))
            val out = DataOutputStream(BufferedOutputStream(s.getOutputStream(), 8 * 1024))
            input = inp
            output = out

            // 1. ProtocolVersion handshake
            val verBytes = ByteArray(12)
            inp.readFully(verBytes)
            val serverVer = String(verBytes, Charsets.US_ASCII)
            require(serverVer.startsWith("RFB ")) {
                "Server bukan VNC/RFB (banner tidak dikenali)."
            }
            val minor = serverVer.substring(8, 11).toIntOrNull() ?: 8
            val clientMinor = when {
                minor >= 8 -> 8
                minor >= 7 -> 7
                else -> 3
            }
            protocolLabel = "RFB 003.00$clientMinor"
            synchronized(writeLock) {
                out.write("$protocolLabel\n".toByteArray(Charsets.US_ASCII))
                out.flush()
            }

            // 2. Security negotiation
            _state.value = VncSessionState.Connecting("Negosiasi keamanan ($protocolLabel)...")
            val chosenSecurity = if (clientMinor == 3) {
                val secType = inp.readInt()
                if (secType == 0) {
                    val reason = readLengthPrefixedString(inp)
                    throw IllegalStateException("Server menolak koneksi: $reason")
                }
                secType
            } else {
                val count = inp.readUnsignedByte()
                if (count == 0) {
                    val reason = readLengthPrefixedString(inp)
                    throw IllegalStateException("Server menolak koneksi: $reason")
                }
                val offered = ByteArray(count)
                inp.readFully(offered)
                val types = offered.map { it.toInt() and 0xFF }
                val selected = when {
                    config.password.isNotEmpty() && types.contains(2) -> 2
                    types.contains(1) -> 1
                    types.contains(2) -> 2
                    else -> throw IllegalStateException(
                        "Tipe autentikasi server belum didukung (tipe: ${types.joinToString(", ")}). Aktifkan VNC Auth standar (tipe 2) atau None."
                    )
                }
                synchronized(writeLock) {
                    out.writeByte(selected)
                    out.flush()
                }
                selected
            }

            when (chosenSecurity) {
                1 -> {
                    // None auth
                    if (clientMinor >= 8) {
                        val secResult = inp.readInt()
                        if (secResult != 0) {
                            val reason = readLengthPrefixedString(inp)
                            throw IllegalStateException("Autentikasi gagal: $reason")
                        }
                    }
                }
                2 -> {
                    // Standard VNC Auth (DES challenge-response)
                    _state.value = VncSessionState.Connecting("Memverifikasi sandi VNC...")
                    val challenge = ByteArray(16)
                    inp.readFully(challenge)
                    val response = VncAuthCrypto.encryptChallenge(challenge, config.password)
                    synchronized(writeLock) {
                        out.write(response)
                        out.flush()
                    }
                    val secResult = inp.readInt()
                    if (secResult != 0) {
                        val reason = if (clientMinor >= 8) {
                            runCatching { readLengthPrefixedString(inp) }.getOrDefault("Sandi salah.")
                        } else {
                            "Sandi VNC salah atau ditolak server."
                        }
                        throw SecurityException(reason)
                    }
                }
                else -> throw IllegalStateException("Keamanan VNC tipe $chosenSecurity belum didukung.")
            }

            // 3. ClientInit & ServerInit
            _state.value = VncSessionState.Connecting("Membaca resolusi remote desktop...")
            synchronized(writeLock) {
                out.writeByte(if (config.shared) 1 else 0)
                out.flush()
            }
            fbWidth = inp.readUnsignedShort()
            fbHeight = inp.readUnsignedShort()
            // Skip server pixel format (16 bytes)
            inp.skipBytes(16)
            desktopName = readLengthPrefixedString(inp).ifBlank { config.host }
            require(fbWidth in 1..8192 && fbHeight in 1..8192) {
                "Resolusi framebuffer tidak valid: ${fbWidth}x$fbHeight"
            }

            _framebuffer = Bitmap.createBitmap(fbWidth, fbHeight, Bitmap.Config.ARGB_8888)

            // 4. Request 32-bit RGBX little-endian pixel format
            sendSetPixelFormat(out)
            // 5. Advertise Raw (0), CopyRect (1), and DesktopSize (-223)
            sendSetEncodings(out, intArrayOf(0, 1, -223))

            // Increase read timeout for idle desktop frames
            s.soTimeout = 15_000
            val latency = (System.currentTimeMillis() - startMs).coerceAtLeast(1L)
            _state.value = VncSessionState.Connected(
                desktopName = desktopName,
                width = fbWidth,
                height = fbHeight,
                protocolVersion = protocolLabel,
                frameCounter = 0L,
                lastLatencyMs = latency,
            )
            sendFramebufferUpdateRequest(out, incremental = false, 0, 0, fbWidth, fbHeight)
        }.onFailure { err ->
            disconnectInternal(updateState = false)
            _state.value = VncSessionState.Error(err.message ?: "Gagal terhubung ke server VNC.")
        }
    }

    override suspend fun runFramebufferLoop(onFrame: (Bitmap, Long) -> Unit) = withContext(Dispatchers.IO) {
        val inp = input ?: return@withContext
        val out = output ?: return@withContext
        var lastPingAt = System.currentTimeMillis()
        try {
            while (!closed && socket?.isConnected == true && socket?.isClosed == false) {
                val msgType = try {
                    inp.readUnsignedByte()
                } catch (_: java.net.SocketTimeoutException) {
                    if (!closed) {
                        sendFramebufferUpdateRequest(out, incremental = true, 0, 0, fbWidth, fbHeight)
                    }
                    continue
                }

                when (msgType) {
                    0 -> { // FramebufferUpdate
                        inp.readUnsignedByte() // padding
                        val rectCount = inp.readUnsignedShort()
                        var changed = false
                        for (i in 0 until rectCount) {
                            val rx = inp.readUnsignedShort()
                            val ry = inp.readUnsignedShort()
                            val rw = inp.readUnsignedShort()
                            val rh = inp.readUnsignedShort()
                            val enc = inp.readInt()
                            when (enc) {
                                0 -> { // Raw 32-bit
                                    val bmp = _framebuffer ?: continue
                                    if (rw > 0 && rh > 0 && rx + rw <= bmp.width && ry + rh <= bmp.height) {
                                        val pixelCount = rw * rh
                                        val rawBytes = ByteArray(pixelCount * 4)
                                        inp.readFully(rawBytes)
                                        val pixels = IntArray(pixelCount)
                                        var bi = 0
                                        for (pi in 0 until pixelCount) {
                                            val b = rawBytes[bi].toInt() and 0xFF
                                            val g = rawBytes[bi + 1].toInt() and 0xFF
                                            val r = rawBytes[bi + 2].toInt() and 0xFF
                                            pixels[pi] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
                                            bi += 4
                                        }
                                        bmp.setPixels(pixels, 0, rw, rx, ry, rw, rh)
                                        changed = true
                                    } else {
                                        inp.skipBytes(rw * rh * 4)
                                    }
                                }
                                1 -> { // CopyRect
                                    val srcX = inp.readUnsignedShort()
                                    val srcY = inp.readUnsignedShort()
                                    val bmp = _framebuffer
                                    if (bmp != null && rw > 0 && rh > 0 &&
                                        srcX + rw <= bmp.width && srcY + rh <= bmp.height &&
                                        rx + rw <= bmp.width && ry + rh <= bmp.height
                                    ) {
                                        val tmp = IntArray(rw * rh)
                                        bmp.getPixels(tmp, 0, rw, srcX, srcY, rw, rh)
                                        bmp.setPixels(tmp, 0, rw, rx, ry, rw, rh)
                                        changed = true
                                    }
                                }
                                -223 -> { // DesktopSize pseudo-encoding
                                    if (rw in 1..8192 && rh in 1..8192) {
                                        fbWidth = rw
                                        fbHeight = rh
                                        _framebuffer = Bitmap.createBitmap(fbWidth, fbHeight, Bitmap.Config.ARGB_8888)
                                        sendFramebufferUpdateRequest(out, incremental = false, 0, 0, fbWidth, fbHeight)
                                        changed = true
                                    }
                                }
                                else -> throw IllegalStateException("Encoding VNC tidak dikenal ($enc).")
                            }
                        }
                        if (changed) {
                            val now = System.currentTimeMillis()
                            val lat = (now - lastPingAt).coerceIn(1L, 9999L)
                            lastPingAt = now
                            val fc = frameCounter.incrementAndGet()
                            _framebuffer?.let { bmp ->
                                _state.value = VncSessionState.Connected(
                                    desktopName = desktopName,
                                    width = fbWidth,
                                    height = fbHeight,
                                    protocolVersion = protocolLabel,
                                    frameCounter = fc,
                                    lastLatencyMs = lat,
                                )
                                onFrame(bmp, fc)
                            }
                        }
                        if (!closed) {
                            sendFramebufferUpdateRequest(out, incremental = true, 0, 0, fbWidth, fbHeight)
                        }
                    }
                    1 -> { // SetColorMapEntries (ignore for 32bpp truecolor)
                        inp.readUnsignedByte()
                        inp.readUnsignedShort()
                        val numColors = inp.readUnsignedShort()
                        inp.skipBytes(numColors * 6)
                    }
                    2 -> Unit // Bell
                    3 -> { // ServerCutText
                        inp.skipBytes(3)
                        val len = inp.readInt()
                        if (len in 0..1_048_576) inp.skipBytes(len)
                    }
                    else -> Unit
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Throwable) {
            if (!closed) {
                disconnectInternal(updateState = false)
                _state.value = VncSessionState.Error(e.message ?: "Koneksi remote desktop terputus.")
            }
        }
    }

    override suspend fun sendPointerEvent(x: Int, y: Int, buttonMask: Int) {
        withContext(Dispatchers.IO) {
            val out = output ?: return@withContext
            val cx = x.coerceIn(0, (fbWidth - 1).coerceAtLeast(0))
            val cy = y.coerceIn(0, (fbHeight - 1).coerceAtLeast(0))
            val sanitizedMask = buttonMask and 0xFF
            lastPointerX = cx
            lastPointerY = cy
            // Scroll wheel bits (3 & 4) are momentary pulses, never stuck button states.
            activeButtonMask = sanitizedMask and (VncButtonMasks.LEFT or VncButtonMasks.MIDDLE or VncButtonMasks.RIGHT)
            runCatching {
                synchronized(writeLock) {
                    out.writeByte(5) // PointerEvent
                    out.writeByte(sanitizedMask)
                    out.writeShort(cx)
                    out.writeShort(cy)
                    out.flush()
                }
            }
        }
    }

    override suspend fun sendKeyEvent(keysym: Int, pressed: Boolean) {
        withContext(Dispatchers.IO) {
            val out = output ?: return@withContext
            runCatching {
                synchronized(writeLock) {
                    if (pressed) {
                        pressedKeySyms.add(keysym)
                    } else {
                        pressedKeySyms.remove(keysym)
                    }
                    out.writeByte(4) // KeyEvent
                    out.writeByte(if (pressed) 1 else 0)
                    out.writeShort(0) // padding
                    out.writeInt(keysym)
                    out.flush()
                }
            }
        }
    }

    override suspend fun releaseAllInputs() {
        withContext(Dispatchers.IO) {
            val out = output ?: return@withContext
            releaseAllInputsLocked(out)
        }
    }

    override suspend fun requestFullRefresh() {
        withContext(Dispatchers.IO) {
            val out = output ?: return@withContext
            if (fbWidth > 0 && fbHeight > 0) {
                runCatching { sendFramebufferUpdateRequest(out, incremental = false, 0, 0, fbWidth, fbHeight) }
            }
        }
    }

    override fun disconnect() {
        disconnectInternal(updateState = true)
    }

    override fun close() {
        disconnect()
    }

    private fun releaseAllInputsLocked(out: DataOutputStream) {
        runCatching {
            synchronized(writeLock) {
                if (activeButtonMask != VncButtonMasks.NONE) {
                    out.writeByte(5)
                    out.writeByte(VncButtonMasks.NONE)
                    out.writeShort(lastPointerX.coerceIn(0, (fbWidth - 1).coerceAtLeast(0)))
                    out.writeShort(lastPointerY.coerceIn(0, (fbHeight - 1).coerceAtLeast(0)))
                    activeButtonMask = VncButtonMasks.NONE
                }
                if (pressedKeySyms.isNotEmpty()) {
                    val toRelease = pressedKeySyms.toList().asReversed()
                    pressedKeySyms.clear()
                    for (sym in toRelease) {
                        out.writeByte(4)
                        out.writeByte(0)
                        out.writeShort(0)
                        out.writeInt(sym)
                    }
                }
                out.flush()
            }
        }
    }

    private fun disconnectInternal(updateState: Boolean) {
        output?.let { out ->
            if (!closed) {
                releaseAllInputsLocked(out)
            }
        }
        closed = true
        activeButtonMask = VncButtonMasks.NONE
        synchronized(writeLock) {
            pressedKeySyms.clear()
        }
        runCatching { socket?.close() }
        socket = null
        input = null
        output = null
        if (updateState) {
            _state.value = VncSessionState.Disconnected
        }
    }

    private fun sendSetPixelFormat(out: DataOutputStream) {
        synchronized(writeLock) {
            out.writeByte(0) // SetPixelFormat
            out.writeByte(0); out.writeByte(0); out.writeByte(0) // padding
            out.writeByte(32) // bits-per-pixel
            out.writeByte(24) // depth
            out.writeByte(0)  // big-endian-flag (little endian)
            out.writeByte(1)  // true-color-flag
            out.writeShort(255) // red-max
            out.writeShort(255) // green-max
            out.writeShort(255) // blue-max
            out.writeByte(16) // red-shift
            out.writeByte(8)  // green-shift
            out.writeByte(0)  // blue-shift
            out.writeByte(0); out.writeByte(0); out.writeByte(0) // padding
            out.flush()
        }
    }

    private fun sendSetEncodings(out: DataOutputStream, encodings: IntArray) {
        synchronized(writeLock) {
            out.writeByte(2) // SetEncodings
            out.writeByte(0) // padding
            out.writeShort(encodings.size)
            for (enc in encodings) out.writeInt(enc)
            out.flush()
        }
    }

    private fun sendFramebufferUpdateRequest(
        out: DataOutputStream,
        incremental: Boolean,
        x: Int,
        y: Int,
        width: Int,
        height: Int,
    ) {
        synchronized(writeLock) {
            out.writeByte(3) // FramebufferUpdateRequest
            out.writeByte(if (incremental) 1 else 0)
            out.writeShort(x)
            out.writeShort(y)
            out.writeShort(width)
            out.writeShort(height)
            out.flush()
        }
    }

    private fun readLengthPrefixedString(inp: DataInputStream): String {
        val len = inp.readInt()
        if (len <= 0 || len > 1_048_576) return ""
        val bytes = ByteArray(len)
        inp.readFully(bytes)
        return String(bytes, Charsets.UTF_8)
    }
}
