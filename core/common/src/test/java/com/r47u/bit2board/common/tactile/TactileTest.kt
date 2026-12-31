package com.r47u.bit2board.common.tactile

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.abs

class TactileTest {

    @Test
    fun `all profiles round trip by id`() {
        KeycapProfile.entries.forEach {
            assertEquals(it, KeycapProfile.fromId(it.id))
        }
        LightingMode.entries.forEach {
            assertEquals(it, LightingMode.fromId(it.id))
        }
        SoundProfile.entries.forEach {
            assertEquals(it, SoundProfile.fromId(it.id))
        }
        assertEquals(9, KeycapProfile.entries.size)
        assertEquals(8, LightingMode.entries.size)
        assertEquals(14, SoundProfile.entries.size) // Off + 13 switch profiles
    }

    @Test
    fun `unknown ids fall back safely`() {
        assertEquals(KeycapProfile.CHICLET, KeycapProfile.fromId("nope"))
        assertEquals(LightingMode.REACTIVE, LightingMode.fromId(null))
        assertEquals(SoundProfile.OFF, SoundProfile.fromId("nope"))
    }

    @Test
    fun `config sanitizes ranges`() {
        val c = TactileConfig(brightness = 4f, speed = 99f, volumePercent = 400)
            .sanitized()
        assertEquals(1f, c.brightness)
        assertEquals(3f, c.speed)
        assertEquals(100, c.volumePercent)
    }

    private fun zeroCrossingRate(pcm: FloatArray): Double {
        var crossings = 0
        for (i in 1 until pcm.size) {
            if ((pcm[i - 1] < 0) != (pcm[i] < 0)) crossings++
        }
        return crossings.toDouble() / pcm.size
    }

    private fun energyAfter(pcm: FloatArray, ms: Int): Double {
        val start = TactileSoundSynth.SAMPLE_RATE * ms / 1000
        var sum = 0.0
        for (i in start until pcm.size) sum += abs(pcm[i].toDouble())
        return sum
    }

    @Test
    fun `every profile renders audible non-clipping pcm`() {
        SoundProfile.entries.filter { it != SoundProfile.OFF }.forEach { profile ->
            val pcm = TactileSoundSynth.render(profile, TactileKeyRole.LETTER)
            val peak = pcm.maxOf { abs(it) }
            assertTrue("$profile peak $peak", peak in 0.2f..1.0f)
        }
        val off = TactileSoundSynth.render(SoundProfile.OFF, TactileKeyRole.LETTER)
        assertTrue(off.all { it == 0f })
    }

    @Test
    fun `space backspace enter are clearly distinct in every profile`() {
        SoundProfile.entries.filter { it != SoundProfile.OFF }.forEach { profile ->
            val space = TactileSoundSynth.render(profile, TactileKeyRole.SPACE)
            val back = TactileSoundSynth.render(profile, TactileKeyRole.BACKSPACE)
            val enter = TactileSoundSynth.render(profile, TactileKeyRole.ENTER)
            val letter = TactileSoundSynth.render(profile, TactileKeyRole.LETTER)
            // Backspace is brighter/higher than space.
            assertTrue(
                "$profile backspace brighter than space",
                zeroCrossingRate(back) > zeroCrossingRate(space)
            )
            // Space rings longer (hollow thock) than backspace's short snap.
            assertTrue(
                "$profile space tail longer than backspace",
                energyAfter(space, 60) > energyAfter(back, 60)
            )
            // Enter differs from both letter and backspace.
            assertTrue(
                "$profile enter distinct",
                abs(zeroCrossingRate(enter) - zeroCrossingRate(back)) > 0.005 ||
                    abs(energyAfter(enter, 60) - energyAfter(letter, 60)) > 1.0
            )
        }
    }

    @Test
    fun `clicky profiles are brighter than linears`() {
        val cream = TactileSoundSynth.render(
            SoundProfile.CREAM_LINEAR, TactileKeyRole.LETTER
        )
        val buckling = TactileSoundSynth.render(
            SoundProfile.BUCKLING_SPRING, TactileKeyRole.LETTER
        )
        assertTrue(zeroCrossingRate(buckling) > zeroCrossingRate(cream))
    }
}
