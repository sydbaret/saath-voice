package `in`.saath.voice.audio

import android.content.Context
import android.media.MediaPlayer
import android.media.AudioManager
import `in`.saath.voice.speech.SpeechAudio
import `in`.saath.voice.speech.silentWav
import org.robolectric.Shadows.shadowOf
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.*
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.mockito.Mockito.*
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowMediaPlayer
import org.robolectric.shadows.util.DataSource

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AudioPlaybackManagerTest {
    private val app: Context = ApplicationProvider.getApplicationContext()
    private val playback = AudioPlaybackManager(app)
    private val listener = mock(AudioPlaybackManager.PlaybackStateListener::class.java)
    private val players = mutableListOf<Pair<MediaPlayer, ShadowMediaPlayer>>()

    @Before fun enablePlaybackInFixture() {
        val system = app.getSystemService(AudioManager::class.java)!!
        system.setStreamVolume(AudioManager.STREAM_MUSIC, 1, 0)
        shadowOf(system).setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
    }

    private fun playClip(): File {
        val clip = SpeechAudio.create(app, "saath_tts_").apply { writeBytes(silentWav()) }
        val source = DataSource.toDataSource(clip.absolutePath)
        ShadowMediaPlayer.addMediaInfo(source, ShadowMediaPlayer.MediaInfo())
        playback.play(clip.absolutePath)
        return clip
    }

    @Test fun repeatedPlaybackReleasesEachPlayerAndIgnoresStaleCompletion() {
        playback.setListener(listener)
        ShadowMediaPlayer.setCreateListener { player, shadow -> players.add(player to shadow) }
        val first = playClip()
        val oldCallback = players[0].second.onCompletionListener
        playback.stop()
        playback.release()
        assertFalse(first.exists())
        playback.setListener(listener)
        val second = playClip()
        oldCallback.onCompletion(players[0].first)
        verify(listener, never()).onPlaybackCompleted()
        assertTrue(second.exists())
        players[1].second.invokePreparedListener()
        players[1].second.invokeCompletionListener()
        verify(listener).onPlaybackCompleted()
        assertFalse(second.exists())
        assertEquals(AudioPlaybackManager.PlaybackState.COMPLETED, playback.currentState)
    }

    @Test fun completionWithoutPlaybackAndDuplicateCallbacksNeverCountAsReadback() {
        playback.setListener(listener)
        ShadowMediaPlayer.setCreateListener { player, shadow -> players.add(player to shadow) }
        val file = playClip()
        val (player, shadow) = players.single()
        val completion = shadow.onCompletionListener
        val prepared = shadow.onPreparedListener
        completion.onCompletion(player)
        prepared.onPrepared(player)
        completion.onCompletion(player)
        verify(listener).onPlaybackError(anyString())
        verify(listener, never()).onPlaybackCompleted()
        assertFalse(file.exists())
    }

    @Test fun mutedStartOrEndOfPlaybackCannotArmAReply() {
        playback.setListener(listener)
        ShadowMediaPlayer.setCreateListener { player, shadow -> players.add(player to shadow) }
        val system = app.getSystemService(AudioManager::class.java)!!
        val originalVolume = system.getStreamVolume(AudioManager.STREAM_MUSIC)
        try {
            for (muteBeforeStart in listOf(true, false)) {
                val file = playClip()
                val (player, shadow) = players.last()
                val completion = shadow.onCompletionListener
                system.setStreamVolume(AudioManager.STREAM_MUSIC, if (muteBeforeStart) 0 else 1, 0)
                shadow.invokePreparedListener()
                if (!muteBeforeStart) assertTrue(player.isPlaying)
                system.setStreamVolume(AudioManager.STREAM_MUSIC, 0, 0)
                completion.onCompletion(player)
                assertFalse(file.exists())
            }
        } finally {
            system.setStreamVolume(AudioManager.STREAM_MUSIC, originalVolume, 0)
        }
        verify(listener, times(2)).onPlaybackError(anyString())
        verify(listener, never()).onPlaybackCompleted()
    }

    @Test fun errorReleasesTheAudioAndDoesNotDeleteFilesOutsideCache() {
        playback.setListener(listener)
        ShadowMediaPlayer.setCreateListener { player, shadow -> players.add(player to shadow) }
        val clip = playClip()
        players.single().second.invokeErrorListener(1, -1)
        assertFalse(clip.exists())
        val other = File.createTempFile("other", ".wav", app.filesDir)
        try {
            playback.play(other.path)
            assertTrue(other.exists())
            verify(listener, times(2)).onPlaybackError(anyString())
            verify(listener, never()).onPlaybackCompleted()
        } finally {
            other.delete()
        }
    }

    @Test fun focusDenialFailsAndSuppressesStaleCompletion() {
        playback.setListener(listener)
        ShadowMediaPlayer.setCreateListener { player, shadow -> players.add(player to shadow) }
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_FAILED)
        val file = playClip()
        val (player, shadow) = players.single()
        val stale = shadow.onCompletionListener
        shadow.invokePreparedListener()
        stale.onCompletion(player)
        verify(listener).onPlaybackError(anyString())
        verify(listener, never()).onPlaybackCompleted()
        assertFalse(file.exists())
        assertEquals(AudioPlaybackManager.PlaybackState.ERROR, playback.currentState)
    }

    @Test fun interruptedPlaybackAbandonsFocusAndDoesNotCompleteAfterward() {
        playback.setListener(listener)
        ShadowMediaPlayer.setCreateListener { player, shadow -> players.add(player to shadow) }
        val audio = shadowOf(app.getSystemService(AudioManager::class.java))
        audio.setNextFocusRequestResponse(AudioManager.AUDIOFOCUS_REQUEST_GRANTED)
        val file = playClip()
        val (player, shadow) = players.single()
        val stale = shadow.onCompletionListener
        shadow.invokePreparedListener()
        val focus = audio.lastAudioFocusRequest
        focus.listener.onAudioFocusChange(AudioManager.AUDIOFOCUS_LOSS_TRANSIENT)
        stale.onCompletion(player)
        verify(listener).onPlaybackError(anyString())
        verify(listener, never()).onPlaybackCompleted()
        assertSame(focus.audioFocusRequest, audio.lastAbandonedAudioFocusRequest)
        assertFalse(file.exists())
        assertEquals(AudioPlaybackManager.PlaybackState.ERROR, playback.currentState)
    }

    @Test fun rejectsAnUnownedFileEvenInTheDedicatedDirectory() {
        playback.setListener(listener)
        val owned = SpeechAudio.create(app, "saath_tts_")
        val other = File.createTempFile("different", ".wav", owned.parentFile)
        try {
            playback.play(other.absolutePath)
            verify(listener).onPlaybackError(anyString())
            assertTrue(other.exists())
        } finally {
            other.delete()
            SpeechAudio.discard(owned)
        }
    }
}
