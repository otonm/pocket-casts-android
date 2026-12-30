package com.pocketcasts.whisper

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SupportsArmV82Test {
    private fun core(features: String) = "processor\t: 0\nBICore\t: architectural r0p1\nFeatures\t: $features\n"

    private val pixelLike =
        core("fp asimd evtstrm aes pmull sha1 sha2 crc32 cpuid fphp asimdhp asimddp") +
            core("fp asimd evtstrm aes pmull sha1 sha2 crc32 cpuid fphp asimdhp asimddp") +
            core("fp asimd evtstrm aes pmull sha1 sha2 crc32 cpuid fphp asimdhp asimddp")

    @Test
    fun `all cores with fphp asimdhp asimddp is supported`() {
        assertTrue(supportsArmV82(pixelLike))
    }

    @Test
    fun `one core lacking asimddp is not supported`() {
        val mixed = pixelLike + core("fp asimd evtstrm aes pmull sha1 sha2 crc32 cpuid fphp asimdhp")
        assertFalse(supportsArmV82(mixed))
    }

    @Test
    fun `old armv8_0 cores are not supported`() {
        assertFalse(supportsArmV82(core("fp asimd evtstrm aes pmull sha1 sha2 crc32")))
    }

    @Test
    fun `x86 with flags lines is not supported`() {
        val x86 = "processor\t: 0\nvendor_id\t: GenuineIntel\nflags\t\t: fpu vme de aes sse4_2 avx2\n"
        assertFalse(supportsArmV82(x86))
    }

    @Test
    fun `empty cpuinfo is not supported`() {
        assertFalse(supportsArmV82(""))
    }

    @Test
    fun `similar but different tokens do not count`() {
        assertFalse(supportsArmV82(core("fp asimd evtstrm xfphp asimdhp asimddp")))
    }
}
