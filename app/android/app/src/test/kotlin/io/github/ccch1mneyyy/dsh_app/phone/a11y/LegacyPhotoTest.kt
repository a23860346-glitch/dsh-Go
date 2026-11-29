package io.github.ccch1mneyyy.dsh_app.phone.a11y

import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class LegacyPhotoTest {
    private fun rgba(): ByteBuffer {
        // 3 x 2, 4 bytes of padding between rows; no padding after the final row.
        val data = ByteBuffer.allocate(28)
        for (y in 0..1) for (x in 0..2) {
            val at = y * 16 + x * 4
            data.put(at, (x * 70 + 1).toByte())
            data.put(at + 1, (y * 150 + 2).toByte())
            data.put(at + 2, 255.toByte())
            data.put(at + 3, 255.toByte())
        }
        return data
    }

    @Test fun cropReadsCorrectRgbaChannelsUnsignedBytesAndPaddedRows() {
        val colors = LegacyPhotoPixels.crop(rgba(), 3, 2, 16, 4, Box(1, 0, 3, 2))!!
        assertArrayEquals(intArrayOf(0xff4702ff.toInt(), 0xff8d02ff.toInt(),
            0xff4798ff.toInt(), 0xff8d98ff.toInt()), colors)
    }

    @Test fun cropRespectsBufferPositionAndLimitWithoutChangingThem() {
        val data = ByteBuffer.allocate(36)
        data.position(8)
        data.put(rgba())
        data.position(8)
        val colors = LegacyPhotoPixels.crop(data, 3, 2, 16, 4, Box(0, 0, 3, 2))!!
        assertEquals(6, colors.size)
        assertEquals(0xff0198ff.toInt(), colors[3])
        assertEquals(8, data.position())
        data.limit(35)
        assertNull(LegacyPhotoPixels.crop(data, 3, 2, 16, 4, Box(0, 0, 3, 2)))
    }

    @Test fun invalidGeometryStridesAndTruncatedPlanesFailClosed() {
        for (box in listOf(Box(-1, 0, 2, 1), Box(0, 0, 4, 1), Box(0, 0, 3, 3), Box(1, 1, 1, 2))) {
            assertNull(LegacyPhotoPixels.crop(rgba(), 3, 2, 16, 4, box))
        }
        assertNull(LegacyPhotoPixels.crop(rgba(), 3, 2, 11, 4, Box(0, 0, 1, 1)))
        assertNull(LegacyPhotoPixels.crop(rgba(), 3, 2, 16, 3, Box(0, 0, 1, 1)))
        assertNull(LegacyPhotoPixels.crop(rgba(), Int.MAX_VALUE, 2, 16, 4, Box(0, 0, 1, 1)))
        assertNull(LegacyPhotoPixels.crop(rgba().apply { limit(27) }, 3, 2, 16, 4, Box(0, 0, 3, 2)))
    }
}
