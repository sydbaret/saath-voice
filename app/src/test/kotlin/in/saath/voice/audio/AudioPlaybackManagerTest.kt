package `in`.saath.voice.audio

import android.content.Context
import android.media.MediaPlayer
import androidx.test.core.app.ApplicationProvider
import java.io.File
import org.junit.Assert.*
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

    private fun playClip(): File {
        val clip = File.createTempFile("prompt", ".wav", app.cacheDir)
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
        val second = playClip()
        oldCallback.onCompletion(players[0].first)
        verify(listener, never()).onPlaybackCompleted()
        assertTrue(second.exists())
        players[1].second.invokeCompletionListener()
        verify(listener).onPlaybackCompleted()
        assertFalse(second.exists())
        assertEquals(AudioPlaybackManager.PlaybackState.COMPLETED, playback.currentState)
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
}
