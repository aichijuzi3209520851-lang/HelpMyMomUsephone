package com.lcw.assist

import com.lcw.assist.session.EncoderPacingGovernor
import com.lcw.assist.session.EncodingTotals
import com.lcw.assist.session.EncodingWindow
import com.lcw.assist.session.FramePacer
import org.junit.Assert.*
import org.junit.Test

class RtcPerformanceTest {
    @Test fun encodeWindowUsesRecentFramesAndRejectsResetAndIdle() {
        val a = EncodingTotals("a", 500, 40.0, 1_000)
        val b = EncodingTotals("a", 550, 41.0, 3_000)
        val sample = requireNotNull(b.since(a, "cpu"))
        assertEquals(50L, sample.frames)
        assertEquals(20.0, sample.encodeMs, 0.001)
        assertEquals(25.0, sample.fps, 0.001)
        assertEquals("cpu", sample.limit)
        assertNull(b.copy(stream = "b").since(a, null))
        assertNull(a.since(b, null))
        assertNull(a.copy(atMs = 2_000).since(a, null))
        assertNull(b.copy(encodeSeconds = Double.NaN).since(a, null))
        assertNull(b.copy(atMs = a.atMs).since(a, null))
    }

    @Test fun sustainedActiveEncoderPressureCapsAndHealthySamplesRecover() {
        val policy = EncoderPacingGovernor(30)
        val busy = EncodingWindow(120, 6_000, 42.0, "cpu")
        val idle = EncodingWindow(2, 6_000, 55.0, "cpu")
        val healthy = EncodingWindow(120, 6_000, 8.0, null)
        assertEquals(30, policy.observe(busy))
        assertEquals(30, policy.observe(idle)) // Idle invalidates the pressure streak.
        assertEquals(30, policy.observe(busy))
        assertEquals(24, policy.observe(busy))
        repeat(4) { assertEquals(24, policy.observe(idle)) }
        repeat(2) { assertEquals(24, policy.observe(healthy)) }
        assertEquals(30, policy.observe(healthy))
        repeat(3) { assertEquals(30, policy.observe(healthy)) }
    }

    @Test fun bandwidthAndSingleSpikesNeverAlterTheSenderCap() {
        val policy = EncoderPacingGovernor(30)
        val bandwidth = EncodingWindow(100, 6_000, 50.0, "bandwidth")
        val overload = bandwidth.copy(limit = null)
        repeat(5) { assertEquals(30, policy.observe(bandwidth)) }
        assertEquals(30, policy.observe(overload))
        assertEquals(30, policy.observe(null))
        assertEquals(30, policy.observe(overload))
        assertEquals(24, policy.observe(overload))
        policy.reset(20) // A different requested tier starts from its own original maximum.
        assertEquals(20, policy.observe(null))
        assertEquals(20, policy.observe(overload))
        assertEquals(16, policy.observe(overload))
    }

    @Test fun jitterToleranceReducesGapsAndBurstsOnSeededRefreshTraces() {
        // Synthetic replay (not a phone benchmark): 30s, 60/90/120Hz, +/-1/3/4ms jitter.
        // Include early and late initial phases so we do not choose a convenient single trace.
        val seeds = listOf(1L, 42L, 1234L, 8602L, 98765L, 123456789L, 2147483647L, 4294967295L)
        for (hz in listOf(60, 90, 120)) {
            for (amplitude in listOf(1_000_000L, 3_000_000L, 4_000_000L)) {
                var baselineIrregular = 0
                var candidateIrregular = 0
                for (initialSeed in seeds) {
                    var seed = initialSeed
                    val trace = (0 until hz * 30).map { i ->
                        seed = (1_664_525L * seed + 1_013_904_223L) and 0xFFFFFFFFL
                        val jitter = seed * (2 * amplitude) / 0x1_0000_0000L - amplitude
                        1_000_000_000L + i * 1_000_000_000L / hz + jitter
                    }
                    val pacer = FramePacer()
                    var due = 0L
                    var fps = 0
                    val step = 1_000_000_000L / 30
                    fun oldAccept(now: Long): Boolean {
                        if (fps != 30 || now - due >= step) {
                            fps = 30
                            due = now
                        }
                        if (now + 2_000_000L < due) return false
                        due += step
                        return true
                    }
                    val old = trace.filter(::oldAccept)
                    val new = trace.filter { pacer.accept(it, 30) }
                    fun irregular(times: List<Long>) = times.zipWithNext().count { (a, b) ->
                        b - a < 20_000_000L || b - a > 42_000_000L
                    }
                    assertEquals(900, old.size)
                    // A finite interval may include one early boundary frame; no accumulated gain/loss.
                    assertTrue(new.size in 899..901)
                    baselineIrregular += irregular(old)
                    candidateIrregular += irregular(new)
                    assertTrue(pacer.accept(35_000_000_000L, 30))
                    assertFalse(pacer.accept(35_001_000_000L, 30))
                }
                val result = "Hz=$hz jitter=${amplitude / 1_000_000}ms baseline=$baselineIrregular candidate=$candidateIrregular"
                println(result)
                assertTrue(result, candidateIrregular <= baselineIrregular)
                if (amplitude == 3_000_000L) {
                    assertTrue(result, baselineIrregular > 0 && candidateIrregular * 10 <= baselineIrregular)
                }
            }
        }
    }
}
