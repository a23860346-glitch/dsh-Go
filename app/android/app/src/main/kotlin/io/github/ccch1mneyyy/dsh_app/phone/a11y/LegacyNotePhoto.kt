package io.github.ccch1mneyyy.dsh_app.phone.a11y

import android.app.Activity
import android.app.KeyguardManager
import android.app.Notification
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
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Point
import android.hardware.display.DisplayManager
import android.hardware.display.VirtualDisplay
import android.media.ImageReader
import android.media.projection.MediaProjection
import android.media.projection.MediaProjectionManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.HandlerThread
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import android.os.SystemClock
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.Display
import java.io.ByteArrayOutputStream
import java.util.concurrent.Semaphore
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

internal data class LegacyPhotoResult(val bytes: ByteArray?, val code: String)

/** Experimental API 29 only. Consent is local, short-lived, single-use.
 * No remote entry point for granting capture. No capture outside an explicit image request.
 */
class LegacyNotePhotoTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let {
            it.label = "小红书单次截图"
            it.state = when {
                Build.VERSION.SDK_INT != 29 -> Tile.STATE_UNAVAILABLE
                LegacyNotePhotoService.ready -> Tile.STATE_ACTIVE
                else -> Tile.STATE_INACTIVE
            }
            it.updateTile()
        }
    }

    @Suppress("DEPRECATION")
    override fun onClick() {
        super.onClick()
        if (Build.VERSION.SDK_INT != 29 || isLocked) return
        if (LegacyNotePhotoService.ready) {
            stopService(Intent(this, LegacyNotePhotoService::class.java))
            return
        }
        startActivityAndCollapse(Intent(this, LegacyNotePhotoConsent::class.java)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}

class LegacyNotePhotoConsent : Activity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (Build.VERSION.SDK_INT != 29 ||
            getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            finish()
            return
        }
        if (savedInstanceState == null) {
            try {
                startActivityForResult(
                    getSystemService(MediaProjectionManager::class.java).createScreenCaptureIntent(), 91)
            } catch (_: Exception) { finish() }
        }
    }

    @Suppress("DEPRECATION")
    override fun onActivityResult(requestCode: Int, resultCode: Int, data: Intent?) {
        super.onActivityResult(requestCode, resultCode, data)
        if (requestCode == 91 && resultCode == RESULT_OK && data != null &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            try {
                startForegroundService(Intent(this, LegacyNotePhotoService::class.java)
                    .putExtra("consent", data))
            } catch (_: Exception) { }
        }
        finish()
    }
}

/** Captures only a bounded photo crop; no recording or persisted frame.
 * The caller must separately establish and re-check the accessible note context.
 */
