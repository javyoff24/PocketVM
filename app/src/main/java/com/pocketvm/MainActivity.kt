package com.pocketvm

import android.app.ActivityManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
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
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketvm.vm.QemuEngine
import com.pocketvm.vm.VirtualMachine
import com.pocketvm.vm.VirtualMachineRepository

private val Ink = Color(0xFF17191D)
private val Muted = Color(0xFF737984)
private val Accent = Color(0xFF2563EB)
private val Canvas = Color(0xFFF6F7F9)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(colorScheme = lightColorScheme(
                primary = Accent, onPrimary = Color.White, background = Canvas,
                surface = Color.White, onSurface = Ink, onSurfaceVariant = Muted
            )) { PocketVmApp() }
        }
    }
}

@Composable
private fun PocketVmApp() {
    val context = LocalContext.current
    val repository = remember(context) { VirtualMachineRepository(context) }
    val machines = remember { mutableStateListOf<VirtualMachine>() }
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var notice by remember { mutableStateOf<String?>(null) }
    var pendingDelete by remember { mutableStateOf<VirtualMachine?>(null) }
    val engineStatus = remember(context) { QemuEngine.inspect(context) }

    LaunchedEffect(repository) {
        machines.clear()
        machines.addAll(repository.list())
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
                } else {
                    notice = result.exceptionOrNull()?.message ?: "Could not save VM."
                }
            }
        )
    }

    pendingDelete?.let { vm ->
        AlertDialog(
            onDismissRequest = { pendingDelete = null },
            title = { Text("Delete ${vm.name}?") },
            text = { Text("This removes the VM configuration. Virtual disk files are not created in this version.") },
            confirmButton = {
                TextButton(onClick = {
                    repository.delete(vm.id)
                    machines.removeAll { it.id == vm.id }
                    pendingDelete = null
                    notice = "VM configuration deleted."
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
            NavigationBar(containerColor = Color.White) {
                NavigationBarItem(selected = selectedTab == 0, onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Outlined.Computer, "Virtual machines") }, label = { Text("Machines") })
                NavigationBarItem(selected = selectedTab == 1, onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Outlined.Storage, "Storage") }, label = { Text("Storage") })
                NavigationBarItem(selected = selectedTab == 2, onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Outlined.Settings, "Settings") }, label = { Text("Settings") })
            }
        }
    ) { padding ->
        when (selectedTab) {
            0 -> Dashboard(machines, engineStatus.message, engineStatus.hostAbi, Modifier.padding(padding),
                { showCreateDialog = true },
                { notice = if (engineStatus.available) {
                    "QEMU was detected, but VM process launching is not enabled yet."
                } else {
                    "QEMU engine is not installed in this APK yet. Your VM configuration is saved."
                } },
                { pendingDelete = it })
            1 -> PlaceholderScreen("Storage", "Virtual disk creation and ISO management are coming in Part 4.", Modifier.padding(padding))
            else -> PlaceholderScreen("Settings", "Rootless mode · Local VM configuration · QEMU TCG planned", Modifier.padding(padding))
        }
    }
}

@Composable
private fun Dashboard(
    machines: List<VirtualMachine>,
    engineMessage: String,
    hostAbi: String,
    modifier: Modifier = Modifier,
    onCreateVm: () -> Unit,
    onStart: (VirtualMachine) -> Unit,
    onDelete: (VirtualMachine) -> Unit
) {
    LazyColumn(modifier.fillMaxSize().padding(horizontal = 20.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        item {
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("PocketVM", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text("Your virtual machines", color = Muted, fontSize = 14.sp)
                }
                Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFFE9EFFD)) {
                    Icon(Icons.Outlined.Computer, null, tint = Accent, modifier = Modifier.padding(12.dp).size(24.dp))
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Ink), shape = RoundedCornerShape(22.dp)) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("LOCAL VIRTUALIZATION", color = Color.White.copy(alpha = .68f), fontSize = 11.sp)
                    Text("Your systems,\nyour device.", color = Color.White, fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
                    Text("Create and manage virtual machine configurations on this device.", color = Color.White.copy(alpha = .72f), fontSize = 13.sp)
                    Button(onClick = onCreateVm, shape = RoundedCornerShape(12.dp)) {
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
                Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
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
            items(machines, key = { it.id }) { vm ->
                VmCard(vm, { onStart(vm) }, { onDelete(vm) })
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.Memory, null, tint = Accent)
                    Column {
                        Text("Engine status", fontWeight = FontWeight.SemiBold, color = Ink)
                        Text(engineMessage, color = Muted, fontSize = 12.sp)
                        Text("Host ABI: $hostAbi", color = Muted, fontSize = 11.sp)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun VmCard(vm: VirtualMachine, onStart: () -> Unit, onDelete: () -> Unit) {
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
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Saved · Not running", color = Muted, fontSize = 12.sp, modifier = Modifier.weight(1f))
                OutlinedButton(onClick = onStart) {
                    Icon(Icons.Outlined.PlayArrow, null, modifier = Modifier.size(18.dp)); Text(" Start")
                }
            }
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
                ChoiceField("Architecture", architecture, listOf("aarch64", "x86_64")) { architecture = it }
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
                choices.forEach { choice ->
                    DropdownMenuItem(text = { Text(choice) }, onClick = { onSelect(choice); expanded = false })
                }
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
