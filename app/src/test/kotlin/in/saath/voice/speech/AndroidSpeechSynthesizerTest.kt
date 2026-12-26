package `in`.saath.voice.speech

import android.content.Context
import android.media.AudioFormat
import android.os.Looper
import android.speech.tts.TextToSpeech
import androidx.test.core.app.ApplicationProvider
import `in`.saath.voice.backend.BackendClient
import `in`.saath.voice.backend.BackendConnectionManager
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.language.Language
import `in`.saath.voice.language.LanguageManager
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.Locale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.StandardTestDispatcher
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
        assertTrue(SpeechAudio.owns(app, prompt))
        assertEquals(app.cacheDir, prompt.parentFile?.parentFile)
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
        verify(listener).onFailure(SpeechFailure.PLAYBACK)
        assertTrue(tts.isShutdown)
    }

    @Test fun stalledEngineTimesOutOnceAndStaleInitCannotStartIt() {
        val provider = AndroidSpeechSynthesizer(app, "hi-IN")
        provider.synthesize("हाँ", listener)
        val tts = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
        shadowOf(Looper.getMainLooper()).idleFor(10, java.util.concurrent.TimeUnit.SECONDS)
        verify(listener).onFailure(SpeechFailure.TIMEOUT)
        assertTrue(tts.isShutdown)
        tts.onInitListener.onInit(TextToSpeech.SUCCESS)
        shadowOf(Looper.getMainLooper()).idle()
        verifyNoMoreInteractions(listener)
    }

    private fun render(): ShadowTextToSpeech {
        ShadowTextToSpeech.addLanguageAvailability(Locale.forLanguageTag("hi-IN"))
        AndroidSpeechSynthesizer(app, "hi-IN", Dispatchers.Unconfined).synthesize("हाँ", listener)
        val tts = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
        tts.onInitListener.onInit(TextToSpeech.SUCCESS)
        shadowOf(Looper.getMainLooper()).idle()
        return tts
    }

    @Test fun emptySynthesisDeletesTheFileAndSignalsOnlyOnce() {
        val tts = render()
        val file = tts.lastSynthesizeToFile
        file.writeBytes(byteArrayOf())
        val progress = tts.utteranceProgressListener
        progress.onDone("1")
        progress.onError("1", TextToSpeech.ERROR)
        shadowOf(Looper.getMainLooper()).idleFor(11, java.util.concurrent.TimeUnit.SECONDS)
        verify(listener).onFailure(SpeechFailure.PLAYBACK)
        verifyNoMoreInteractions(listener)
        assertFalse(file.exists())
        assertTrue(tts.isShutdown)
    }

    @Test fun repeatedInitializationCannotReplaceTheFileAndInterruptedSynthesisCannotComplete() {
        val tts = render()
        val file = tts.lastSynthesizeToFile
        tts.onInitListener.onInit(TextToSpeech.SUCCESS)
        shadowOf(Looper.getMainLooper()).idle()
        assertEquals(file, tts.lastSynthesizeToFile)
        file.writeBytes(silentWav())
        val progress = tts.utteranceProgressListener
        progress.onStop("1", true)
        progress.onDone("1")
        shadowOf(Looper.getMainLooper()).idleFor(11, java.util.concurrent.TimeUnit.SECONDS)
        verify(listener).onFailure(SpeechFailure.PLAYBACK)
        verifyNoMoreInteractions(listener)
        assertFalse(file.exists())
        assertTrue(tts.isShutdown)
    }

    @Test fun successForAnotherUtteranceDoesNotEnablePlayback() {
        val tts = render()
        val file = tts.lastSynthesizeToFile
        file.writeBytes(silentWav())
        tts.utteranceProgressListener.onDone("unrelated")
        shadowOf(Looper.getMainLooper()).idle()
        verify(listener).onFailure(SpeechFailure.PLAYBACK)
        verifyNoMoreInteractions(listener)
        assertFalse(file.exists())
        assertTrue(tts.isShutdown)
    }

    @Test fun reportedDigitalSilenceCannotBeASuccessfulReadback() {
        val tts = render()
        val file = tts.lastSynthesizeToFile
        file.writeBytes(silentWav())
        val progress = tts.utteranceProgressListener
        progress.onBeginSynthesis("1", 16_000, AudioFormat.ENCODING_PCM_16BIT, 1)
        progress.onAudioAvailable("1", ByteArray(1600))
        progress.onDone("1")
        shadowOf(Looper.getMainLooper()).idle()
        verify(listener).onFailure(SpeechFailure.PLAYBACK)
        verifyNoMoreInteractions(listener)
        assertFalse(file.exists())
        assertTrue(tts.isShutdown)
    }

    @Test fun silentFileFailsEvenWhenEngineOmitsPcmCallbacks() {
        val tts = render()
        val file = tts.lastSynthesizeToFile
        file.writeBytes(silentWav())
        tts.utteranceProgressListener.onDone("1")
        shadowOf(Looper.getMainLooper()).idle()
        verify(listener).onFailure(SpeechFailure.PLAYBACK)
        verifyNoMoreInteractions(listener)
        assertFalse(file.exists())
        assertTrue(tts.isShutdown)
    }

    @Test fun signalReportedByEngineCannotOverrideSilentOutputFile() {
        val tts = render()
        val file = tts.lastSynthesizeToFile
        file.writeBytes(silentWav())
        val progress = tts.utteranceProgressListener
        progress.onBeginSynthesis("1", 16_000, AudioFormat.ENCODING_PCM_16BIT, 1)
        progress.onAudioAvailable("1", byteArrayOf(0, 1))
        progress.onDone("1")
        shadowOf(Looper.getMainLooper()).idle()
        verify(listener).onFailure(SpeechFailure.PLAYBACK)
        verifyNoMoreInteractions(listener)
        assertFalse(file.exists())
        assertTrue(tts.isShutdown)
    }

    @Test fun cancellationDuringFileValidationCannotPublishAStaleReadback() {
        val io = StandardTestDispatcher()
        ShadowTextToSpeech.addLanguageAvailability(Locale.forLanguageTag("hi-IN"))
        val provider = AndroidSpeechSynthesizer(app, "hi-IN", io)
        provider.synthesize("हाँ", listener)
        val tts = shadowOf(ShadowTextToSpeech.getLastTextToSpeechInstance())
        val main = shadowOf(Looper.getMainLooper())
        tts.onInitListener.onInit(TextToSpeech.SUCCESS)
        main.idle()
        val file = tts.lastSynthesizeToFile
        file.writeBytes(promptWav())
        tts.utteranceProgressListener.onDone("1")
        main.idle()
        assertTrue(SpeechAudio.owns(app, file))
        provider.stop()
        io.scheduler.advanceUntilIdle()
        main.idleFor(11, java.util.concurrent.TimeUnit.SECONDS)
        verifyNoInteractions(listener)
        assertFalse(file.exists())
        assertTrue(tts.isShutdown)
    }

    @Test fun validFileStillWorksWhenEngineOmitsPcmCallbacks() {
        val tts = render()
        val file = tts.lastSynthesizeToFile
        try {
            file.writeBytes(promptWav())
            tts.utteranceProgressListener.onDone("1")
            shadowOf(Looper.getMainLooper()).idle()
            verify(listener).onResult(file.absolutePath)
            verifyNoMoreInteractions(listener)
            assertTrue(SpeechAudio.owns(app, file))
            assertTrue(tts.isShutdown)
        } finally {
            SpeechAudio.discard(file)
        }
    }

    @Test fun localEnginePcmVariantsCheckSilenceWithoutWideningTheBridgeProfile() {
        val file = SpeechAudio.create(app, "saath_tts_")
        try {
            for (bits in listOf(8, 16, 32)) {
                val samples = silentWav(40)
                val wav = ByteBuffer.wrap(samples).order(ByteOrder.LITTLE_ENDIAN)
                val frameBytes = 2 * bits / 8
                wav.putShort(20, if (bits == 32) 3 else 1)
                wav.putShort(22, 2)
                wav.putInt(28, frameBytes * 16_000)
                wav.putShort(32, frameBytes.toShort())
                wav.putShort(34, bits.toShort())
                if (bits == 8) samples.fill(Byte.MIN_VALUE, 44)
                if (bits == 32) wav.putFloat(44, -0.0f)
                file.writeBytes(samples)
                assertFalse(validAndroidPrompt(file))
                if (bits == 32) wav.putFloat(44, 0.25f) else samples[44] = 4
                file.writeBytes(samples)
                assertTrue(validAndroidPrompt(file))
                assertThrows(SpeechException::class.java) { validatePromptWav(samples, requireSignal = true) }
            }
        } finally {
            SpeechAudio.discard(file)
        }
    }

    @Test fun playbackTakesOwnershipBeforeTheWatchdogCanFire() {
        val tts = render()
        val file = tts.lastSynthesizeToFile
        try {
            val pcm = promptWav()
            file.writeBytes(pcm)
            tts.utteranceProgressListener.onBeginSynthesis("1", 16_000, AudioFormat.ENCODING_PCM_16BIT, 1)
            tts.utteranceProgressListener.onAudioAvailable("1", pcm.copyOfRange(44, pcm.size))
            tts.utteranceProgressListener.onDone("1")
            shadowOf(Looper.getMainLooper()).idleFor(11, java.util.concurrent.TimeUnit.SECONDS)
            verify(listener).onResult(file.absolutePath)
            verifyNoMoreInteractions(listener)
            assertTrue(SpeechAudio.owns(app, file))
            assertTrue(tts.isShutdown)
        } finally {
            SpeechAudio.discard(file)
        }
    }
}
