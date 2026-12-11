package com.pocketvm.vm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import com.pocketvm.MainActivity
import java.io.File
import kotlin.concurrent.thread

/**
 * User-started foreground host for a local VM process.
 */
class QemuForegroundService : Service() {
    private val repository by lazy { VirtualMachineRepository(this) }
    private val processManager by lazy { QemuProcessManager(File(filesDir, "qemu")) }
    private val notificationManager by lazy { getSystemService(NotificationManager::class.java) }

    override fun onCreate() {
        super.onCreate()
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            notificationManager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "PocketVM", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "Shows the status of a running local virtual machine."
                }
            )
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP -> {
                val vmId = intent.getStringExtra(EXTRA_VM_ID)
                if (vmId != null) processManager.stop(vmId)
                getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit().clear().apply()
                if (repository.list().none { processManager.isRunning(it.id) }) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                    stopSelf()
                } else {
                    updateNotification("A virtual machine is still running")
                }
            }
            ACTION_START -> {
                val vmId = intent.getStringExtra(EXTRA_VM_ID)
                if (vmId.isNullOrBlank()) {
                    stopSelf(startId)
                    return START_NOT_STICKY
                }
                startForegroundCompat(buildNotification("Preparing virtual machine…"))
                launchVm(vmId, startId)
            }
            else -> {
                stopSelf(startId)
                return START_NOT_STICKY
            }
        }
        return START_NOT_STICKY
    }

    private fun launchVm(vmId: String, startId: Int) {
        val vm = repository.list().firstOrNull { it.id == vmId }
        if (vm == null) {
            updateNotification("VM configuration not found")
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf(startId)
            return
        }
        if (vm.architecture != "aarch64") {
            updateNotification("This engine build supports AArch64 guests only")
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf(startId)
            return
        }
        val engine = QemuEngine.inspect(this)
        val executable = engine.executablePath?.let(::File)
        val directory = File(filesDir, "virtual-machines/$vmId")
        val disk = File(directory, "disk.raw")
        val iso = vm.isoLocalPath?.let(::File)
        if (!engine.available || executable == null || !disk.isFile) {
            updateNotification(if (!engine.available) "QEMU engine is not installed" else "Virtual disk is missing")
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf(startId)
            return
        }

        val result = processManager.start(vm, executable, disk, iso)
        if (result.isFailure) {
            updateNotification(result.exceptionOrNull()?.message ?: "Could not start VM")
            stopForeground(STOP_FOREGROUND_DETACH)
            stopSelf(startId)
            return
        }
        val started = result.getOrThrow()
        getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE).edit()
            .putString(KEY_VM_ID, vm.id)
            .putInt(KEY_VNC_PORT, started.vncPort)
            .apply()
        updateNotification("${vm.name} running · local VNC port ${started.vncPort}")
        thread(name = "pocketvm-${vm.id}") {
            runCatching {
                while (processManager.isRunning(vm.id)) Thread.sleep(500)
                val preferences = getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
                // A cleared active VM id means the user explicitly stopped this VM.
                if (preferences.getString(KEY_VM_ID, null) == vm.id) {
                    val details = readQemuLogTail(started.logFile)
                    val message = if (details.isBlank()) {
                        "${vm.name} stopped unexpectedly. QEMU produced no diagnostic output."
                    } else {
                        "${vm.name} stopped: $details"
                    }
                    preferences.edit().clear().apply()
                    updateNotification(message)
                    // Keep the failure notification visible after the service exits.
                    stopForeground(STOP_FOREGROUND_DETACH)
                    stopSelf()
                }
            }
        }
    }

    private fun readQemuLogTail(file: File): String = runCatching {
        if (!file.isFile) return@runCatching "QEMU log file was not created."
        file.readLines().takeLast(8).joinToString(" | ").take(450)
    }.getOrDefault("Could not read the QEMU log.")

    private fun buildNotification(message: String): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            Notification.Builder(this, CHANNEL_ID)
        } else {
            @Suppress("DEPRECATION") Notification.Builder(this)
        }
        val notification = builder
            .setContentTitle("PocketVM")
            .setContentText(message)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentIntent(openApp)
            .setOngoing(true)
        return if (message.contains("running")) {
            val activeVm = repository.list().firstOrNull { processManager.isRunning(it.id) }
            val activePort = activeVm?.let { processManager.vncPort(it.id) }
            if (activeVm != null && activePort != null) {
                val viewerIntent = Intent(this, com.pocketvm.VncViewerActivity::class.java).apply {
                    putExtra(com.pocketvm.VncViewerActivity.EXTRA_PORT, activePort)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                val viewerPending = PendingIntent.getActivity(
                    this, 2, viewerIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                notification.addAction(Notification.Action.Builder(null, "Display", viewerPending).build())
            }
            val stopIntent = Intent(this, QemuForegroundService::class.java).apply {
                action = ACTION_STOP
                putExtra(EXTRA_VM_ID, repository.list().firstOrNull { processManager.isRunning(it.id) }?.id)
            }
            val stopPending = PendingIntent.getService(
                this, 1, stopIntent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            notification.addAction(Notification.Action.Builder(null, "Stop", stopPending).build()).build()
        } else notification.build()
    }

    private fun updateNotification(message: String) {
        notificationManager.notify(NOTIFICATION_ID, buildNotification(message))
    }

    private fun startForegroundCompat(notification: Notification) {
        if (Build.VERSION.SDK_INT >= 34) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
    }

    override fun onDestroy() {
        processManager.stopAll()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START = "com.pocketvm.action.START_VM"
        const val ACTION_STOP = "com.pocketvm.action.STOP_VM"
        const val EXTRA_VM_ID = "com.pocketvm.extra.VM_ID"
        private const val CHANNEL_ID = "pocketvm_vm"
        private const val NOTIFICATION_ID = 7001
        const val PREFS_NAME = "pocketvm_runtime"
        const val KEY_VM_ID = "active_vm_id"
        const val KEY_VNC_PORT = "active_vnc_port"

        fun start(context: Context, vmId: String) {
            val intent = Intent(context, QemuForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_VM_ID, vmId)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(intent)
            else context.startService(intent)
        }
    }
}
