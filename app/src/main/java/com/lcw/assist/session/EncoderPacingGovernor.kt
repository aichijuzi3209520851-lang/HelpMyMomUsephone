package com.lcw.assist.session

/**
 * 发送端实际编码窗口。WebRTC 的累计秒数不能直接作为近期负载，否则旧的低延迟会掩盖过载。
 * 只在同一条 RTP 流、计数未重置、存在新帧且时间递增时产生样本。
 */
internal data class EncodingTotals(
    val stream: String,
    val frames: Long,
    val encodeSeconds: Double,
    val atMs: Long,
) {
    fun since(old: EncodingTotals?, limit: String?): EncodingWindow? {
        if (old == null || stream != old.stream || frames <= old.frames ||
            !encodeSeconds.isFinite() || !old.encodeSeconds.isFinite() ||
            encodeSeconds < old.encodeSeconds || old.encodeSeconds < 0.0 || atMs <= old.atMs) return null
        val n = frames - old.frames
        val elapsed = atMs - old.atMs
        val ms = (encodeSeconds - old.encodeSeconds) * 1000.0 / n
        if (!ms.isFinite()) return null
        return EncodingWindow(n, elapsed, ms, limit)
    }
}

internal data class EncodingWindow(
    val frames: Long,
    val elapsedMs: Long,
    val encodeMs: Double,
    val limit: String?,
) {
    val fps: Double get() = frames * 1000.0 / elapsedMs
}

/**
 * 只在连续的活跃编码样本显示本机处理不过来时，降低送入编码器的帧数上限。
 * 不改变请求的分辨率、码率、画质档位或授权；网络拥塞仍由原有 WebRTC/接收侧控制。
 * 静止画面的少量补帧不是低性能证据。负载恢复需更多连续健康样本，避免来回切换。
 */
internal class EncoderPacingGovernor(targetFps: Int) {
    private var requested = targetFps
    private var capped = targetFps
    private var bad = 0
    private var good = 0

    fun reset(targetFps: Int) {
        requested = targetFps
        capped = targetFps
        bad = 0
        good = 0
    }

    fun observe(window: EncodingWindow?): Int {
        if (window == null || window.elapsedMs !in 500L..15_000L ||
            !window.encodeMs.isFinite() || window.encodeMs < 0.0 ||
            window.frames < 6L || window.fps < capped * 0.35) {
            bad = 0
            good = 0
            return capped
        }

        val budgetMs = 1000.0 / capped
        val overloaded = window.limit == "cpu" ||
            (window.limit != "bandwidth" && window.encodeMs >= budgetMs && window.fps < capped * 0.9)
        val healthy = window.limit != "cpu" && window.limit != "bandwidth" &&
            window.encodeMs <= budgetMs * 0.55 && window.fps >= capped * 0.65
        when {
            overloaded -> { bad++; good = 0 }
            healthy -> { good++; bad = 0 }
            else -> { bad = 0; good = 0 }
        }
        if (bad >= 2 && capped == requested) {
            capped = maxOf(1, requested * 4 / 5)
            bad = 0
        } else if (good >= 3 && capped != requested) {
            capped = requested
            good = 0
        }
        return capped
    }
}
