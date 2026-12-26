package `in`.saath.voice.domain.interaction

import android.content.Context
import `in`.saath.voice.audio.AudioPlaybackManager
import `in`.saath.voice.speech.SpeechAudio
import java.io.File

internal interface PromptAudio {
    fun play(path: String, completed: (Boolean) -> Unit)
    fun discard(path: String)
    fun stop()
    fun release()
}

internal class AndroidPromptAudio(
    private val context: Context,
    private val playback: AudioPlaybackManager
) : PromptAudio {
    override fun play(path: String, completed: (Boolean) -> Unit) {
        // setListener immediately replays the last state, including a replaced prompt's cancellation.
        var attached = false
        playback.setListener(object : AudioPlaybackManager.PlaybackStateListener {
            override fun onStateChanged(state: AudioPlaybackManager.PlaybackState) {
                if (attached && state == AudioPlaybackManager.PlaybackState.CANCELLED) completed(false)
            }
            override fun onPlaybackCompleted() = completed(true)
            override fun onPlaybackError(error: String) = completed(false)
        })
        attached = true
        playback.play(path)
    }

    override fun discard(path: String) = SpeechAudio.delete(context, File(path))

    override fun stop() {
        playback.setListener(null)
        playback.stop()
    }

    override fun release() = playback.release()
}
