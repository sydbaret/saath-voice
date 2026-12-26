package `in`.saath.voice.speech

import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

class AudioRecorderTest {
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
