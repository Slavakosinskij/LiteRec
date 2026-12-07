package com.lite.screenrec

import android.app.*
import android.content.ContentValues
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.MediaRecorder
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.net.Uri
import android.os.*
import android.provider.MediaStore
import android.view.WindowManager
import android.widget.Toast
import java.text.SimpleDateFormat
import java.util.*

class RecorderService : Service() {

    companion object {
        const val ACTION_START = "start"
        const val ACTION_STOP = "stop"
        const val CHANNEL = "rec"
    }

    private var projection: MediaProjection? = null
    private var recorder: MediaRecorder? = null
    private var display: VirtualDisplay? = null
    private var uri: Uri? = null
    private var recording = false
    private val handler = Handler(Looper.getMainLooper())

    override fun onBind(i: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_START -> startRec(intent)
            ACTION_STOP -> stopRec()
        }
        return START_NOT_STICKY
    }

    private fun notif(text: String): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        nm.createNotificationChannel(NotificationChannel(CHANNEL, "Запис екрана", NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getService(
            this, 0, Intent(this, RecorderService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE
        )
        return Notification.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.ic_media_play)
            .setContentTitle("LiteRec")
            .setContentText(text)
            .setOngoing(true)
            .addAction(Notification.Action.Builder(null, "Зупинити", stop).build())
            .build()
    }

    private fun startRec(i: Intent) {
        startForeground(1, notif("Підготовка…"), ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)

        val code = i.getIntExtra("code", 0)
        @Suppress("DEPRECATION") val data = i.getParcelableExtra<Intent>("data")!!
        val resH = i.getIntExtra("resH", 1080)
        val fps = i.getIntExtra("fps", 60)
        val bitrateMbps = i.getIntExtra("bitrate", 0)
        val mic = i.getBooleanExtra("mic", false)
        val hevc = i.getBooleanExtra("hevc", false)
        val delay = i.getIntExtra("delay", 0)

        handler.postDelayed({
            try {
                begin(code, data, resH, fps, bitrateMbps, mic, hevc)
            } catch (e: Exception) {
                Toast.makeText(this, "Помилка: ${e.message}", Toast.LENGTH_LONG).show()
                cleanup(); stopSelf()
            }
        }, delay * 1000L)
    }

    private fun begin(code: Int, data: Intent, resH: Int, fps: Int, mbps: Int, mic: Boolean, hevc: Boolean) {
        val b = getSystemService(WindowManager::class.java).currentWindowMetrics.bounds
        var w = b.width(); var h = b.height()
        val short = minOf(w, h)
        if (resH > 0 && resH < short) {
            val k = resH.toFloat() / short
            w = (w * k).toInt(); h = (h * k).toInt()
        }
        w = w and 1.inv(); h = h and 1.inv()

        val dpi = resources.displayMetrics.densityDpi
        val bitrate = if (mbps > 0) mbps * 1_000_000
        else (w.toLong() * h * fps * (if (hevc) 0.07 else 0.1)).toLong().coerceIn(2_000_000L, 100_000_000L).toInt()

        val name = "LiteRec_" + SimpleDateFormat("yyyyMMdd_HHmmss", Locale.US).format(Date()) + ".mp4"
        val cv = ContentValues().apply {
            put(MediaStore.Video.Media.DISPLAY_NAME, name)
            put(MediaStore.Video.Media.MIME_TYPE, "video/mp4")
            put(MediaStore.Video.Media.RELATIVE_PATH, Environment.DIRECTORY_MOVIES + "/LiteRec")
            put(MediaStore.Video.Media.IS_PENDING, 1)
        }
        uri = contentResolver.insert(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, cv)
        val pfd = contentResolver.openFileDescriptor(uri!!, "w")!!

        recorder = MediaRecorder(this).apply {
            if (mic) setAudioSource(MediaRecorder.AudioSource.MIC)
            setVideoSource(MediaRecorder.VideoSource.SURFACE)
            setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            setOutputFile(pfd.fileDescriptor)
            setVideoEncoder(if (hevc) MediaRecorder.VideoEncoder.HEVC else MediaRecorder.VideoEncoder.H264)
            setVideoSize(w, h)
            setVideoFrameRate(fps)
            setVideoEncodingBitRate(bitrate)
            if (mic) {
                setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
                setAudioEncodingBitRate(128_000)
                setAudioSamplingRate(44_100)
            }
            prepare()
        }
        pfd.close()

        val mpm = getSystemService(Context.MEDIA_PROJECTION_SERVICE) as MediaProjectionManager
        projection = mpm.getMediaProjection(code, data).apply {
            registerCallback(object : MediaProjection.Callback() {
                override fun onStop() { handler.post { stopRec() } }
            }, handler)
        }
        display = projection!!.createVirtualDisplay(
            "LiteRec", w, h, dpi,
            DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
            recorder!!.surface, null, null
        )
        recorder!!.start()
        recording = true
        getSystemService(NotificationManager::class.java)
            .notify(1, notif("Йде запис: ${w}x$h @ ${fps}fps"))
    }

    private fun stopRec() {
        if (!recording) { cleanup(); stopSelf(); return }
        recording = false
        try { recorder?.stop() } catch (_: Exception) {}
        cleanup()
        uri?.let {
            contentResolver.update(it, ContentValues().apply { put(MediaStore.Video.Media.IS_PENDING, 0) }, null, null)
            Toast.makeText(this, "Збережено в Movies/LiteRec", Toast.LENGTH_LONG).show()
        }
        stopForeground(STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private fun cleanup() {
        display?.release(); display = null
        recorder?.release(); recorder = null
        projection?.stop(); projection = null
    }

    override fun onDestroy() { cleanup(); super.onDestroy() }
}
