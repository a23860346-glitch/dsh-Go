package io.github.ccch1mneyyy.dsh_app.phone.a11y

import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executors
import org.junit.After
import org.junit.Assert.*
import org.junit.Test

class LegacySharedPhotoTest {
    @After fun revoke() { LegacySharedPhoto.clear() }

    @Test fun shareIsSingleUseAndDoesNotKeepTheCallersMutableArray() {
        val photo = byteArrayOf(1, 2, 3)
        LegacySharedPhoto.offer(photo, 100)
        photo[0] = 9
        assertArrayEquals(byteArrayOf(1, 2, 3), LegacySharedPhoto.take(101))
        assertNull(LegacySharedPhoto.take(102))
    }

    @Test fun expiresAtTheBoundaryAndStopRevokesImmediately() {
        LegacySharedPhoto.offer(byteArrayOf(1), 100)
        assertNull(LegacySharedPhoto.take(90_100))
        LegacySharedPhoto.offer(byteArrayOf(2), 200)
        LegacySharedPhoto.clear()
        assertNull(LegacySharedPhoto.take(201))
    }

    @Test fun oldExpiryCallbackCannotRevokeANewerShare() {
        LegacySharedPhoto.offer(byteArrayOf(1), 100)
        LegacySharedPhoto.offer(byteArrayOf(2), 200)
        LegacySharedPhoto.expire(90_100)
        assertArrayEquals(byteArrayOf(2), LegacySharedPhoto.take(90_101))
        LegacySharedPhoto.offer(byteArrayOf(3), 300)
        LegacySharedPhoto.expire(90_300)
        assertNull(LegacySharedPhoto.take(90_301))
    }

    @Test fun overlappingImageRequestsCannotConsumeTheSameShareTwice() {
        val workers = Executors.newFixedThreadPool(2)
        try {
            LegacySharedPhoto.offer(byteArrayOf(7), 1)
            val go = CountDownLatch(1)
            val calls = (1..2).map { workers.submit<ByteArray?> { go.await(); LegacySharedPhoto.take(2) } }
            go.countDown()
            assertEquals(1, calls.map { it.get() }.count { it != null })
        } finally { workers.shutdownNow() }
    }

    @Test(expected = IllegalArgumentException::class) fun emptyFilesCannotArmAShare() {
        LegacySharedPhoto.offer(byteArrayOf(), 1)
    }
}
