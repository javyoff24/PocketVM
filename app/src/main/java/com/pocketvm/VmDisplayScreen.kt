package com.pocketvm

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

private val VmBg = Color(0xFF07111F)
private val VmAccent = Color(0xFF2DD4BF)

@Composable
fun VmDisplayScreen(onBack: () -> Unit, onStop: () -> Unit) {
    var frame by remember { mutableStateOf<Bitmap?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var keyboardText by remember { mutableStateOf("") }
    var mousePadVisible by remember { mutableStateOf(false) }
    var pointerX by remember { mutableIntStateOf(512) }
    var pointerY by remember { mutableIntStateOf(384) }
    val focusRequester = remember { FocusRequester() }
    val keyboard = LocalSoftwareKeyboardController.current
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

    BoxWithConstraints(Modifier.fillMaxSize().background(Color.Black)) {
        val current = frame
        if (current == null) {
            Column(
                Modifier.fillMaxSize().background(VmBg),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                CircularProgressIndicator(color = VmAccent)
                Spacer(Modifier.height(12.dp))
                Text(error ?: "Windows 10 ekraniga ulanmoqda...", color = Color.White)
                Text("QEMU ishga tushishi kutilmoqda", color = Color(0xFF91A0B5), fontSize = 12.sp)
            }
        } else {
            Image(
                bitmap = current.asImageBitmap(),
                contentDescription = "Windows 10 virtual desktop",
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
                    .pointerInput(client, current.width, current.height) {
                        fun guestPoint(px: Float, py: Float): Pair<Int, Int> {
                            val scale = minOf(size.width.toFloat() / current.width, size.height.toFloat() / current.height)
                            val left = (size.width - current.width * scale) / 2f
                            val top = (size.height - current.height * scale) / 2f
                            return (((px - left) / scale).toInt().coerceIn(0, current.width - 1)) to
                                (((py - top) / scale).toInt().coerceIn(0, current.height - 1))
                        }
                        detectTapGestures(
                            onTap = { p ->
                                val (x, y) = guestPoint(p.x, p.y)
                                client.sendPointer(x, y, 1)
                                client.sendPointer(x, y, 0)
                            },
                            onLongPress = { p ->
                                val (x, y) = guestPoint(p.x, p.y)
                                client.sendPointer(x, y, 4)
                                client.sendPointer(x, y, 0)
                            }
                        )
                    }
                    .pointerInput(client, current.width, current.height) {
                        fun guestPoint(px: Float, py: Float): Pair<Int, Int> {
                            val scale = minOf(size.width.toFloat() / current.width, size.height.toFloat() / current.height)
                            val left = (size.width - current.width * scale) / 2f
                            val top = (size.height - current.height * scale) / 2f
                            return (((px - left) / scale).toInt().coerceIn(0, current.width - 1)) to
                                (((py - top) / scale).toInt().coerceIn(0, current.height - 1))
                        }
                        detectDragGestures(
                            onDragStart = { p -> val (x, y) = guestPoint(p.x, p.y); client.sendPointer(x, y, 1) },
                            onDrag = { change, _ -> val (x, y) = guestPoint(change.position.x, change.position.y); client.sendPointer(x, y, 1) },
                            onDragEnd = { client.sendPointer(0, 0, 0) },
                            onDragCancel = { client.sendPointer(0, 0, 0) }
                        )
                    }
            )
        }

        Row(
            Modifier.align(Alignment.TopCenter).fillMaxWidth()
                .background(Color(0xCC07111F)).padding(horizontal = 8.dp, vertical = 1.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(3.dp)
        ) {
            TextButton(onClick = onBack, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                Text("←", color = Color.White)
            }
            Text("Windows 10", color = Color.White, modifier = Modifier.weight(1f), fontSize = 13.sp)
            TextButton(onClick = { mousePadVisible = !mousePadVisible }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                Text(if (mousePadVisible) "Mouse ✓" else "Mouse", color = VmAccent, fontSize = 11.sp)
            }
            TextButton(onClick = {
                focusRequester.requestFocus()
                keyboard?.show()
            }, contentPadding = PaddingValues(horizontal = 6.dp, vertical = 2.dp)) {
                Text("⌨ Keyboard", color = VmAccent, fontSize = 11.sp)
            }
            TextButton(onClick = {
                client.sendKey(0xffe3, true)
                client.sendKey(0xffe9, true)
                client.sendKey(0xffff, true)
                client.sendKey(0xffff, false)
                client.sendKey(0xffe9, false)
                client.sendKey(0xffe3, false)
            }, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) {
                Text("Ctrl+Alt+Del", color = Color.White, fontSize = 9.sp)
            }
            TextButton(onClick = onStop, contentPadding = PaddingValues(horizontal = 4.dp, vertical = 2.dp)) {
                Text("Stop", color = Color(0xFFFF8A80), fontSize = 11.sp)
            }
        }

        if (mousePadVisible && current != null) {
            Column(
                Modifier.align(Alignment.BottomEnd).padding(10.dp)
                    .width(210.dp).background(Color(0xE6172638), RoundedCornerShape(14.dp))
                    .padding(8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Text("VIRTUAL MOUSE · TOUCHPAD", color = VmAccent, fontSize = 10.sp)
                Box(
                    Modifier.fillMaxWidth().height(76.dp)
                        .background(Color(0xFF26384D), RoundedCornerShape(10.dp))
                        .pointerInput(client, current.width, current.height) {
                            detectTapGestures(onTap = { p ->
                                pointerX = (p.x / size.width * current.width).toInt().coerceIn(0, current.width - 1)
                                pointerY = (p.y / size.height * current.height).toInt().coerceIn(0, current.height - 1)
                                client.sendPointer(pointerX, pointerY, 1)
                                client.sendPointer(pointerX, pointerY, 0)
                            })
                        }
                        .pointerInput(client, current.width, current.height) {
                            detectDragGestures { change, dragAmount ->
                                change.consume()
                                pointerX = (pointerX + (dragAmount.x * current.width / size.width / 8f).toInt()).coerceIn(0, current.width - 1)
                                pointerY = (pointerY + (dragAmount.y * current.height / size.height / 8f).toInt()).coerceIn(0, current.height - 1)
                                client.sendPointer(pointerX, pointerY, 0)
                            }
                        },
                    contentAlignment = Alignment.Center
                ) {
                    Text("Touchpad — kursorni harakatlantiring", color = Color(0xFFCBD5E1), fontSize = 10.sp)
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Button(
                        onClick = { client.sendPointer(pointerX, pointerY, 1); client.sendPointer(pointerX, pointerY, 0) },
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)
                    ) { Text("Left click", fontSize = 11.sp) }
                    OutlinedButton(
                        onClick = { client.sendPointer(pointerX, pointerY, 4); client.sendPointer(pointerX, pointerY, 0) },
                        modifier = Modifier.weight(1f), contentPadding = PaddingValues(4.dp)
                    ) { Text("Right click", fontSize = 11.sp) }
                }
            }
        }

        BasicTextField(
            value = keyboardText,
            onValueChange = { value ->
                val added = value.drop(keyboardText.length)
                added.forEach { character ->
                    val code = character.code
                    val keysym = when (code) {
                        10, 13 -> 0xff0d
                        9 -> 0xff09
                        else -> if (code <= 0xff) code else 0x01000000 or code
                    }
                    client.sendKey(keysym, true)
                    client.sendKey(keysym, false)
                }
                keyboardText = value.takeLast(1)
            },
            modifier = Modifier.align(Alignment.BottomStart).width(1.dp).height(1.dp).focusRequester(focusRequester),
            textStyle = TextStyle(color = Color.Transparent),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
            singleLine = true
        )
    }
}
