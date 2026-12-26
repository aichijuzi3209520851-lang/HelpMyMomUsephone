package com.lcw.assist.session

import android.app.KeyguardManager
import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.os.SystemClock
import com.lcw.assist.App
import com.lcw.assist.AssistActivity
import com.lcw.assist.MainActivity
import com.lcw.assist.data.Prefs
import com.lcw.assist.net.Proto
import com.lcw.assist.net.RelayClient
import com.lcw.assist.net.RelayTransport
import com.lcw.assist.service.AssistAccessibilityService
import com.lcw.assist.service.AssistLinkService
import com.lcw.assist.service.CaptureService
import com.lcw.assist.util.AppLog
import java.util.concurrent.atomic.AtomicLong
import kotlin.random.Random
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.WebSocket
import org.json.JSONArray
import org.json.JSONObject

/**
 * 一次协助会话的唯一入口：连接、状态机、媒体与标注都从这里进出。
 *
 * 进程内单例，界面与服务都只读它暴露的 StateFlow、只调它的方法，
 * 不各自持有连接或会话状态。
 *
 * 持有者：
 *  * 协助端：MainActivity / AssistActivity 在前台时 acquire/release；
 *  * 被协助端：AssistLinkService 常驻前台并持有连接，CaptureService 负责出帧和悬浮层。
 *
 * 会话号（sid）：每次"请求协助"生成一个，会话消息都带它。
 * 对端收到 sid 不匹配的消息一律丢弃；协助端收到已结束会话的迟到消息时回复 END 让对方收尾。
 *
 * 线程约定：所有状态变更都在主线程（控制通道的回调由 RelayClient 派发到主线程，
 * WebRTC 回调由 RtcSession 派发到主线程）。标注状态 [AnnotationState] 因此是主线程独占的，
 * 不要从后台线程直接调用 applyInk / tickAnnotations。
 *
 * 已经拆出去的协作者：
 *  * [FrameQualityGovernor] 画质档位自动调节；
 *  * [AnnotationState] 标注数据与快照；
 *  * [SessionLifecycle] 会话阶段、编号和超时预算；
 *  * [FamilyDevices] 配对、设备状态与待命连接；
 *  * [SessionMedia] 视频通道、画质与收发帧；
 *  * [Perms] 权限快照。
 *
 * 本对象内部按职责分段，段首有分隔注释：连接持有 / 配对 / 消息分发 / 协助端 / 被协助端 / 公共。
 */
object AssistLink {
    const val BEACON_MS = 4_000L

    const val TOOL_TAP = "tap"
    const val TOOL_PEN = "pen"
    const val TOOL_CIRCLE = "circle"
    const val TOOL_ARROW = "arrow"
    const val COLOR_RED = "red"
    const val COLOR_YELLOW = "yellow"

    lateinit var prefs: Prefs
        private set
    private var relay: RelayTransport? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val media = SessionMedia(
        preferences = { prefs },
        relay = { requireNotNull(relay) },
        current = { sessionState.value },
        scope = scope,
        send = ::send,
        onSecureMessage = { onText(it, secure = true) },
        onChannelReady = ::onVideoChannelReady,
        onLost = ::startRecovery,
        onRecovered = ::recovered,
        endSession = ::endSession,
    )

    private val family = FamilyDevices(
        preferences = { prefs },
        relay = { requireNotNull(relay) },
        scope = scope,
        idle = { session == Session.IDLE },
        dropConnection = ::dropConnection,
        ensureConnected = ::ensureConnected,
        endSession = ::endSession,
        send = ::send,
        say = ::say,
    )

    private var stopReconnect: (() -> Unit)? = null
    private var holders = 0
    private var everConnected = false

    // 连接代际：旧连接迟到的回调一律忽略
    private val _reconnectCount = MutableStateFlow(0L)
    val reconnectCount = _reconnectCount.asStateFlow()
    val txFrames get() = media.txFrames
    val droppedFrames get() = media.droppedFrames
    val decodeMs get() = media.decodeMs

    fun recordDecode(ms: Long) = media.recordDecode(ms)

    val captureInfo get() = media.captureInfo

    fun reportCapture(text: String) = media.reportCapture(text)
    /** 会话结束时先保存一段摘要，排障文本在会话结束后仍能显示有效数据。 */
    private val _lastSessionSummary = MutableStateFlow("")
    val lastSessionSummary = _lastSessionSummary.asStateFlow()
    val unpairing get() = family.unpairing

