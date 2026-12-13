package com.pocketvm

import android.graphics.Bitmap
import android.os.Handler
import android.os.Looper
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.Closeable
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Minimal RFB 3.8 client for QEMU's loopback-only VNC server.
 * It requests raw 32-bit pixels, keeping the protocol surface intentionally small.
 */
class VncClient(
    private val port: Int = 5900,
    private val onFrame: (Bitmap) -> Unit,
    private val onFailure: (String) -> Unit
) : Closeable {
    private val closed = AtomicBoolean(false)
    private val mainHandler = Handler(Looper.getMainLooper())
    private var socket: Socket? = null
    private var output: DataOutputStream? = null
    private var frame: Bitmap? = null
    @Volatile private var framebufferWidth = 1024
    @Volatile private var framebufferHeight = 768

    fun connect() {
        Thread({
            var lastError: Exception? = null
            repeat(20) {
                if (closed.get()) return@Thread
                try {
                    runClient()
                    return@Thread
                } catch (error: Exception) {
                    lastError = error
                    try { socket?.close() } catch (_: Exception) { }
                    socket = null
                    output = null
                    if (!closed.get()) {
                        try { Thread.sleep(1000) } catch (_: InterruptedException) { return@Thread }
                    }
                }
            }
            if (!closed.get()) {
                mainHandler.post { onFailure(lastError?.message ?: "VNC serverga ulanib bo'lmadi") }
            }
        }, "PocketVM-VNC").start()
    }

    private fun runClient() {
        val client = Socket()
        socket = client
        client.tcpNoDelay = true
        client.connect(InetSocketAddress("127.0.0.1", port), 15_000)
        val input = DataInputStream(BufferedInputStream(client.getInputStream()))
        val out = DataOutputStream(BufferedOutputStream(client.getOutputStream()))
        output = out

        val serverVersion = ByteArray(12)
        input.readFully(serverVersion)
        out.write("RFB 003.008\n".toByteArray(Charsets.US_ASCII))
        out.flush()

        val securityCount = input.readUnsignedByte()
        if (securityCount == 0) {
            val reasonLength = input.readInt().coerceIn(0, 4096)
            val reason = ByteArray(reasonLength)
            input.readFully(reason)
            throw IllegalStateException(String(reason, Charsets.UTF_8))
        }
        val securityTypes = ByteArray(securityCount)
        input.readFully(securityTypes)
        if (!securityTypes.contains(1.toByte())) {
            throw IllegalStateException("QEMU VNC server None security turini taklif qilmadi.")
        }
        out.writeByte(1)
        out.flush()
        if (input.readInt() != 0) throw IllegalStateException("VNC xavfsizlik tekshiruvi muvaffaqiyatsiz.")

        out.writeByte(1) // shared desktop
        out.flush()

        framebufferWidth = input.readUnsignedShort().coerceAtLeast(1)
        framebufferHeight = input.readUnsignedShort().coerceAtLeast(1)
        val serverPixelFormat = ByteArray(16)
        input.readFully(serverPixelFormat)
        val nameLength = input.readInt().coerceIn(0, 1_048_576)
        val serverName = ByteArray(nameLength)
        input.readFully(serverName)

        frame = Bitmap.createBitmap(framebufferWidth, framebufferHeight, Bitmap.Config.ARGB_8888)
        sendPixelFormat(out)
        sendRawEncoding(out)
        requestFrame(out, incremental = false)

        while (!closed.get()) {
            when (input.readUnsignedByte()) {
                0 -> readFramebufferUpdate(input, out)
                1 -> {
                    input.readUnsignedByte()
                    input.readUnsignedShort() // first color
                    val count = input.readUnsignedShort()
                    skipBytesFully(input, count * 6)
                }
                2 -> Unit // bell
                3 -> {
                    skipBytesFully(input, 3)
                    val length = input.readInt().coerceIn(0, 1_048_576)
                    skipBytesFully(input, length)
                }
                else -> throw IllegalStateException("Noma'lum VNC server xabari.")
            }
        }
    }

    private fun sendPixelFormat(out: DataOutputStream) {
        out.writeByte(0)
        out.write(byteArrayOf(0, 0, 0))
        out.writeByte(32) // bits per pixel
        out.writeByte(24) // depth
        out.writeByte(0)  // little endian
        out.writeByte(1)  // true color
        out.writeShort(255)
        out.writeShort(255)
        out.writeShort(255)
        out.writeByte(16)
        out.writeByte(8)
        out.writeByte(0)
        out.write(byteArrayOf(0, 0, 0))
        out.flush()
    }

    private fun sendRawEncoding(out: DataOutputStream) {
        out.writeByte(2)
        out.writeByte(0)
        out.writeShort(1)
        out.writeInt(0) // Raw
        out.flush()
    }

    private fun requestFrame(out: DataOutputStream, incremental: Boolean) {
        synchronized(this) {
            out.writeByte(3)
            out.writeByte(if (incremental) 1 else 0)
            out.writeShort(0)
            out.writeShort(0)
            out.writeShort(framebufferWidth)
            out.writeShort(framebufferHeight)
            out.flush()
        }
    }

    private fun readFramebufferUpdate(input: DataInputStream, out: DataOutputStream) {
        input.readUnsignedByte() // padding
        val rectangles = input.readUnsignedShort()
        val bitmap = frame ?: throw IllegalStateException("VNC framebuffer tayyor emas.")
        repeat(rectangles) {
            val x = input.readUnsignedShort()
            val y = input.readUnsignedShort()
            val width = input.readUnsignedShort()
            val height = input.readUnsignedShort()
            val encoding = input.readInt()
            if (encoding != 0) throw IllegalStateException("VNC server qo'llab-quvvatlanmaydigan encoding yubordi: $encoding")
            if (width == 0 || height == 0) return@repeat
            val bytes = ByteArray(width * height * 4)
            input.readFully(bytes)
            val pixels = IntArray(width * height)
            var offset = 0
            for (index in pixels.indices) {
                val b = bytes[offset++].toInt() and 0xff
                val g = bytes[offset++].toInt() and 0xff
                val r = bytes[offset++].toInt() and 0xff
                offset++ // unused alpha/padding byte
                pixels[index] = (0xff shl 24) or (r shl 16) or (g shl 8) or b
            }
            synchronized(bitmap) {
                bitmap.setPixels(pixels, 0, width, x, y, width, height)
            }
        }
        val snapshot = synchronized(bitmap) { bitmap.copy(Bitmap.Config.ARGB_8888, false) }
        mainHandler.post { if (!closed.get()) onFrame(snapshot) }
        requestFrame(out, incremental = true)
    }

    fun sendPointer(x: Int, y: Int, buttons: Int) {
        writeMessage { out ->
            out.writeByte(5)
            out.writeByte(buttons)
            out.writeShort(x.coerceIn(0, framebufferWidth - 1))
            out.writeShort(y.coerceIn(0, framebufferHeight - 1))
        }
    }

    fun sendKey(keysym: Int, down: Boolean) {
        writeMessage { out ->
            out.writeByte(4)
            out.writeByte(if (down) 1 else 0)
            out.writeShort(0)
            out.writeInt(keysym)
        }
    }

    private inline fun writeMessage(block: (DataOutputStream) -> Unit) {
        try {
            synchronized(this) {
                val out = output ?: return
                block(out)
                out.flush()
            }
        } catch (_: Exception) {
            close()
        }
    }

    override fun close() {
        if (!closed.compareAndSet(false, true)) return
        try { socket?.close() } catch (_: Exception) { }
        socket = null
        output = null
    }

    private fun skipBytesFully(input: DataInputStream, length: Int): Int {
        var remaining = length
        while (remaining > 0) {
            val skipped = input.skipBytes(remaining)
            if (skipped <= 0) {
                if (input.read() < 0) throw IllegalStateException("VNC oqimi kutilmaganda tugadi.")
                remaining--
            } else {
                remaining -= skipped
            }
        }
        return length
    }
}
