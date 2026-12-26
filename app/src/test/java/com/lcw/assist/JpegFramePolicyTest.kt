package com.lcw.assist

import com.lcw.assist.session.JpegDetailPolicy
import com.lcw.assist.session.jpegSendAllowed
import com.lcw.assist.session.sameJpegCapture
import java.nio.ByteBuffer
import org.junit.Assert.*
import org.junit.Test

class JpegFramePolicyTest {
    @Test fun queueAndClosedChannelGateBeforeExpensiveCapture() {
        assertFalse(jpegSendAllowed(false, 0, 1, 2, 0, 1000, 0))
        assertFalse(jpegSendAllowed(true, 1, 1, 2, 0, 1000, 0))
        assertTrue(jpegSendAllowed(true, 0, 1, 2, 0, 1000, 0))
    }

    @Test fun boundedWindowAllowsOldClientsAndRecoveryProbes() {
        assertTrue(jpegSendAllowed(true, 0, 0, 50, 0, 1, 0))
        for ((rtt, window) in listOf(0L to 3, 501L to 2, 1201L to 1)) {
            val next = 10L + window
            assertTrue(jpegSendAllowed(true, 0, 10, next, rtt, 399, 0))
            assertFalse(jpegSendAllowed(true, 0, 10, next + 1, rtt, 399, 0))
            assertTrue(jpegSendAllowed(true, 0, 10, next + 1, rtt, 400, 0))
            assertFalse(jpegSendAllowed(true, 1, 10, next + 1, rtt, 400, 0))
        }
    }

    @Test fun detailRequiresHealthyAckAndFitsBudget() {
        assertTrue(JpegDetailPolicy.eligible("good", 20_000, 250, 0))
        assertFalse(JpegDetailPolicy.eligible("mid", 20_000, 40, 0))
        assertFalse(JpegDetailPolicy.eligible("good", 20_000, 0, 0))
        assertFalse(JpegDetailPolicy.eligible("good", 20_000, 251, 0))
        assertFalse(JpegDetailPolicy.eligible("good", 20_000, 40, 1))
        assertFalse(JpegDetailPolicy.eligible("good", 160_001, 40, 0))
        assertTrue(JpegDetailPolicy.fits(2_000, 3_000))
        assertFalse(JpegDetailPolicy.fits(2_000, 3_001))
        assertFalse(JpegDetailPolicy.fits(120_000, 120_000 + 24 * 1024 + 1))
    }

    private fun frame(no: Int, stamp: Long, value: Byte = 1): ByteArray =
        ByteBuffer.allocate(15).putInt(no).putLong(stamp).put(0xff.toByte())
            .put(0xd8.toByte()).put(value).array()

    @Test fun repeatedHeartbeatSkipsDecodeButNewCaptureAndFirstFrameDoNot() {
        val first = frame(1, 100L)
        assertFalse(sameJpegCapture(null, first))
        assertTrue(sameJpegCapture(first, frame(2, 100L)))
        assertFalse(sameJpegCapture(first, frame(3, 101L)))
        assertFalse(sameJpegCapture(first, frame(4, 100L, 2)))
        assertFalse(sameJpegCapture(first, byteArrayOf(1, 2)))
    }
}