class LegacyNotePhotoService : Service() {
    private val main = Handler(Looper.getMainLooper())
    private val ended = AtomicBoolean(false)
    private val used = AtomicBoolean(false)
    @Volatile private var projection: MediaProjection? = null
    private var registered = false
    private var started = false
    private val callback = object : MediaProjection.Callback() {
        override fun onStop() { end() }
    }
    private val screenOff = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) { end() }
    }

    override fun onBind(intent: Intent?): IBinder? = null

    @Suppress("DEPRECATION")
    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == "stop" || started || Build.VERSION.SDK_INT != 29) {
            end()
            return START_NOT_STICKY
        }
        started = true
        val consent = intent?.getParcelableExtra<Intent>("consent")
        if (consent == null || !unlocked()) { end(); return START_NOT_STICKY }
        try {
            val nm = getSystemService(NotificationManager::class.java)
            nm.createNotificationChannel(NotificationChannel("legacy-note-photo", "单次截图", NotificationManager.IMPORTANCE_LOW))
            val stop = PendingIntent.getService(this, 91,
                Intent(this, LegacyNotePhotoService::class.java).setAction("stop"),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
            val notification = Notification.Builder(this, "legacy-note-photo")
                .setSmallIcon(android.R.drawable.ic_menu_camera)
                .setContentTitle("已授权小红书单次截图")
                .setContentText("90 秒内等待一次图片读取；点击停止可撤销")
                .setOngoing(true)
                .addAction(Notification.Action.Builder(null, "停止", stop).build())
                .build()
            startForeground(7191, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PROJECTION)
            val capture = getSystemService(MediaProjectionManager::class.java)
                .getMediaProjection(Activity.RESULT_OK, consent) ?: run { end(); return START_NOT_STICKY }
            projection = capture
            capture.registerCallback(callback, main)
            registerReceiver(screenOff, IntentFilter(Intent.ACTION_SCREEN_OFF))
            registered = true
            instance = this
            main.postDelayed({ end() }, 90_000)
        } catch (_: Exception) { end() }
        return START_NOT_STICKY
    }

    private fun unlocked(): Boolean =
        getSystemService(PowerManager::class.java).isInteractive &&
            !getSystemService(KeyguardManager::class.java).isKeyguardLocked

    @Suppress("DEPRECATION")
    private fun take(screen: Box, crop: Box, timeout: Long, cancelled: () -> Boolean): LegacyPhotoResult {
        fun fail(code: String) = LegacyPhotoResult(null, code)
        if (Looper.myLooper() == Looper.getMainLooper()) return fail("E05_WRONG_THREAD")
        if (ended.get() || !unlocked() || cancelled()) return fail("E01_REVOKED_OR_CANCELLED")
        if (timeout <= 0) return fail("E05_BUDGET")
        if (!used.compareAndSet(false, true)) return fail("E01_USED")
        val deadline = SystemClock.uptimeMillis() + timeout
        var thread: HandlerThread? = null
        var reader: ImageReader? = null
        var display: VirtualDisplay? = null
        try {
            val capture = projection ?: return fail("E01_NO_PROJECTION")
            val size = Point()
            getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
                ?.getRealSize(size) ?: return fail("E03_DISPLAY")
            if (screen.left != 0 || screen.top != 0 || screen.width != size.x || screen.height != size.y ||
                size.x.toLong() * size.y > 8_000_000L || crop.isEmpty || crop.intersect(screen) != crop)
                return fail("E03_GEOMETRY")
            val worker = HandlerThread("legacy-note-photo").apply { start() }
            thread = worker
            val handler = Handler(worker.looper)
            val source = ImageReader.newInstance(size.x, size.y, PixelFormat.RGBA_8888, 2)
            reader = source
            val available = Semaphore(0)
            source.setOnImageAvailableListener({
                if (available.availablePermits() == 0) available.release()
            }, handler)
            display = capture.createVirtualDisplay("single-note-photo", size.x, size.y,
                resources.configuration.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                source.surface, null, handler)
            var flat = false
            while (SystemClock.uptimeMillis() < deadline) {
                if (ended.get() || !unlocked() || cancelled()) return fail("E07_CONTEXT_CHANGED")
                val left = deadline - SystemClock.uptimeMillis()
                if (left <= 0) break
                if (!available.tryAcquire(minOf(left, 120), TimeUnit.MILLISECONDS)) continue
                if (ended.get() || !unlocked() || cancelled()) return fail("E07_CONTEXT_CHANGED")
                val frame = source.acquireLatestImage() ?: continue
                try {
                    if (frame.width != size.x || frame.height != size.y) return fail("E03_FRAME_SIZE")
                    val plane = frame.planes.singleOrNull() ?: return fail("E05_PLANES")
                    if (plane.pixelStride != 4) return fail("E05_PIXEL_FORMAT")
                    val pixels = plane.buffer
                    val colors = IntArray(crop.width * crop.height)
                    for (y in 0 until crop.height) {
                        if (y % 64 == 0 && (ended.get() || !unlocked() || cancelled() ||
                                SystemClock.uptimeMillis() >= deadline)) return fail("E07_CAPTURE_INTERRUPTED")
                        for (x in 0 until crop.width) {
                            val at = (crop.top + y) * plane.rowStride + (crop.left + x) * plane.pixelStride
                            colors[y * crop.width + x] = Color.rgb(pixels.get(at).toInt() and 255,
                                pixels.get(at + 1).toInt() and 255, pixels.get(at + 2).toInt() and 255)
                        }
                    }
                    // Do not return empty, flat, or black secure layers. Await another
                    // frame only within this same single attempt and unchanged context.
                    var min = 255
                    var max = 0
                    for (i in colors.indices step maxOf(1, colors.size / 1024)) {
                        val v = colors[i]
                        val lum = (77 * Color.red(v) + 150 * Color.green(v) + 29 * Color.blue(v)) shr 8
                        min = minOf(min, lum)
                        max = maxOf(max, lum)
                    }
                    if (max < 12 || max - min < 6) { flat = true; continue }
                    if (ended.get() || !unlocked() || cancelled()) return fail("E07_CONTEXT_CHANGED")
                    val bitmap = Bitmap.createBitmap(colors, crop.width, crop.height, Bitmap.Config.ARGB_8888)
                    try {
                        val scale = minOf(1f, 1300f / maxOf(bitmap.width, bitmap.height))
                        val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bitmap,
                            (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                            (bitmap.height * scale).roundToInt().coerceAtLeast(1), true) else bitmap
                        try {
                            val out = ByteArrayOutputStream()
                            if (!scaled.compress(Bitmap.CompressFormat.JPEG, 82, out)) return fail("E05_ENCODE")
                            if (ended.get() || !unlocked() || cancelled() || SystemClock.uptimeMillis() >= deadline)
                                return fail("E07_CAPTURE_INTERRUPTED")
                            return LegacyPhotoResult(out.toByteArray(), "OK")
                        } finally { if (scaled !== bitmap) scaled.recycle() }
                    } finally { bitmap.recycle() }
                } finally { frame.close() }
            }
            return fail(if (flat) "E06_FLAT_FRAME" else "E05_FRAME_TIMEOUT")
        } catch (_: SecurityException) { return fail("E05_PROJECTION_DENIED") }
        catch (_: Exception) { return fail("E05_CAPTURE_EXCEPTION") }
        finally {
            runCatching { display?.release() }
            runCatching { reader?.close() }
            thread?.quitSafely()
            end()
        }
    }

    private fun end() {
        if (!ended.compareAndSet(false, true)) return
        if (instance === this) instance = null
        main.removeCallbacksAndMessages(null)
        val capture = projection
        projection = null
        runCatching { capture?.unregisterCallback(callback) }
        runCatching { capture?.stop() }
        stopSelf()
    }

    override fun onDestroy() {
        end()
        if (registered) unregisterReceiver(screenOff)
        stopForeground(STOP_FOREGROUND_REMOVE)
        super.onDestroy()
    }

    companion object {
        @Volatile private var instance: LegacyNotePhotoService? = null
        internal val ready: Boolean get() = instance?.let { !it.ended.get() && !it.used.get() } == true
        internal fun takeOne(screen: Box, crop: Box, timeout: Long, cancelled: () -> Boolean): LegacyPhotoResult =
            instance?.take(screen, crop, timeout, cancelled) ?: LegacyPhotoResult(null, "E01_NOT_READY")
    }
}
