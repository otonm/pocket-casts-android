package au.com.shiftyjelly.pocketcasts.repositories.transcription

/**
 * Linear-interpolation resampler from an arbitrary sample rate to
 * [TARGET_SAMPLE_RATE], streaming buffer by buffer.
 *
 * Carries the fractional read position across buffers so the output stream is
 * continuous; interpolation only ever reads samples inside the current buffer,
 * so no cross-buffer sample carry is needed.
 */
internal class LinearResampler(private val sourceSampleRate: Int) {

    private val step = sourceSampleRate.toDouble() / TARGET_SAMPLE_RATE
    private var carryPos = 0.0

    /** Converts the first [count] samples of [input], invoking [writeS16] per output sample. */
    fun process(input: FloatArray, count: Int, writeS16: (Short) -> Unit) {
        if (sourceSampleRate == TARGET_SAMPLE_RATE) {
            for (index in 0 until count) {
                writeS16(toS16(input[index]))
            }
            return
        }
        var pos = carryPos
        while (pos + 1 < count) {
            val index = pos.toInt()
            val fraction = (pos - index).toFloat()
            val value = input[index] * (1f - fraction) + input[index + 1] * fraction
            writeS16(toS16(value))
            pos += step
        }
        carryPos = pos - count
    }

    private fun toS16(value: Float): Short =
        (value.coerceIn(-1f, 1f) * 32767f).toInt().toShort()

    companion object {
        const val TARGET_SAMPLE_RATE = 16000
    }
}

/** Mixes interleaved channels down to mono. Returns the number of mono frames written. */
internal fun mixToMono(interleaved: FloatArray, channelCount: Int, target: FloatArray): Int {
    val frames = interleaved.size / channelCount
    for (frame in 0 until frames) {
        var sum = 0f
        for (channel in 0 until channelCount) {
            sum += interleaved[frame * channelCount + channel]
        }
        target[frame] = sum / channelCount
    }
    return frames
}