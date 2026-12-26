package `in`.saath.voice.diagnostics

import android.util.Log
import `in`.saath.voice.diagnostics.DevelopmentDiagnostics.Outcome
import `in`.saath.voice.diagnostics.DevelopmentDiagnostics.Provider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class DevelopmentDiagnosticsTest {
    @Test fun cancellationsAreSeparateAndUnexpectedLabelsNeverReachLogcat() {
        val tag = "DevelopmentDiagnostics"
        ShadowLog.setLoggable(tag, Log.DEBUG)
        val requests = DevelopmentDiagnostics.getRequestCount()
        val cancelled = DevelopmentDiagnostics.getCancellationCount()
        val errors = DevelopmentDiagnostics.getErrorCount()
        val successes = DevelopmentDiagnostics.getSuccessCount()
        val recognitions = DevelopmentDiagnostics.getRecognitionCount()
        val syntheses = DevelopmentDiagnostics.getSynthesisCount()

        DevelopmentDiagnostics.record(Provider.SAARAS, "synthetic-model", "synthetic-language", 0, 11, Outcome.CANCELLED)
        assertEquals(cancelled + 1, DevelopmentDiagnostics.getCancellationCount())
        assertEquals(errors, DevelopmentDiagnostics.getErrorCount())
        assertEquals(successes, DevelopmentDiagnostics.getSuccessCount())
        DevelopmentDiagnostics.record(Provider.BULBUL, "bulbul:v3", "bn-IN", 402, 4, Outcome.FAILED)
        DevelopmentDiagnostics.record(Provider.SAARAS, "saaras:v4", "hi-IN", 200, 5, Outcome.SUCCESS)
        assertEquals(requests + 3, DevelopmentDiagnostics.getRequestCount())
        assertEquals(errors + 1, DevelopmentDiagnostics.getErrorCount())
        assertEquals(successes + 1, DevelopmentDiagnostics.getSuccessCount())
        assertEquals(recognitions + 2, DevelopmentDiagnostics.getRecognitionCount())
        assertEquals(syntheses + 1, DevelopmentDiagnostics.getSynthesisCount())

        val logs = ShadowLog.getLogsForTag(tag).takeLast(3)
        assertEquals(3, logs.size)
        assertTrue(logs.all { !it.msg.contains("synthetic") && it.throwable == null })
        assertTrue(logs[0].msg.contains("model=other lang=other status=0 duration=11ms outcome=CANCELLED"))
        assertTrue(logs[1].msg.contains("model=bulbul:v3 lang=bn-IN status=402"))
        assertTrue(logs[2].msg.contains("model=saaras:v4 lang=hi-IN status=200"))
    }
}
