package com.pocketvm

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import java.io.File
import java.io.FileOutputStream

class QemuVmService : Service() {
    @Volatile private var process: Process? = null
    @Volatile private var launching = false
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createNotificationChannel()
        startForeground(NOTIFICATION_ID, buildNotification("Windows 10 virtual machine ishlayapti"))
        if (process == null && !launching) {
            launching = true
            val iso = intent?.getStringExtra(EXTRA_ISO)?.let(::File)
            val disk = intent?.getStringExtra(EXTRA_DISK)?.let(::File)
            val ramMb = intent?.getIntExtra(EXTRA_RAM_MB, 2048) ?: 2048
            val bootFromDisk = intent?.getBooleanExtra(EXTRA_BOOT_FROM_DISK, false) ?: false
            Thread {
                try {
                    startQemu(iso, disk, ramMb, bootFromDisk)
                    process?.waitFor()
                    stopSelf()
                } catch (error: Exception) {
                    android.util.Log.e(TAG, "QEMU stopped unexpectedly", error)
                    stopSelf()
                } finally {
                    launching = false
                }
            }.start()
        }
        return START_NOT_STICKY
    }

    private fun startQemu(iso: File?, disk: File?, ramMb: Int, bootFromDisk: Boolean) {
        val isoFile = iso
        val diskFile = requireNotNull(disk) { "Virtual disk topilmadi." }
        if (!bootFromDisk) require(isoFile?.isFile == true) { "Windows ISO topilmadi." }
        require(diskFile.isFile) { "Virtual disk topilmadi." }
        val executable = File(applicationInfo.nativeLibraryDir, "libqemu-system-x86_64.so")
        require(executable.isFile && executable.canExecute()) {
            "QEMU x86_64 engine APK ichida topilmadi yoki bajarish ruxsati yo'q."
        }

        val power = getSystemService(POWER_SERVICE) as PowerManager
        wakeLock = power.newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "PocketVM:Windows10").apply {
            setReferenceCounted(false)
            acquire()
        }

        val firmwareDir = File(filesDir, "qemu")
        copyAssets("qemu", firmwareDir)
        val logFile = File(filesDir, "logs/qemu-windows10.log").apply {
            parentFile?.mkdirs()
        }
        val args = mutableListOf(
            executable.absolutePath,
            "-name", "PocketVM Windows 10",
            "-machine", "q35,accel=tcg",
            "-cpu", "max",
            "-smp", "2",
            "-m", ramMb.coerceIn(2048, 4096).toString(),
            "-L", firmwareDir.absolutePath,
            "-display", "none",
            "-vnc", "127.0.0.1:0",
            "-monitor", "none",
            "-serial", "file:${File(filesDir, "logs/windows10-serial.log").absolutePath}",
            "-rtc", "base=localtime",
            "-device", "ich9-ahci,id=ahci",
            "-drive", "file=${diskFile.absolutePath},if=none,id=systemdisk,format=raw",
            "-device", "ide-hd,drive=systemdisk,bus=ahci.0",
            "-netdev", "user,id=net0",
            "-device", "e1000,netdev=net0",
            "-usb",
            "-device", "usb-tablet",
            "-vga", "std"
        )
        if (bootFromDisk) {
            args.addAll(listOf("-boot", "order=c"))
        } else {
            args.addAll(listOf(
                "-drive", "file=${isoFile!!.absolutePath},if=none,media=cdrom,readonly=on,id=installmedia",
                "-device", "ide-cd,drive=installmedia,bus=ahci.1",
                "-boot", "order=d"
            ))
        }
        process = ProcessBuilder(args)
            .redirectErrorStream(true)
            .redirectOutput(logFile)
            .start()
    }

    private fun copyAssets(assetPath: String, destination: File) {
        val children = assets.list(assetPath).orEmpty()
        if (children.isNotEmpty()) {
            destination.mkdirs()
            children.forEach { child ->
                copyAssets("$assetPath/$child", File(destination, child))
            }
        } else {
            destination.parentFile?.mkdirs()
            assets.open(assetPath).use { input ->
                FileOutputStream(destination).use { output -> input.copyTo(output) }
            }
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID, "PocketVM virtual machine", NotificationManager.IMPORTANCE_LOW
            )
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }

    private fun buildNotification(message: String): Notification {
        val openApp = PendingIntent.getActivity(
            this, 0, Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("PocketVM")
            .setContentText(message)
            .setContentIntent(openApp)
            .setOngoing(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .build()
    }

    override fun onDestroy() {
        process?.let {
            if (it.isAlive) it.destroy()
        }
        wakeLock?.let { if (it.isHeld) it.release() }
        wakeLock = null
        super.onDestroy()
    }

    companion object {
        const val EXTRA_ISO = "com.pocketvm.extra.ISO"
        const val EXTRA_DISK = "com.pocketvm.extra.DISK"
        const val EXTRA_RAM_MB = "com.pocketvm.extra.RAM_MB"
        const val EXTRA_BOOT_FROM_DISK = "com.pocketvm.extra.BOOT_FROM_DISK"
        private const val TAG = "PocketVM-QEMU"
        private const val CHANNEL_ID = "pocketvm_vm"
        private const val NOTIFICATION_ID = 4201
    }
}
