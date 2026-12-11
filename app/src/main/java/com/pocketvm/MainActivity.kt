package com.pocketvm

import android.Manifest
import android.app.ActivityManager
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Bundle
import android.os.Build
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketvm.vm.QemuEngine
import com.pocketvm.vm.QemuForegroundService
import com.pocketvm.vm.VirtualDiskRepository
import com.pocketvm.vm.VirtualMachine
import com.pocketvm.vm.VirtualMachineRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

private val Ink = Color(0xFF0B1220)
private val Muted = Color(0xFF687782)
private val Accent = Color(0xFF0F9D8C)
private val Teal = Color(0xFF2DD4BF)
private val Canvas = Color(0xFFF3F7F7)
private val Border = Color(0xFFE1E9E8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
        ) {
            requestPermissions(arrayOf(Manifest.permission.POST_NOTIFICATIONS), 7002)
        }
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Accent, onPrimary = Color.White, background = Canvas,
                surface = Color.White, onSurface = Ink, onSurfaceVariant = Muted
            )) { PocketVmRoot() }
        }
    }
}

@Composable
private fun PocketVmRoot() {
    var showSplash by remember { mutableStateOf(true) }
    LaunchedEffect(Unit) {
        delay(1900)
        showSplash = false
    }
    if (showSplash) PocketVmSplashScreen() else PocketVmApp()
}

@Composable
private fun PocketVmSplashScreen() {
    val transition = rememberInfiniteTransition(label = "pocketvm-splash")
    val scale by transition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.04f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = 900),
            repeatMode = RepeatMode.Reverse
        ),
        label = "logo-pulse"
    )
    Box(Modifier.fillMaxSize().background(Ink), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Image(
                painter = painterResource(R.drawable.ic_pocketvm_mark),
                contentDescription = "PocketVM",
                modifier = Modifier.size(116.dp).graphicsLayer {
                    scaleX = scale
                    scaleY = scale
                }
            )
            Spacer(Modifier.height(22.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Pocket", color = Color.White, fontSize = 30.sp, fontWeight = FontWeight.Medium)
                Text("VM", color = Teal, fontSize = 30.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.height(8.dp))
            Text("Virtual machines in your pocket.", color = Color(0xFFB7C8C7), fontSize = 13.sp)
        }
    }
}