    @Volatile private var connGen = 0

    @Volatile private var ctl: WebSocket? = null

    private val nextStroke = AtomicLong(1)

    val profileRevision get() = family.profileRevision

    private var clock: () -> Long = { SystemClock.elapsedRealtime() }
    private val lifecycle = SessionLifecycle { clock() }
    internal val sessionState = lifecycle.state
    val sid get() = sessionState.value.sid
    val session get() = sessionState.value.stage
    val recovering get() = sessionState.value.recovering
    private val _connection = MutableStateFlow(ConnectionState.DISCONNECTED)
    val connection = _connection.asStateFlow()
    val connected get() = connection.value == ConnectionState.CONNECTED
    val peerProtocol get() = family.peerProtocol
    val receiveEnabled get() = family.receiveEnabled

    private var resumeWanted = false
    private var lastBeaconAt = 0L

    val isController: Boolean get() = prefs.role == "controller"
    val isHelpee: Boolean get() = prefs.role == "helpee"

    val peerOnline get() = family.peerOnline
    val peerName get() = family.peerName
    val perms get() = family.perms

    private val _endedReason = MutableStateFlow<String?>(null)
    val endedReason = _endedReason.asStateFlow()
    val unpaired get() = family.unpaired
    val paired get() = family.paired
    val frames get() = media.frames
    val meta get() = media.meta
    val quality get() = media.quality
    val qualityAuto get() = media.qualityAuto
    val rxFrames get() = media.rxFrames
    val frameAge get() = media.frameAge
    val frameFreshness get() = media.frameFreshness
    val rtt get() = media.rtt

    // 标注（被协助端的悬浮层收）
    private val annotationState = AnnotationState { SystemClock.elapsedRealtime() }
    private val _annotations = MutableStateFlow(AnnotationSnapshot())
    val annotations = _annotations.asStateFlow()
    /** 返回本次是否真的改变了标注状态，调用方据此决定要不要重绘。 */
    fun tickAnnotations(): Boolean {
        if (!annotationState.tick()) return false
        _annotations.value = annotationState.snapshot()
        return true
    }
    private fun applyInk(e: InkEvent) {
        when (e) {
            is InkEvent.Stroke -> annotationState.stroke(e.id, e.seq, e.tool, e.color, e.pts, e.final)
            InkEvent.Clear -> annotationState.clear()
            is InkEvent.Undo -> annotationState.undo(e.id)
            is InkEvent.Persist -> annotationState.persist(e.on)
            is InkEvent.Ptr -> annotationState.pointer(e.x, e.y, e.down)
        }
        _annotations.value = annotationState.snapshot()
    }
    private val _remotePersist = MutableStateFlow(false)
    val remotePersist = _remotePersist.asStateFlow()

    private val _toast = MutableSharedFlow<String>(0, 16, BufferOverflow.DROP_OLDEST)
    val toast = _toast.asSharedFlow()

