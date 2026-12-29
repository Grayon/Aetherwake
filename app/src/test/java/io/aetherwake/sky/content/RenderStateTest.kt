package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import io.aetherwake.sky.GameKind
import io.aetherwake.sky.GameObject
import org.junit.Assert.*
import org.junit.Test

class RenderStateTest {
    @Test fun retentionUsesProjectedLengthAndRetiresEveryOldSegmentOnMergeOrRemoval() {
        val game = Game()
        val chain = game.actor(GameKind.CHAIN, 0, .62f, 0f).apply {
            place(0f, 24f, -560f)
            z2 = z
        }
        val chord = ChainChord()
        val chords = mutableListOf(chord)
        val wakes = arrayOfNulls<GameObject>(2)
        val sky = SkyEnvelope()
        val retained = mutableListOf<Int>()
        fun frame(objects: List<GameObject> = listOf(chain)): List<Int> {
            retained.clear()
            sky.update(game, .3f, -.4f, .1f)
            retainActors(objects, wakes, chords, sky, .3f, -.4f, .1f) { retained.add(it) }
            assertSame(chord, chords.single())
            return retained
        }

        // The distant 24 m chord is shorter than 18 m in the rendered sky.
        assertEquals(listOf(chain.id), frame())
        assertTrue(chord.length in 0f..18f)
        chain.z = -80f
        chain.z2 = chain.z
        val split = List(4) { -100_000 - chain.id * 4 - it }
        assertEquals(split, frame())
        assertEquals(24f, chord.length, 0f)
        assertEquals(split, frame())
        chain.y = 18f
        assertEquals(listOf(chain.id), frame())
        chain.y = 18.1f
        assertEquals(split, frame())
        assertTrue(frame(emptyList()).isEmpty())
    }

    @Test fun retentionSkipsOnlyDynamicModelsAndFindsTheOriginalFirstWakePerWing() {
        val effects = setOf(GameKind.BOLT, GameKind.FIREBALL, GameKind.BURST, GameKind.WAKE, GameKind.BEAM)
        val objects = GameKind.entries.map { GameObject(it.ordinal + 200, it, 1f) }
        val delayed = GameObject(300, GameKind.WAKE, 1f, slot = 0).apply { age = -.3f }
        val right = GameObject(301, GameKind.WAKE, 1f, slot = 1)
        val call = GameObject(302, GameKind.WAKE, 1f, slot = 3)
        val pending = GameObject(303, GameKind.SHIP, 1f).apply { age = -.1f }
        val wakes = arrayOfNulls<GameObject>(2)
        val retained = mutableListOf<Int>()
        retainActors(listOf(delayed, call, pending) + objects + right, wakes) { retained.add(it) }
        assertEquals(objects.filter { it.kind !in effects }.map { it.id }, retained)
        assertSame(delayed, wakes[0])
        assertSame(right, wakes[1])
        retainActors(emptyList(), wakes) { fail("nothing to retain") }
        assertTrue(wakes.all { it == null })
    }

    @Test fun positionsAndQuaternionsAreExactAndLocalToTheirOwner() {
        val lamp = VectorState()
        val mast = VectorState()
        var writes = 0
        repeat(5) {
            lamp.write(1f, 2f, 3f) { writes++ }
            mast.write(1f, 2f, 3f) { writes++ }
        }
        assertEquals(2, writes)
        lamp.write(1f, -0f, 3f) { writes++ }
        lamp.write(1f, 0f, 3f) { writes++ }
        lamp.invalidate()
        lamp.write(1f, 0f, 3f) { writes++ }
        assertEquals(5, writes)
        val back = VectorState()
        repeat(3) { back.write(0f, 0f, 0f, 1f) { writes++ } }
        back.write(0f, 0f, 0f, -1f) { writes++ }
        assertEquals(7, writes)
        assertThrows(IllegalStateException::class.java) {
            back.write(0f, 1f, 0f, 0f) { error("setter") }
        }
        back.write(0f, 1f, 0f, 0f) { writes++ }
        assertEquals(8, writes)
    }

    @Test fun probeDependsOnBothRotationsAndRebindingForcesTheFirstWrite() {
        val probe = ProbeOrientation()
        var writes = 0
        fun apply(heading: Float, sky: Float) =
            probe.write(0f, heading, 0f, 1f, sky, 0f, 0f, 1f) { writes++ }
        repeat(3) { apply(0f, 0f) }
        assertEquals(1, writes)
        apply(.3f, 0f)
        apply(.3f, -0f)
        apply(.3f, -0f)
        assertEquals(3, writes)
        probe.invalidate()
        apply(.3f, -0f)
        assertEquals(4, writes)
    }

    @Test fun meridianTakesPrecedenceWithoutComputingAnIntermediateDaylightColor() {
        var daylight = 0
        fun color(horizon: Int, dock: Boolean) = fillColor(horizon, dock, "cool", "meridian") {
            daylight++
            "day"
        }
        assertEquals("meridian", color(8, false))
        assertEquals("meridian", color(8, true))
        assertEquals("cool", color(0, true))
        assertEquals(0, daylight)
        assertEquals("day", color(7, false))
        assertEquals(1, daylight)
    }
}