@Composable
private fun PocketVmApp() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val repository = remember(context) { VirtualMachineRepository(context) }
    val diskRepository = remember(context) { VirtualDiskRepository(context) }
    val machines = remember { mutableStateListOf<VirtualMachine>() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<VirtualMachine?>(null) }
    var pendingIsoVmId by remember { mutableStateOf<String?>(null) }
    var storageRefresh by remember { mutableIntStateOf(0) }
    var engineTestRunning by remember { mutableStateOf(false) }
    var engineTestResult by remember { mutableStateOf<String?>(null) }
    var activeVmId by remember { mutableStateOf<String?>(null) }
    var activeVncPort by remember { mutableIntStateOf(-1) }
    var updateInfo by remember { mutableStateOf<AppUpdate?>(null) }
    var updateStatus by remember { mutableStateOf("Checking for updates…") }
    var checkingUpdates by remember { mutableStateOf(false) }
    val engineStatus = remember(context) { QemuEngine.inspect(context) }

    val isoRepository = remember(context) { com.pocketvm.vm.IsoRepository(context) }
    val isoPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        val vmId = pendingIsoVmId
        pendingIsoVmId = null
        if (uri != null && vmId != null) {
            scope.launch {
                var permissionTaken = false
                try {
                    val name = context.queryDisplayName(uri) ?: "Selected file"
                    check(name.endsWith(".iso", ignoreCase = true)) { "Please select an .iso file." }
                    context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                    permissionTaken = true
                    val imported = withContext(Dispatchers.IO) {
                        isoRepository.importIso(vmId, uri, name).getOrThrow()
                    }
                    repository.attachIso(vmId, uri.toString(), name, imported.absolutePath).getOrThrow()
                    val index = machines.indexOfFirst { it.id == vmId }
                    if (index >= 0) machines[index] = repository.list().first { it.id == vmId }
                    storageRefresh++
                    notice = "ISO imported to PocketVM storage: $name"
                } catch (error: Throwable) {
                    if (permissionTaken) {
                        runCatching {
                            context.contentResolver.releasePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                    }
                    notice = error.message ?: "Could not import this ISO."
                }
            }
        }
    }

    LaunchedEffect(repository) {
        machines.clear()
        machines.addAll(repository.list())
    }
    LaunchedEffect(Unit) {
        checkingUpdates = true
        runCatching { withContext(Dispatchers.IO) { UpdateChecker.check(context) } }
            .onSuccess { found ->
                updateInfo = found
                updateStatus = if (found == null) "No new version available." else "Version ${found.versionName} is available."
            }
            .onFailure { error -> updateStatus = error.message ?: "Could not check for updates." }
        checkingUpdates = false
    }
    LaunchedEffect(context) {
        val prefs = context.getSharedPreferences(QemuForegroundService.PREFS_NAME, android.content.Context.MODE_PRIVATE)
        while (true) {
            activeVmId = prefs.getString(QemuForegroundService.KEY_VM_ID, null)
            activeVncPort = prefs.getInt(QemuForegroundService.KEY_VNC_PORT, -1)
            delay(1000)
        }
    }

    if (showCreateDialog) {
        CreateVmDialog(
            memoryLimitMb = ((context.getSystemService(ActivityManager::class.java)?.memoryClass ?: 2048) * 3 / 4).coerceAtLeast(512),
            onDismiss = { showCreateDialog = false },
            onCreate = { vm ->
                val result = repository.create(vm)
                if (result.isSuccess) {
                    machines.add(0, result.getOrThrow())
                    notice = "Virtual machine configuration saved."
                    showCreateDialog = false
                } else notice = result.exceptionOrNull()?.message ?: "Could not save VM."
            }
        )
    }

    pendingDelete?.let { vm ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${vm.name}?") },
            text = { Text("This removes the VM configuration and its PocketVM-managed disk file.") },
            confirmButton = {
                TextButton(onClick = {
                    vm.isoUri?.let { savedUri ->
                        runCatching {
                            context.contentResolver.releasePersistableUriPermission(
                                Uri.parse(savedUri), Intent.FLAG_GRANT_READ_URI_PERMISSION
                            )
                        }
                    }
                    diskRepository.deleteDisk(vm.id)
                    repository.delete(vm.id)
                    machines.removeAll { it.id == vm.id }
                    pendingDelete = null
                    notice = "VM and its managed disk were deleted."
                }) { Text("Delete", color = Color(0xFFB42318)) }
            },
            dismissButton = { TextButton(onClick = { pendingDelete = null }) { Text("Cancel") } }
        )
    }

    notice?.let { message ->
        AlertDialog(onDismissRequest = { notice = null }, title = { Text("PocketVM") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { notice = null }) { Text("OK") } })
    }

    Scaffold(
        containerColor = Canvas,
        bottomBar = {
            NavigationBar(containerColor = Color.White, tonalElevation = 8.dp) {
                NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Outlined.Computer, "Virtual machines") }, label = { Text("Machines") }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Accent, selectedTextColor = Accent, indicatorColor = Color(0xFFE3F7F3)))
                NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Outlined.Storage, "Storage") }, label = { Text("Storage") }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Accent, selectedTextColor = Accent, indicatorColor = Color(0xFFE3F7F3)))
                NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Outlined.Settings, "Settings") }, label = { Text("Settings") }, colors = NavigationBarItemDefaults.colors(selectedIconColor = Accent, selectedTextColor = Accent, indicatorColor = Color(0xFFE3F7F3)))
            }
        }
    ) { padding ->
        when (selectedTab) {
            0 -> Dashboard(
                machines = machines,
                engineMessage = engineStatus.message,
                hostAbi = engineStatus.hostAbi,
                engineAvailable = engineStatus.available,
                engineTestRunning = engineTestRunning,
                engineTestResult = engineTestResult,
                activeVmId = activeVmId,
                activeVncPort = activeVncPort,
                modifier = Modifier.padding(padding),
                onRunEngineTest = {
                    scope.launch {
                        engineTestRunning = true
                        engineTestResult = null
                        val result = withContext(Dispatchers.IO) { QemuEngine.runVersion(context) }
                        engineTestResult = result.fold(
                            onSuccess = { "SUCCESS — QEMU started successfully:\n${it}" },
                            onFailure = { "FAILED — ${it.message ?: "Unknown QEMU startup error."}" }
                        )
                        engineTestRunning = false
                    }
                },
                onCreateVm = { showCreateDialog = true },
                onDisplay = { vm ->
                    val port = activeVncPort
                    if (activeVmId == vm.id && port in 5900..5999) {
                        context.startActivity(Intent(context, VncViewerActivity::class.java).putExtra(VncViewerActivity.EXTRA_PORT, port))
                    } else notice = "VM display is not available yet. Start the VM and wait until it is running."
                },
                { vm ->
                    runCatching {
                        QemuForegroundService.start(context, vm.id)
                        notice = "VM start request sent. Wait until the VM becomes available; its Display button will appear here."
                    }.onFailure { error ->
                        notice = error.message ?: "Could not request VM start."
                    }
                },
                { pendingDelete = it })
            1 -> StorageScreen(
                machines = machines,
                diskRepository = diskRepository,
                refreshKey = storageRefresh,
                modifier = Modifier.padding(padding),
                onCreateDisk = { vm ->
                    scope.launch {
                        val result = withContext(Dispatchers.IO) { diskRepository.createRawDisk(vm) }
                        notice = result.fold(
                            onSuccess = { "Created sparse RAW disk: ${it.name} (${vm.diskGb} GB)." },
                            onFailure = { it.message ?: "Could not create virtual disk." }
                        )
                        storageRefresh++
                    }
                },
                onPickIso = { vm -> pendingIsoVmId = vm.id; isoPicker.launch(arrayOf("*/*")) },
                onRemoveIso = { vm ->
                    runCatching {
                        vm.isoUri?.let { uri ->
                            context.contentResolver.releasePersistableUriPermission(Uri.parse(uri), Intent.FLAG_GRANT_READ_URI_PERMISSION)
                        }
                        repository.detachIso(vm.id).getOrThrow()
                        isoRepository.deleteImported(vm.id)
                        val index = machines.indexOfFirst { it.id == vm.id }
                        if (index >= 0) machines[index] = repository.list().first { it.id == vm.id }
                        storageRefresh++
                        notice = "ISO detached."
                    }.onFailure { notice = it.message ?: "Could not detach ISO." }
                }
            )
            else -> SettingsScreen(
                engineMessage = engineStatus.message,
                hostAbi = engineStatus.hostAbi,
                engineAvailable = engineStatus.available,
                updateInfo = updateInfo,
                updateStatus = updateStatus,
                checkingUpdates = checkingUpdates,
                onCheckUpdates = {
                    scope.launch {
                        checkingUpdates = true
                        runCatching { withContext(Dispatchers.IO) { UpdateChecker.check(context) } }
                            .onSuccess { found ->
                                updateInfo = found
                                updateStatus = if (found == null) "No new version available." else "Version ${found.versionName} is available."
                            }
                            .onFailure { error -> updateStatus = error.message ?: "Could not check for updates." }
                        checkingUpdates = false
                    }
                },
                onDownloadUpdate = {
                    updateInfo?.let { info ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(info.downloadUrl)))
                        }.onFailure { updateStatus = it.message ?: "Could not open the download link." }
                    }
                },
                modifier = Modifier.padding(padding)
            )
        }
    }
}

