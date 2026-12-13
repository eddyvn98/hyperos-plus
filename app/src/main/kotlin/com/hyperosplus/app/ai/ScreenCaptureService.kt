package com.hyperosplus.app.ai

import android.app.Activity
import android.app.KeyguardManager
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.graphics.Bitmap
import android.graphics.PixelFormat
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.view.WindowManager
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import java.io.ByteArrayOutputStream

internal object ScreenCaptureState {
  data class Result(val jpeg: ByteArray?, val message: String)
  val result = MutableStateFlow<Result?>(null)
  val running = MutableStateFlow(false)
}

/** Explicit system-consented one-shot capture. No upload, persistent files, or auto-resume. */
class ScreenCaptureService : Service() {
  private val handler = Handler(Looper.getMainLooper())
  private var projection: MediaProjection? = null
  private var reader: ImageReader? = null
  private var display: VirtualDisplay? = null
  private var registered = false
  private var armedAt = 0L
  private var finished = false
  private val callback = object : MediaProjection.Callback() {
    override fun onStop() { finish(null, "Android đã dừng chia sẻ màn hình.") }
  }
  private val receiver = object : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
      if (intent.action == Intent.ACTION_SCREEN_OFF) finish(null, "Đã hủy vì màn hình tắt.")
    }
  }
  override fun onBind(intent: Intent?): IBinder? = null

  override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
    if (intent?.action == STOP) {
      finish(null, "Đã hủy chụp màn hình.")
      return START_NOT_STICKY
    }
    if (projection != null || finished) return START_NOT_STICKY
    try {
      val data = intent?.getParcelableExtra("consent", Intent::class.java)
      if (intent?.action != START || data == null ||
        intent.getIntExtra("result", Activity.RESULT_CANCELED) != Activity.RESULT_OK || !Reminders.allowed(this)
      ) {
        stopSelf()
        return START_NOT_STICKY
      }
      val nm = getSystemService(NotificationManager::class.java)
      nm.createNotificationChannel(NotificationChannel(CHANNEL, "One-shot screen capture", NotificationManager.IMPORTANCE_LOW))
      val stop = PendingIntent.getService(this, 92, Intent(this, ScreenCaptureService::class.java).setAction(STOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
      startForeground(92, NotificationCompat.Builder(this, CHANNEL)
        .setSmallIcon(com.hyperosplus.app.R.drawable.ic_quick_tools)
        .setContentTitle("HyperOS AI · Chụp một ảnh sau 5 giây")
        .setContentText("Chuyển tới màn hình cần chụp. Bấm Hủy để dừng.")
        .setOngoing(true).setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
        .addAction(0, "Hủy", stop).build(),
        ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
      val current = getSystemService(MediaProjectionManager::class.java)
        .getMediaProjection(Activity.RESULT_OK, data) ?: error("No projection")
      projection = current
      current.registerCallback(callback, handler)
      ContextCompat.registerReceiver(this, receiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
      registered = true
      val metrics = getSystemService(WindowManager::class.java).maximumWindowMetrics.bounds
      val scale = minOf(1.0, 1800.0 / maxOf(metrics.width(), metrics.height()))
      val width = maxOf(1, (metrics.width() * scale).toInt())
      val height = maxOf(1, (metrics.height() * scale).toInt())
      val imageReader = ImageReader.newInstance(width, height, PixelFormat.RGBA_8888, 2)
      reader = imageReader
      armedAt = SystemClock.elapsedRealtime() + 5000L
      ScreenCaptureState.running.value = true
      imageReader.setOnImageAvailableListener({ source ->
        try {
          source.acquireLatestImage()?.use { frame ->
            if (finished || SystemClock.elapsedRealtime() < armedAt) return@use
            if (!getSystemService(PowerManager::class.java).isInteractive ||
              getSystemService(KeyguardManager::class.java).isKeyguardLocked
            ) { finish(null, "Đã hủy vì thiết bị khóa."); return@use }
            val plane = frame.planes[0]
            val pixelStride = plane.pixelStride
            val rowStride = plane.rowStride
            require(pixelStride == 4 && rowStride >= width * 4)
            val padded = rowStride / pixelStride
            require(padded in width..(width + 256))
            // The final row may omit padding. Copy visible pixels into a tightly packed buffer.
            val packed = java.nio.ByteBuffer.allocate(width * height * 4)
            val buffer = plane.buffer
            for (row in 0 until height) {
              val start = row * rowStride
              require(start + width * 4 <= buffer.limit())
              val slice = buffer.duplicate()
              slice.position(start); slice.limit(start + width * 4)
              packed.put(slice)
            }
            packed.flip()
            val bitmap = Bitmap.createBitmap(width, height, Bitmap.Config.ARGB_8888)
            try {
              bitmap.copyPixelsFromBuffer(packed)
              val output = ByteArrayOutputStream()
              check(bitmap.compress(Bitmap.CompressFormat.JPEG, 88, output))
              val jpeg = output.toByteArray()
              require(jpeg.size <= AiPolicy.MAX_IMAGE_BYTES)
              finish(jpeg, "Đã chụp một ảnh. Kiểm tra ảnh trước khi gửi AI.")
            } finally { bitmap.recycle() }
          }
        } catch (_: Exception) { finish(null, "Không thể chụp màn hình.") }
      }, handler)
      display = current.createVirtualDisplay("HyperOS AI capture", width, height,
        resources.displayMetrics.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
        imageReader.surface, null, handler)
      handler.postDelayed({ finish(null, "Chụp màn hình hết thời gian.") }, 10_000L)
    } catch (_: RuntimeException) {
      finish(null, "Không khởi động được chụp màn hình trên ROM này.")
    }
    return START_NOT_STICKY
  }

  private fun finish(jpeg: ByteArray?, message: String) {
    if (finished) return
    finished = true
    cleanup()
    ScreenCaptureState.result.value = ScreenCaptureState.Result(jpeg, message)
    stopForeground(STOP_FOREGROUND_REMOVE)
    stopSelf()
  }

  private fun cleanup() {
    handler.removeCallbacksAndMessages(null)
    if (registered) { runCatching { unregisterReceiver(receiver) }; registered = false }
    runCatching { reader?.setOnImageAvailableListener(null, null) }
    runCatching { display?.release() }; display = null
    runCatching { reader?.close() }; reader = null
    val current = projection
    projection = null
    runCatching { current?.unregisterCallback(callback) }
    runCatching { current?.stop() }
    ScreenCaptureState.running.value = false
  }
  override fun onDestroy() {
    if (!finished) {
      finished = true
      cleanup()
      ScreenCaptureState.result.value = ScreenCaptureState.Result(null, "Đã dừng chụp màn hình.")
    }
    super.onDestroy()
  }
  companion object {
    private const val CHANNEL = "ai_capture"
    private const val START = "com.hyperosplus.ai.CAPTURE"
    private const val STOP = "com.hyperosplus.ai.CAPTURE_STOP"
    internal fun start(context: Context, consent: Intent) {
      ScreenCaptureState.result.value = null
      ContextCompat.startForegroundService(context,
        Intent(context, ScreenCaptureService::class.java).setAction(START)
          .putExtra("result", Activity.RESULT_OK).putExtra("consent", consent))
    }
  }
}
