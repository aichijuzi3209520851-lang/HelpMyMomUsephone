package com.lcw.assist

import com.lcw.assist.session.Session
import com.lcw.assist.session.SessionLifecycle
import com.lcw.assist.session.WaitPhase
import org.junit.Assert.*
import org.junit.Test

class SessionDeadlinesTest {
    private var time = 100L
    private fun clock() = SessionLifecycle { time }

    @Test fun presentationSnapshotKeepsOriginalBudgetAndUsesCeilingSeconds() {
        val d = clock(); d.request(8)
        val first = d.state.value.timing!!
        assertEquals(8L, first.sid); assertEquals(WaitPhase.REQUEST, first.phase)
        time += 59_001
        assertEquals(1L, first.remainingSeconds(time))
        d.request(8); d.recovering()
        assertEquals(first, d.state.value.timing)
        time += 999; assertEquals(0L, first.remainingSeconds(time))
        d.clear(); assertNull(d.state.value.timing)
    }

    @Test fun snapshotTracksConsentPauseAndRecoveryWithoutExtendingThem() {
        val d = clock(); d.request(3); d.consent(3)
        assertEquals(WaitPhase.CONSENT, d.state.value.timing!!.phase)
        d.live(); assertNull(d.state.value.timing)
        d.recovering(); val recovery = d.state.value.timing
        time += 15_000; d.recovering(); assertEquals(recovery, d.state.value.timing)
        d.recovered(); d.pause(); assertEquals(WaitPhase.PAUSED, d.state.value.timing!!.phase)
    }

    @Test fun repeatedRequestDoesNotExtendDeadline() {
        val d = clock(); assertTrue(d.request(1)); time += 59_000
        assertTrue(d.request(1)); assertFalse(d.request(2)); time += 1000
        assertEquals("request_timeout", d.expired())
    }
    @Test fun consentHasIndependentBudgetAndRejectsLateResult() {
        val d = clock(); d.request(1); time += 59_000; assertTrue(d.consent(1))
        time += 89_000; assertNull(d.expired()); assertTrue(d.acceptsConsent(1))
        assertFalse(d.acceptsConsent(2)); d.consent(1); time += 1000
        assertEquals("consent_timeout", d.expired()); assertFalse(d.acceptsConsent(1))
    }
    @Test fun cancellationInvalidatesOldConsentAndNewRequestStartsFresh() {
        val d = clock(); d.request(1); d.consent(1); d.clear(); d.clear()
        assertFalse(d.acceptsConsent(1)); assertTrue(d.request(2)); assertTrue(d.consent(2))
        assertFalse(d.acceptsConsent(1)); assertTrue(d.acceptsConsent(2))
    }
    @Test fun recoveryRetriesNeverResetBudget() {
        val d = clock(); d.request(1); d.consent(1); d.live(); d.recovering()
        time += 29_000; d.recovering(); time += 1000
        assertEquals("recovery_timeout", d.expired())
    }
    @Test fun recoveryDoesNotExtendRequestOrConsent() {
        val d = clock(); d.request(1); time += 59_000; d.recovering(); time += 1000
        assertEquals("request_timeout", d.expired())
        d.clear(); d.request(2); d.consent(2); time += 89_000; d.recovering(); time += 1000
        assertEquals("consent_timeout", d.expired())
    }
    @Test fun lateConsentCannotReplaceAnExpiredRequestOrPause() {
        val d = clock(); d.request(1); time += 60_000
        assertFalse(d.consent(1))
        assertEquals("request_timeout", d.expired())
        d.clear(); d.request(2); d.consent(2); d.live(); d.pause(); time += 300_000
        assertFalse(d.consent(2))
        assertEquals("resume_expired", d.expired())
    }
    @Test fun delayedPollStillReportsTheFirstDeadlineToExpire() {
        val d = clock(); d.request(1); d.recovering()
        time += 65_000
        assertEquals(WaitPhase.RECOVERY, d.state.value.timing!!.phase)
        assertEquals("recovery_timeout", d.expired())
    }
    @Test fun lateRecoveryCannotEraseTheTimeout() {
        val d = clock(); d.request(1); d.consent(1); d.live(); d.recovering()
        time += 30_000; d.recovered()
        assertEquals("recovery_timeout", d.expired())
    }
    @Test fun recoveredLiveSessionHasNoRequestDeadline() {
        val d = clock(); d.request(1); d.consent(1); d.live(); d.recovering(); d.recovered()
        time += 400_000; assertNull(d.expired()); assertFalse(d.acceptsConsent(1))
    }
    @Test fun lockPauseExpiresOrCanBeReauthorized() {
        val d = clock(); d.request(1); d.consent(1); d.live(); d.pause(); time += 299_000
        d.pause(); assertNull(d.expired()); time += 1000
        assertEquals("resume_expired", d.expired())
        d.clear(); d.request(2); d.consent(2); d.live(); d.pause(); time += 1000
        assertTrue(d.consent(2)); assertTrue(d.acceptsConsent(2))
    }

    @Test fun invalidTransitionsDoNotCreateOrReviveASession() {
        val d = clock()
        assertFalse(d.request(0)); assertFalse(d.consent(0)); assertFalse(d.live()); assertFalse(d.pause())
        d.recovering()
        assertFalse(d.state.value.recovering)
        d.request(7)
        assertFalse(d.consent(8)); assertFalse(d.live()); assertFalse(d.pause())
        assertEquals(Session.REQUESTED, d.state.value.stage)
        assertTrue(d.consent(7)); assertTrue(d.live()); assertFalse(d.consent(7))
        d.recovering(); assertTrue(d.pause())
        assertFalse(d.state.value.recovering)
        assertEquals(7L, d.state.value.sid)
        assertTrue(d.consent(7)); d.clear()
        assertEquals(Session.IDLE, d.state.value.stage)
        assertEquals(0L, d.state.value.sid)
        assertNull(d.state.value.timing)
        assertFalse(d.consent(7))
    }

    @Test fun liveCannotReplaceExpiredConsentAndRecoverySurvivesAStageChange() {
        val d = clock(); d.request(1); d.consent(1)
        time += 90_000
        assertFalse(d.live()); assertEquals("consent_timeout", d.expired())
        d.clear(); d.request(2); d.recovering()
        val first = d.state.value.timing
        assertTrue(d.consent(2)); assertTrue(d.live())
        assertEquals(first, d.state.value.timing)
        d.recovered()
        assertNull(d.state.value.timing)
    }
}
