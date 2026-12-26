package `in`.saath.voice.speech

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import java.io.File
import java.nio.file.Files
import java.util.concurrent.CyclicBarrier
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class SpeechAudioTest {
    private val app: Context = ApplicationProvider.getApplicationContext()

    @Test fun startupSweepsNeverDeleteClipsBeingRegisteredOrWritten() = runBlocking {
        val barrier = CyclicBarrier(2)
        val sweep = launch(Dispatchers.IO) {
            repeat(64) {
                barrier.await(5, TimeUnit.SECONDS)
                SpeechAudio.cleanup(app)
            }
        }
        val clips = mutableListOf<File>()
        try {
            repeat(64) {
                barrier.await(5, TimeUnit.SECONDS)
                clips += inputClip(app)
            }
            sweep.join()
            clips.forEach { file ->
                assertTrue(SpeechAudio.owns(app, file))
                assertArrayEquals(silentWav(), file.readBytes())
            }
        } finally {
            sweep.cancel()
            clips.forEach(SpeechAudio::discard)
        }
    }

    @Test fun startupRemovesOrphanedCaptureUploadAndPromptFilesOnly() {
        val current = inputClip(app)
        val directory = requireNotNull(current.parentFile)
        val abandoned = listOf(directory, app.cacheDir).flatMap { parent ->
            listOf("saath_input_11.wav", "saath_input_22.wav", "saath_tts_33.wav", "saath_bulbul_44.wav")
                .map { name -> File(parent, name).apply { writeBytes(silentWav()) } }
        }
        val unrelated = listOf(
            File(app.cacheDir, "other.wav"),
            File(directory, "saath_input_manual.wav"),
            File(directory, "saath_tts_33.dat")
        ).onEach { it.writeText("preserved") }
        val link = File(directory, "saath_tts_55.wav")
        Files.createSymbolicLink(link.toPath(), unrelated.first().toPath())
        try {
            SpeechAudio.cleanup(app)
            assertTrue(abandoned.none { it.exists() })
            assertTrue(unrelated.all { it.readText() == "preserved" })
            assertTrue(Files.isSymbolicLink(link.toPath()))
            assertTrue(SpeechAudio.owns(app, current))
            assertTrue(current.exists())
            SpeechAudio.delete(app, unrelated.last())
            assertTrue(unrelated.last().exists())
            SpeechAudio.discard(current)
            assertFalse(current.exists())
            assertFalse(SpeechAudio.owns(app, current))
        } finally {
            SpeechAudio.discard(current)
            link.delete()
            (unrelated + abandoned).forEach(File::delete)
        }
    }
}
