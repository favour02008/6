package com.favourcast.app

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.AudioRecord
import android.media.AudioFormat
import android.media.AudioPlaybackCaptureConfiguration
import android.media.AudioAttributes
import android.content.pm.PackageManager
import android.Manifest
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.IBinder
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
    private var audioRecord: AudioRecord? = null
    @Volatile private var audioRunning = false

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopCapture()
            stopSelf()
            return START_NOT_STICKY
        }
        if (intent?.action == ACTION_START) {
            val notification = makeNotification()
            if (Build.VERSION.SDK_INT >= 29) {
                startForeground(7, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            } else {
                startForeground(7, notification)
            }
            val code = intent.getIntExtra(EXTRA_RESULT_CODE, 0)
            val data = if (Build.VERSION.SDK_INT >= 33) intent.getParcelableExtra(EXTRA_RESULT_DATA, Intent::class.java)
                else @Suppress("DEPRECATION") intent.getParcelableExtra(EXTRA_RESULT_DATA)
            if (data != null) startCapture(code, data) else { stopSelf(); }
        }
        return START_NOT_STICKY
    }

    private fun makeNotification(): Notification {
        val manager = getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "Screen mirroring", NotificationManager.IMPORTANCE_LOW))
        return Notification.Builder(this, CHANNEL_ID)
            .setContentTitle("Favour Cast is mirroring")
            .setContentText("Your screen is being shared on your local Wi-Fi.")
            .setSmallIcon(android.R.drawable.ic_menu_view)
            .setOngoing(true).build()
    }

    private fun startCapture(resultCode: Int, data: Intent) {
        try {
            val manager = getSystemService(MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
            projection = manager.getMediaProjection(resultCode, data)
            val width = 960
            val height = 540
            reader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
            reader?.setOnImageAvailableListener({ source ->
                val image = source.acquireLatestImage() ?: return@setOnImageAvailableListener
                try {
                    val plane = image.planes[0]
                    val buffer = plane.buffer
                    val pixelStride = plane.pixelStride
                    val rowStride = plane.rowStride
                    val rowPadding = rowStride - pixelStride * width
                    val paddedWidth = width + rowPadding / pixelStride
                    val bitmap = Bitmap.createBitmap(paddedWidth, height, Bitmap.Config.ARGB_8888)
                    bitmap.copyPixelsFromBuffer(buffer)
                    val cropped = if (paddedWidth != width) Bitmap.createBitmap(bitmap, 0, 0, width, height) else bitmap
                    val stream = java.io.ByteArrayOutputStream()
                    cropped.compress(Bitmap.CompressFormat.JPEG, 65, stream)
                    server?.latestFrame?.set(stream.toByteArray())
                    if (cropped !== bitmap) cropped.recycle()
                    bitmap.recycle()
                    stream.close()
                } catch (_: Exception) {
                } finally { image.close() }
            }, null)
            projection?.registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { stopCapture(); stopSelf() }
            }, null)
            display = projection?.createVirtualDisplay(
                "FavourCast", width, height, resources.displayMetrics.densityDpi,
                DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR, reader?.surface, null, null
            )
            server = MjpegServer().also { it.start() }
            startAudioCapture()
        } catch (_: Exception) {
            stopCapture()
            stopSelf()
        }
    }

    private fun startAudioCapture() {
        if (Build.VERSION.SDK_INT < 29 || checkSelfPermission(Manifest.permission.RECORD_AUDIO) != PackageManager.PERMISSION_GRANTED) return
        try {
            val config = AudioPlaybackCaptureConfiguration.Builder(projection!!)
                .addMatchingUsage(AudioAttributes.USAGE_MEDIA)
                .addMatchingUsage(AudioAttributes.USAGE_GAME).build()
            val format = AudioFormat.Builder().setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                .setSampleRate(16000).setChannelMask(AudioFormat.CHANNEL_IN_MONO).build()
            val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
            val record = AudioRecord.Builder().setAudioFormat(format).setBufferSizeInBytes(maxOf(min, 4096))
                .setAudioPlaybackCaptureConfig(config).build()
            audioRecord = record
            record.startRecording()
            audioRunning = true
            Thread {
                val buffer = ByteArray(2048)
                while (audioRunning) {
                    val count = try { record.read(buffer, 0, buffer.size) } catch (_: Exception) { -1 }
                    if (count > 0) server?.latestAudio?.set(buffer.copyOf(count)) else Thread.sleep(10)
                }
            }.start()
        } catch (_: Exception) { try { audioRecord?.release() } catch (_: Exception) {}; audioRecord = null }
    }

    private fun stopCapture() {
        audioRunning = false
        try { audioRecord?.stop() } catch (_: Exception) {}
        try { audioRecord?.release() } catch (_: Exception) {}
        audioRecord = null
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
        val latestAudio = AtomicReference<ByteArray?>(null)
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
                val input = client.getInputStream()
                val request = ByteArray(2048)
                val count = input.read(request)
                val line = if (count > 0) String(request, 0, count).lineSequence().firstOrNull().orEmpty() else ""
                val out = BufferedOutputStream(client.getOutputStream())
                if (line.contains("/audio.pcm")) {
                    out.write("HTTP/1.1 200 OK\r\nContent-Type: application/octet-stream\r\nCache-Control: no-store\r\nConnection: close\r\n\r\n".toByteArray()); out.flush()
                    while (running && !client.isClosed) {
                        val audio = latestAudio.get()
                        if (audio != null) { out.write(audio); out.flush() }
                        Thread.sleep(20)
                    }
                } else if (line.contains("/tv")) {
                    val html = """<!doctype html><html><head><meta name="viewport" content="width=device-width,initial-scale=1"><title>Favour Cast</title><style>body{margin:0;background:#080b16;color:white;font:20px Arial;text-align:center}header{padding:22px;color:#bcb4ff;font-weight:bold}img{width:100vw;height:78vh;object-fit:contain;background:#000}.hint{color:#aab1ca;font-size:14px;padding:12px}</style></head><body><header>FAVOUR CAST · LIVE SCREEN</header><img src="/stream.mjpg"><div class="hint">Live screen and supported device audio · Keep both devices on the same Wi-Fi</div><script>
const ctx=new (window.AudioContext||window.webkitAudioContext)({sampleRate:16000});
(async()=>{try{await ctx.resume();const r=await fetch('/audio.pcm');const rd=r.body.getReader();let t=ctx.currentTime+0.15;while(true){const x=await rd.read();if(x.done)break;const n=x.value.length&~1;if(!n)continue;const a=new Int16Array(x.value.buffer,x.value.byteOffset,n/2);const b=ctx.createBuffer(1,a.length,16000);const d=b.getChannelData(0);for(let i=0;i<a.length;i++)d[i]=a[i]/32768;const s=ctx.createBufferSource();s.buffer=b;s.connect(ctx.destination);if(t<ctx.currentTime)t=ctx.currentTime+0.03;s.start(t);t+=b.duration;}}catch(e){document.querySelector('.hint').textContent='Video is live; audio may be blocked by Android or the source app.';}})();
</script></body></html>"""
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
