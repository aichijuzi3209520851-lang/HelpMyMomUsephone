package com.lcw.assist.session

/** The compatibility transport's existing backpressure policy, shared by capture and send. */
internal fun jpegSendAllowed(
    live: Boolean, queuedBytes: Long, acknowledged: Long, nextFrame: Long,
    ackRttMs: Long, now: Long, lastSend: Long,
): Boolean {
    if (!live || queuedBytes > 0L) return false
    val window = when {
        ackRttMs > 1200 -> 1
        ackRttMs > 500 -> 2
        else -> 3
    }
    return acknowledged <= 0 || nextFrame - 1 - acknowledged < window || now - lastSend >= 400
}

/** Frame numbers vary for heartbeat repeats; the capture timestamp and JPEG body do not. */
internal fun sameJpegCapture(previous: ByteArray?, incoming: ByteArray): Boolean {
    if (previous == null || previous.size != incoming.size || incoming.size <= 14) return false
    // Timestamp first: almost all changing frames exit before comparing JPEG bytes.
    for (i in 4 until 12) if (previous[i] != incoming[i]) return false
    for (i in 12 until incoming.size) if (previous[i] != incoming[i]) return false
    return true
}

/** A static text-detail pass can replace a scheduled heartbeat, never an extra motion frame. */
internal object JpegDetailPolicy {
    const val QUALITY = 76
    fun eligible(tier: String, baselineBytes: Int, ackRttMs: Long, outstanding: Long): Boolean =
        tier == "good" && baselineBytes in 1..160_000 && ackRttMs in 1L..250L && outstanding == 0L

    fun fits(baselineBytes: Int, detailBytes: Int): Boolean =
        detailBytes > 0 && detailBytes <= baselineBytes.toLong() + minOf(baselineBytes / 2, 24 * 1024)
}
