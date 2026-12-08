package com.pocketvm

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Computer
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Storage
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.pocketvm.vm.QemuEngine

private val Ink = Color(0xFF17191D)
private val Muted = Color(0xFF737984)
private val Accent = Color(0xFF2563EB)
private val Canvas = Color(0xFFF6F7F9)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Accent,
                    onPrimary = Color.White,
                    background = Canvas,
                    surface = Color.White,
                    onSurface = Ink,
                    onSurfaceVariant = Muted
                )
            ) {
                PocketVmApp()
            }
        }
    }
}

@Composable
private fun PocketVmApp() {
    var selectedTab by remember { mutableIntStateOf(0) }
    var showCreateInfo by remember { mutableStateOf(false) }

    if (showCreateInfo) {
        AlertDialog(
            onDismissRequest = { showCreateInfo = false },
            title = { Text("VM setup is coming") },
            text = { Text("The VM creation flow will be enabled after the local QEMU engine and virtual storage are integrated.") },
            confirmButton = {
                TextButton(onClick = { showCreateInfo = false }) { Text("Got it") }
            }
        )
    }

    Scaffold(
        containerColor = Canvas,
        bottomBar = {
            NavigationBar(containerColor = Color.White) {
                NavigationBarItem(
                    selected = selectedTab == 0,
                    onClick = { selectedTab = 0 },
                    icon = { Icon(Icons.Outlined.Computer, contentDescription = "Virtual machines") },
                    label = { Text("Machines") }
                )
                NavigationBarItem(
                    selected = selectedTab == 1,
                    onClick = { selectedTab = 1 },
                    icon = { Icon(Icons.Outlined.Storage, contentDescription = "Storage") },
                    label = { Text("Storage") }
                )
                NavigationBarItem(
                    selected = selectedTab == 2,
                    onClick = { selectedTab = 2 },
                    icon = { Icon(Icons.Outlined.Settings, contentDescription = "Settings") },
                    label = { Text("Settings") }
                )
            }
        }
    ) { padding ->
        when (selectedTab) {
            0 -> Dashboard(Modifier.padding(padding), onCreateVm = { showCreateInfo = true })
            1 -> PlaceholderScreen("Storage", "Virtual disks and ISO images will appear here.", Modifier.padding(padding))
            else -> PlaceholderScreen("Settings", "App preferences and engine configuration.", Modifier.padding(padding))
        }
    }
}

@Composable
private fun Dashboard(modifier: Modifier = Modifier, onCreateVm: () -> Unit) {
    val context = LocalContext.current
    val engineStatus = remember(context) { QemuEngine.inspect(context) }
    LazyColumn(
        modifier = modifier.fillMaxSize().padding(horizontal = 20.dp),
        verticalArrangement = Arrangement.spacedBy(18.dp)
    ) {
        item {
            Spacer(Modifier.height(18.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("PocketVM", fontSize = 27.sp, fontWeight = FontWeight.Bold, color = Ink)
                    Text("Your virtual machines", color = Muted, fontSize = 14.sp)
                }
                Surface(shape = RoundedCornerShape(14.dp), color = Color(0xFFE9EFFD)) {
                    Icon(Icons.Outlined.Computer, contentDescription = null, tint = Accent, modifier = Modifier.padding(12.dp).size(24.dp))
                }
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Ink),
                shape = RoundedCornerShape(22.dp)
            ) {
                Column(Modifier.fillMaxWidth().padding(20.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Text("Get started", color = Color.White.copy(alpha = 0.72f), fontSize = 13.sp)
                    Text("Create your first\nvirtual machine", color = Color.White, fontSize = 23.sp, fontWeight = FontWeight.SemiBold)
                    Text("Set up a guest operating system and run it locally on your device.", color = Color.White.copy(alpha = 0.72f), fontSize = 13.sp)
                    Button(onClick = onCreateVm, shape = RoundedCornerShape(12.dp)) {
                        Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                        Text("  Create VM")
                    }
                }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Virtual machines", fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Ink, modifier = Modifier.weight(1f))
                Text("0 machines", color = Muted, fontSize = 12.sp)
            }
        }
        item {
            Card(
                colors = CardDefaults.cardColors(containerColor = Color.White),
                shape = RoundedCornerShape(18.dp)
            ) {
                Column(
                    Modifier.fillMaxWidth().padding(vertical = 28.dp, horizontal = 18.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Box(
                        Modifier.size(54.dp).background(Canvas, RoundedCornerShape(17.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Outlined.Computer, contentDescription = null, tint = Muted, modifier = Modifier.size(27.dp))
                    }
                    Text("No virtual machines yet", fontWeight = FontWeight.SemiBold, color = Ink)
                    Text("Create a VM to see it listed here.", color = Muted, fontSize = 13.sp)
                }
            }
        }
        item {
            Card(colors = CardDefaults.cardColors(containerColor = Color.White), shape = RoundedCornerShape(18.dp)) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    Icon(Icons.Outlined.Memory, contentDescription = null, tint = Accent)
                    Column {
                        Text("Engine status", fontWeight = FontWeight.SemiBold, color = Ink)
                        Text(engineStatus.message, color = Muted, fontSize = 12.sp)
                        Text("Host ABI: ${engineStatus.hostAbi}", color = Muted, fontSize = 11.sp)
                    }
                }
            }
        }
        item { Spacer(Modifier.height(12.dp)) }
    }
}

@Composable
private fun PlaceholderScreen(title: String, description: String, modifier: Modifier = Modifier) {
    Column(
        modifier.fillMaxSize().padding(24.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text(title, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Ink)
        Spacer(Modifier.height(8.dp))
        Text(description, color = Muted)
    }
}
