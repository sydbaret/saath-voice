package `in`.saath.voice.speech

import android.content.ComponentName
import android.content.Context
import android.content.IntentFilter
import android.os.Bundle
import android.os.Looper
import android.speech.RecognitionService
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer.RESULTS_RECOGNITION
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
        recognizer.startListening(listener)
        verify(listener).onError(anyString())
        assertNull(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
    }

    @Test fun sendsLanguageAndDestroysRecognizerOnCompletionAndStop() {
        val services = shadowOf(app.packageManager)
        val component = ComponentName(app.packageName, "TestRecognizer")
        services.addServiceIfNotPresent(component)
        services.addIntentFilterForService(component, IntentFilter(RecognitionService.SERVICE_INTERFACE))
        assertTrue(recognizer.isAvailable)
        recognizer.setLanguage("bn-IN")
        recognizer.startListening(listener)
        shadowOf(Looper.getMainLooper()).idle()
        val first = shadowOf(ShadowSpeechRecognizer.getLatestSpeechRecognizer())
        assertEquals("bn-IN", first.lastRecognizerIntent.getStringExtra(RecognizerIntent.EXTRA_LANGUAGE))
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
}
