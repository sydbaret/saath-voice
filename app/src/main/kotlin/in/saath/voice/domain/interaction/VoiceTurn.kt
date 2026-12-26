package `in`.saath.voice.domain.interaction

enum class Recovery { RETRY, ADD_CONTACT, CHOOSE_CONTACT, CONTACTS, SETTINGS, PERMISSIONS }

fun interface ElapsedClock {
    fun nowMs(): Long
}

/** Handler delivery is a wake-up hint. Authorization always checks elapsed time, including sleep. */
internal class VoiceTurn(private val clock: ElapsedClock) {
    private var expiresAt = 0L
    private var phaseEndsAt = 0L
    private enum class Approval { NONE, READING, AUDIBLE, REPLY_STARTED, TAP_ONLY }
    private var approval = Approval.NONE

    fun start() {
        expiresAt = clock.nowMs() + MAX_SESSION_MS
        phaseEndsAt = expiresAt
        approval = Approval.NONE
    }

    fun beginPrompt(confirming: Boolean) {
        approval = if (confirming) Approval.READING else Approval.NONE
    }

    fun playbackCompleted() {
        if (isLive() && approval == Approval.READING) approval = Approval.AUDIBLE
    }

    fun replyStarted() {
        if (isLive() && approval == Approval.AUDIBLE) approval = Approval.REPLY_STARTED
    }

    fun tapOnly() {
        if (approval != Approval.NONE) approval = Approval.TAP_ONLY
    }

    fun allowApproval(spoken: Boolean): Boolean =
        isLive() && approval != Approval.NONE && (!spoken || approval == Approval.REPLY_STARTED)

    /** Processing speech may take longer than acting on an answer. Verification can only
     * shorten the remaining window and the same approval cannot be consumed twice. */
    fun consumeApproval(spoken: Boolean, timeoutMs: Long): Boolean {
        if (!allowApproval(spoken)) return false
        revokeApproval()
        phaseEndsAt = minOf(phaseEndsAt, clock.nowMs() + timeoutMs)
        return isLive()
    }

    fun revokeApproval() {
        approval = Approval.NONE
    }

    fun cancel() {
        approval = Approval.NONE
        expiresAt = 0
        phaseEndsAt = 0
    }

    fun enterPhase(durationMs: Long): Long {
        val now = clock.nowMs()
        if (now >= phaseEndsAt) return 0
        phaseEndsAt = minOf(expiresAt, now + durationMs.coerceAtLeast(1))
        return (phaseEndsAt - now).coerceAtLeast(0)
    }

    fun remainingMs() = (phaseEndsAt - clock.nowMs()).coerceAtLeast(0)
    fun isLive() = remainingMs() > 0

    companion object {
        // Repeated clarification/confirmation cannot prolong one request indefinitely.
        const val MAX_SESSION_MS = 120_000L
    }
}