    fun setup(context: Context) {
        if (::prefs.isInitialized) return
        prefs = Prefs(context.applicationContext)
        relay = RelayClient(prefs)
        family.initialize()
        context.getSystemService(ConnectivityManager::class.java).registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) { scope.launch {
                if (!connected && holders > 0) reconnect()
                if (!media.useRtc && recovering && session == Session.LIVE) {
                    media.stopRetry()
                    media.reopenLegacy()
                    retryVideo()
                }
            } }
        })
        scope.launch {
            combine(sessionState, connection, profileRevision) { state, link, _ ->
                when {
                    state.stage != Session.IDLE -> 2_000L
                    link == ConnectionState.CONNECTED && isHelpee -> 6_000L
                    else -> 0L
                }
            }.distinctUntilChanged().collectLatest { interval ->
                if (interval == 0L) return@collectLatest
                var elapsed = 0L
                while (true) {
                    delay(interval)
                    elapsed += interval
                    maintainSession(slow = elapsed % 6_000L == 0L)
                }
            }
        }
    }

    private fun maintainSession(slow: Boolean) {
        pollDeadlines()
        AssistLinkService.refresh()
        if (!connected) return
        val now = SystemClock.elapsedRealtime()
        media.updateStats(slow)
        if (isController) {
            if (session == Session.LIVE) {
                media.checkFrames(now)
            }
        } else {
            if (slow) family.sendPermsIfChanged()
            // 存活信标：协助端若发现这是一次已经结束的会话，会回 END 让本端收尾
            if (session == Session.LIVE && now - lastBeaconAt >= BEACON_MS) {
                lastBeaconAt = now
                sendS(Proto.obj(Proto.READY))
                sendMeta()
            }
        }
    }

    internal fun pollDeadlines() {
        tickAnnotations()
        lifecycle.expired()?.let { endSession(it) }
    }

    /** 隔离测试使用相同业务入口，禁止依赖正式服务器或实际等待一分钟。 */
    internal fun useTransport(transport: RelayTransport, clock: () -> Long) {
        endSession()
        dropConnection()
        relay = transport
        endedSids.clear()
        this.clock = clock
        family.reloadForTest()
        everConnected = false
        _endedReason.value = null
    }

    // ------------------------------------------------------------- 连接持有

    @Synchronized
    fun acquire() {
        holders++
        if (holders == 1) connect()
    }

    @Synchronized
    fun release() {
        holders = (holders - 1).coerceAtLeast(0)
        if (holders == 0) disconnect()
    }

    @Synchronized
    private fun connect() {
        if (!prefs.agreed || !prefs.paired || unpairing.value || stopReconnect != null) return
        _connection.value = if (everConnected) ConnectionState.RECONNECTING else ConnectionState.CONNECTING
        val gen = ++connGen
        family.listenForFamily({ gen == connGen }, ::onRequest)
        stopReconnect = relay!!.autoReconnectCtl(
            token = prefs.token,
            shouldReconnect = { prefs.agreed && prefs.paired && holders > 0 && gen == connGen },
            onOpen = { ws ->
                if (gen != connGen) return@autoReconnectCtl
                ctl = ws
                _connection.value = ConnectionState.CONNECTED
                onCtlOpen()
            },
            onText = { o -> if (gen == connGen) onText(o) },
            onClosed = { code, reason ->
                if (gen != connGen) return@autoReconnectCtl
                ctl = null
                _connection.value = ConnectionState.RECONNECTING
                startRecovery()
                family.markOffline()
                if (code == 4001 || code == 4003) onUnpaired()
                AppLog.i("link", "连接关闭 $code $reason")
            },
            onError = { m ->
                if (gen != connGen) return@autoReconnectCtl
                ctl = null
                _connection.value = ConnectionState.RECONNECTING
                startRecovery()
                AppLog.i("link", "连接失败：$m")
            },
        )
    }

    val onlineFamily get() = family.onlineFamily

    /** 配对完成后调用：此时如果界面已经在前台，立即建立连接。 */
    @Synchronized
    private fun ensureConnected() {
        if (holders > 0) connect()
    }

    /** 控制通道（重新）建立后，把本端状态同步给对端。 */
    private fun onCtlOpen() {
        val reconnect = everConnected
        if (reconnect) _reconnectCount.value++
        everConnected = true
        AppLog.i("link", "已连接")
        sendState()
        if (isController) {
            if (reconnect) when (session) {
                Session.REQUESTED -> sendS(Proto.obj(Proto.REQ))
                Session.LIVE -> if (!media.useRtc) media.openVideoReceiver()
                else -> Unit
            }
        } else {
            sendPerms()
            if (reconnect) when (session) {
                Session.ACCEPTED -> sendS(Proto.obj(Proto.ACCEPT))
                Session.LIVE -> {
                    sendS(Proto.obj(Proto.READY))
                    sendMeta()
                    if (!media.useRtc) openVideoSender {}
                }
                else -> Unit
            }
        }
    }

    /** 改了服务器地址之后重新建立连接。 */
    @Synchronized
    fun reconnect() {
        if (holders > 0) {
            dropConnection()
            connect()
        }
    }

    /** 未配对也能检查 HTTPS 服务；不创建配对或控制连接。 */
    suspend fun checkServer() = withContext(Dispatchers.IO) {
        check(prefs.agreed) { "请先阅读并同意隐私政策" }
        relay!!.checkServer()
    }

    @Synchronized
    private fun dropConnection() {
        connGen++
        family.closeStandby()
        stopReconnect?.invoke()
        stopReconnect = null
        ctl = null
        if (!media.useRtc || session != Session.LIVE) closeVideo()
        _connection.value = ConnectionState.DISCONNECTED
        family.markOffline()
    }

    internal fun withdrawConsent() {
        prefs.agreed = false
        prefs.relayOnly = true
        endSession()
        cancelPair()
        AssistLinkService.stop(App.app)
        dropConnection()
    }

    private fun disconnect() {
        if (session != Session.IDLE) return
        dropConnection()
    }

    fun send(o: JSONObject): Boolean = ctl?.send(o.toString()) ?: false

    internal val sharingNotice get() = media.sharingNotice
    val videoChannel get() = media.videoChannel
    val canDrag get() = media.canDrag
    internal val rtc get() = media.rtc
    val rtcSize get() = media.rtcSize
    val route get() = media.route
    val videoStats get() = media.videoStats

    private fun sendS(message: JSONObject) = media.sendS(message)

    internal fun prepareRtc(): RtcSession? = media.prepareRtc()

    private fun onVideoChannelReady() {
        if (isHelpee) sendMeta() else {
            sendPersist(prefs.inkPersist)
            media.sendQuality()
        }
    }

    private fun say(msg: String) {
        _toast.tryEmit(msg)
    }

    fun cancelPair() = family.cancelPair()
    fun pair(onCode: (String, Int) -> Unit, onDone: () -> Unit, onError: (String) -> Unit): () -> Unit =
        family.pair(onCode, onDone, onError)
    fun claim(code: String, onDone: () -> Unit, onError: (String) -> Unit): () -> Unit =
        family.claim(code, onDone, onError)
    fun unpair(onDone: () -> Unit) = family.unpair(onDone)
    fun choose(member: Prefs.Family) = family.choose(member)

    private fun onUnpaired() {
        endLocal(Proto.R_PEER)
        family.onUnpaired()
    }

    // ------------------------------------------------------------- 消息分发

    private fun onText(o: JSONObject, secure: Boolean = false) {
        val type = o.optString(Proto.T)
        if (secure && (type !in media.privateTypes || !media.useRtc || !same(o))) return
        if (!secure && type in media.privateTypes && (media.useRtc || session !in listOf(Session.ACCEPTED, Session.LIVE))) return
        pollDeadlines()
        when (o.optString(Proto.T)) {
            Proto.WELCOME -> { family.welcome(o); onPresence() }
            Proto.PRESENCE -> { family.presence(o); onPresence() }
            Proto.PEER_OFFLINE -> if (isController && session == Session.IDLE) say("对方不在线")
            Proto.UNPAIRED -> onUnpaired()
            Proto.REQ -> if (isHelpee) onRequest(o.optLong("sid"), o)
            Proto.REQ_CANCEL -> if (isHelpee && same(o)) {
                endLocal(Proto.R_PEER)
            }
            Proto.ACCEPT -> if (isController && same(o) && session in listOf(Session.REQUESTED, Session.PAUSED)) {
                if (!media.negotiate(o)) { endSession(Proto.R_INCOMPATIBLE); return }
                if (lifecycle.consent(sid)) AssistLinkService.refresh() else pollDeadlines()
            }
            Proto.DECLINE -> if (isController && same(o)) {
                endLocal(o.optString("reason", Proto.R_DECLINED))
            }
            Proto.READY -> if (isController) onReady(o.optLong("sid"))
            Proto.END -> if (same(o)) endLocal(o.optString("reason", Proto.R_PEER))
            Proto.ENDED -> if (same(o)) {
                val reason = o.optString("reason", Proto.R_PEER)
                if (reason == Proto.R_LOCKED || reason == Proto.R_SYSTEM) pauseLocal() else endLocal(reason)
            }
            "rtc" -> if (media.useRtc && same(o) && session == Session.LIVE) {
                media.receiveRtc(o)
            }
            Proto.STATE_SYNC -> onState(o)
            Proto.META -> if (isController && same(o)) {
                if (media.receiveMeta(o, secure) { applyInk(InkEvent.Clear) }) {
                    stamp = o.optLong("stamp")
                    if (session == Session.LIVE) setGrant(o.optString("grant"))
                }
            }
            Proto.INK -> if (isHelpee && same(o) && session == Session.LIVE && !recovering && o.optInt("rev") == meta.value?.rev) emitStroke(o)
            Proto.INK_CLEAR -> if (isHelpee && same(o)) applyInk(InkEvent.Clear)
            Proto.INK_UNDO -> if (isHelpee && same(o)) applyInk(InkEvent.Undo(o.optLong("id")))
            Proto.INK_PERSIST -> if (isHelpee && same(o)) {
                val on = o.optBoolean("on")
                _remotePersist.value = on
                applyInk(InkEvent.Persist(on))
            }
            Proto.PTR -> if (isHelpee && same(o) && !recovering && o.optInt("rev") == meta.value?.rev) {
                if (o.has("frameAck")) {
                    media.acknowledge(o.optLong("frameAck"))
                } else if (!o.has("action")) {
                    applyInk(InkEvent.Ptr(o.optDouble("x").toFloat(), o.optDouble("y").toFloat(), o.optBoolean("down")))
                } else if (session == Session.LIVE && CaptureService.active && media.videoLive &&
                    (!secure || SystemClock.elapsedRealtime() - o.optLong("stamp") in 0..2500L) &&
                    grant.isNotEmpty() && grant == o.optString("grant") && o.optLong("seq") > gestureSeq) {
                    gestureSeq = o.optLong("seq")
                    meta.value?.let { AssistAccessibilityService.current?.perform(o, it) }
                }
            }
            Proto.QUALITY -> if (isHelpee && same(o)) media.adoptQuality(o.optString("tier", "good"))
            Proto.PERMS -> if (isController) family.updatePerms(o)
            Proto.PERM_FIX -> if (isHelpee) AssistLinkService.notifyPermFix(o.optString("item"))
            Proto.ECHO -> send(
                Proto.obj(Proto.ECHO_BACK).put("ts", o.optLong("ts")).put("hs", System.currentTimeMillis())
            )
            Proto.ECHO_BACK -> if (isController) media.onEcho(o)
            Proto.RESUME_WANT -> if (isController && session == Session.IDLE) {
                say("对方想继续协助，已重新发起")
                request()
            }
            Proto.VSTAT -> if (o.optInt("drop") > 0) {
                AppLog.i("video", "转发=${o.optInt("fwd")} 丢弃=${o.optInt("drop")}")
            }
        }
    }

    /** 消息是否属于当前会话。 */
    private fun same(o: JSONObject): Boolean =
        sid != 0L && o.optLong("sid") == sid && session != Session.IDLE

    private fun onPresence() {
        if (peerOnline.value) {
            sendState()
            if (isHelpee) sendPerms()
            if (isHelpee && session == Session.IDLE && resumeWanted) {
                resumeWanted = false
                send(Proto.obj(Proto.RESUME_WANT))
            }
        } else {
            peerLost()
        }
    }

    /** 对端离线：给 30 秒宽限（网络抖动会自动重连），超时仍不在线才结束会话。 */
    private fun peerLost() {
        startRecovery()
    }

    private fun sendState() {
        send(Proto.obj(Proto.STATE_SYNC).put("sid", sid).put("stage", session.name)
            .put("projectionActive", isHelpee && session == Session.LIVE && CaptureService.active)
            .put("rev", meta.value?.rev ?: 1).put("name", prefs.deviceName))
    }

    fun setDeviceName(raw: String): String? {
        val name = family.setDeviceName(raw) ?: return null
        if (connected) sendState()
        return name
    }

    private fun onState(o: JSONObject) {
        family.updatePeerName(o.optString("name"))
        if (session == Session.IDLE) {
            if (o.optLong("sid") != 0L) send(Proto.obj(Proto.END).put("sid", o.optLong("sid")).put("reason", Proto.R_PEER))
            return
        }
        if (!same(o) || o.optString("stage") == "IDLE") { endSession(Proto.R_PEER); return }
        if (session == Session.LIVE && isController && !o.optBoolean("projectionActive")) {
            if (o.optString("stage") == "PAUSED") pauseLocal()
            else if (o.optString("stage") != "LIVE") endSession(Proto.R_PEER)
        }
        if (recovering) {
            if (session == Session.LIVE && media.useRtc && isHelpee && media.videoLive) recovered()
            else if (session == Session.LIVE) retryVideo()
            else if (session != Session.PAUSED) recovered()
        }
    }

    private fun startRecovery() {
        if (session == Session.IDLE || session == Session.PAUSED) return
        lifecycle.recovering()
        if (isHelpee) AssistAccessibilityService.current?.finishDrag()
        if (session == Session.LIVE) retryVideo()
    }

    private fun recovered() {
        if (!connected || !peerOnline.value || !recovering) return
        if (!lifecycle.recovered()) { pollDeadlines(); return }
        applyInk(InkEvent.Clear)
        if (isController) { sendClear(); sendPersist(prefs.inkPersist); media.sendQuality() }
        else sendMeta()
        media.stopRetry()
    }

    private fun retryVideo() = media.retryVideo({ connected && peerOnline.value }, ::sendState)

    private fun emitStroke(o: JSONObject) {
        val arr = o.optJSONArray("pts") ?: return
        val pts = FloatArray(arr.length())
        for (i in 0 until arr.length()) pts[i] = arr.optDouble(i).toFloat()
        applyInk(
            InkEvent.Stroke(
                o.optLong("id"), o.optInt("seq"), o.optString("tool", TOOL_PEN),
                o.optString("color", COLOR_RED), pts, o.optBoolean("final"),
            )
        )
    }

    // ------------------------------------------------------------- 协助端

    fun request() {
        if (!prefs.agreed || session != Session.IDLE) return
        if (!connected) {
            say("尚未连接到服务器")
            return
        }
        if (!peerOnline.value) {
            say("对方不在线")
            return
        }
        val ready = perms.value
        if (!Perms.snapshot(App.app).notif) { say("请开启通知，用于后台结束和返回协助"); return }
        if (ready == null || !ready.overlay || !ready.notif || !ready.service || !ready.receive) { say("对方尚未准备好，请家人打开「允许家人发起协助」并完成权限设置"); return }
        if (peerProtocol.value != Proto.VERSION) { say("请双方更新到最新版再协助"); return }
        AssistLinkService.startSession(App.app) { success ->
            if (success) beginRequest() else say("持续通知服务启动失败，请检查通知和后台设置后重试")
        }
    }

    private fun beginRequest() {
        if (session != Session.IDLE) return
        if (!connected || !peerOnline.value) { AssistLinkService.stop(App.app); return }
        _endedReason.value = null
        lifecycle.request(Random.nextLong(1L, Long.MAX_VALUE))
        media.selectChannelForRequest()
        sendS(Proto.obj(Proto.REQ))
        AssistLinkService.refresh()
    }

    fun endSession(reason: String = Proto.R_USER) {
        val id = sid
        endLocal(reason)
        if (id != 0L) send(Proto.obj(Proto.END).put("sid", id).put("reason", reason))
    }

    fun setReceiving(on: Boolean) {
        family.setReceiving(on)
        if (!on) endSession()
        reconnect()
        if (on && prefs.paired && isHelpee) AssistLinkService.start(App.app)
        else AssistLinkService.stop(App.app)
    }

    fun reset(onDone: () -> Unit) = family.reset(onDone)

    fun newStroke(): Long = nextStroke.getAndIncrement()

    fun sendStroke(id: Long, seq: Int, tool: String, color: String, pts: FloatArray, final: Boolean) {
        if (session != Session.LIVE || recovering) return
        val arr = JSONArray()
        var i = 0
        while (i + 1 < pts.size) {
            arr.put(round4(pts[i]))
            arr.put(round4(pts[i + 1]))
            i += 2
        }
        applyInk(InkEvent.Stroke(id, seq, tool, color, pts, final))
        sendS(
            Proto.obj(Proto.INK).put("id", id).put("seq", seq).put("tool", tool)
                .put("color", color).put("pts", arr).put("final", final)
        )
    }

    fun sendPtr(x: Float, y: Float, down: Boolean) {
        if (session != Session.LIVE || recovering) return
        applyInk(InkEvent.Ptr(x, y, down))
        sendS(Proto.obj(Proto.PTR).put("x", round4(x)).put("y", round4(y)).put("down", down))
    }

    fun sendClear() {
        applyInk(InkEvent.Clear)
        sendS(Proto.obj(Proto.INK_CLEAR))
    }

    /** 撤销一条笔迹：对端按 id 移除。 */
    fun sendUndo(id: Long) {
        applyInk(InkEvent.Undo(id))
        sendS(Proto.obj(Proto.INK_UNDO).put("id", id))
    }

    fun sendPersist(on: Boolean) {
        applyInk(InkEvent.Persist(on))
        prefs.inkPersist = on
        sendS(Proto.obj(Proto.INK_PERSIST).put("on", on))
    }

    fun setQuality(tier: String, auto: Boolean) = media.setQuality(tier, auto)

    fun sendPermFix(item: String) {
        send(Proto.obj(Proto.PERM_FIX).put("item", item))
    }

    private fun onReady(sid: Long) {
        if (sid == this.sid && session in listOf(Session.ACCEPTED, Session.LIVE)) {
            if (session != Session.LIVE) {
                if (!lifecycle.live()) { pollDeadlines(); return }
                AssistLinkService.refresh()
                media.sendQuality()
                media.startReceiver()
            }
        } else if (sid > 0 && sid != this.sid) {
            send(Proto.obj(Proto.END).put("sid", sid).put("reason", Proto.R_PEER))
        }
    }

    /** 帧头长度。收帧方按这个偏移取 JPEG。 */
    const val FRAME_HEADER = 12

    // ------------------------------------------------------------- 被协助端

    private fun onRequest(sid: Long, request: JSONObject) {
        if (sid <= 0L) return
        if (sid in endedSids) {
            send(Proto.obj(Proto.END).put("sid", sid).put("reason", Proto.R_PEER))
            return
        }
        if (session != Session.IDLE && sid != this.sid) {
            send(Proto.obj(Proto.DECLINE).put("sid", sid).put("reason", Proto.R_BUSY))
            return
        }
        if (!prefs.receiveEnabled || !Perms.snapshot(App.app).let { it.overlay && it.notif && it.service } || peerProtocol.value != Proto.VERSION) {
            send(Proto.obj(Proto.DECLINE).put("sid", sid).put("reason", Proto.R_INCOMPATIBLE))
            return
        }
        when (session) {
            Session.IDLE -> {
                if (App.app.getSystemService(KeyguardManager::class.java).isKeyguardLocked) {
                    AppLog.i("req", "锁屏中，拒绝请求")
                    send(Proto.obj(Proto.DECLINE).put("sid", sid).put("reason", Proto.R_LOCKED))
                    return
                }
                if (!media.negotiate(request)) {
                    send(Proto.obj(Proto.DECLINE).put("sid", sid).put("reason", Proto.R_INCOMPATIBLE))
                    return
                }
                lifecycle.request(sid)
                media.warmRtc()
                if (!requestUiVisible) AssistLinkService.notifyRequest()
            }
            Session.PAUSED -> Unit
            Session.REQUESTED -> Unit
            Session.ACCEPTED -> if (sid == this.sid) sendS(Proto.obj(Proto.ACCEPT))
            Session.LIVE -> if (sid == this.sid) {
                sendS(Proto.obj(Proto.READY))
                sendMeta()
            }
        }
    }

    private var grant = ""
    private var gestureSeq = 0L
    private var stamp = 0L
    private val _control = MutableStateFlow(false)
    val control = _control.asStateFlow()

    private fun setGrant(value: String) {
        if (grant != value) {
            gestureSeq = 0
            if (isHelpee) AssistAccessibilityService.current?.finishDrag()
        }
        grant = value
        _control.value = value.isNotEmpty()
    }

    fun revokeControl() {
        setGrant("")
        if (isHelpee && session == Session.LIVE) sendMeta()
    }

    fun gesture(action: String, x: Float = 0f, y: Float = 0f, endX: Float = x, endY: Float = y, ms: Long = 50) {
        if (!isController || grant.isEmpty() || session != Session.LIVE || recovering || !media.hasRecentFrame()) return
        sendS(Proto.obj(Proto.PTR).put("action", action).put("stamp", stamp).put("grant", grant).put("seq", ++gestureSeq)
            .put("x", x).put("y", y).put("endX", endX).put("endY", endY).put("ms", ms))
    }

    fun accept(allowControl: Boolean = false) {
        pollDeadlines()
        if (!prefs.agreed || session != Session.REQUESTED) return
        if (allowControl && AssistAccessibilityService.current == null) {
            say("代操作服务未连接，请重新开启无障碍服务，或点「同意并共享屏幕」仅供看屏")
            return
        }
        if (!lifecycle.consent(sid)) { pollDeadlines(); return }
        setGrant(if (allowControl) java.util.UUID.randomUUID().toString() else "")
        resumeWanted = false
        sendS(Proto.obj(Proto.ACCEPT))
        AssistLinkService.cancelRequest()
        AssistLinkService.refresh()
    }

    private var requestUiVisible = false

    fun setRequestUiVisible(visible: Boolean) {
        requestUiVisible = visible
        if (isHelpee && session == Session.REQUESTED) {
            if (visible) AssistLinkService.cancelRequest() else AssistLinkService.notifyRequest()
        }
    }

    fun decline(id: Long = sid) {
        pollDeadlines()
        if (id != sid || session != Session.REQUESTED) return
        sendS(Proto.obj(Proto.DECLINE))
        endLocal(Proto.R_USER)
    }

    /** 锁屏/旋转中断后点"继续"：回到刚才的会话号，等待重新授权。 */
    fun tryResume(): Boolean {
        pollDeadlines()
        if (session != Session.PAUSED) return false
        resumeWanted = false
        if (!peerOnline.value) {
            resumeWanted = true
            send(Proto.obj(Proto.RESUME_WANT))
            return false
        }
        if (!lifecycle.consent(sid)) { pollDeadlines(); return false }
        sendS(Proto.obj(Proto.ACCEPT))
        AssistLinkService.refresh()
        return true
    }

    fun captureStarted(m: Meta) {
        if (!lifecycle.live()) { pollDeadlines(); return }
        media.updateCaptureMeta(m)
        AssistLinkService.refresh()
        lastBeaconAt = SystemClock.elapsedRealtime()
        sendS(Proto.obj(Proto.READY))
        media.offer()
        sendMeta()
        sendPerms()
    }

    fun updateMeta(m: Meta) {
        if (media.meta.value?.rev != m.rev) {
            AssistAccessibilityService.current?.finishDrag()
            applyInk(InkEvent.Clear)
        }
        media.updateCaptureMeta(m)
        sendMeta()
    }

    fun sendMeta() = media.sendMeta(grant)

    fun captureEnded(reason: String) {
        if (session == Session.IDLE) return
        if (reason == Proto.R_LOCKED || reason == Proto.R_SYSTEM) {
            pauseLocal()
            sendS(Proto.obj(Proto.ENDED).put("reason", reason))
            AssistLinkService.notifyInterrupted(reason)
        } else endSession(reason)
    }

    private fun pauseLocal() {
        if (!lifecycle.pause()) { pollDeadlines(); return }
        setGrant("")
        closeVideo()
        media.clearFrame()
        applyInk(InkEvent.Clear)
        AssistLinkService.refresh()
        media.stopRetry()
    }

    fun canUseConsent(id: Long): Boolean = prefs.agreed && lifecycle.acceptsConsent(id)

    fun sendPerms() = family.sendPerms()

    fun openVideoSender(onOpen: () -> Unit) = media.openVideoSender(onOpen)

    fun canSendFrame(): Boolean = media.canSendFrame()
    fun canRefineJpeg(tier: String, bytes: Int): Boolean = media.canRefineJpeg(tier, bytes)

    fun sendFrame(jpeg: ByteArray, capturedAt: Long = System.currentTimeMillis()): Boolean =
        media.sendFrame(jpeg, capturedAt)

    // ------------------------------------------------------------- 公共

    private fun endLocal(reason: String) {
        if (session == Session.IDLE) return
        _lastSessionSummary.value = media.summary(reason, reconnectCount.value)
        endedSids.add(sid)
        if (endedSids.size > 100) endedSids.remove(endedSids.first())
        setGrant("")
        media.resetChannel()
        _endedReason.value = reason
        lifecycle.clear()
        media.resetFrames()
        _reconnectCount.value = 0
        nextStroke.set(1)
        annotationState.clear(resetIds = true)
        applyInk(InkEvent.Clear)
        AssistLinkService.cancelRequest()
        CaptureService.stopNow(reason)
        if (isController) AssistLinkService.stop(App.app) else AssistLinkService.refresh()
    }

    private val endedSids = linkedSetOf<Long>()

    fun closeVideo() = media.closeVideo()

    /** 往 UI 提示流里塞一条消息。 */
    fun emitToast(msg: String) {
        _toast.tryEmit(msg)
    }

    /** 协助端关掉"上次结束原因"的提示条。 */
    fun dismissEnded() {
        _endedReason.value = null
    }

    private fun round4(v: Float): Double = Math.round(v * 10000.0) / 10000.0
}
