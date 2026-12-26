package `in`.saath.voice.domain.interaction

import org.junit.Assert.*
import org.junit.Test

/** No Android framework or Robolectric. Elapsed time can advance independently of callback delivery. */
class VoiceTurnTest {
    private var elapsed = 100L
    private val turn = VoiceTurn { elapsed }

    @Test fun approvalIsSpecificToTheCurrentPromptAndEndsOnCancellation() {
        turn.start()
        turn.beginPrompt(confirming = false)
        turn.playbackCompleted()
        assertFalse(turn.allowApproval(spoken = true))
        assertFalse(turn.allowApproval(spoken = false))
        turn.beginPrompt(confirming = true)
        assertTrue(turn.allowApproval(spoken = false))
        assertFalse(turn.allowApproval(spoken = true))
        turn.playbackCompleted()
        assertTrue(turn.allowApproval(spoken = true))
        turn.beginPrompt(confirming = true)
        assertFalse(turn.allowApproval(spoken = true))
        turn.tapOnly()
        turn.playbackCompleted() // late callback after an interruption
        assertTrue(turn.allowApproval(spoken = false))
        assertFalse(turn.allowApproval(spoken = true))
        turn.cancel()
        turn.playbackCompleted()
        assertFalse(turn.allowApproval(spoken = false))
        assertFalse(turn.allowApproval(spoken = true))
    }

    @Test fun repeatsAndTranscriptionCannotOutliveWholeSession() {
        turn.start()
        turn.beginPrompt(true)
        repeat(11) {
            assertEquals(16_000L, turn.enterPhase(16_000L))
            elapsed += 10_000
        }
        assertEquals(10_000L, turn.enterPhase(16_000L))
        elapsed += 9_999
        turn.playbackCompleted()
        assertTrue(turn.allowApproval(true))
        elapsed++
        assertFalse(turn.allowApproval(false))
        assertFalse(turn.allowApproval(true))
        assertEquals(0L, turn.enterPhase(1000))
    }

    @Test fun conflictingOrWeakHypothesesCannotApprove() {
        assertTrue(RecognitionPolicy.uncertain(listOf("yes", "no"), floatArrayOf(.86f, .84f)))
        assertTrue(RecognitionPolicy.uncertain(listOf("हाँ", "ना"), null))
        assertTrue(RecognitionPolicy.uncertain(listOf("হ্যাঁ", "না"), null))
        assertTrue(RecognitionPolicy.uncertain(listOf("yes", "yes it is on TV"), null))
        assertTrue(RecognitionPolicy.uncertain(listOf("yes"), floatArrayOf(.12f)))
        assertFalse(RecognitionPolicy.uncertain(listOf("हाँ"), null))
        assertFalse(RecognitionPolicy.uncertain(listOf("yes"), floatArrayOf(-1f)))
        assertFalse(RecognitionPolicy.uncertain(listOf("yes", "yeah"), null))
        assertEquals(ConfirmationParser.Answer.AMBIGUOUS, ConfirmationParser.parse("TV says yes"))
        for (refusal in listOf("yes no", "yes मत", "হ্যাঁ না", "haan nahin", "sure don’t", "हाँ रुकिए")) {
            assertEquals(refusal, ConfirmationParser.Answer.CANCELLED, ConfirmationParser.parse(refusal))
        }
    }
}
