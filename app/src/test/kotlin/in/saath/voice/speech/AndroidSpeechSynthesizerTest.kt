package `in`.saath.voice.speech

import android.content.Context
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import `in`.saath.voice.backend.BackendClient
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.language.Language
import `in`.saath.voice.language.LanguageManager
import java.util.Locale
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowTextToSpeech

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AndroidSpeechSynthesizerTest {
    private val app: Context = ApplicationProvider.getApplicationContext()
    private val listener = mock(SpeechResultListener::class.java)

    @Test fun languageChangesApplyToExistingProviderAndCancellationSuppressesLateInit() {
        val config = SpeechConfiguration(app)
        val languages = LanguageManager(app, config)
        val backend = BackendConnectionManager(BackendClient(config), config)
        val provider = SpeechProviderManager.synthesis(app, languages, backend, config)
        assertEquals("android", provider.providerName)

        provider.synthesize("हाँ", listener)
        val first = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
        provider.stop()
        assertTrue(first.isShutdown)
        first.onInitListener.onInit(TextToSpeech.SUCCESS)
        shadowOf(Looper.getMainLooper()).idle()
        verifyNoInteractions(listener)

        val locale = Locale.forLanguageTag("bn-IN")
        languages.setLanguage(Language.BENGALI)
        ShadowTextToSpeech.addLanguageAvailability(locale)
        provider.synthesize("হ্যাঁ", listener)
        val next = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
        next.onInitListener.onInit(TextToSpeech.SUCCESS)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(locale, next.currentLanguage)
        assertEquals("হ্যাঁ", next.lastSynthesizeToFileText)
        val prompt = next.lastSynthesizeToFile
        assertEquals(app.cacheDir, prompt.parentFile)
        provider.stop()
        assertTrue(next.isShutdown)
        assertFalse(prompt.exists())
    }

    @Test fun noEngineReleasesResourcesAndReportsFailure() {
        val provider = AndroidSpeechSynthesizer(app, "hi-IN")
        provider.synthesize("हाँ", listener)
        val tts = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
        tts.onInitListener.onInit(TextToSpeech.ERROR)
        shadowOf(Looper.getMainLooper()).idle()
        verify(listener).onError(anyString())
        assertTrue(tts.isShutdown)
    }
}
