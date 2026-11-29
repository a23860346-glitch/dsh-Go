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
import android.service.quicksettings.Tile
import android.service.quicksettings.TileService
import android.view.Display
import io.github.ccch1mneyyy.dsh_app.R
import io.github.ccch1mneyyy.dsh_app.i18n.AppStrings
import java.io.ByteArrayOutputStream
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.math.roundToInt

/** Experimental API 29 only. Consent is local, short-lived, single-use.
 * No remote entry point for granting capture. No capture outside an explicit image request.
 */
class LegacyNotePhotoTile : TileService() {
    override fun onStartListening() {
        super.onStartListening()
        qsTile?.let {
            it.label = AppStrings.get(this, R.string.photo_diagnostic_tile)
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
                .setContentTitle(AppStrings.get(this, R.string.photo_diagnostic_title))
                .setContentText(AppStrings.get(this, R.string.photo_diagnostic_wait))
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
    private fun take(screen: Box, crop: Box, timeout: Long): ByteArray? {
        if (Looper.myLooper() == Looper.getMainLooper() || ended.get() || !unlocked() ||
            timeout <= 0 || !used.compareAndSet(false, true)) return null
        var thread: HandlerThread? = null
        var reader: ImageReader? = null
        var display: VirtualDisplay? = null
        try {
            val capture = projection ?: return null
            val size = Point()
            getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY)
                ?.getRealSize(size) ?: return null
            if (screen.left != 0 || screen.top != 0 || screen.width != size.x || screen.height != size.y ||
                size.x.toLong() * size.y > 8_000_000L || crop.isEmpty || crop.intersect(screen) != crop)
                return null
            val worker = HandlerThread("legacy-note-photo").apply { start() }
            thread = worker
            val handler = Handler(worker.looper)
            val source = ImageReader.newInstance(size.x, size.y, PixelFormat.RGBA_8888, 2)
            reader = source
            val latch = CountDownLatch(1)
            source.setOnImageAvailableListener({ latch.countDown() }, handler)
            display = capture.createVirtualDisplay("single-note-photo", size.x, size.y,
                resources.configuration.densityDpi, DisplayManager.VIRTUAL_DISPLAY_FLAG_AUTO_MIRROR,
                source.surface, null, handler)
            if (!latch.await(timeout, TimeUnit.MILLISECONDS) || ended.get() || !unlocked()) return null
            val frame = source.acquireLatestImage() ?: return null
            try {
                if (frame.width != size.x || frame.height != size.y) return null
                val plane = frame.planes.singleOrNull() ?: return null
                if (plane.pixelStride != 4) return null
                val colors = LegacyPhotoPixels.crop(plane.buffer, size.x, size.y,
                    plane.rowStride, plane.pixelStride, crop) ?: return null
                // Secure layers remain black; do not return empty/flat frames.
                var min = 255
                var max = 0
                for (i in colors.indices step maxOf(1, colors.size / 1024)) {
                    val v = colors[i]
                    val lum = (77 * Color.red(v) + 150 * Color.green(v) + 29 * Color.blue(v)) shr 8
                    min = minOf(min, lum)
                    max = maxOf(max, lum)
                }
                if (max < 12 || max - min < 6 || ended.get() || !unlocked()) return null
                val bitmap = Bitmap.createBitmap(colors, crop.width, crop.height, Bitmap.Config.ARGB_8888)
                try {
                    val scale = minOf(1f, 1300f / maxOf(bitmap.width, bitmap.height))
                    val scaled = if (scale < 1f) Bitmap.createScaledBitmap(bitmap,
                        (bitmap.width * scale).roundToInt().coerceAtLeast(1),
                        (bitmap.height * scale).roundToInt().coerceAtLeast(1), true) else bitmap
                    try {
                        val out = ByteArrayOutputStream()
                        if (!scaled.compress(Bitmap.CompressFormat.JPEG, 82, out) || ended.get() || !unlocked()) return null
                        return out.toByteArray()
                    } finally { if (scaled !== bitmap) scaled.recycle() }
                } finally { bitmap.recycle() }
            } finally { frame.close() }
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
            return null
        } catch (_: Exception) { return null }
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
        @Deprecated("API 29 cannot attest display pixel sources; use an explicit local image share", level = DeprecationLevel.ERROR)
        internal fun takeOne(screen: Box, crop: Box, timeout: Long): ByteArray? =
            instance?.take(screen, crop, timeout)
    }
}
