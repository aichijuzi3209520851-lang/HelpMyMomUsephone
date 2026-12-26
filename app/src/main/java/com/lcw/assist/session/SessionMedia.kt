package com.lcw.assist.session

import android.os.Build
import android.os.SystemClock
import com.lcw.assist.data.Prefs
import com.lcw.assist.net.Proto
import com.lcw.assist.net.RelayClient
import com.lcw.assist.net.RelayTransport
import com.lcw.assist.util.AppLog
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.WebSocket
import okio.ByteString.Companion.toByteString
import org.json.JSONObject

/** 一次协助的视频通道、收发帧、画质与诊断。会话阶段仍由 SessionLifecycle 决定。 */
internal class SessionMedia(
    private val preferences: () -> Prefs,
    private val relay: () -> RelayTransport,
    private val current: () -> SessionState,
    private val scope: CoroutineScope,
    private val send: (JSONObject) -> Boolean,
    private val onSecureMessage: (JSONObject) -> Unit,
    private val onChannelReady: () -> Unit,
    private val onLost: () -> Unit,
    private val onRecovered: () -> Unit,
    private val endSession: (String) -> Unit,
) {
    private val prefs get() = preferences()
    private val isController get() = prefs.role == "controller"
    private val isHelpee get() = prefs.role == "helpee"
    private val sid get() = current().sid
    private val session get() = current().stage
    private val recovering get() = current().recovering

    private val _txFrames = MutableStateFlow(0L)
    val txFrames = _txFrames.asStateFlow()

    private val _droppedFrames = MutableStateFlow(0L)
    val droppedFrames = _droppedFrames.asStateFlow()

    private val _decodeMs = MutableStateFlow(0L)
    val decodeMs = _decodeMs.asStateFlow()

    private val _captureInfo = MutableStateFlow("")
    val captureInfo = _captureInfo.asStateFlow()

    private val _frames = MutableStateFlow<ByteArray?>(null)
    val frames = _frames.asStateFlow()

    private val _meta = MutableStateFlow<Meta?>(null)
    val meta = _meta.asStateFlow()

    private val _rxFrames = MutableStateFlow(0L)
    val rxFrames = _rxFrames.asStateFlow()

    private val _frameAge = MutableStateFlow(0L)
    val frameAge = _frameAge.asStateFlow()

    private val _frameFreshness = MutableStateFlow(0L)
    val frameFreshness = _frameFreshness.asStateFlow()

    private val _rtt = MutableStateFlow(0L)
    val rtt = _rtt.asStateFlow()

    private val _rtcSize = MutableStateFlow<Pair<Int, Int>?>(null)
    val rtcSize = _rtcSize.asStateFlow()

    private val _route = MutableStateFlow("")
    val route = _route.asStateFlow()

    private val _videoStats = MutableStateFlow("正在测量…")
    val videoStats = _videoStats.asStateFlow()

    private val _rtc = MutableStateFlow<RtcSession?>(null)
    internal val rtc = _rtc.asStateFlow()
    private var videoGen = 0
    @Volatile private var video: WebSocket? = null
    @Volatile var videoLive = false
        private set
    private val frameCounter = AtomicLong(1)
    private var frameFeedback = false
    @Volatile private var acknowledged = 0L
    @Volatile private var lastVideoSend = 0L
    private val sentAt = java.util.concurrent.atomic.AtomicLongArray(256)
    @Volatile private var ackRttEma = 0L
    private var lastMeta: Meta? = null
    private var videoRetry: Job? = null
    private var senderReady: (() -> Unit)? = null
    private var lastFrameAt = 0L
    private var liveAt = 0L
    @Volatile private var clockOffset = 0L
    private var echoWall = 0L
    private var echoMonotonic = 0L
    /** 上一帧的采集时刻。用于只在画面真的换了新内容时才更新延迟统计。 */
    private var lastCaptureTs = 0L

    /** 画质档位与是否自动。决策在 [FrameQualityGovernor]，媒体层负责发送协商消息。 */
    private val governor = FrameQualityGovernor { tier -> sendS(Proto.obj(Proto.QUALITY).put("tier", tier)) }
    val quality get() = governor.tier
    val qualityAuto get() = governor.auto
    fun recordDecode(ms: Long) { _decodeMs.value = ms }
    /** 采集端上报的最近一帧尺寸、档位、编码耗时和实际发帧速度。 */
    fun reportCapture(text: String) { _captureInfo.value = text }

    @Volatile var useRtc = false
        private set
    val sharingNotice: String
        get() = when {
            !useRtc -> "兼容模式下，转发方也能看到屏幕。"
            relayOnly -> "画面已加密，家人看不到您的网络地址。"
            else -> "画面已加密。直连时家人能看到您的网络地址。"
        }
    @Volatile private var relayOnly = false
    @Volatile private var legacyActive = false
    @Volatile private var videoChannelLabel = "未开始"
    val videoChannel: String get() = videoChannelLabel
    @Volatile private var turn: JSONObject? = null

    var canDrag = false
        private set
    val privateTypes = setOf(Proto.META, Proto.PTR, Proto.INK, Proto.INK_CLEAR,
        Proto.INK_UNDO, Proto.INK_PERSIST, Proto.QUALITY)

    /** 发送会话内消息，自动带上当前会话号。 */
    fun sendS(o: JSONObject): Boolean {
        o.put("sid", sid).put("rev", _meta.value?.rev ?: 1)
        val type = o.optString(Proto.T)
        if (type == Proto.REQ) {
            val wantRtc = !prefs.videoLegacy
            o.put("rtc", wantRtc).put("relayOnly", prefs.relayOnly)
            if (!wantRtc) o.put("legacy", true)
        }
        if (type == Proto.ACCEPT) {
            if (useRtc) o.put("rtc", true).put("relayOnly", relayOnly)
            else if (legacyActive) o.put("legacy", true)
        }
        if (useRtc && type in privateTypes) return rtc.value?.send(o) == true
        return send(o)
    }

    fun negotiate(o: JSONObject): Boolean {
        val supported = relay() is RelayClient && o.optBoolean("rtc")
        val explicitLegacy = o.optBoolean("legacy")
        // 显式 legacy 是帮助方在设置里选的低延迟兼容通道，允许覆盖旧版 peerKey 绑定；
        // 未带 legacy 的不支持请求仍走原来的拒绝逻辑，避免旧客户端被静默降级。
        if (!supported && !explicitLegacy && (useRtc || prefs.peerKey != null || prefs.relayOnly)) return false
        useRtc = supported
        legacyActive = !supported
        videoChannelLabel = if (supported) "WebRTC" else "JPEG 兼容"
        relayOnly = prefs.relayOnly || o.optBoolean("relayOnly")
        turn = o.optJSONObject("turn")
        return true
    }

    /**
     * 提前把 WebRTC 引擎准备好。到这里时对端协议版本已经核对过（双方都是 2.0），
     * 所以不会白加载；预热把 dlopen、EGL 和编解码器枚举挪出主线程。
     */
    fun warmRtc() { scope.launch(Dispatchers.IO) { RtcEngine.warmUp() } }

    // READY 后后台创建接收器期间，已验签的 offer 和 ICE 可能先到。
    private val pendingRtc = mutableListOf<JSONObject>()

    fun prepareRtc(): RtcSession? {
        if (!useRtc) return null
        _route.value = "视频连接中"
        lastFrameAt = 0
        liveAt = SystemClock.elapsedRealtime()
        return RtcSession(isHelpee, relay() as RelayClient, requireNotNull(prefs.token), turn, relayOnly,
            signal = { data ->
                runCatching {
                    sendS(RtcIdentity.sign(data, sid, requireNotNull(prefs.selfId), requireNotNull(prefs.peerId)))
                }.onFailure { endSession(Proto.R_ERROR) }
            },
            message = onSecureMessage,
            status = { value ->
                _route.value = value
                if (value.startsWith("加密")) AppLog.i("rtc", "视频路由 $value")
            },
            decoded = { w, h ->
                lastFrameAt = SystemClock.elapsedRealtime()
                _rtcSize.value = w to h
                if (recovering) onRecovered()
            },
            channelReady = {
                videoLive = true
                onChannelReady()
            },
            failed = { endSession(Proto.R_RECOVERY_TIMEOUT) }
        ).also { if (isHelpee) _rtc.value = it }
    }

    fun selectChannelForRequest() {
        // 视频通道由帮助方选择；被协助方跟随请求里的 rtc/legacy 标记。
        legacyActive = prefs.videoLegacy
        videoChannelLabel = if (prefs.videoLegacy) "JPEG 兼容" else "WebRTC"
        if (!prefs.videoLegacy) warmRtc()
    }

    fun receiveRtc(o: JSONObject) {
        val data = RtcIdentity.verify(o, sid, prefs)
        if (data == null) endSession(Proto.R_INCOMPATIBLE)
        else if (isController && rtc.value == null) {
            if (pendingRtc.size < 81) pendingRtc.add(data)
        } else rtc.value?.receive(data)
    }

    fun startReceiver() {
        // 引擎初始化放在后台线程；失败回调要回到主线程再收尾（会动标注状态和窗口）。
        if (useRtc) {
            val gen = ++videoGen
            scope.launch {
                val receiver = withContext(Dispatchers.IO) { runCatching { prepareRtc() }.getOrNull() }
                if (gen != videoGen) receiver?.close()
                else if (receiver == null) endSession(Proto.R_ERROR)
                else {
                    _rtc.value = receiver
                    pendingRtc.forEach(receiver::receive)
                    pendingRtc.clear()
                }
            }
        } else openVideoReceiver()
    }

    fun retryVideo(canRetry: () -> Boolean, sync: () -> Unit) {
        if (useRtc) return
        if (videoRetry?.isActive == true) return
        videoRetry = scope.launch {
            var attempt = 0
            while (session == Session.LIVE && recovering) {
                delay((1000L shl attempt.coerceAtMost(3)) + Random.nextLong(0, 250))
                if (canRetry()) {
                    reopenLegacy()
                    sync()
                }
                attempt++
            }
        }
    }

    fun reopenLegacy() {
        if (isController) openVideoReceiver() else openVideoSender(senderReady ?: {})
    }

    fun stopRetry() {
        videoRetry?.cancel()
        videoRetry = null
    }

    fun openVideoReceiver() {
        closeVideo()
        if (!recovering) _frames.value = null
        lastFrameAt = 0L
        liveAt = SystemClock.elapsedRealtime()
        sendEcho()
        val gen = ++videoGen
        video = relay().openVideo(
            sid = sid,
            onOpen = { if (gen == videoGen) { videoLive = true; AppLog.i("video", "接收通道已打开") } },
            onBytes = { b -> if (gen == videoGen) onFrameBytes(b) },
            onClosed = { _, _ -> videoLost(gen) },
            onError = { videoLost(gen) },
        )
    }

    private fun videoLost(gen: Int) {
        if (gen != videoGen) return
        videoLive = false
        video = null
        onLost()
    }

    /** 帧格式：12 字节头（4 字节帧号 + 8 字节采集时刻毫秒，均为大端） + JPEG。 */
    private fun onFrameBytes(b: ByteArray) {
        if (b.size <= 14 || b[12] != 0xFF.toByte() || b[13] != 0xD8.toByte()) return
        val m = _meta.value ?: return
        var no = 0
        for (i in 0..3) no = (no shl 8) or (b[i].toInt() and 0xFF)
        // 控制与视频分通道：尺寸变更前已排队的帧不能落入新内容区域。
        if (no.toUInt() < m.frameFloor.toUInt()) return
        var ts = 0L
        for (i in 4..11) ts = (ts shl 8) or (b[i].toLong() and 0xFF)
        val age = (System.currentTimeMillis() + clockOffset - ts).coerceAtLeast(0L)
        _frameFreshness.value = age
        _rxFrames.value = _rxFrames.value + 1
        val firstAfterRecovery = recovering || lastFrameAt == 0L
        lastFrameAt = SystemClock.elapsedRealtime()
        onRecovered()
        if (session != Session.LIVE) return
        // 整帧直接交给解码方（它用 FRAME_HEADER 偏移取 JPEG），主线程不再多拷一份。
        if (firstAfterRecovery || !sameJpegCapture(_frames.value, b)) _frames.value = b
        if (frameFeedback) sendS(Proto.obj(Proto.PTR).put("frameAck", no).put("age", age.coerceAtMost(10_000L)))
        if (ts != lastCaptureTs) { lastCaptureTs = ts; _frameAge.value = age; governor.observe(age) }
    }

    fun openVideoSender(onOpen: () -> Unit) {
        senderReady = onOpen
        closeVideo()
        val gen = ++videoGen
        video = relay().openVideo(
            sid = sid,
            onOpen = { if (gen == videoGen) { videoLive = true; onOpen(); onRecovered() } },
            onBytes = {},
            onClosed = { _, _ -> videoLost(gen) },
            onError = { videoLost(gen) },
        )
    }

    /** 无副作用的发送资格检查：昂贵的 JPEG 编码前使用，真正发送仍会复查。 */
    fun canSendFrame(): Boolean {
        val ws = video ?: return false
        return canSendFrame(ws, SystemClock.elapsedRealtime())
    }

    fun canRefineJpeg(tier: String, bytes: Int): Boolean =
        canSendFrame() && acknowledged > 0 &&
            JpegDetailPolicy.eligible(tier, bytes, ackRttEma, frameCounter.get() - 1 - acknowledged)

    private fun canSendFrame(ws: WebSocket, now: Long): Boolean =
        jpegSendAllowed(videoLive, ws.queueSize(), acknowledged, frameCounter.get(),
            ackRttEma, now, lastVideoSend)

    /** 发送一帧；只允许一帧排队，避免弱网累积旧画面。 */
    fun sendFrame(jpeg: ByteArray, capturedAt: Long = System.currentTimeMillis()): Boolean {
        val ws = video ?: return false
        val now = SystemClock.elapsedRealtime()
        // 对端已支持收帧确认时，限制在途帧。确认丢失时定时探测，旧版无需确认。
        if (!canSendFrame(ws, now)) {
            _droppedFrames.value++
            return false
        }
        lastVideoSend = now
        val no = frameCounter.getAndIncrement()
        sentAt.set((no and 0xFFL).toInt(), now)
        val ts = capturedAt
        val out = ByteArray(jpeg.size + 12)
        out[0] = (no ushr 24).toByte(); out[1] = (no ushr 16).toByte()
        out[2] = (no ushr 8).toByte(); out[3] = no.toByte()
        for (i in 0..7) out[4 + i] = (ts ushr (56 - 8 * i)).toByte()
        System.arraycopy(jpeg, 0, out, 12, jpeg.size)
        val sent = ws.send(out.toByteString(0, out.size))
        if (sent) _txFrames.value++ else _droppedFrames.value++
        return sent
    }

    private fun sendEcho() {
        echoWall = System.currentTimeMillis()
        echoMonotonic = SystemClock.elapsedRealtime()
        send(Proto.obj(Proto.ECHO).put("ts", echoWall))
    }

    fun onEcho(o: JSONObject) {
        val t0 = o.optLong("ts")
        val r = SystemClock.elapsedRealtime() - echoMonotonic
        if (t0 == echoWall && r in 0..10_000) {
            _rtt.value = r
            clockOffset = o.optLong("hs") - (t0 + r / 2)
        }
    }

    fun updateStats(slow: Boolean) {
        if ((isController || slow) && session == Session.LIVE) {
            rtc.value?.stats(
                result = { _videoStats.value = it },
                metrics = { m ->
                    m.rttMs?.let { _rtt.value = it.toLong() }
                    if (isController) {
                        m.decodeMs?.let { _decodeMs.value = it.toLong() }
                        m.playback?.let(governor::observeRtc)
                    }
                },
            )
        }
    }

    fun hasRecentFrame(): Boolean =
        lastFrameAt != 0L && SystemClock.elapsedRealtime() - lastFrameAt <= 3500

    fun checkFrames(now: Long) {
        sendEcho()
        val silent = now - maxOf(lastFrameAt, liveAt)
        if (useRtc && silent > 20000) endSession(Proto.R_RECOVERY_TIMEOUT)
        else if (silent > FRAME_WATCHDOG_MS && (!useRtc || lastFrameAt != 0L)) {
            onLost()
        }
    }

    /** tier: auto / good / mid / bad。决策与下发都在 [FrameQualityGovernor]。 */
    fun setQuality(tier: String, auto: Boolean) = governor.set(tier, auto)

    fun sendQuality() = sendS(Proto.obj(Proto.QUALITY).put("tier", governor.tier.value))
    fun adoptQuality(tier: String) = governor.adopt(tier)
    fun offer() { rtc.value?.offer() }

    fun acknowledge(n: Long) {
        if (n > acknowledged && n < frameCounter.get()) {
            acknowledged = n
            val sent = sentAt.get((n and 0xFFL).toInt())
            if (sent > 0) {
                val sample = (SystemClock.elapsedRealtime() - sent).coerceIn(0L, 10_000L)
                ackRttEma = if (ackRttEma == 0L) sample else (ackRttEma * 2 + sample) / 3
            }
        }
    }

    fun receiveMeta(o: JSONObject, secure: Boolean, clearInk: () -> Unit): Boolean {
        val m = Meta(o.optInt("w"), o.optInt("h"), o.optInt("dw"), o.optInt("dh"), o.optInt("rev"), o.optInt("frameFloor"))
        if (m.w > 0 && m.h > 0 && m.dw > 0 && m.dh > 0 && m.rev > 0 && m.rev >= (_meta.value?.rev ?: 0)) {
            if (m.rev != _meta.value?.rev) { clearInk(); _frames.value = null }
            _meta.value = m
            canDrag = secure && o.optBoolean("drag")
            frameFeedback = o.optBoolean("frameFeedback")
            return true
        }
        return false
    }

    fun updateCaptureMeta(m: Meta) {
        lastMeta = m.copy(frameFloor = frameCounter.get().toInt())
        _meta.value = lastMeta
    }

    fun clearFrame() { _frames.value = null }

    fun sendMeta(grant: String) {
        val m = lastMeta ?: return
        sendS(Proto.obj(Proto.META).put("w", m.w).put("h", m.h).put("dw", m.dw).put("dh", m.dh).put("rev", m.rev).put("frameFloor", m.frameFloor).put("frameFeedback", true).put("stamp", SystemClock.elapsedRealtime()).put("drag", Build.VERSION.SDK_INT >= 26).put("grant", grant))
    }

    fun summary(reason: String, reconnectCount: Long): String = buildString {
        append("原因=").append(reason)
        append("；通道=").append(videoChannelLabel)
        if (useRtc) {
            append("；").append(videoStats.value.replace('\n', ' '))
        } else {
            append("；发送=").append(_txFrames.value)
            append("；丢帧=").append(_droppedFrames.value)
            if (isController) {
                append("；收帧=").append(_rxFrames.value)
                append("；画面=").append(_frameAge.value).append("ms")
                append("；解码=").append(_decodeMs.value).append("ms")
                append("；RTT=").append(_rtt.value).append("ms")
            }
        }
        append("；重连=").append(reconnectCount)
        val cap = _captureInfo.value
        if (cap.isNotEmpty()) append("；采集=").append(cap)
    }

    fun resetChannel() {
        frameFeedback = false
        useRtc = false
        legacyActive = false
        relayOnly = false
        turn = null
    }

    fun resetFrames() {
        stopRetry()
        closeVideo()
        _frames.value = null; _meta.value = null; lastMeta = null
        _rxFrames.value = 0; _frameAge.value = 0; _rtt.value = 0
        _frameFreshness.value = 0
        _txFrames.value = 0; _droppedFrames.value = 0; _decodeMs.value = 0
        governor.reset(); lastCaptureTs = 0
        frameCounter.set(1)
    }

    fun closeVideo() {
        videoGen++
        pendingRtc.clear()
        rtc.value?.close()
        _rtc.value = null
        _rtcSize.value = null
        _route.value = ""
        _videoStats.value = "正在测量…"
        canDrag = false
        acknowledged = 0L
        ackRttEma = 0L
        for (i in 0 until sentAt.length()) sentAt.set(i, 0L)
        videoLive = false
        val v = video
        video = null
        runCatching { v?.close(1000, "bye") }
    }
    private companion object {
        const val FRAME_WATCHDOG_MS = 5_000L
    }
}
