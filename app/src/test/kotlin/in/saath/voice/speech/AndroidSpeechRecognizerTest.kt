package `in`.saath.voice.speech

import android.content.ComponentName
import android.content.Context
import android.content.IntentFilter
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer.RESULTS_RECOGNITION
import android.speech.SpeechRecognizer.CONFIDENCE_SCORES
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowSpeechRecognizer

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidSpeechRecognizerTest {
    private val app: Context = ApplicationProvider.getApplicationContext()
    private val recognizer = AndroidSpeechRecognizer(app)
    private val listener = mock(SpeechResultListener::class.java)

    @Test fun unavailableServiceReportsAnErrorWithoutStarting() {
        assertFalse(recognizer.isAvailable)
        val legacy = mock(SpeechResultListener::class.java, CALLS_REAL_METHODS)
        recognizer.startListening(legacy)
        verify(legacy).onFailure(SpeechFailure.UNAVAILABLE)
        verify(legacy).onError("UNAVAILABLE")
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
    }

    private fun installService() {
        val services = shadowOf(app.packageManager)
        val component = ComponentName(app.packageName, "TestRecognizer")
        services.addServiceIfNotPresent(component)
        services.addIntentFilterForService(component, IntentFilter(RecognitionService.SERVICE_INTERFACE))
        assertTrue(recognizer.isAvailable)
    }

    @Test fun sendsLanguageAndDestroysRecognizerOnCompletionAndStop() {
        installService()
        recognizer.setLanguage("bn-IN")
        recognizer.startListening(listener)
        shadowOf(Looper.getMainLooper()).idle()
        val first = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertEquals("bn-IN", first.lastRecognizerIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
        first.triggerOnReadyForSpeech(Bundle())
        verify(listener).onReadyForSpeech()
        first.triggerOnResults(Bundle().apply {
            putStringArrayList(RESULTS_RECOGNITION, arrayListOf("খুলে দাও"))
        })
        verify(listener).onResult("খুলে দাও")
        assertTrue(first.isDestroyed)
        recognizer.startListening(listener)
        shadowOf(Looper.getMainLooper()).idle()
        val second = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        recognizer.stop()
        assertTrue(second.isDestroyed)
        verifyNoMoreInteractions(listener)
    }

    @Test fun onlyLiveCaptureReportsFiniteBoundedMeterLevels() {
        installService()
        recognizer.startListening(listener)
        shadowOf(Looper.getMainLooper()).idle()
        val engine = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        engine.triggerOnRmsChanged(1f)
        engine.triggerOnReadyForSpeech(Bundle())
        engine.triggerOnRmsChanged(-2f)
        engine.triggerOnRmsChanged(5f)
        engine.triggerOnRmsChanged(13f)
        engine.triggerOnRmsChanged(Float.NaN)
        engine.triggerOnEndOfSpeech()
        engine.triggerOnRmsChanged(3f)
        recognizer.stop()
        verify(listener).onReadyForSpeech()
        verify(listener).onInputLevel(0f)
        verify(listener).onInputLevel(.5f)
        verify(listener).onInputLevel(1f)
        verify(listener).onTranscribing()
        verifyNoMoreInteractions(listener)
    }

    @Test fun opposingAlternativesWeakConfidenceAndMissingResultsRequireAnotherAnswer() {
        installService()
        fun respond(words: ArrayList<String>, confidence: FloatArray? = null) {
            recognizer.startListening(listener)
            shadowOf(Looper.getMainLooper()).idle()
            val engine = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
            assertEquals(5, engine.lastRecognizerIntent.getIntExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 0))
            engine.triggerOnResults(Bundle().apply {
                putStringArrayList(RESULTS_RECOGNITION, words)
                confidence?.let { putFloatArray(CONFIDENCE_SCORES, it) }
            })
            assertTrue(engine.isDestroyed)
        }
        respond(arrayListOf("yes", "no"), floatArrayOf(.83f, .82f))
        respond(arrayListOf("हाँ", "नहीं"))
        respond(arrayListOf("yes"), floatArrayOf(.1f))
        respond(arrayListOf())
        verify(listener, times(3)).onFailure(SpeechFailure.UNCERTAIN)
        verify(listener).onFailure(SpeechFailure.NO_SPEECH)
        verifyNoMoreInteractions(listener)
        respond(arrayListOf("yes"))
        verify(listener).onResult("yes")
    }

    @Test fun translatesEngineErrorsAndIgnoresPartialResults() {
        installService()
        val cases = mapOf(
            android.speech.SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS to SpeechFailure.PERMISSION,
            android.speech.SpeechRecognizer.ERROR_NO_MATCH to SpeechFailure.NO_SPEECH,
            android.speech.SpeechRecognizer.ERROR_SPEECH_TIMEOUT to SpeechFailure.NO_SPEECH,
            android.speech.SpeechRecognizer.ERROR_NETWORK_TIMEOUT to SpeechFailure.TIMEOUT,
            android.speech.SpeechRecognizer.ERROR_NETWORK to SpeechFailure.NETWORK,
            android.speech.SpeechRecognizer.ERROR_RECOGNIZER_BUSY to SpeechFailure.BUSY,
            android.speech.SpeechRecognizer.ERROR_SERVER to SpeechFailure.UNAVAILABLE
        )
        for ((code, failure) in cases) {
            val callback = mock(SpeechResultListener::class.java)
            recognizer.startListening(callback)
            shadowOf(Looper.getMainLooper()).idle()
            val engine = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
            engine.triggerOnPartialResults(Bundle().apply {
                putStringArrayList(RESULTS_RECOGNITION, arrayListOf("yes"))
            })
            verifyNoInteractions(callback)
            engine.triggerOnEndOfSpeech()
            engine.triggerOnError(code)
            verify(callback).onTranscribing()
            verify(callback).onFailure(failure)
            verifyNoMoreInteractions(callback)
            assertTrue(engine.isDestroyed)
        }
    }
}
