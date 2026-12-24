package com.lcw.assist.session

import com.lcw.assist.net.Proto
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class WaitPhase(val timeout: String) {
    REQUEST(Proto.R_REQUEST_TIMEOUT), CONSENT(Proto.R_CONSENT_TIMEOUT),
    RECOVERY(Proto.R_RECOVERY_TIMEOUT), PAUSED(Proto.R_RESUME_EXPIRED),
}

data class SessionTiming(val sid: Long, val phase: WaitPhase, val deadlineElapsedMs: Long) {
    fun remainingSeconds(now: Long): Long = ((deadlineElapsedMs - now).coerceAtLeast(0) + 999) / 1000
}

/** 一次发布完整会话。恢复可能与请求或授权同时计时，显示和超时判断取同一个最早期限。 */
internal data class SessionState(
    val sid: Long = 0,
    val stage: Session = Session.IDLE,
    private val phaseDeadline: SessionTiming? = null,
    private val recoveryDeadline: SessionTiming? = null,
) {
    val recovering get() = recoveryDeadline != null
    val timing = when {
        phaseDeadline == null -> recoveryDeadline
        recoveryDeadline == null -> phaseDeadline
        recoveryDeadline.deadlineElapsedMs < phaseDeadline.deadlineElapsedMs -> recoveryDeadline
        else -> phaseDeadline
    }
}

/** 只在主线程推进会话。每次推进都检查单调时钟，不依赖定时任务是否已经运行。 */
internal class SessionLifecycle(private val now: () -> Long) {
    private val mutableState = MutableStateFlow(SessionState())
    val state = mutableState.asStateFlow()
    private val current get() = state.value

    fun expired(): String? = current.timing?.takeIf { now() >= it.deadlineElapsedMs }?.phase?.timeout

    fun request(id: Long): Boolean {
        if (id <= 0) return false
        if (current.stage != Session.IDLE) return current.stage == Session.REQUESTED && id == current.sid && expired() == null
        mutableState.value = SessionState(id, Session.REQUESTED, SessionTiming(id, WaitPhase.REQUEST, now() + REQUEST_MS))
        return true
    }

    fun consent(id: Long): Boolean {
        if (id != current.sid || expired() != null) return false
        if (current.stage == Session.ACCEPTED) return true
        if (current.stage != Session.REQUESTED && current.stage != Session.PAUSED) return false
        mutableState.value = current.copy(stage = Session.ACCEPTED,
            phaseDeadline = SessionTiming(id, WaitPhase.CONSENT, now() + 90_000))
        return true
    }

    fun acceptsConsent(id: Long) = id == current.sid && current.stage == Session.ACCEPTED && expired() == null

    fun live(): Boolean {
        if (!acceptsConsent(current.sid)) return false
        mutableState.value = current.copy(stage = Session.LIVE, phaseDeadline = null)
        return true
    }

    fun recovering() {
        if (current.stage == Session.IDLE || current.stage == Session.PAUSED || current.recovering) return
        mutableState.value = current.copy(recoveryDeadline = SessionTiming(current.sid, WaitPhase.RECOVERY, now() + 30_000))
    }

    fun recovered(): Boolean {
        if (expired() != null) return false
        if (current.recovering) mutableState.value = current.copy(recoveryDeadline = null)
        return true
    }

    fun pause(): Boolean {
        if (current.stage != Session.LIVE && current.stage != Session.ACCEPTED || expired() != null) return false
        mutableState.value = SessionState(current.sid, Session.PAUSED, SessionTiming(current.sid, WaitPhase.PAUSED, now() + 300_000))
        return true
    }

    fun clear() { mutableState.value = SessionState() }

    companion object {
        const val REQUEST_MS = 60_000L
    }
}
