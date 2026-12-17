package com.yourname.mclauncher

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import android.os.PowerManager
import androidx.core.app.NotificationCompat
import java.io.File
import java.net.Inet4Address
import java.net.NetworkInterface

/** Runs a vanilla/paper Minecraft server in the foreground on this phone.
 *
 *  The server lives entirely on-device (game data in /files/servers/<name>).
 *  Friends on the same Wi-Fi/LAN can join using the IP shown in the notification.
 *  The server stops when you stop it here or Android kills the process.
 */
class ServerService : Service() {

    companion object {
        const val CHANNEL = "mcserver"
        const val ACTION_START = "com.yourname.mclauncher.START_SERVER"
        const val ACTION_STOP = "com.yourname.mclauncher.STOP_SERVER"
        const val EXTRA_NAME = "server_name"
        const val EXTRA_PORT = "port"
        const val EXTRA_MEMORY = "memory_mb"
        @Volatile var running = false
        @Volatile var localIp: String = "?"
    }

    private var process: Process? = null
    private var wakeLock: PowerManager.WakeLock? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startServer(
                intent.getStringExtra(EXTRA_NAME) ?: "server",
                intent.getIntExtra(EXTRA_PORT, 25565),
                intent.getIntExtra(EXTRA_MEMORY, 1024)
            )
            ACTION_STOP -> stopServer()
        }
        return START_NOT_STICKY
    }

    private fun startServer(name: String, port: Int, memMb: Int) {
        if (running) return
        val gameDir = File(filesDir, "servers/$name")
        gameDir.mkdirs()
        val eula = File(gameDir, "eula.txt")
        if (!eula.exists()) eula.writeText("eula=false\n")

        // Locate the server jar the user placed in servers/<name>/.
        val jar = gameDir.listFiles()?.firstOrNull { it.name.endsWith(".jar") }
            ?: run {
                stopSelf()
                return
            }

        val javaBin = File(System.getProperty("java.home", ""), "java").let {
            if (it.exists()) it else File("java")
        }

        val notif = buildNotification("Starting $name...", "?")
        startForeground(1, notif)
        wakeLock = (getSystemService(Context.POWER_SERVICE) as PowerManager)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "mclauncher:server").apply {
                acquire(6 * 60 * 60 * 1000L)
            }

        val cmd = listOf(
            javaBin.absolutePath, "-Xms${memMb / 2}m", "-Xmx${memMb}m",
            "java.net.preferIPv4Stack=true",
            "-jar", jar.absolutePath, "nogui"
        )
        process = ProcessBuilder(cmd)
            .directory(gameDir)
            .redirectErrorStream(true)
            .redirectOutput(File(gameDir, "server.log"))
            .start()
        running = true
        localIp = lanIp()
        updateNotification("Running on $localIp:$port", localIp)
    }

    private fun stopServer() {
        process?.destroy()
        process = null
        running = false
        wakeLock?.let { if (it.isHeld) it.release() }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    override fun onDestroy() {
        stopServer()
        super.onDestroy()
    }

    private fun lanIp(): String {
        return try {
            NetworkInterface.getNetworkInterfaces().toList()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.inetAddresses.toList() }
                .filterIsInstance<Inet4Address>()
                .firstOrNull { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                ?.hostAddress ?: "127.0.0.1"
        } catch (e: Exception) { "127.0.0.1" }
    }

    private fun channelId(): String {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NotificationManager::class.java)
            if (mgr.getNotificationChannel(CHANNEL) == null) {
                mgr.createNotificationChannel(
                    NotificationChannel(CHANNEL, "Minecraft server",
                        NotificationManager.IMPORTANCE_LOW)
                )
            }
        }
        return CHANNEL
    }

    private fun buildNotification(title: String, text: String): Notification =
        NotificationCompat.Builder(this, channelId())
            .setSmallIcon(android.R.drawable.ic_menu_sort_by_size)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .build()

    private fun updateNotification(title: String, text: String) {
        val mgr = getSystemService(NotificationManager::class.java)
        mgr.notify(1, buildNotification(title, text))
    }
}