private fun android.content.Context.queryDisplayName(uri: Uri): String? =
    contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
        if (cursor.moveToFirst()) cursor.getString(0) else null
    }

@Composable
private fun Dashboard(
    machines: List<VirtualMachine>,
    engineMessage: String,
    hostAbi: String,
    engineAvailable: Boolean,
    engineTestRunning: Boolean,
    engineTestResult: String?,
    activeVmId: String?,
    activeVncPort: Int,
    modifier: Modifier = Modifier,
    onRunEngineTest: () -> Unit,
    onCreateVm: () -> Unit,
    onDisplay: (VirtualMachine) -> Unit,
    onStart: (VirtualMachine) -> Unit,
    onDelete: (VirtualMachine) -> Unit
) {
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Image(painter = painterResource(R.drawable.ic_pocketvm_mark), contentDescription = "PocketVM", modifier = Modifier.size(48.dp))
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text("Pocket", fontSize = 25.sp, fontWeight = FontWeight.Medium, color = Ink, letterSpacing = (-1).sp)
                        Text("VM", fontSize = 25.sp, fontWeight = FontWeight.Bold, color = Accent, letterSpacing = (-1).sp)
                    }
                    Text("Your virtual machines", color = Muted, fontSize = 13.sp)
                }
                Surface(shape = RoundedCornerShape(50), color = Color(0xFFE3F7F3)) {
                    Text("NO ROOT", color = Color(0xFF087E70), fontSize = 10.sp, fontWeight = FontWeight.Bold,
                        modifier = Modifier.padding(horizontal = 11.dp, vertical = 7.dp), letterSpacing = 0.7.sp)
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Ink), shape = RoundedCornerShape(24.dp), border = BorderStroke(1.dp, Color(0xFF1D3540))) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("LOCAL VIRTUALIZATION", color = Teal, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.4.sp)
                    Text("Your systems,\nyour device.", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                    Text("Create and manage virtual machines directly on this device.", color = Color(0xFFC5D3D1), fontSize = 13.sp, lineHeight = 19.sp)
                    Button(onClick = onCreateVm, shape = RoundedCornerShape(13.dp), colors = ButtonDefaults.buttonColors(containerColor = Teal, contentColor = Ink)) {
                        Icon(Icons.Outlined.Add, null, modifier = Modifier.size(18.dp)); Text("  Create VM")
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Virtual machines", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.weight(1f))
                Text("${machines.size} ${if (machines.size == 1) "machine" else "machines"}", color = Muted, fontSize = 12.sp)
            }
        }
        if (machines.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, Border)) {
                    Column(Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 18.dp),
                        horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Box(Modifier.size(54.dp).background(Canvas, RoundedCornerShape(17.dp)), contentAlignment = Alignment.Center) {
                            Icon(Icons.Outlined.Computer, null, tint = Muted, modifier = Modifier.size(27.dp))
                        }
                        Text("No virtual machines yet", fontWeight = FontWeight.SemiBold, color = Ink)
                        Text("Create a VM to see it listed here.", color = Muted, fontSize = 13.sp)
                    }
                }
            }
        } else {
            items(machines, key = { it.id }) { vm -> VmCard(vm, activeVmId == vm.id && activeVncPort in 5900..5999, { onStart(vm) }, { onDisplay(vm) }, { onDelete(vm) }) }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.Memory, null, tint = Accent)
                    Column {
                        Text("Engine status", fontWeight = FontWeight.SemiBold, color = Ink)
                        Text(engineMessage, color = Muted, fontSize = 12.sp)
                        Text("Host ABI: $hostAbi", color = Muted, fontSize = 11.sp)
                        Button(
                            onClick = onRunEngineTest,
                            enabled = engineAvailable && !engineTestRunning,
                            shape = RoundedCornerShape(10.dp)
                        ) {
                            Text(if (engineTestRunning) "Testing QEMU…" else "Test QEMU startup")
                        }
                        engineTestResult?.let { result ->
                            Text(
                                result,
                                color = if (result.startsWith("SUCCESS")) Color(0xFF16803C) else Color(0xFFB42318),
                                fontSize = 11.sp
                            )
                        }
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun VmCard(vm: VirtualMachine, isRunning: Boolean, onStart: () -> Unit, onDisplay: () -> Unit, onDelete: () -> Unit) {
    var menuExpanded by remember { mutableStateOf(false) }
    Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
        Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(42.dp).background(Color(0xFFE9EFFD), RoundedCornerShape(13.dp)), contentAlignment = Alignment.Center) {
                    Icon(Icons.Outlined.Computer, null, tint = Accent)
                }
                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                    Text(vm.name, fontWeight = FontWeight.SemiBold, color = Ink)
                    Text("${vm.guestOs} · ${vm.architecture}", color = Muted, fontSize = 12.sp)
                }
                Box {
                    TextButton(onClick = { menuExpanded = true }) { Text("⋮", fontSize = 20.sp, color = Muted) }
                    DropdownMenu(expanded = menuExpanded, onDismissRequest = { menuExpanded = false }) {
                        DropdownMenuItem(text = { Text("Delete") }, leadingIcon = { Icon(Icons.Outlined.DeleteOutline, null) },
                            onClick = { menuExpanded = false; onDelete() })
                    }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp)) {
                Text("${vm.ramMb} MB RAM", color = Muted, fontSize = 12.sp)
                Text("${vm.cpuCores} CPU", color = Muted, fontSize = 12.sp)
                Text("${vm.diskGb} GB disk", color = Muted, fontSize = 12.sp)
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(
                    if (isRunning) "VM running" else "VM stopped",
                    color = if (isRunning) Color(0xFF16803C) else Muted,
                    fontSize = 12.sp,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(onClick = onStart, shape = RoundedCornerShape(10.dp)) {
                    Icon(Icons.Outlined.PlayArrow, null, modifier = Modifier.size(18.dp))
                    Text(" Start")
                }
                Button(
                    onClick = onDisplay,
                    enabled = isRunning,
                    shape = RoundedCornerShape(10.dp)
                ) {
                    Icon(Icons.Outlined.Computer, null, modifier = Modifier.size(18.dp))
                    Text(" Display")
                }
            }
            if (!isRunning) {
                Text(
                    "Display VM ishga tushgandan keyin faollashadi.",
                    color = Muted,
                    fontSize = 11.sp
                )
            }
        }
    }
}

