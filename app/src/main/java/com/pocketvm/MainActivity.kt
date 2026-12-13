package com.pocketvm

import android.content.Context
import android.content.pm.ActivityInfo
import android.content.Intent
import android.net.Uri
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Computer
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.Memory
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.util.concurrent.Executors

private val Accent = Color(0xFF2DD4BF)
private val Canvas = Color(0xFF0B1220)
private val Panel = Color(0xFF121D2D)
private val Muted = Color(0xFF91A0B5)
private val Ink = Color(0xFF142033)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { PocketVmApp(this) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun PocketVmApp(context: Context) {
    val executor = remember { Executors.newSingleThreadExecutor() }
    var isoReady by remember { mutableStateOf(File(context.filesDir, "images/windows10.iso").let { it.isFile && it.length() > 1024L * 1024L * 1024L }) }
    var busy by remember { mutableStateOf(false) }
    var downloadPercent by remember { mutableIntStateOf(0) }
    var vmStarted by remember { mutableStateOf(false) }
    var bootFromDisk by remember { mutableStateOf(context.getSharedPreferences("pocketvm", Context.MODE_PRIVATE).getBoolean("bootFromDisk", false)) }
    var status by remember { mutableStateOf("Windows 10 virtual machine hali sozlanmagan.") }
    var ramMb by remember { mutableIntStateOf(2048) }
    val engine = remember { findX64Engine(context) }
    val diskFile = remember { File(context.filesDir, "disks/windows10.raw") }
    var diskGb by remember {
        mutableIntStateOf(
            if (diskFile.isFile && diskFile.length() >= 32L * 1024L * 1024L * 1024L)
                (diskFile.length() / (1024L * 1024L * 1024L)).toInt().coerceIn(32, 128)
            else 64
        )
    }
    var diskReady by remember { mutableStateOf(diskFile.isFile && diskFile.length() >= 32L * 1024L * 1024L * 1024L) }

    SideEffect {
        val activity = context as? ComponentActivity
        activity?.requestedOrientation = if (vmStarted) ActivityInfo.SCREEN_ORIENTATION_LANDSCAPE else ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        activity?.window?.let { window ->
            val controller = WindowInsetsControllerCompat(window, window.decorView)
            controller.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            if (vmStarted) controller.hide(WindowInsetsCompat.Type.systemBars())
            else controller.show(WindowInsetsCompat.Type.systemBars())
        }
    }

    val isoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null) {
            busy = true
            status = "ISO fayli ilova xotirasiga ko'chirilmoqda..."
            executor.execute {
                try {
                    val target = File(context.filesDir, "images/windows10.iso")
                    target.parentFile?.mkdirs()
                    context.contentResolver.openInputStream(uri).use { input ->
                        requireNotNull(input) { "ISO faylini o'qib bo'lmadi." }
                        FileOutputStream(target).use { output -> input.copyTo(output, 1024 * 1024) }
                    }
                    android.os.Handler(context.mainLooper).post {
                        isoReady = true
                        busy = false
                        status = "Windows ISO saqlandi. Endi virtual disk yarating."
                    }
                } catch (e: Exception) {
                    android.os.Handler(context.mainLooper).post {
                        busy = false
                        status = "ISO import xatosi: ${e.message ?: "noma'lum xato"}"
                    }
                }
            }
        }
    }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = Accent, background = Canvas, surface = Panel,
        onPrimary = Ink, onBackground = Color.White, onSurface = Color.White, secondary = Muted
    )) {
        Scaffold(containerColor = Canvas, topBar = {
            TopAppBar(
                title = {
                    Column {
                        Text("PocketVM", fontWeight = FontWeight.Bold, fontSize = 22.sp)
                        Text("Windows 10 virtual machine", color = Muted, fontSize = 12.sp)
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = Canvas)
            )
        }) { padding ->
            if (vmStarted) {
                VmDisplayScreen(
                    onBack = { vmStarted = false },
                    onStop = {
                        context.stopService(Intent(context, QemuVmService::class.java))
                        vmStarted = false
                    }
                )
            } else {
            Column(
                Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(16.dp)
            ) {
                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Computer, null, tint = Accent, modifier = Modifier.size(30.dp))
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Windows 10 x64", fontSize = 20.sp, fontWeight = FontWeight.Bold)
                                Text("QEMU · TCG software emulation", color = Muted, fontSize = 12.sp)
                            }
                            Surface(color = Color(0xFF263648), shape = RoundedCornerShape(50)) {
                                Text("SETUP", Modifier.padding(horizontal = 10.dp, vertical = 6.dp), color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold)
                            }
                        }
                        HorizontalDivider(color = Color(0xFF29384B))
                        StatusLine("Windows ISO", if (isoReady) "Tayyor" else "Tanlanmagan", isoReady)
                        StatusLine("Virtual disk", if (diskReady) "Tayyor" else "Yaratilmagan", diskReady)
                        StatusLine("QEMU x86_64 engine", if (engine != null) "Topildi" else "Hali mavjud emas", engine != null)
                        Button(
                            onClick = {
                                busy = true
                                downloadPercent = 0
                                status = "Microsoft serveridan English x64 ISO havolasi olinmoqda..."
                                executor.execute {
                                    try {
                                        val downloaded = MicrosoftIsoDownload.downloadEnglishX64(context) { received, total ->
                                            val percent = if (total > 0L) ((received * 100L) / total).toInt().coerceIn(0, 100) else 0
                                            android.os.Handler(context.mainLooper).post {
                                                downloadPercent = percent
                                                status = if (total > 0L) {
                                                    "Windows ISO yuklanmoqda: $percent% (" + (received / (1024L * 1024L)) + " / " + (total / (1024L * 1024L)) + " MB)"
                                                } else {
                                                    "Windows ISO yuklanmoqda: " + (received / (1024L * 1024L)) + " MB"
                                                }
                                            }
                                        }
                                        android.os.Handler(context.mainLooper).post {
                                            isoReady = downloaded.isFile && downloaded.length() > 1_000_000_000L
                                            busy = false
                                            downloadPercent = 100
                                            status = if (isoReady) "Windows 10 English x64 ISO yuklandi." else "ISO fayli yaroqli emas."
                                        }
                                    } catch (e: Exception) {
                                        android.os.Handler(context.mainLooper).post {
                                            busy = false
                                            status = "Windows ISO yuklash xatosi: " + (e.message ?: "noma'lum xato")
                                        }
                                    }
                                }
                            },
                            enabled = !busy && !isoReady,
                            modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink)
                        ) {
                            Text(if (busy) "Downloading Windows 10..." else if (isoReady) "Windows 10 ISO ready" else "Download Windows 10 (English x64)")
                        }
                        if (busy && downloadPercent > 0) {
                            LinearProgressIndicator(
                                progress = { downloadPercent / 100f },
                                modifier = Modifier.fillMaxWidth(),
                                color = Accent
                            )
                            Text("$downloadPercent%", color = Muted, fontSize = 12.sp)
                        }
                        Button(
                            onClick = { isoPicker.launch(arrayOf("application/octet-stream", "application/x-iso9660-image", "*/*")) },
                            enabled = !busy, modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink)
                        ) {
                            Icon(Icons.Default.Folder, null)
                            Spacer(Modifier.width(8.dp))
                            Text(if (isoReady) "Windows ISO ni almashtirish" else "Windows 10 ISO tanlash")
                        }
                        if (isoReady) Text("ISO: windows10.iso", color = Muted, fontSize = 12.sp)
                    }
                }

                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
                        Text("Virtual machine resurslari", fontWeight = FontWeight.Bold, fontSize = 17.sp)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Memory, tint = Accent, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("RAM")
                                Text("$ramMb MB", color = Muted, fontSize = 12.sp)
                            }
                        }
                        Slider(value = ramMb.toFloat(), onValueChange = { ramMb = ((it.toInt() / 256) * 256).coerceIn(2048, 4096) }, valueRange = 2048f..4096f, steps = 7)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Default.Storage, tint = Accent, contentDescription = null)
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text("Virtual disk")
                                Text("$diskGb GB · RAW sparse image", color = Muted, fontSize = 12.sp)
                            }
                        }
                        Slider(value = diskGb.toFloat(), onValueChange = { diskGb = ((it.toInt() / 8) * 8).coerceIn(32, 128) }, valueRange = 32f..128f, steps = 11, enabled = !diskReady)
                        OutlinedButton(
                            onClick = {
                                busy = true
                                status = "Virtual disk yaratilmoqda..."
                                executor.execute {
                                    try {
                                        diskFile.parentFile?.mkdirs()
                                        RandomAccessFile(diskFile, "rw").use { it.setLength(diskGb.toLong() * 1024L * 1024L * 1024L) }
                                        android.os.Handler(context.mainLooper).post {
                                            diskReady = true
                                            busy = false
                                            status = "Virtual disk yaratildi: $diskGb GB."
                                        }
                                    } catch (e: Exception) {
                                        android.os.Handler(context.mainLooper).post {
                                            busy = false
                                            status = "Disk yaratish xatosi: ${e.message ?: "xotira yetarli emas"}"
                                        }
                                    }
                                }
                            },
                            enabled = !busy && !diskReady, modifier = Modifier.fillMaxWidth()
                        ) { Text(if (diskReady) "Virtual disk tayyor" else "Virtual disk yaratish") }
                    }
                }

                Card(colors = CardDefaults.cardColors(containerColor = Panel), shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("Windows o'rnatilgan")
                                Text("O'rnatishdan keyin diskdan yuklash", color = Muted, fontSize = 11.sp)
                            }
                            Switch(checked = bootFromDisk, onCheckedChange = {
                                bootFromDisk = it
                                context.getSharedPreferences("pocketvm", Context.MODE_PRIVATE).edit().putBoolean("bootFromDisk", it).apply()
                            })
                        }
                        Text("VM holati", fontWeight = FontWeight.Bold)
                        Text(status, color = Muted, fontSize = 13.sp)
                        Button(
                            onClick = {
                                when {
                                    !isoReady && !bootFromDisk -> status = "Avval Windows 10 ISO faylini tanlang."
                                    !diskReady -> status = "Avval virtual disk yarating."
                                    engine == null -> status = "QEMU x86_64 Android engine APK ichida topilmadi."
                                    else -> {
                                        try {
                                            val startIntent = Intent(context, QemuVmService::class.java).apply {
                                                putExtra(QemuVmService.EXTRA_ISO, File(context.filesDir, "images/windows10.iso").absolutePath)
                                                putExtra(QemuVmService.EXTRA_DISK, diskFile.absolutePath)
                                                putExtra(QemuVmService.EXTRA_RAM_MB, ramMb)
                                                putExtra(QemuVmService.EXTRA_BOOT_FROM_DISK, bootFromDisk)
                                            }
                                            context.startForegroundService(startIntent)
                                            vmStarted = true
                                            status = "Windows 10 VM ishga tushirilmoqda."
                                        } catch (error: Exception) {
                                            status = "VM ishga tushirish xatosi: ${error.message ?: "noma'lum xato"}"
                                        }
                                    }
                                }
                            },
                            enabled = !busy, modifier = Modifier.fillMaxWidth(),
                            colors = ButtonDefaults.buttonColors(containerColor = Accent, contentColor = Ink)
                        ) {
                            Icon(Icons.Default.PowerSettingsNew, null)
                            Spacer(Modifier.width(8.dp))
                            Text("Windows 10 ni ishga tushirish")
                        }
                        Text(
                            "Windows x64 TCG emulyatsiyasi sekin bo'lishi mumkin. Avval ISO orqali o'rnating, keyin diskdan yuklash rejimini yoqing.",
                            color = Muted, fontSize = 11.sp
                        )
                    }
                }
                Text("PocketVM · Rootless · Local storage · No cloud", color = Muted, fontSize = 11.sp, modifier = Modifier.align(Alignment.CenterHorizontally))
            }
            }
        }
    }
    DisposableEffect(Unit) { onDispose { executor.shutdown() } }
}

@Composable
private fun StatusLine(label: String, value: String, ready: Boolean) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Text(label, Modifier.weight(1f), color = Muted, fontSize = 13.sp)
        Text(value, color = if (ready) Accent else Color(0xFFFFC36B), fontSize = 12.sp, fontWeight = FontWeight.SemiBold)
    }
}

private fun findX64Engine(context: Context): File? {
    val candidates = listOf(
        File(context.applicationInfo.nativeLibraryDir, "libqemu-system-x86_64.so"),
        File(context.filesDir, "bin/qemu-system-x86_64")
    )
    return candidates.firstOrNull { it.isFile && it.canExecute() }
}
