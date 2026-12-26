package `in`.saath.voice.speech

import android.content.Context
import java.io.File

/** Generate a valid, silent mono PCM recording without using the device microphone. */
fun silentWav(samples: Int = 800, rate: Int = 16_000) =
    wavHeader(rate, samples * 2) + ByteArray(samples * 2)

/** Synthetic PCM with a nonzero signal. No speech or device audio is used. */
fun promptWav() = silentWav().apply { this[45] = 1 }

fun inputClip(context: Context): File = SpeechAudio.create(context, "saath_input_").apply {
    writeBytes(silentWav())
}
