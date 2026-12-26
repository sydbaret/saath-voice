package `in`.saath.voice.speech

import `in`.saath.voice.config.SpeechConfiguration
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.mockito.Mockito

class AudioRecorderTest {
    @get:Rule val temporary = TemporaryFolder()

    private fun configuration() = Mockito.mock(SpeechConfiguration::class.java).apply {
        Mockito.`when`(maxDurationMs).thenReturn(30_000)
        Mockito.`when`(maxPauseMs).thenReturn(1_000)
        Mockito.`when`(silenceThreshold).thenReturn(500)
    }

    private class Input(val fill: (ShortArray, Int) -> Int) : PcmInput {
        var started = false
        var closed = false
        override fun start() { started = true }
        override fun read(destination: ShortArray, limit: Int): Int {
            check(started && !closed)
            return fill(destination, limit)
        }
        override fun close() { closed = true }
    }

    @Test fun lateAnswerIsReportedAtItsFirstFrameAndEndsAfterTrailingSilence() = runBlocking {
        var clock = 0L
        val file = temporary.newFile()
        val events = mutableListOf<Long>()
        val mic = Input { samples, _ ->
            clock += 50
            samples[0] = if (clock in 6_000L..6_100L) -700 else 0
            samples[1] = 2000 // A short read must ignore the remainder of the buffer.
            1
        }

        capturePcm(file, configuration(), { mic }, { clock }, onReadyForSpeech = {
            assertTrue(mic.started)
            events += clock
        }) { events += clock }
        assertEquals(listOf(0L, 6_000L), events)
        assertEquals(7_100L, clock)
        assertTrue(mic.closed)
        val wav = file.readBytes()
        assertEquals(44 + 142 * 2, wav.size)
        assertArrayEquals(wavHeader(16_000, 284), wav.copyOfRange(0, 44))
        assertEquals(-700, ByteBuffer.wrap(wav).order(ByteOrder.LITTLE_ENDIAN).getShort(44 + 119 * 2).toInt())
    }

    @Test fun meterCombinesShortReadsIntoFiftyMillisecondWindowsWithoutUsingStaleSamples() = runBlocking {
        var offset = 0
        val mic = Input { samples, _ ->
            // 1 s of input, with deliberate leftovers and reads crossing window boundaries.
            samples.fill(Short.MAX_VALUE)
            repeat(250) { index ->
                samples[index] = when (offset++ / 800) {
                    0 -> 0
                    1 -> -450
                    2 -> Short.MIN_VALUE
                    else -> 0
                }
            }
            250
        }
        val levels = mutableListOf<Float>()
        val config = configuration()
        Mockito.`when`(config.maxDurationMs).thenReturn(1000)
        var starts = 0
        capturePcm(temporary.newFile(), config, { mic }, { 0L }, onInputLevel = levels::add) { starts++ }
        assertEquals(1, starts)
        assertEquals(20, levels.size)
        assertEquals(0f, levels[0])
        assertTrue(levels[1] in 0.3f..0.5f)
        assertEquals(1f, levels[2])
        assertTrue(levels.drop(3).all { it == 0f })
    }

    @Test fun noSpeechOrLostPermissionClosesTheRecorderWithoutReportingAnAnswer() = runBlocking {
        var clock = 0L
        val silent = Input { _, limit -> clock += 500; limit }
        val silence = runCatching {
            capturePcm(temporary.newFile(), configuration(), { silent }, { clock }) { fail() }
        }.exceptionOrNull()
        assertEquals(SpeechFailure.NO_SPEECH, (silence as SpeechException).failure)
        assertTrue(silent.closed)
        assertEquals(30_000L, clock)

        val denied = Input { _, _ -> throw SecurityException() }
        val error = runCatching {
            capturePcm(temporary.newFile(), configuration(), { denied }, { 0L }) { fail() }
        }.exceptionOrNull()
        assertTrue(error is SecurityException)
        assertTrue(denied.closed)
    }

    @Test fun continuousAudioIsCappedAtThirtySecondsEvenIfTheClockDoesNotAdvance() = runBlocking {
        val mic = Input { samples, limit -> samples[0] = 900; limit }
        val file = temporary.newFile()
        var starts = 0
        capturePcm(file, configuration(), { mic }, { 0L }) { starts++ }
        assertEquals(1, starts)
        assertTrue(mic.closed)
        assertEquals(960_044L, file.length())
    }

    @Test fun invalidReadOrUnwritableDestinationStillReleasesTheMicrophone() = runBlocking {
        for (file in listOf(temporary.newFile(), temporary.newFolder())) {
            val mic = Input { _, _ -> -1 }
            val failure = runCatching {
                capturePcm(file, configuration(), { mic }, { 0L }) { fail() }
            }.exceptionOrNull()
            assertTrue(failure is java.io.IOException)
            assertTrue(mic.started)
            assertTrue(mic.closed)
        }
    }

    @Test fun stoppedBlockedReadReleasesMicrophoneBeforeImmediateRestart() = runBlocking {
        val reading = CountDownLatch(1)
        val release = CountDownLatch(1)
        val first = Input { _, _ ->
            reading.countDown()
            release.await(5, TimeUnit.SECONDS)
            fail("The blocking read should be interrupted")
            0
        }
        val config = configuration()
        val original = temporary.newFile()
        val restarted = temporary.newFile()
        val previous = launch(Dispatchers.IO) {
            capturePcm(original, config, { first }, { 0L }) { fail() }
        }
        assertTrue(reading.await(5, TimeUnit.SECONDS))
        previous.cancel()
        var clock = 0L
        val next = Input { samples, limit ->
            samples[0] = 1_000
            clock = 30_000L
            limit
        }
        withTimeout(5_000) {
            capturePcm(restarted, config, {
                assertTrue(first.closed)
                next
            }, { clock }) {}
            previous.join()
        }
        assertTrue(previous.isCancelled)
        assertTrue(next.closed)
        assertEquals(44L + 1600, restarted.length())
    }

    @Test fun limitsRecordedSamplesToTheRequestedDuration() {
        assertEquals(480_000, sampleLimit(16_000, 30_000))
        assertEquals(22_072, sampleLimit(22_050, 1_001))
        assertEquals(2_880_000, sampleLimit(96_000, 30_000))
    }

    @Test fun writesStandardMonoPcmWavHeader() {
        val bytes = wavHeader(16_000, 640)
        val header = ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN)
        assertEquals(44, bytes.size)
        assertEquals("RIFF", String(bytes, 0, 4))
        assertEquals(676, header.getInt(4))
        assertEquals("WAVEfmt ", String(bytes, 8, 8))
        assertEquals(16, header.getInt(16))
        assertEquals(1, header.getShort(20).toInt())
        assertEquals(1, header.getShort(22).toInt())
        assertEquals(16_000, header.getInt(24))
        assertEquals(32_000, header.getInt(28))
        assertEquals(2, header.getShort(32).toInt())
        assertEquals(16, header.getShort(34).toInt())
        assertEquals("data", String(bytes, 36, 4))
        assertEquals(640, header.getInt(40))
    }

    @Test fun considersSigned16BitSamplesOnlyUpToTheReadCount() {
        val samples = shortArrayOf(0, -500, 500, -501, 1024)
        assertFalse(hasSpeech(samples, 3, 500))
        assertTrue(hasSpeech(samples, 4, 500))
        assertTrue(hasSpeech(shortArrayOf(Short.MIN_VALUE), 1, 500))
    }
}
