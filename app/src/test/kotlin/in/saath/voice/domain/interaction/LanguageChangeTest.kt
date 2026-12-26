package `in`.saath.voice.domain.interaction
import `in`.saath.voice.config.SpeechConfiguration
import `in`.saath.voice.domain.Contact
import `in`.saath.voice.domain.command.CommandParser
import `in`.saath.voice.domain.interaction.ContactNavigation
import `in`.saath.voice.domain.interaction.VoiceInteractionManager
import `in`.saath.voice.domain.interaction.VoiceOwner
import `in`.saath.voice.audio.AudioPlaybackManager
import `in`.saath.voice.domain.interaction.ElapsedClock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.runner.RunWith
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.mockito.Mockito.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class LanguageChangeTest {
    private val app = org.robolectric.RuntimeEnvironment.getApplication()
    private val config = SpeechConfiguration(app)
    private val language = `in`.saath.voice.language.LanguageManager(app, config)
    private val backend = mock(`in`.saath.voice.backend.BackendConnectionManager::class.java)
    private val navigation = mock(ContactNavigation::class.java)
    private val synthesis = mock(`in`.saath.voice.speech.SpeechSynthesisProvider::class.java)
    private val recognition = mock(`in`.saath.voice.speech.SpeechRecognizer::class.java)
    @Before
    fun setUp() {
        Dispatchers.setMain(UnconfinedTestDispatcher())
    }
    @After
    fun tearDown() = Dispatchers.resetMain()
    @Test
    fun isIdleReturnsTrueWhenStateIdle() = runTest {
        val manager = VoiceInteractionManager(
            app, recognition, mock(CommandParser::class.java),
            navigation, synthesis, config,
            mock(AudioPlaybackManager::class.java),
            mock(ElapsedClock::class.java),
            mock(kotlinx.coroutines.CoroutineDispatcher::class.java),
            backend, VoiceOwner()
        )
        assertTrue(manager.isIdle())
    }
    @Test
    fun setLanguageCancelsWhenNotIdle() = runTest {
        val manager = VoiceInteractionManager(
            app, recognition, mock(CommandParser::class.java),
            navigation, synthesis, config,
            mock(AudioPlaybackManager::class.java),
            mock(ElapsedClock::class.java),
            mock(kotlinx.coroutines.CoroutineDispatcher::class.java),
            backend, VoiceOwner()
        )
        manager.start()
        manager.setLanguage("hi")
        assertEquals("hi-IN", config.getLanguageCode())
    }
    @Test
    fun setLanguageUpdatesConfig() = runTest {
        val manager = VoiceInteractionManager(
            app, recognition, mock(CommandParser::class.java),
            navigation, synthesis, config,
            mock(AudioPlaybackManager::class.java),
            mock(ElapsedClock::class.java),
            mock(kotlinx.coroutines.CoroutineDispatcher::class.java),
            backend, VoiceOwner()
        )
        manager.setLanguage("bn")
        assertEquals("bn-IN", config.getLanguageCode())
    }
}