@Composable
private fun StorageScreen(
    machines: List<VirtualMachine>,
    diskRepository: VirtualDiskRepository,
    refreshKey: Int,
    modifier: Modifier = Modifier,
    onCreateDisk: (VirtualMachine) -> Unit,
    onPickIso: (VirtualMachine) -> Unit,
    onRemoveIso: (VirtualMachine) -> Unit
) {
    var diskStates by remember { mutableStateOf<Map<String, Boolean>>(emptyMap()) }
    LaunchedEffect(machines, refreshKey) {
        diskStates = machines.associate { it.id to diskRepository.hasDisk(it.id) }
    }
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
        item {
            Spacer(Modifier.height(20.dp))
            Text("Storage", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text("Virtual disks and installation media", color = Muted, fontSize = 14.sp)
        }
        if (machines.isEmpty()) {
            item {
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp), border = BorderStroke(1.dp, Border)) {
                    Text("Create a virtual machine first to manage its storage.", Modifier.padding(20.dp), color = Muted)
                }
            }
        } else {
            items(machines, key = { it.id }) { vm ->
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Text(vm.name, fontWeight = FontWeight.SemiBold, color = Ink)
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Storage, null, tint = Accent)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text("Virtual disk", color = Ink, fontWeight = FontWeight.Medium)
                                Text(if (diskStates[vm.id] == true) "RAW image · ${vm.diskGb} GB" else "Not created · ${vm.diskGb} GB planned", color = Muted, fontSize = 12.sp)
                            }
                            if (diskStates[vm.id] == true) {
                                Text("Ready", color = Color(0xFF16803C), fontSize = 12.sp)
                            } else {
                                OutlinedButton(onClick = { onCreateDisk(vm) }) { Text("Create") }
                            }
                        }
                        Divider(color = Color(0xFFE8EAED))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Outlined.Add, null, tint = Accent)
                            Column(Modifier.weight(1f).padding(start = 10.dp)) {
                                Text("Installation ISO", color = Ink, fontWeight = FontWeight.Medium)
                                Text(vm.isoName ?: "No ISO attached", color = Muted, fontSize = 12.sp, maxLines = 1)
                            }
                            TextButton(onClick = { onPickIso(vm) }) { Text(if (vm.isoUri == null) "Select" else "Change") }
                        }
                        if (vm.isoUri != null) {
                            TextButton(onClick = { onRemoveIso(vm) }) { Text("Detach ISO", color = Color(0xFFB42318)) }
                        }
                    }
                }
            }
        }
        item {
            Text("RAW disk images are created locally as sparse files. QCOW2 creation requires qemu-img and will be added with the QEMU engine integration.", color = Muted, fontSize = 12.sp)
            Spacer(Modifier.height(12.dp))
        }
    }
}

