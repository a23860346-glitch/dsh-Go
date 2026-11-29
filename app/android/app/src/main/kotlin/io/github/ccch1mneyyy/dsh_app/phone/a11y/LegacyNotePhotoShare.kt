package io.github.ccch1mneyyy.dsh_app.phone.a11y

import android.app.Activity
import android.app.KeyguardManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.MotionEvent
import android.view.WindowManager
import android.widget.Button
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import io.github.ccch1mneyyy.dsh_app.R
import io.github.ccch1mneyyy.dsh_app.i18n.AppStrings
import java.io.ByteArrayOutputStream
import java.util.concurrent.atomic.AtomicBoolean

/** Local-only approval of a concrete image. A remote call cannot launch this activity
 * or select/approve a file. The system grants access only to the shared content URI. */
class LegacyNotePhotoShare : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private val live = AtomicBoolean(true)
    private var preview: Bitmap? = null
    private var imageView: ImageView? = null
    private fun s(id: Int): String = AppStrings.get(this, id)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        LegacySharedPhoto.clear()
        if (Build.VERSION.SDK_INT != 29 || getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
            finish(); return
        }
        @Suppress("DEPRECATION")
        val uri = if (intent.action == Intent.ACTION_SEND && intent.type?.startsWith("image/") == true)
            intent.getParcelableExtra<Uri>(Intent.EXTRA_STREAM) else null
        if (uri?.scheme != "content") { finish(); return }
        val layout = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(24, 24, 24, 24)
        }
        val notice = TextView(this).apply { text = s(R.string.photo_share_loading) }
        layout.addView(notice)
        val image = ImageView(this).apply { scaleType = ImageView.ScaleType.FIT_CENTER }
        imageView = image
        layout.addView(image, LinearLayout.LayoutParams(-1, 0, 1f))
        val approve = object : Button(this) {
            override fun onFilterTouchEventForSecurity(event: MotionEvent): Boolean =
                event.flags and (MotionEvent.FLAG_WINDOW_IS_OBSCURED or MotionEvent.FLAG_WINDOW_IS_PARTIALLY_OBSCURED) == 0 &&
                    super.onFilterTouchEventForSecurity(event)
        }.apply {
            text = s(R.string.photo_share_approve)
            isEnabled = false
            filterTouchesWhenObscured = true
        }
        layout.addView(approve)
        layout.addView(Button(this).apply {
            text = s(R.string.photo_share_cancel)
            setOnClickListener { LegacySharedPhoto.clear(); finish() }
        })
        setContentView(layout)
        Thread({
            val decoded = runCatching { decode(uri) }.getOrNull()
            main.post {
                if (!live.get() || isFinishing || isDestroyed) { decoded?.first?.recycle(); return@post }
                if (decoded == null) {
                    notice.text = s(R.string.photo_share_error)
                    return@post
                }
                preview = decoded.first
                image.setImageBitmap(decoded.first)
                notice.text = s(R.string.photo_share_review)
                approve.isEnabled = true
                approve.setOnClickListener {
                    if (!hasWindowFocus() || getSystemService(KeyguardManager::class.java).isKeyguardLocked) return@setOnClickListener
                    val app = applicationContext
                    val revoke = object : BroadcastReceiver() {
                        override fun onReceive(context: Context, intent: Intent) { LegacySharedPhoto.clear() }
                    }
                    // Application registration survives this preview activity. It expires
                    // even if accessibility was disabled, and never stores an Activity.
                    try { app.registerReceiver(revoke, IntentFilter(Intent.ACTION_SCREEN_OFF)) }
                    catch (_: Exception) { return@setOnClickListener }
                    LegacySharedPhoto.offer(decoded.second, SystemClock.uptimeMillis())
                    Handler(Looper.getMainLooper()).postDelayed({
                        LegacySharedPhoto.expire(SystemClock.uptimeMillis())
                        runCatching { app.unregisterReceiver(revoke) }
                    }, 90_000)
                    Toast.makeText(this, s(R.string.photo_share_confirmed), Toast.LENGTH_LONG).show()
                    finish()
                }
            }
        }, "legacy-photo-share").start()
    }

    private fun decode(uri: Uri): Pair<Bitmap, ByteArray>? {
        val raw = contentResolver.openInputStream(uri)?.use { input ->
            val out = ByteArrayOutputStream()
            val buffer = ByteArray(16_384)
            while (true) {
                if (!live.get()) return null
                val count = input.read(buffer)
                if (count < 0) break
                if (out.size().toLong() + count > 12_000_000L) return null
                out.write(buffer, 0, count)
            }
            out.toByteArray()
        } ?: return null
        val options = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(raw, 0, raw.size, options)
        if (options.outWidth <= 0 || options.outHeight <= 0 ||
            options.outWidth.toLong() * options.outHeight > 32_000_000L ||
            options.outMimeType !in setOf("image/jpeg", "image/png", "image/webp")) return null
        options.inJustDecodeBounds = false
        options.inSampleSize = 1
        while (maxOf(options.outWidth, options.outHeight) / options.inSampleSize > 1600) options.inSampleSize *= 2
        val bitmap = BitmapFactory.decodeByteArray(raw, 0, raw.size, options) ?: return null
        try {
            val out = ByteArrayOutputStream()
            if (!bitmap.compress(Bitmap.CompressFormat.JPEG, 85, out) || out.size() > 4_000_000) return null
            // Preview the exact re-encoded bytes, not a possibly different animated/alpha source.
            val jpeg = out.toByteArray()
            val shown = BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size) ?: return null
            return shown to jpeg
        } finally { bitmap.recycle() }
    }

    override fun onDestroy() {
        live.set(false)
        imageView?.setImageDrawable(null)
        imageView = null
        preview?.recycle()
        preview = null
        super.onDestroy()
    }
}
