package `in`.saath.voice.speech

import androidx.annotation.StringRes
import `in`.saath.voice.R
import java.io.IOException
import java.io.InterruptedIOException
import java.util.concurrent.CancellationException
import kotlinx.coroutines.TimeoutCancellationException

/** Public recovery messages never include service payloads, credentials or provider exception text. */
enum class SpeechFailure(@get:StringRes val message: Int) {
    NO_SPEECH(R.string.speech_no_words),
    PERMISSION(R.string.str_microphone_required),
    UNAVAILABLE(R.string.voice_engine_missing),
    RECONNECT(R.string.speech_reconnect),
    CREDITS(R.string.speech_credits),
    ACCESS(R.string.speech_access),
    LOCAL_LIMIT(R.string.speech_local_limit),
    VENDOR_LIMIT(R.string.speech_vendor_limit),
    TIMEOUT(R.string.speech_timeout),
    TOO_LARGE(R.string.speech_too_large),
    INPUT_REJECTED(R.string.speech_input_rejected),
    INVALID_RESPONSE(R.string.speech_bad_response),
    NETWORK(R.string.speech_network),
    PLAYBACK(R.string.speech_playback),
    DISCONNECTED(R.string.speech_disconnected),
    BUSY(R.string.speech_busy),
    UNCERTAIN(R.string.speech_uncertain);

    companion object {
        @JvmStatic
        fun from(error: Throwable): SpeechFailure {
            var cause: Throwable? = error
            repeat(8) {
                when (val problem = cause) {
                    null -> return NETWORK
                    is SpeechException -> return problem.failure
                    is TimeoutCancellationException, is InterruptedIOException -> return TIMEOUT
                    is CancellationException, is InterruptedException -> return DISCONNECTED
                    else -> cause = problem.cause
                }
            }
            return NETWORK
        }
    }
}

class SpeechException(val failure: SpeechFailure) : IOException(failure.name)