@Composable
private fun CreateVmDialog(memoryLimitMb: Int, onDismiss: () -> Unit, onCreate: (VirtualMachine) -> Unit) {
    var name by remember { mutableStateOf("New virtual machine") }
    var guestOs by remember { mutableStateOf("Linux") }
    var architecture by remember { mutableStateOf("aarch64") }
    var ram by remember { mutableStateOf("1024") }
    var cpu by remember { mutableStateOf("1") }
    var disk by remember { mutableStateOf("8") }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Create virtual machine") },
        text = {
            Column(Modifier.fillMaxWidth().height(460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(9.dp)) {
                OutlinedTextField(value = name, onValueChange = { name = it; error = null }, label = { Text("VM name") }, singleLine = true)
                ChoiceField("Guest operating system", guestOs, listOf("Linux", "Android", "Windows")) { guestOs = it }
                ChoiceField("Architecture", architecture, listOf("aarch64")) { architecture = it }
                Text("This build currently supports AArch64 guests only.", color = Muted, fontSize = 11.sp)
                OutlinedTextField(value = ram, onValueChange = { ram = it.filter(Char::isDigit) }, label = { Text("RAM (MB)") }, singleLine = true)
                OutlinedTextField(value = cpu, onValueChange = { cpu = it.filter(Char::isDigit) }, label = { Text("CPU cores") }, singleLine = true)
                OutlinedTextField(value = disk, onValueChange = { disk = it.filter(Char::isDigit) }, label = { Text("Virtual disk (GB)") }, singleLine = true)
                Text("Suggested RAM ceiling: $memoryLimitMb MB", color = Muted, fontSize = 11.sp)
                error?.let { Text(it, color = Color(0xFFB42318), fontSize = 12.sp) }
            }
        },
        confirmButton = {
            TextButton(onClick = {
                val r = ram.toIntOrNull()
                val c = cpu.toIntOrNull()
                val d = disk.toIntOrNull()
                when {
                    name.isBlank() -> error = "Enter a VM name."
                    r == null || r !in 256..memoryLimitMb -> error = "RAM must be between 256 and $memoryLimitMb MB."
                    c == null || c !in 1..8 -> error = "CPU cores must be between 1 and 8."
                    d == null || d !in 1..512 -> error = "Disk size must be between 1 and 512 GB."
                    else -> onCreate(VirtualMachine.new(name.trim(), guestOs, architecture, r, c, d))
                }
            }) { Text("Create") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } }
    )
}

