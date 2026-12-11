package com.pocketvm

import android.app.Activity
import android.os.Bundle
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.inputmethod.InputMethodManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.TextView
import com.pocketvm.vm.VncClient

class VncViewerActivity : Activity() {
    private var client: VncClient? = null
    private lateinit var status: TextView
    private lateinit var screen: VncScreenView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val port = intent.getIntExtra(EXTRA_PORT, -1)
        if (port !in 5900..5999) { finish(); return }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(0xff101820.toInt())
        }
        val header = LinearLayout(this).apply {
            gravity = Gravity.CENTER_VERTICAL
            setPadding(12, 8, 12, 8)
        }
        val back = Button(this).apply { text = "Back"; setOnClickListener { finish() } }
        status = TextView(this).apply { setTextColor(0xffffffff.toInt()); text = "Connecting to VM…"; setPadding(12, 0, 0, 0) }
        header.addView(back)
        header.addView(status, LinearLayout.LayoutParams(0, -2, 1f))
        screen = VncScreenView(this) { x, y, buttons -> client?.pointer(x, y, buttons) }
        root.addView(header)
        root.addView(screen, LinearLayout.LayoutParams(-1, 0, 1f))

        val keyboardRow = LinearLayout(this).apply {
            setPadding(10, 8, 10, 10)
            gravity = Gravity.CENTER_VERTICAL
        }
        val input = EditText(this).apply {
            hint = "Type into virtual machine"
            setSingleLine(true)
            setTextColor(0xffffffff.toInt())
            setHintTextColor(0xffaab7c4.toInt())
        }
        val send = Button(this).apply {
            text = "Send"
            setOnClickListener {
                val text = input.text.toString()
                text.forEach { ch ->
                    val code = if (ch.code in 32..126) ch.code else return@forEach
                    client?.key(code, true); client?.key(code, false)
                }
                input.text.clear()
                (getSystemService(Context.INPUT_METHOD_SERVICE) as InputMethodManager)
                    .hideSoftInputFromWindow(input.windowToken, 0)
            }
        }
        keyboardRow.addView(input, LinearLayout.LayoutParams(0, -2, 1f))
        keyboardRow.addView(send)
        root.addView(keyboardRow)
        setContentView(root)

        client = VncClient(port, { bitmap -> runOnUiThread { screen.update(bitmap) } }, { message ->
            runOnUiThread { status.text = message }
        }).also { it.connect() }
    }

    override fun onDestroy() {
        client?.close()
        client = null
        super.onDestroy()
    }

    companion object { const val EXTRA_PORT = "com.pocketvm.extra.VNC_PORT" }
}

private class VncScreenView(context: Context, private val onPointer: (Int, Int, Int) -> Unit) : View(context) {
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    @Volatile private var frame: Bitmap? = null
    private val destination = Rect()

    fun update(bitmap: Bitmap) {
        frame = bitmap
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        canvas.drawColor(0xff080d12.toInt())
        val bitmap = frame ?: return
        val scale = minOf(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height)
        val drawWidth = (bitmap.width * scale).toInt()
        val drawHeight = (bitmap.height * scale).toInt()
        val left = (width - drawWidth) / 2
        val top = (height - drawHeight) / 2
        destination.set(left, top, left + drawWidth, top + drawHeight)
        canvas.drawBitmap(bitmap, null, destination, paint)
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        val bitmap = frame ?: return true
        val scale = minOf(width.toFloat() / bitmap.width, height.toFloat() / bitmap.height)
        val drawWidth = bitmap.width * scale
        val drawHeight = bitmap.height * scale
        val left = (width - drawWidth) / 2f
        val top = (height - drawHeight) / 2f
        val x = ((event.x - left) / scale).toInt().coerceIn(0, bitmap.width - 1)
        val y = ((event.y - top) / scale).toInt().coerceIn(0, bitmap.height - 1)
        when (event.action) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_MOVE -> onPointer(x, y, 1)
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> onPointer(x, y, 0)
        }
        return true
    }
}
