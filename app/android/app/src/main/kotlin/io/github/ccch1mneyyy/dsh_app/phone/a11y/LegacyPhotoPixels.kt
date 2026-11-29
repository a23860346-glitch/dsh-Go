package io.github.ccch1mneyyy.dsh_app.phone.a11y

import java.nio.ByteBuffer

/** RGBA_8888 crop without copying padding or pixels outside the approved rectangle. */
internal object LegacyPhotoPixels {
    fun crop(pixels: ByteBuffer, width: Int, height: Int, rowStride: Int, pixelStride: Int,
             crop: Box): IntArray? {
        if (width <= 0 || height <= 0 || width.toLong() * height > 8_000_000L ||
            pixelStride != 4 || rowStride.toLong() < width.toLong() * pixelStride ||
            crop.isEmpty || crop.intersect(Box(0, 0, width, height)) != crop) return null
        // The last row need not include trailing row padding. Respect position and limit.
        val start = pixels.position().toLong()
        val end = start + (crop.bottom - 1L) * rowStride + (crop.right - 1L) * pixelStride + 4
        if (end > pixels.limit()) return null
        return IntArray(crop.width * crop.height) { i ->
            val at = (start + (crop.top + i / crop.width).toLong() * rowStride +
                (crop.left + i % crop.width).toLong() * pixelStride).toInt()
            (0xff shl 24) or ((pixels.get(at).toInt() and 255) shl 16) or
                ((pixels.get(at + 1).toInt() and 255) shl 8) or (pixels.get(at + 2).toInt() and 255)
        }
    }
}
