package au.com.shiftyjelly.pocketcasts.repositories.transcription

import kotlin.math.PI
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LinearResamplerTest {

    @Test
    fun `passthrough when rates match`() {
        val resampler = LinearResampler(LinearResampler.TARGET_SAMPLE_RATE)
        val input = floatArrayOf(0f, 0.5f, -0.5f, 1f, -1f)
        val output = mutableListOf<Short>()
        resampler.process(input, input.size) { output.add(it) }

        assertEquals(input.size, output.size)
        assertEquals(0, output[0].toInt())
        assertEquals(16383, output[1].toInt())
        assertEquals(-32767, output[4].toInt())
    }

    @Test
    fun `downsampling 44100 to 16000 preserves duration and endpoints`() {
        val sourceRate = 44100
        val seconds = 1.0
        val size = (sourceRate * seconds).toInt()
        val input = FloatArray(size) { i ->
            // A slow ramp: linear interpolation of a ramp is the ramp itself.
            i.toFloat() / size
        }
        val output = mutableListOf<Short>()
        val resampler = LinearResampler(sourceRate)
        resampler.process(input, input.size) { output.add(it) }

        val expectedCount = (LinearResampler.TARGET_SAMPLE_RATE * seconds).toInt()
        // Streaming carry may emit one sample more or fewer at the edges.
        assertTrue("expected ~$expectedCount samples, got ${output.size}", kotlin.math.abs(output.size - expectedCount) <= 1)
        assertEquals(0, output.first().toInt())
        // Last output sample interpolates close to the last input value.
        assertTrue(output.last().toInt() in 32700..32767)
    }

    @Test
    fun `streaming across buffers is continuous`() {
        val resampler = LinearResampler(44100)
        val first = FloatArray(1000) { it.toFloat() / 1000 }
        val second = FloatArray(1000) { (1000 + it).toFloat() / 2000 }
        val output = mutableListOf<Short>()
        resampler.process(first, first.size) { output.add(it) }
        val firstBufferCount = output.size
        resampler.process(second, second.size) { output.add(it) }

        assertTrue(firstBufferCount in 360..366)
        assertTrue(output.size in 720..733)
        // No NaN/garbage: every sample within range.
        assertTrue(output.all { it.toInt() in -32768..32767 })
    }

    @Test
    fun `48 kHz fed in 1024-sample buffers neither crashes nor loses samples`() {
        val resampler = LinearResampler(48000)
        val buffer = FloatArray(1024) { it.toFloat() / 1024 }
        val output = mutableListOf<Short>()
        repeat(20) {
            resampler.process(buffer, buffer.size) { output.add(it) }
        }

        // 48000/16000 = 3 exactly; 1024-sample buffers end on carryPos = -1,
        // which used to read input[-1] on the next buffer.
        val expected = 20 * 1024 / 3.0
        assertTrue("expected ~$expected samples, got ${output.size}", kotlin.math.abs(output.size - expected) <= 1)
    }

    @Test
    fun `buffered sine matches the single-call sine`() {
        for (sourceRate in listOf(44100, 48000, 24000, 22050)) {
            val total = sourceRate * 2
            val sine = FloatArray(total) { i ->
                sin(2.0 * PI * 220 * i / sourceRate).toFloat() * 0.9f
            }
            val single = mutableListOf<Short>()
            LinearResampler(sourceRate).process(sine, sine.size) { single.add(it) }

            val buffered = mutableListOf<Short>()
            val resampler = LinearResampler(sourceRate)
            var offset = 0
            while (offset < total) {
                val count = minOf(1024, total - offset)
                resampler.process(sine.copyOfRange(offset, offset + count), count) { buffered.add(it) }
                offset += count
            }

            assertEquals("sample count differs at $sourceRate Hz", single.size, buffered.size)
            for (index in single.indices) {
                assertTrue(
                    "sample $index differs at $sourceRate Hz: ${single[index]} vs ${buffered[index]}",
                    kotlin.math.abs(single[index] - buffered[index]) <= 1,
                )
            }
        }
    }

    @Test
    fun `mixToMono averages channels`() {
        val interleaved = floatArrayOf(1f, -1f, 0.5f, 0.5f)
        val mono = FloatArray(2)
        mixToMono(interleaved, 2, 2, mono)

        assertEquals(0f, mono[0], 0.0001f)
        assertEquals(0.5f, mono[1], 0.0001f)
    }

    @Test
    fun `mixToMono mixes only the requested frames of a partly-filled scratch buffer`() {
        // A 16384-value scratch buffer holding just 2 valid stereo frames
        // (1152-frame MP3 buffers are 2304 values); everything past them is stale.
        val interleaved = FloatArray(16384)
        interleaved[0] = 1f
        interleaved[1] = -1f
        interleaved[2] = 0.5f
        interleaved[3] = 0.5f
        interleaved.fill(999f, 4)
        val mono = FloatArray(16384)

        mixToMono(interleaved, 2, 2, mono)

        assertEquals(0f, mono[0], 0.0001f)
        assertEquals(0.5f, mono[1], 0.0001f)
        // Frames past the valid ones must not be touched.
        assertEquals(0f, mono[2], 0.0001f)
        assertEquals(0f, mono[8191], 0.0001f)
    }
}
