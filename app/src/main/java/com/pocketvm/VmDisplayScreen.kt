package com.pocketvm

import android.graphics.Bitmap
import android.view.KeyEvent as AndroidKeyEvent
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.focusable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.nativeKeyEvent
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

@Composable
fun VmDisplayScreen(onBack: () -> Unit, onStop: () -> Unit) {
    var frame by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var keyboardText by remember { mutableStateOf("") }
    val client = remember {
        VncClient(
            port = 5900,
            onFrame = { frame = it },
            onFailure = { error = it }
        )
    }

    LaunchedEffect(client) {
        delay(1200)
        client.connect()
    }
    DisposableEffect(client) {
        onDispose { client.close() }
    }

    Column(
        Modifier.fillMaxSize().background(Color(0xFF0B1220)).padding(12.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth()) {
            TextButton(onClick = onBack) { Text("Orqaga") }
            Text("Windows 10", color = Color.White, modifier = Modifier.weight(1f))
            TextButton(onClick = onStop) { Text("To'xtatish", color = Color(0xFFFF8A80)) }
        }
        if (frame == null) {
            Box(
                Modifier.fillMaxWidth().weight(1f).background(Color(0xFF121D2D)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator(color = Color(0xFF2DD4BF))
                    Spacer(Modifier.height(12.dp))
                    Text(error ?: "QEMU VNC ekraniga ulanmoqda...", color = Color.White)
                }
            }
        } else {
            val current = frame!!
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = "Windows 10 virtual desktop",
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .background(Color.Black)
                    .pointerInput(client, current.width, current.height) {
                        detectTapGestures(
                            onTap = { point ->
                                val x = (point.x / size.width * current.width).toInt()
                                val y = (point.y / size.height * current.height).toInt()
                                client.sendPointer(x, y, 1)
                                client.sendPointer(x, y, 0)
                            },
                            onLongPress = { point ->
                                val x = (point.x / size.width * current.width).toInt()
                                val y = (point.y / size.height * current.height).toInt()
                                client.sendPointer(x, y, 4)
                                client.sendPointer(x, y, 0)
                            }
                        )
                    }
                    .pointerInput(client, current.width, current.height) {
                        detectDragGestures(
                            onDragStart = { point ->
                                val x = (point.x / size.width * current.width).toInt()
                                val y = (point.y / size.height * current.height).toInt()
                                client.sendPointer(x, y, 1)
                            },
                            onDrag = { change, _ ->
                                val x = (change.position.x / size.width * current.width).toInt()
                                val y = (change.position.y / size.height * current.height).toInt()
                                client.sendPointer(x, y, 1)
                            },
                            onDragEnd = { client.sendPointer(0, 0, 0) },
                            onDragCancel = { client.sendPointer(0, 0, 0) }
                        )
                    }
                    .onPreviewKeyEvent { event ->
                        val native = event.nativeKeyEvent
                        val keyCode = native.keyCode
                        val keysym = when (keyCode) {
                            AndroidKeyEvent.KEYCODE_ENTER -> 0xff0d
                            AndroidKeyEvent.KEYCODE_BACKSPACE -> 0xff08
                            AndroidKeyEvent.KEYCODE_TAB -> 0xff09
                            AndroidKeyEvent.KEYCODE_ESCAPE -> 0xff1b
                            AndroidKeyEvent.KEYCODE_DPAD_LEFT -> 0xff51
                            AndroidKeyEvent.KEYCODE_DPAD_UP -> 0xff52
                            AndroidKeyEvent.KEYCODE_DPAD_RIGHT -> 0xff53
                            AndroidKeyEvent.KEYCODE_DPAD_DOWN -> 0xff54
                            AndroidKeyEvent.KEYCODE_DELETE -> 0xffff
                            else -> native.unicodeChar
                        }
                        if (keysym > 0) {
                            client.sendKey(keysym, event.type == KeyEventType.KeyDown)
                            true
                        } else false
                    }
                    .focusable()
            )
            Text("Ekranga teging — sichqoncha · Uzoq bosish — o'ng tugma · Jismoniy klaviatura qo'llab-quvvatlanadi", color = Color(0xFF91A0B5), fontSize = 11.sp)
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            OutlinedTextField(
                value = keyboardText,
                onValueChange = { keyboardText = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                label = { Text("Windows klaviaturasi") }
            )
            Button(onClick = {
                keyboardText.forEach { character ->
                    val keysym = when (character.code) {
                        10, 13 -> 0xff0d
                        9 -> 0xff09
                        else -> if (character.code <= 0xff) character.code else 0x01000000 or character.code
                    }
                    client.sendKey(keysym, true)
                    client.sendKey(keysym, false)
                }
                keyboardText = ""
            }, enabled = keyboardText.isNotEmpty()) { Text("Yuborish") }
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            OutlinedButton(onClick = { client.sendKey(0xff0d, true); client.sendKey(0xff0d, false) }) { Text("Enter") }
            OutlinedButton(onClick = { client.sendKey(0xff09, true); client.sendKey(0xff09, false) }) { Text("Tab") }
            OutlinedButton(onClick = { client.sendKey(0xff08, true); client.sendKey(0xff08, false) }) { Text("⌫") }
            OutlinedButton(onClick = { client.sendKey(0xff1b, true); client.sendKey(0xff1b, false) }) { Text("Esc") }
        }
        if (error != null) {
            Text(error!!, color = Color(0xFFFF8A80), fontSize = 12.sp)
        }
    }
}
