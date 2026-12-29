package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class SmoothEmergenceTest {
    private data class Sample(
        val kind: GameKind,
        val slot: Int,
        val x: Float,
        val y: Float,
        val z: Float,
        val size: Float
    ) {
        val distance get() = sqrt(x * x + y * y + z * z).coerceAtLeast(.01f)
        val angularSize get() = size / distance
        val nx get() = x / max(.01f, -z * Game.SLOPE_X)
        val ny get() = y / max(.01f, -z * Game.SLOPE_Y)
        val inForwardCone get() = z < -1f && abs(nx) < 1.55f && abs(ny) < 1.55f
    }

    private val majorKinds = setOf(
        WHALE, SHIP, BOW, STERN, ISLAND, ARCH, ICE, RUIN, CINDER, RAY, ECLIPSE
    )
    private val popCheckedKinds = setOf(
        WHALE, SHIP, RAY, ECLIPSE, ARCH, ISLAND
    )

    private fun isChapterCut(time: Float, dt: Float): Boolean {
        if (time <= dt * 2f) return true
        if (abs(time - Game.DURATION) <= dt * 1.5f) return true
        // Only the 780 s Chapter 8 entry transitions from migrating pod to polar glacier corridor.
        return abs(time - GameChapter.MEMORY.start) <= dt * 1.5f
    }

    @Test fun fullCampaignNeverPopsLargeActorsInForwardConeOrTeleportsMidCue() {
        val g = Game()
        g.start()
        val dt = 1f / 60f
        var prevTime = g.time
        var prev = g.objects.filter { it.kind in majorKinds }
            .associate { it.id to Sample(it.kind, it.slot, it.x, it.y, it.z, it.size) }

        while (!g.menu) {
            g.step(dt, g.demoAimX, g.demoAimY, false, true)
            if (g.menu) break
            val t = g.time
            val cut = isChapterCut(t, dt) || isChapterCut(prevTime, dt)
            val current = g.objects.filter { it.kind in majorKinds }
                .associate { it.id to Sample(it.kind, it.slot, it.x, it.y, it.z, it.size) }

            for ((id, s) in current) {
                val p = prev[id]
                if (p != null) {
                    if (!cut) {
                        val stepDist = sqrt((s.x - p.x).pow(2) + (s.y - p.y).pow(2) + (s.z - p.z).pow(2))
                        assertTrue(
                            "${s.kind}#${s.slot} (id=$id) teleported $stepDist m in 1 frame at t=$t",
                            stepDist <= 18f
                        )
                    }
                } else if (!cut && s.kind in popCheckedKinds) {
                    if (s.inForwardCone) {
                        assertTrue(
                            "${s.kind}#${s.slot} popped into forward view at t=$t with size=${s.size}m at (${s.x}, ${s.y}, ${s.z}), angular=${s.angularSize} rad",
                            s.angularSize <= .20f
                        )
                    }
                }
            }

            for ((id, p) in prev) {
                if (id in current || cut || p.kind !in popCheckedKinds) continue
                // At 489.5 s the 79 m flagship explodes and splits directly into BOW + STERN halves.
                if (p.kind == SHIP && p.slot == 1 && abs(t - 489.5f) < .1f &&
                    current.values.any { it.kind == BOW }
                ) continue
                if (p.z < -1f && abs(p.nx) < 1.45f && abs(p.ny) < 1.45f) {
                    assertTrue(
                        "${p.kind}#${p.slot} vanished abruptly in forward view at t=$t from size=${p.size}m at (${p.x}, ${p.y}, ${p.z}), angular=${p.angularSize} rad",
                        p.angularSize <= .22f
                    )
                }
            }

            prev = current
            prevTime = t
        }
        assertEquals(GamePhase.WON, g.phase)
    }

    @Test fun cloudPassWhaleAndFleetEnterAndExitOutsideForwardFovAtFullScale() {
        val g = Game()
        g.start(GameChapter.PASS)
        val dt = 1f / 60f
        var firstWhale: Sample? = null
        var lastWhale: Sample? = null
        var firstShip: Sample? = null
        var lastShip: Sample? = null

        while (!g.menu && g.time < 124f) {
            g.step(dt, g.demoAimX, g.demoAimY, false, true)
            // Observe both edges of the 84.5–122.5 s crossing, including the approach to the arch.
            if (g.time < 84f) continue
            val w = g.objects.firstOrNull { it.kind == WHALE && it.slot == 0 }
            if (w != null) {
                val s = Sample(w.kind, w.slot, w.x, w.y, w.z, w.size)
                assertEquals(GameKun.LENGTH, w.size, .01f)
                if (firstWhale == null) firstWhale = s
                lastWhale = s
            }
            val sh = g.objects.firstOrNull { it.kind == SHIP && it.slot == 3 }
            if (sh != null) {
                val s = Sample(sh.kind, sh.slot, sh.x, sh.y, sh.z, sh.size)
                if (firstShip == null) firstShip = s
                lastShip = s
            }
        }
        assertNotNull(firstWhale)
        assertNotNull(lastWhale)
        assertNotNull(firstShip)
        assertNotNull(lastShip)
        assertFalse("cloud whale spawned inside forward cone: ${firstWhale!!.nx}", firstWhale.inForwardCone)
        assertFalse("cloud whale vanished inside forward cone: ${lastWhale!!.nx}", lastWhale.inForwardCone)
        assertFalse("cloud convoy ship spawned inside forward cone: ${firstShip!!.nx}", firstShip.inForwardCone)
        assertFalse("cloud convoy ship vanished inside forward cone: ${lastShip!!.nx}", lastShip.inForwardCone)
        assertTrue(firstWhale.nx < -1.60f && lastWhale.nx > 1.62f)
        assertTrue(firstShip.nx < -1.60f && lastShip.nx > 1.62f)
    }

    @Test fun act1WhaleRemainsContinuousWhileSteadyShipsAndLiveChainsRespondToPlayer() {
        val g = Game()
        g.start(GameChapter.ABYSS)
        val dt = 1f / 60f
        var whaleId = -1
        var sawFlagshipFromStart = false
        var maxShipWorldYawDelta = 0f
        var sawHeadingSweepRight = false
        var sawHeadingSweepLeft = false
        var chainsAfterLiberation = 0

        while (!g.menu && g.time < 640f) {
            g.step(dt, g.demoAimX, g.demoAimY, false, true)
            val t = g.time
            val w = g.objects.firstOrNull { it.kind == WHALE && it.slot == 0 }
            assertNotNull("Great Whale disappeared at t=$t", w)
            assertEquals(GameKun.LENGTH, w!!.size, .01f)
            if (whaleId < 0) whaleId = w.id else assertEquals("Whale respawned at t=$t", whaleId, w.id)

            if (t in 163f..170f && g.objects.any { it.kind == SHIP && it.slot == 1 }) {
                sawFlagshipFromStart = true
            }
            if (g.courseHeading > 1.2f) sawHeadingSweepRight = true
            if (g.courseHeading < -1.2f) sawHeadingSweepLeft = true

            // Verify Flagship holds a steady convoy heading (world yaw = ship.yaw - convoyHeading ~ 0)
            // while the wyvern maneuvers around it from starboard (-1.48) under keel to port (+1.48).
            if (t in 360f..485f) {
                val flagship = g.objects.firstOrNull { it.kind == SHIP && it.slot == 1 }
                assertNotNull("Flagship missing at t=$t", flagship)
                val worldYaw = abs(flagship!!.yaw - g.convoyHeading)
                maxShipWorldYawDelta = max(maxShipWorldYawDelta, worldYaw)
            }

            // Once all chains are released and the whale breaches (> 493 s), zero chains stay stuck on it.
            if (t in 493f..630f && g.objects.any { it.kind == CHAIN }) {
                chainsAfterLiberation++
            }
        }
        assertTrue("Flagship must already be visible ahead in convoy from storm entry", sawFlagshipFromStart)
        assertTrue("Wyvern must actively maneuver to starboard and port sides", sawHeadingSweepRight && sawHeadingSweepLeft)
        assertTrue("Flagship spun in world space instead of holding steady course: $maxShipWorldYawDelta rad",
            maxShipWorldYawDelta < .12f)
        assertEquals("Freed whale must carry zero chains after liberation", 0, chainsAfterLiberation)
    }

    @Test fun allFourMajorBossesPeelThroughDistinctArmorLayersBeforeCore() {
        for (chapter in listOf(GameChapter.FURNACE, GameChapter.MEMORY, GameChapter.CURRENT, GameChapter.ECLIPSE)) {
            val g = Game()
            g.start(chapter)
            val next = GameChapter.entries[chapter.ordinal + 1].start
            var sawOuter = false
            var sawInner = false
            var sawCore = false
            while (!g.menu && g.time < next) {
                g.step(1f / 60f, g.demoAimX, g.demoAimY, false, true)
                for (o in g.objects) {
                    if (o.kind == COVER && o.slot == 0 && o.targetable) sawOuter = true
                    if (o.kind == COVER && o.slot == 1 && o.targetable) sawInner = true
                    if (o.kind == CORE && o.slot == 0 && o.targetable) sawCore = true
                }
            }
            assertEquals("Boss chapter $chapter failed", next, g.time, .05f)
            assertTrue("$chapter never exposed outer COVER 0 layer", sawOuter)
            assertTrue("$chapter never exposed inner COVER 1 layer", sawInner)
            assertTrue("$chapter never exposed innermost CORE 0 layer", sawCore)
        }
    }

    @Test fun polarFrontierShipsFreePodAndSkyGateEnterOutsideForwardCone() {
        val g = Game()
        g.start(GameChapter.MEMORY)
        val dt = 1f / 60f
        var sawTwinCorvettes = false
        var sawHighPursuitWithFreeKun = false
        var sawSkyGatePylons = false
        var firstCorvette: Sample? = null
        var firstPursuit: Sample? = null
        var firstGateShip: Sample? = null

        while (!g.menu && g.time < 964.9f) {
            g.step(dt, g.demoAimX, g.demoAimY, false, true)
            val t = g.time
            assertFalse("mid-flight score report must never appear at t=$t", g.showReport)

            val ships = g.objects.filter { it.kind == SHIP }
            if (t in 841f..866.5f) {
                val c = ships.firstOrNull { it.slot == 0 }
                if (c != null && firstCorvette == null) firstCorvette = Sample(c.kind, c.slot, c.x, c.y, c.z, c.size)
                if (ships.any { it.slot == 0 } && ships.any { it.slot == 2 }) sawTwinCorvettes = true
            }
            if (t in 867f..904.5f) {
                val p = ships.firstOrNull { it.slot == 3 }
                if (p != null && firstPursuit == null) firstPursuit = Sample(p.kind, p.slot, p.x, p.y, p.z, p.size)
            }
            if (t in 921f..964.5f) {
                val cmd = ships.firstOrNull { it.slot == 1 }
                if (cmd != null && firstGateShip == null) firstGateShip = Sample(cmd.kind, cmd.slot, cmd.x, cmd.y, cmd.z, cmd.size)
                if (g.bossActive && g.objects.count { it.kind == ANCHOR && it.slot in 0..3 } == 4) {
                    sawSkyGatePylons = true
                }
            }
            if (ships.count { it.slot in 3..4 } == 2 &&
                g.objects.any { it.kind == WHALE && it.slot == 0 } &&
                g.objects.count { it.kind == WHALE && it.slot in 1..3 } == 3
            ) {
                sawHighPursuitWithFreeKun = true
            }
        }
        assertTrue("expected simultaneous twin corvettes in 08 北溟", sawTwinCorvettes)
        assertTrue("expected high-altitude pursuit over free Kun + 3 calves", sawHighPursuitWithFreeKun)
        assertTrue("expected 4 revolving Sky-Gate tether pylons", sawSkyGatePylons)
        assertFalse("twin corvette popped inside forward cone", firstCorvette!!.inForwardCone)
        assertFalse("pursuit ship popped inside forward cone", firstPursuit!!.inForwardCone)
        assertFalse("Sky-Gate command ship popped inside forward cone", firstGateShip!!.inForwardCone)
    }
}
