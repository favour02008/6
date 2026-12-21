package com.favourcast.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.ImageFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
import android.util.DisplayMetrics
import android.view.WindowManager
import java.io.BufferedOutputStream
import java.net.ServerSocket
import java.net.Socket
import java.util.concurrent.atomic.AtomicReference

class MirrorService : Service() {
    companion object {
        const val ACTION_START = "com.favourcast.START"
        const val ACTION_STOP = "com.favourcast.STOP"
        const val EXTRA_RESULT_CODE = "resultCode"
        const val EXTRA_RESULT_DATA = "resultData"
        private const val CHANNEL_ID = "favour_cast_mirroring"
    }

    private var projection: MediaProjection? = null
    private var reader: ImageReader? = null
    private var display: VirtualDisplay? = null
    private var server: MjpegServer? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture()
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_START) {
            startForeground(7, makeNotification())
            val code = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
            val data = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_RESULT_DATA)
            if (data != null) startCapture(code, data)
        }
        return START_NOT_STICKY
    }

    private fun makeNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Screen mirroring", NotificationManager.IMPORTANCE_LOW))
        return if (Build.VERSION.SDK_INT >= 26) Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Favour Cast is mirroring").setContentText("Your screen is being shared on your local Wi-Fi.")
            .setSmallIcon(android.R.drawable.ic_menu_view).setOngoing(true).build()
        else Notification.Builder(this).setContentTitle("Favour Cast is mirroring").setSmallIcon(android.R.drawable.ic_menu_view).build()
    }

    private fun startCapture(resultCode: Int, data: Intent) {
        try {
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, data)
            val width = 960
            val height = 540
            reader = ImageReader.newInstance(width, height, ImageFormat.JPEG, 2)
            reader?.setOnImageAvailableListener({ source ->
                val image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    val buffer = image.planes[0].buffer
                    val bytes = ByteArray(buffer.remaining())
                    buffer.get(bytes)
                    server?.latestFrame?.set(bytes)
                } finally { image.close() }
            }, null)
            display = projection?.createVirtualDisplay(
                "FavourCast", width, height, resources.displayMetrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader?.surface, null, null
            )
            server = MjpegServer().also { it.start() }
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopCapture(); stopSelf() }
            }, null)
        } catch (_: Exception) {
            stopCapture()
            stopSelf()
        }
    }

    private fun stopCapture() {
        try { display?.release() } catch (_: Exception) {}
        display = null
        try { reader?.close() } catch (_: Exception) {}
        reader = null
        try { projection?.stop() } catch (_: Exception) {}
        projection = null
        server?.stopServer()
        server = null
        stopForeground(STOP_FOREGROUND_REMOVE)
    }

    override fun onDestroy() { stopCapture(); super.onDestroy() }
    override fun onBind(intent: Intent?): IBinder? = null

    private inner class MjpegServer {
        val latestFrame = AtomicReference<ByteArray?>(null)
        @Volatile private var running = false
        private var socket: ServerSocket? = null

        fun start() {
            running = true
            Thread {
                try {
                    socket = ServerSocket(8080)
                    while (running) {
                        val client = socket?.accept() ?: break
                        Thread { handle(client) }.start()
                    }
                } catch (_: Exception) { }
            }.start()
        }

        private fun handle(client: Socket) {
            try {
                client.soTimeout = 0
                val input = client.getInputStream()
                val request = ByteArray(2048)
                val count = input.read(request)
                val line = if (count > 0) String(request, 0, count).lineSequence().firstOrNull().orEmpty() else ""
                val out = BufferedOutputStream(client.getOutputStream())
                if (line.contains("/tv")) {
                    val html = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>Favour Cast</title><style>body{margin:0;background:#080b16;color:white;font:20px Arial;text-align:center}header{padding:22px;color:#bcb4ff;font-weight:bold}img{width:100vw;height:78vh;object-fit:contain;background:#000}.hint{color:#aab1ca;font-size:14px;padding:12px}</style></head><body><header>FAVOUR CAST · LIVE SCREEN</header><img src="/stream.mjpg"><div class="hint">Live screen from your phone · Keep both devices on the same Wi-Fi</div></body></html>"""
                    val bytes = html.toByteArray()
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: text/html; charset=utf-8\r\nContent-Length: ${bytes.size}\r\nConnection: close\r\n\r\n".toByteArray())
                    out.write(bytes); out.flush()
                } else {
                    out.write("HTTP/1.1 200 OK\r\nCache-Control: no-cache\r\nConnection: close\r\nContent-Type: multipart/x-mixed-replace; boundary=frame\r\n\r\n".toByteArray())
                    out.flush()
                    while (running && !client.isClosed) {
                        val frame = latestFrame.get()
                        if (frame != null) {
                            out.write("--frame\r\nContent-Type: image/jpeg\r\nContent-Length: ${frame.size}\r\n\r\n".toByteArray())
                            out.write(frame); out.write("\r\n".toByteArray()); out.flush()
                        }
                        Thread.sleep(100)
                    }
                }
            } catch (_: Exception) { } finally { try { client.close() } catch (_: Exception) {} }
        }

        fun stopServer() {
            running = false
            try { socket?.close() } catch (_: Exception) {}
        }
    }
}
