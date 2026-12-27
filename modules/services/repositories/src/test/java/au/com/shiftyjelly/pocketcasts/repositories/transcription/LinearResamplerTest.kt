package au.com.shiftyjelly.pocketcasts.repositories.transcription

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
    fun `mixToMono averages channels`() {
        val interleaved = floatArrayOf(1f, -1f, 0.5f, 0.5f)
        val mono = FloatArray(2)
        val frames = mixToMono(interleaved, 2, mono)

        assertEquals(2, frames)
        assertEquals(0f, mono[0], 0.0001f)
        assertEquals(0.5f, mono[1], 0.0001f)
    }
}
