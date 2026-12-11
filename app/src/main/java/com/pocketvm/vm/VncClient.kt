package com.pocketvm.vm

import android.graphics.Bitmap
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread

/** Minimal RFB 3.8 client for QEMU's loopback-only VNC server (None security, Raw encoding). */
class VncClient(
    private val port: Int,
    private val onFrame: (Bitmap) -> Unit,
    private val onStatus: (String) -> Unit
) {
    private val closed = AtomicBoolean(false)
    @Volatile private var socket: Socket? = null
    @Volatile private var output: BufferedOutputStream? = null
    @Volatile private var framebuffer: Bitmap? = null
    @Volatile var width: Int = 0
        private set
    @Volatile var height: Int = 0
        private set

    fun connect() {
        thread(name = "pocketvm-vnc") {
            try {
                val connection = Socket()
                socket = connection
                connection.tcpNoDelay = true
                connection.connect(InetSocketAddress("127.0.0.1", port), 5000)
                connection.soTimeout = 15000
                val input = BufferedInputStream(connection.getInputStream())
                val out = BufferedOutputStream(connection.getOutputStream())
                output = out

                val version = readExact(input, 12)
                if (!String(version, Charsets.US_ASCII).startsWith("RFB 003.")) error("Unsupported VNC server version.")
                out.write("RFB 003.008\n".toByteArray(Charsets.US_ASCII)); out.flush()

                val securityCount = readU8(input)
                if (securityCount == 0) error("VNC rejected the connection.")
                val security = readExact(input, securityCount)
                if (security.none { (it.toInt() and 0xff) == 1 }) error("VNC server requires unsupported authentication.")
                out.write(1); out.flush()
                if (readInt(input) != 0) error("VNC security negotiation failed.")
                out.write(1); out.flush() // shared session

                width = readU16(input)
                height = readU16(input)
                if (width !in 1..8192 || height !in 1..8192) error("Invalid VNC framebuffer size.")
                readExact(input, 16) // server pixel format
                val nameLength = readInt(input).coerceIn(0, 1_048_576)
                readExact(input, nameLength)
                framebuffer = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)

                // Request 32-bit true-colour pixels, big-endian, 8 bits per channel.
                out.write(byteArrayOf(0, 0, 0, 0, 32, 24, 0, 1, 0, -1, 0, -1, 0, -1, 16, 8, 0, 0, 0, 0))
                // Raw rectangles only.
                out.write(byteArrayOf(2, 0, 0, 1, 0, 0, 0, 0))
                requestFrame(out, false)
                out.flush()
                onStatus("Connected · ${width} × ${height}")

                while (!closed.get()) {
                    when (readU8(input)) {
                        0 -> {
                            readU8(input)
                            val rectangles = readU16(input)
                            repeat(rectangles) {
                                val x = readU16(input); val y = readU16(input)
                                val w = readU16(input); val h = readU16(input)
                                val encoding = readInt(input)
                                when (encoding) {
                                    0 -> {
                                        if (w > 0 && h > 0 && x + w <= width && y + h <= height) {
                                            val bytes = readExact(input, w * h * 4)
                                            val pixels = IntArray(w * h)
                                            var p = 0
                                            for (i in pixels.indices) {
                                                p++ // unused high byte
                                                val r = bytes[p++].toInt() and 255
                                                val g = bytes[p++].toInt() and 255
                                                val b = bytes[p++].toInt() and 255
                                                pixels[i] = (0xff shl 24) or (r shl 16) or (g shl 8) or b
                                            }
                                            framebuffer?.setPixels(pixels, 0, w, x, y, w, h)
                                        } else error("VNC sent an invalid framebuffer rectangle.")
                                    }
                                    1 -> {
                                        val sx = readU16(input); val sy = readU16(input)
                                        val source = IntArray(w * h)
                                        framebuffer?.getPixels(source, 0, w, sx, sy, w, h)
                                        framebuffer?.setPixels(source, 0, w, x, y, w, h)
                                    }
                                    -223 -> { width = w; height = h; framebuffer = Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888) }
                                    else -> error("Unsupported VNC encoding: $encoding")
                                }
                            }
                            framebuffer?.let(onFrame)
                            requestFrame(out, true); out.flush()
                        }
                        1 -> {
                            readU8(input); val count = readU16(input)
                            readExact(input, count * 6)
                        }
                        2 -> Unit
                        3 -> {
                            readExact(input, 3)
                            val length = readInt(input).coerceIn(0, 1_048_576)
                            readExact(input, length)
                        }
                        else -> error("Unknown VNC server message.")
                    }
                }
            } catch (error: Throwable) {
                if (!closed.get()) onStatus(error.message ?: "VNC connection failed.")
            } finally {
                runCatching { socket?.close() }
                onStatus("Disconnected")
            }
        }
    }

    @Synchronized fun pointer(x: Int, y: Int, buttons: Int) {
        val out = output ?: return
        runCatching {
            out.write(byteArrayOf(5, buttons.toByte(), (x shr 8).toByte(), x.toByte(), (y shr 8).toByte(), y.toByte()))
            out.flush()
        }
    }

    @Synchronized fun key(key: Int, down: Boolean) {
        val out = output ?: return
        runCatching {
            out.write(byteArrayOf(4, if (down) 1 else 0, 0, 0,
                (key shr 24).toByte(), (key shr 16).toByte(), (key shr 8).toByte(), key.toByte()))
            out.flush()
        }
    }

    fun close() {
        closed.set(true)
        runCatching { socket?.close() }
    }

    private fun requestFrame(out: BufferedOutputStream, incremental: Boolean) {
        out.write(byteArrayOf(3, if (incremental) 1 else 0, 0, 0,
            (width shr 8).toByte(), width.toByte(), (height shr 8).toByte(), height.toByte()))
    }

    private fun readU8(input: BufferedInputStream) = input.read().also { if (it < 0) error("VNC connection closed.") }
    private fun readU16(input: BufferedInputStream) = (readU8(input) shl 8) or readU8(input)
    private fun readInt(input: BufferedInputStream): Int =
        (readU8(input) shl 24) or (readU8(input) shl 16) or (readU8(input) shl 8) or readU8(input)
    private fun readExact(input: BufferedInputStream, length: Int): ByteArray {
        require(length >= 0) { "Invalid VNC packet length." }
        val bytes = ByteArray(length)
        var offset = 0
        while (offset < length) {
            val count = input.read(bytes, offset, length - offset)
            if (count < 0) error("VNC connection closed.")
            offset += count
        }
        return bytes
    }
}
