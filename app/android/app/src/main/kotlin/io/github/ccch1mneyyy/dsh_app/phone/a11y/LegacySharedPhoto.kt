package io.github.ccch1mneyyy.dsh_app.phone.a11y

/** One local, previewed file, in memory only. No URI, filename or gallery permission is kept.
 * A new share replaces the old one. Stop, screen-off, expiry and consumption revoke it. */
internal object LegacySharedPhoto {
    private var bytes: ByteArray? = null
    private var expiresAt = 0L

    @Synchronized fun offer(jpeg: ByteArray, now: Long) {
        require(jpeg.isNotEmpty() && jpeg.size <= 4_000_000)
        bytes = jpeg.copyOf()
        expiresAt = now + 90_000
    }

    @Synchronized fun take(now: Long): ByteArray? {
        val result = bytes.takeIf { now < expiresAt }
        clear()
        return result
    }

    @Synchronized fun expire(now: Long) { if (now >= expiresAt) clear() }
    @Synchronized fun clear() { bytes = null; expiresAt = 0 }
}
