package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import io.aetherwake.sky.GamePhase
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.abs

class SkyPassageTest {
    @Test fun skyTimelineCrossfadesContinuouslyWithoutSingleFrameHardCuts() {
        var prev = SkyTimeline.sample(0f, GamePhase.DAWN)
        var crossfadeFrames = 0
        val step = .05f
        var t = step
        while (t <= Game.DURATION) {
            val cur = SkyTimeline.sample(t, GamePhase.DAWN)
            if (cur.secondary >= 0) {
                crossfadeFrames++
                assertTrue("mix out of range at $t: ${cur.mix}", cur.mix in 0f..1f)
            }
            // Whenever the active primary sky changes, the previous frame must have been
            // completing a crossfade into it (mix > 0.95), never a sudden 1-frame snap.
            if (cur.primary != prev.primary) {
                assertEquals("sky hard-cut at t=$t: ${prev.primary} -> ${cur.primary}", cur.primary, prev.secondary)
                assertTrue("sky snapped before blend finished at t=$t: mix=${prev.mix}", prev.mix >= .95f)
            }
            if (cur.secondary >= 0 && prev.secondary == cur.secondary) {
                assertTrue("blend jumped at t=$t: ${prev.mix} -> ${cur.mix}", abs(cur.mix - prev.mix) < .03f)
            }
            prev = cur
            t += step
        }
        assertTrue("expected multi-second sky crossfade coverage across all biomes", crossfadeFrames > 2500)
        // Verify no hard sky cut during harbour pass (14..24 s), stone arch (99..105 s), or Mirror Sea entry (997 s).
        assertEquals(0, SkyTimeline.sample(18f, GamePhase.DAWN).primary)
        assertEquals(-1, SkyTimeline.sample(18f, GamePhase.DAWN).secondary)
        assertEquals(1, SkyTimeline.sample(101f, GamePhase.DAWN).primary)
        assertEquals(-1, SkyTimeline.sample(101f, GamePhase.DAWN).secondary)
        assertEquals(4, SkyTimeline.sample(997f, GamePhase.ICEBOUND).primary)
        assertEquals(-1, SkyTimeline.sample(997f, GamePhase.ICEBOUND).secondary)
    }

    @Test fun sunBloomProjectsStrictlyInsideSkyDomeAndBlendsSmoothlyAcrossSunrise() {
        val frame = SunBloomFrame()
        val idx = SunBloomFrame.buildIndices()
        assertTrue(idx.isNotEmpty())
        assertTrue(idx.all { (it.toInt() and 0xFFFF) < SunBloomFrame.VERTICES })

        // Blazing sunrise (sky 3) looking toward the baked sun direction (+0.13, +0.123, -1).
        assertTrue(frame.update(3, -1, 0f, .13f, .123f, -1f, .13f, .123f, -1f, .13f, .123f, -1f, 554f, 0f, 1f))
        assertTrue("expected HDR gain > 1.5 at sunrise, got ${frame.gain}", frame.gain > 1.5f)
        for (i in 0 until SunBloomFrame.VERTICES) {
            val r = kotlin.math.sqrt(frame.x[i] * frame.x[i] + frame.y[i] * frame.y[i] + frame.z[i] * frame.z[i])
            assertEquals("vertex $i off 380m sphere", SunBloomFrame.SPHERE_RADIUS, r, .05f)
        }
        val directGain = frame.gain

        // Turning away from the sun softens optical exposure boost smoothly.
        assertTrue(frame.update(3, -1, 0f, .13f, .123f, -1f, .13f, .123f, -1f, -.75f, 0f, -1f, 554f, 0f, 1f))
        assertTrue("direct gaze should produce higher HDR boost than peripheral", directGain > frame.gain)

        // Smooth storm (2) -> sunrise (3) crossfade locks center directly onto sunrise (+0.13, +0.123, -1)
        // rather than sliding sideways from storm (-0.46, +0.39, -1), and ramps gain monotonically.
        assertFalse(frame.update(2, -1, 0f, -.46f, .39f, -1f, -.46f, .39f, -1f, 0f, 0f, -1f, 530f, 0f, .7f))
        var prevGain = 0f
        for (step in 1..10) {
            val m = step / 10f
            assertTrue(frame.update(2, 3, m, -.46f, .39f, -1f, .13f, .123f, -1f, 0f, 0f, -1f, 540f + step, 0f, 1f))
            assertTrue("sun bloom center drifted left of sunrise at mix=$m: x=${frame.x[0]}", frame.x[0] > 40f)
            if (step > 1) assertTrue("non-monotonic gain at mix=$m", frame.gain >= prevGain - 1e-4f)
            prevGain = frame.gain
        }

        // Underwater trench (sky 5) disables solar bloom cleanly.
        assertFalse(frame.update(5, -1, 0f, .37f, .68f, -1f, .37f, .68f, -1f, 0f, 0f, -1f, 1250f, 0f, .8f))
    }
}
