package com.lcw.assist.session

import com.lcw.assist.App
import com.lcw.assist.data.Config
import com.lcw.assist.data.Prefs
import com.lcw.assist.net.Proto
import com.lcw.assist.net.RelayTransport
import com.lcw.assist.service.AssistLinkService
import com.lcw.assist.util.AppLog
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.WebSocket
import org.json.JSONObject

/** 家人配对、选中设备及其他家人的待命连接。在主线程更新设备状态。 */
internal class FamilyDevices(
    private val preferences: () -> Prefs,
    private val relay: () -> RelayTransport,
    private val scope: CoroutineScope,
    private val idle: () -> Boolean,
    private val dropConnection: () -> Unit,
    private val ensureConnected: () -> Unit,
    private val endSession: (String) -> Unit,
    private val send: (JSONObject) -> Boolean,
    private val say: (String) -> Unit,
) {
    private val prefs get() = preferences()
    private val isHelpee get() = prefs.role == "helpee"
    private val isController get() = prefs.role == "controller"

    private val _unpairing = MutableStateFlow(false)
    val unpairing = _unpairing.asStateFlow()

    private val _profileRevision = MutableStateFlow(0)
    val profileRevision = _profileRevision.asStateFlow()

    private val _peerProtocol = MutableStateFlow(1)
    val peerProtocol = _peerProtocol.asStateFlow()

    private val _receiveEnabled = MutableStateFlow(false)
    val receiveEnabled = _receiveEnabled.asStateFlow()

    private val _peerOnline = MutableStateFlow(false)
    val peerOnline = _peerOnline.asStateFlow()

    private val _peerName = MutableStateFlow("")
    val peerName = _peerName.asStateFlow()

    private val _perms = MutableStateFlow<Perms?>(null)
    val perms = _perms.asStateFlow()

    private val _unpaired = MutableStateFlow(false)
    val unpaired = _unpaired.asStateFlow()

    private val _paired = MutableStateFlow(false)
    val paired = _paired.asStateFlow()
    private var lastPerms: Perms? = null
    private val standby = mutableMapOf<String, WebSocket>()
    private val listeners = mutableListOf<() -> Unit>()
    private val _onlineFamily = MutableStateFlow(emptySet<String>())
    val onlineFamily = _onlineFamily.asStateFlow()

    fun initialize() {
        _peerName.value = prefs.peerName.orEmpty()
        _paired.value = prefs.paired
        _receiveEnabled.value = prefs.receiveEnabled
    }

    fun reloadForTest() {
        _paired.value = prefs.paired
        _receiveEnabled.value = prefs.receiveEnabled
        _peerProtocol.value = 1
    }

    fun closeStandby() {
        listeners.forEach { it() }
        listeners.clear()
        standby.clear()
        _onlineFamily.value = emptySet()
    }

    fun markOffline() { _peerOnline.value = false }

    fun listenForFamily(isCurrent: () -> Boolean, onRequest: (Long, JSONObject) -> Unit) {
        val client = relay()
        if (!isHelpee || !prefs.receiveEnabled) return
        for (member in prefs.family().drop(1)) {
            var socket: WebSocket? = null
            var protocol = 1
            fun offline() { _onlineFamily.value -= member.id; standby.remove(member.id) }
            fun remove() {
                offline()
                prefs.removeMember(member.id)
                _profileRevision.value++
            }
            listeners += client.autoReconnectCtl(member.token, { isCurrent() && prefs.agreed && prefs.receiveEnabled },
                { socket = it },
                { msg ->
                    if (isCurrent()) when (msg.optString(Proto.T)) {
                        Proto.WELCOME, Proto.PRESENCE -> {
                            val peer = msg.optJSONObject("peer") ?: msg
                            protocol = peer.optInt("protocol", 1)
                            if (peer.optBoolean("online")) {
                                _onlineFamily.value += member.id
                                socket?.let { standby[member.id] = it }
                                sendPerms()
                            } else offline()
                        }
                        Proto.UNPAIRED -> remove()
                        Proto.REQ -> {
                            val id = msg.optLong("sid")
                            if (!idle() || _unpairing.value || !prefs.receiveEnabled) {
                                socket?.send(Proto.obj(Proto.DECLINE).put("sid", id).put("reason", Proto.R_BUSY).toString())
                            } else if (id > 0) {
                                choose(member)
                                _peerProtocol.value = protocol
                                onRequest(id, msg)
                            }
                        }
                    }
                },
                { code, _ -> if (isCurrent()) {
                    offline()
                    if (code == 4001 || code == 4003) remove()
                } },
                { if (isCurrent()) offline() })
        }
    }

    fun choose(member: Prefs.Family) {
        if (!idle() || _unpairing.value || member !in prefs.family()) return
        dropConnection()
        prefs.savePairing(member.token, member.self, member.id, member.name, prefs.role!!)
        refreshFamily()
    }

    private fun refreshFamily() {
        _receiveEnabled.value = prefs.receiveEnabled
        _peerName.value = prefs.peerName.orEmpty()
        _paired.value = prefs.paired
        _peerProtocol.value = 1
        _perms.value = null
        _profileRevision.value++
        if (prefs.paired) ensureConnected() else AssistLinkService.stop(App.app)
    }

    // ------------------------------------------------------------- 配对

    private var pairSocket: WebSocket? = null
    private var pairGeneration = 0
    fun cancelPair() { pairGeneration++; pairSocket?.cancel(); pairSocket = null }

    private fun finishPairing(generation: Int, result: JSONObject, onDone: () -> Unit) {
        if (generation != pairGeneration || !prefs.agreed || unpairing.value || !idle()) return
        val self = result.getJSONObject("self")
        val peer = result.getJSONObject("peer")
        dropConnection()
        prefs.savePairing(result.getString("token"), self.getString("id"), peer.getString("id"),
            peer.optString("name"), self.getString("role"))
        refreshFamily()
        AppLog.i("pair", "配对完成")
        onDone()
    }

    fun pair(onCode: (String, Int) -> Unit, onDone: () -> Unit, onError: (String) -> Unit): () -> Unit {
        cancelPair()
        if (!prefs.agreed || unpairing.value) return {}
        val generation = pairGeneration
        pairSocket = relay().pair(
            onCode = { c, exp -> if (generation == pairGeneration) onCode(c, exp) },
            onDone = { finishPairing(generation, it, onDone) },
            onError = { m -> if (generation == pairGeneration) onError(m) },
        )
        return { if (generation == pairGeneration) cancelPair() }
    }

    fun claim(code: String, onDone: () -> Unit, onError: (String) -> Unit): () -> Unit {
        cancelPair()
        if (!prefs.agreed || unpairing.value) return {}
        val generation = pairGeneration
        val job = scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { relay().claim(code, prefs.deviceName) } }
            if (generation != pairGeneration) return@launch
            val o = result.getOrElse { onError(it.message ?: "网络错误"); return@launch }
            finishPairing(generation, o, onDone)
        }
        return { if (generation == pairGeneration) { cancelPair(); job.cancel() } }
    }

    fun unpair(onDone: () -> Unit) {
        if (!prefs.agreed || _unpairing.value) return
        cancelPair()
        _unpairing.value = true
        endSession(Proto.R_USER)
        dropConnection()
        scope.launch {
            val result = withContext(Dispatchers.IO) { runCatching { relay().unpair() } }
            _unpairing.value = false
            if (result.isFailure) {
                ensureConnected()
                say("解除未完成，可重试：${result.exceptionOrNull()?.message}")
                return@launch
            }
            prefs.removeMember(prefs.peerId.orEmpty())
            refreshFamily()
            onDone()
        }
    }

    fun onUnpaired() {
        dropConnection()
        prefs.removeMember(prefs.peerId.orEmpty())
        refreshFamily()
        _unpaired.value = !prefs.paired
        say("配对已解除")
    }

    fun welcome(o: JSONObject) {
        val role = o.optJSONObject("self")?.optString("role")
        if (role in listOf("helpee", "controller") && role != prefs.role) {
            if (!idle()) endSession(Proto.R_PEER)
            prefs.restoreRole(role!!)
            _receiveEnabled.value = prefs.receiveEnabled
            _profileRevision.value++
            if (isController) AssistLinkService.stop(App.app)
            say("已恢复已配对的身份")
        }
        val peer = o.optJSONObject("peer")
        _peerProtocol.value = peer?.optInt("protocol", 1) ?: 1
        _peerName.value = prefs.peerName?.takeIf { it.isNotBlank() } ?: peer?.optString("name").orEmpty()
        _peerOnline.value = peer?.optBoolean("online") == true
    }

    fun presence(o: JSONObject) {
        _peerProtocol.value = o.optInt("protocol", 1)
        _peerOnline.value = o.optBoolean("online")
        if (o.has("name") && _peerName.value.isBlank()) _peerName.value = o.optString("name")
    }

    /** 保存本机名称；在线时立即通过现有 state_sync 通知已配对设备。 */
    fun setDeviceName(raw: String): String? {
        val name = Config.cleanDeviceName(raw) ?: return null
        prefs.deviceName = name
        _profileRevision.value++
        return name
    }

    fun updatePeerName(raw: String) {
        // 改名也走已有的 state_sync，避免给中转协议增加消息类型。对端在线和重连时都会同步。
        val incomingName = Config.cleanDeviceName(raw) ?: raw.trim().take(32)
        if (incomingName.isNotEmpty() && incomingName != _peerName.value) {
            _peerName.value = incomingName
            prefs.updatePeerName(prefs.peerId.orEmpty(), incomingName)
            _profileRevision.value++
        }
    }

    fun setReceiving(on: Boolean) {
        prefs.receiveEnabled = on
        _receiveEnabled.value = on
    }

    fun reset(onDone: () -> Unit) {
        val clear = {
            endSession(Proto.R_USER)
            AssistLinkService.stop(App.app)
            dropConnection()
            cancelPair()
            prefs.clearAll()
            _paired.value = false
            _peerName.value = ""
            _receiveEnabled.value = false
            _profileRevision.value++
            onDone()
        }
        if (prefs.paired) unpair { reset(onDone) } else clear()
    }

    fun updatePerms(o: JSONObject) { _perms.value = readPerms(o) }

    private fun readPerms(o: JSONObject) = Perms(
        o.optBoolean("overlay"), o.optBoolean("notif"), o.optBoolean("a11y"),
        o.optBoolean("battery"), o.optBoolean("service"), o.optInt("sdk"), o.optBoolean("receive"),
    )

    fun sendPerms() = sendPerms(Perms.snapshot(App.app))

    private fun sendPerms(p: Perms) {
        lastPerms = p
        val message = Proto.obj(Proto.PERMS).put("overlay", p.overlay).put("notif", p.notif)
                .put("receive", p.receive).put("battery", p.battery).put("service", p.service).put("sdk", p.sdk)
        send(message)
        standby.values.forEach { it.send(message.toString()) }
    }

    fun sendPermsIfChanged() {
        val current = Perms.snapshot(App.app)
        if (current != lastPerms) sendPerms(current)
    }
}