@Composable
private fun ChoiceField(label: String, selected: String, choices: List<String>, onSelect: (String) -> Unit) {
    var expanded by remember { mutableStateOf(false) }
    Column {
        Text(label, color = Muted, fontSize = 12.sp)
        Box {
            OutlinedButton(onClick = { expanded = true }, modifier = Modifier.fillMaxWidth()) {
                Text(selected, modifier = Modifier.weight(1f)); Text("⌄")
            }
            DropdownMenu(expanded = expanded, onDismissRequest = { expanded = false }) {
                choices.forEach { choice -> DropdownMenuItem(text = { Text(choice) }, onClick = { onSelect(choice); expanded = false }) }
            }
        }
    }
}

@Composable
private fun PlaceholderScreen(title: String, description: String, modifier: Modifier = Modifier) {
    Column(modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally) {
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
        Spacer(Modifier.height(8.dp)); Text(description, color = Muted)
    }
}


@Composable
private fun SettingsScreen(
    engineMessage: String,
    hostAbi: String,
    engineAvailable: Boolean,
    updateInfo: AppUpdate?,
    updateStatus: String,
    checkingUpdates: Boolean,
    onCheckUpdates: () -> Unit,
    onDownloadUpdate: () -> Unit,
    modifier: Modifier = Modifier
) {
    LazyColumn(
        modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Spacer(Modifier.height(20.dp))
            Text("Settings", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Ink)
            Text("PocketVM preferences and system information", color = Muted, fontSize = 13.sp)
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Ink), shape = RoundedCornerShape(22.dp)) {
                Row(
                    Modifier.fillMaxWidth().padding(18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    Image(painterResource(R.drawable.ic_pocketvm_mark), "PocketVM logo", Modifier.size(54.dp))
                    Column {
                        Text("PocketVM", color = Color.White, fontSize = 20.sp, fontWeight = FontWeight.SemiBold)
                        Text("Virtual machines in your pocket.", color = Color(0xFFC5D3D1), fontSize = 12.sp)
                        Text("Version 0.1.0 · Early access", color = Teal, fontSize = 11.sp)
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, Border)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("APP UPDATES", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    Text("Automatic update check", color = Ink, fontWeight = FontWeight.SemiBold)
                    Text(updateStatus, color = Muted, fontSize = 12.sp)
                    if (updateInfo != null) {
                        Text(updateInfo.releaseNotes.ifBlank { "A newer PocketVM version is ready." }, color = Muted, fontSize = 12.sp, lineHeight = 18.sp)
                        Button(onClick = onDownloadUpdate, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Text("Download ${updateInfo.versionName}")
                        }
                    } else {
                        OutlinedButton(onClick = onCheckUpdates, enabled = !checkingUpdates, modifier = Modifier.fillMaxWidth(), shape = RoundedCornerShape(12.dp)) {
                            Text(if (checkingUpdates) "Checking…" else "Check for updates")
                        }
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, Border)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("ENGINE", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    Text("QEMU status", color = Ink, fontWeight = FontWeight.SemiBold)
                    Text(engineMessage, color = Muted, fontSize = 12.sp)
                    Text("Host architecture: $hostAbi", color = Muted, fontSize = 12.sp)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(Modifier.size(8.dp).background(if (engineAvailable) Color(0xFF16A36A) else Color(0xFFD97706), RoundedCornerShape(50)))
                        Spacer(Modifier.width(8.dp))
                        Text(
                            if (engineAvailable) "Engine binary available" else "Engine unavailable",
                            color = if (engineAvailable) Color(0xFF16803C) else Color(0xFFB45309),
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(20.dp), border = BorderStroke(1.dp, Border)) {
                Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("ABOUT POCKETVM", color = Accent, fontSize = 10.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)
                    Text("Open source · No root · No cloud", color = Ink, fontWeight = FontWeight.SemiBold)
                    Text(
                        "PocketVM runs virtual machines locally. Performance and supported guest systems depend on your Android device and VM configuration.",
                        color = Muted, fontSize = 12.sp, lineHeight = 18.sp
                    )
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}
