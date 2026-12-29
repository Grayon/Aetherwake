package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import io.aetherwake.sky.content.ChainCatenary
import io.aetherwake.sky.content.SkyEnvelope
import io.aetherwake.sky.content.actorBoundRadiusFactor
import io.aetherwake.sky.content.computeParentHullClearDist
import io.aetherwake.sky.content.computeTargetMarkerPose
import io.aetherwake.sky.content.frontClearance
import io.aetherwake.sky.content.skyCoordinate
import io.aetherwake.sky.content.skyEnvelopeFactor
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.*

class ChoreographyIntegrityTest {
    private fun Game.advance() = step(1f / 60f, demoAimX, demoAimY, false, auto = true)

    private fun length(x: Float, y: Float, z: Float) = sqrt(x * x + y * y + z * z)

    // Use the signed screen coordinate so both crossings must make steady forward progress.
    private fun checkCrossing(g: Game, from: Float, to: Float, direction: Float, previous: Float): Float {
        if (g.time < from || g.time > to) {
            assertFalse(g.objects.any { it.kind == WHALE || it.kind == SHIP || it.kind == CHAIN })
            return previous
        }
        val whale = g.objects.single { it.kind == WHALE }
        assertEquals(GameKun.LENGTH, whale.size, 0f)
        val progress = direction * whale.nx
        assertTrue("Reversed crossing at ${g.time}", progress > previous)
        for (kind in listOf(SHIP, CHAIN, ANCHOR)) assertEquals(4, g.objects.count { it.kind == kind })
        for (o in g.objects) {
            if (o.kind != WHALE && o.kind != SHIP) continue
            if (g.time < from + .02f) assertTrue(direction * o.nx < -1.60f)
            if (g.time >= to - .3f) assertTrue(direction * o.nx > 1.62f)
        }
        return progress
    }

    @Test fun prologuePierJumpStaysLockedToDeckAndBanksLeftToChaseDepartedWhale() {
        val g = Game()
        g.start()
        var progress = Float.NEGATIVE_INFINITY
        val dockX = GameFlight.dockX(1f)
        val dockY = GameFlight.dockY(1f)
        val dockZ = GameFlight.dockZ(1f)
        for (frame in 0..45 * 60) {
            if (frame > 0) g.advance()
            val d = g.dragon
            val t = g.time
            progress = checkCrossing(g, .4f, 23.7f, -1f, progress)
            if (t <= 24f) assertEquals(GameFlight.DOCK_SIZE, d.size, 1e-5f)
            if (t in 22.6f..24f) {
                assertTrue(length(d.x - dockX, d.y - dockY, d.z - dockZ) < .02f)
                assertEquals(GameFlight.dockYaw(1f), d.yaw, 1e-5f)
                assertEquals(0f, g.speed, 1e-5f)
            }
            if (frame == 24 * 60 + 6) assertTrue(d.y < dockY - .01f)
            if (frame == 24 * 60 + 36) assertTrue(d.y > dockY + .15f && d.z < dockZ - .10f)
            if (frame == 27 * 60) assertTrue(d.z < dockZ - 1.8f && d.pitch < 0f)
            if (t in 27f..33f) {
                assertTrue("Expected left pursuit at $t", g.courseTurn < -.25f)
                assertTrue(d.roll in .05f.. .85f && d.yaw > 0f)
            }
            if (t in 29f..32f) assertTrue(g.courseTurn < -.35f)
            if (t in 41f..44f) assertTrue(abs(g.courseTurn) < .02f)
        }
        assertTrue(progress > 1.62f)
        assertEquals(GameChapter.PASS, g.chapter)
    }

    @Test fun stoneArchConvoyBanksRightToPursueWhale() {
        val g = Game()
        g.start(GameChapter.PASS)
        var progress = Float.NEGATIVE_INFINITY
        while (g.time < 124f && !g.menu) {
            g.advance()
            progress = checkCrossing(g, 84.5f, 122.5f, 1f, progress)
            if (g.time in 108f..116f) {
                assertTrue("Expected right pursuit at ${g.time}", g.courseTurn > .25f)
                assertTrue(g.dragon.roll in -.85f..-.05f && g.dragon.yaw < 0f)
            }
        }
        assertFalse(g.menu)
        assertTrue(progress > 1.62f)
    }

    // One continuous track per passage. A chapter change alone must not hide a jump
    // on the trench exit or at the handoffs to Mirror Sea and Home.
    private class Passage(
        val kind: GameKind, val slot: Int, val seconds: IntRange, val minSeconds: Int,
        val speedLimit: Double, val angularLimit: Double = Double.POSITIVE_INFINITY,
        val stamp: Int? = null
    ) {
        private var id = -1
        private var lastFrame = -1
        private var x = 0.0
        private var y = 0.0
        private var z = 0.0
        private var pairs = 0

        fun sample(g: Game, frame: Int) {
            if (frame !in seconds.first * 60..seconds.last * 60) return
            val o = g.firstObject {
                it.kind == kind && it.slot == slot && (stamp == null || it.stamp == stamp)
            } ?: return
            // These hulls set fired on their break blast, just before sinking.
            if (kind == SHIP && o.fired != 0) return
            if (kind == WHALE) assertEquals(GameKun.LENGTH, o.size, 0f)
            if (kind == RAY) assertEquals(48f, o.size, 0f)
            val a = o.x.toDouble()
            val b = o.y.toDouble()
            val c = o.z.toDouble()
            if (id < 0) {
                if (kind == JELLY) check(o.size == 10f && o.ny < -1.60f) { "Bell #$slot at ${g.time}" }
                if (kind == COVER) check(o.ny > 1.60f) { "Gate #${o.stamp} at ${g.time}" }
            } else {
                check(o.id == id && frame == lastFrame + 1) { "Interrupted $kind#$slot at ${g.time}" }
                val dx = a - x
                val dy = b - y
                val dz = c - z
                val speed = 60 * sqrt(dx * dx + dy * dy + dz * dz)
                // atan2(|previous × current|, previous · current) resolves even tiny
                // changes of bearing at hundreds of metres without subtracting angles.
                val cx = y * c - z * b
                val cy = z * a - x * c
                val cz = x * b - y * a
                val angle = atan2(sqrt(cx * cx + cy * cy + cz * cz), x * a + y * b + z * c)
                val angular = 60 * Math.toDegrees(angle)
                check(speed <= speedLimit && angular <= angularLimit) {
                    "$kind#$slot at ${g.time} moved $speed m/s and $angular deg/s"
                }
                pairs++
            }
            id = o.id
            lastFrame = frame
            x = a
            y = b
            z = c
        }

        fun verifyCoverage() {
            assertTrue("Only $pairs frame pairs for $kind#$slot in $seconds", pairs >= minSeconds * 60)
        }
    }

    @Test fun megaScaleWhalesShipsAndBossesMoveAtPonderousBelievableSpeeds() {
        // Minimum observed durations keep a missing or truncated entry from passing.
        val passages = arrayOf(
            Passage(WHALE, 0, 0..24, 23, 40.0, 9.5),
            Passage(WHALE, 0, 84..123, 37, 36.0, 7.5),
            Passage(WHALE, 0, 610..780, 169, 30.0),
            Passage(WHALE, 0, 780..964, 63, 30.0),
            Passage(WHALE, 0, 965..997, 31, 32.0),
            Passage(WHALE, 0, 1025..1200, 52, 32.0), // Frost
            Passage(WHALE, 0, 1200..1660, 41, 30.0), // Trench
            Passage(WHALE, 0, 1660..1770, 57, 32.0), // Ash
            Passage(WHALE, 0, 1770..2100, 75, 28.0), // Eclipse and Home
            Passage(SHIP, 0, 126..155, 27, 30.0),
            Passage(SHIP, 0, 841..958, 20, 28.0),
            Passage(SHIP, 2, 841..958, 20, 28.0),
            Passage(SHIP, 3, 841..958, 37, 26.0),
            Passage(SHIP, 4, 841..958, 37, 26.0),
            Passage(SHIP, 1, 841..958, 7, 26.0),
            Passage(COVER, 0, 921..958, 5, 26.0), // Polar gate hub
            Passage(RAY, 0, 1285..1310, 22, 26.0),
            *Array(4) { Passage(SHIP, it + 3, 0..24, 23, 40.0, 9.5) },
            *Array(4) { Passage(SHIP, it + 3, 84..123, 37, 36.0, 7.5) },
            // Both vertical entries originally exceeded 110 m/s. Guard a 2.5× reduction.
            *Array(3) { Passage(JELLY, it + 10, 997..1031, 4, 44.0) },
            *Array(5) { Passage(COVER, 9, 1770..1880, 4, 44.0, stamp = it) }
        )
        val g = Game()
        g.start()
        for (frame in 0..(Game.DURATION * 60).toInt()) {
            if (frame > 0) g.advance()
            if (g.menu) break // The results portrait is not part of the flight.
            for (passage in passages) passage.sample(g, frame)
        }
        assertEquals(GamePhase.WON, g.phase)
        assertEquals(Game.DURATION, g.time, 0f)
        for (passage in passages) passage.verifyCoverage()
    }

    @Test fun ridgeCrossingsFaceTheFlightVectorBeforeTurningBroadside() {
        val g = Game()
        g.start(GameChapter.ABYSS)
        // Undo the pan against a ship travelling down -Z at 24 m/s. Its slight
        // yaw and heave do not affect this horizontal estimate from its pivot.
        fun checkLeg(start: Float, end: Float, side: Float) {
            while (!g.menu && g.time < start) g.advance()
            assertEquals(start, g.time, .02f)
            val ship = g.objects.single { it.kind == SHIP && it.slot == 1 }
            val x = ship.x * cos(g.convoyHeading) - ship.z * sin(g.convoyHeading)
            val z = ship.x * sin(g.convoyHeading) + ship.z * cos(g.convoyHeading)
            val heading = g.convoyHeading
            while (!g.menu && g.time < end) g.advance()
            assertEquals(end, g.time, .02f)
            assertTrue(g.present(ship))
            val dx = x - (ship.x * cos(g.convoyHeading) - ship.z * sin(g.convoyHeading))
            val forward = 24f * (end - start) + ship.x * sin(g.convoyHeading) + ship.z * cos(g.convoyHeading) - z
            val bearing = atan2(dx, forward)
            assertTrue(side * bearing > .35f)
            assertEquals("Crossing at $start", bearing, (heading + g.convoyHeading) * .5f, .17f)
            assertTrue("Slip yaw at $end", side * g.convoySlipYaw < 0f)
            assertTrue("Bank at $end", side * g.convoyTurn > 0f)
        }
        checkLeg(258f, 259f, -1f)
        checkLeg(313f, 314f, 1f)
        checkLeg(317f, 318f, 1f)
    }

    @Test fun convoyFlightDivesToTheEyeAndKeelThenPowersOutOfBoth() {
        val g = Game()
        g.start(GameChapter.ABYSS)
        fun checkPitch(time: Float, low: Float, high: Float) {
            while (!g.menu && g.time < time) g.advance()
            assertEquals(time, g.time, .02f)
            assertTrue("Pitch at $time was ${g.dragon.pitch}", g.dragon.pitch in low..high)
            assertTrue("Mount crossed the sight at $time", g.dragon.y < 0f)
        }
        checkPitch(162f, -.70f, -.43f)
        checkPitch(264f, -.65f, -.15f)
        checkPitch(277f, .25f, .70f)
        assertTrue(g.flap > .65f)
        checkPitch(408f, -.55f, -.20f)
        val diveEffort = g.flap
        checkPitch(411f, -.07f, .07f)
        checkPitch(414f, .20f, .55f)
        assertTrue("Weak keel pull-out: $diveEffort to ${g.flap}", g.flap > .65f && g.flap > diveEffort + .40f)
        checkPitch(500f, .10f, .60f)
        checkPitch(541f, .35f, 1f)
        val adult = g.objects.single { it.kind == WHALE && it.slot == 0 }
        val passage = GameObject(-1, WHALE, GameKun.LENGTH)
        while (!g.menu && g.time < 562f) {
            g.advance()
            if (g.time < 561.5f) continue
            GameOcean.passagePose(passage, g.time)
            assertTrue(g.present(adult))
            assertEquals(passage.x, adult.x, 0f)
            assertEquals(passage.y, adult.y, 0f)
            assertEquals(passage.z, adult.z, 0f)
            assertEquals(passage.pitch, adult.pitch, 0f)
            assertEquals(passage.yaw, adult.yaw, 0f)
            assertEquals(passage.roll, adult.roll, 0f)
        }
        checkPitch(562f, -.10f, .10f)
        assertFalse(g.convoyActive)
        assertEquals(0f, g.convoyPitch, 0f)
        assertEquals(0f, g.convoySlipYaw, 0f)
    }

    @Test fun earlyFurnaceKillLeavesFourVentsAndRupturesUntilTheBreach() {
        val g = Game()
        var releasedAt = Float.POSITIVE_INFINITY
        g.onCue = {
            if (it == GameCue.SNAP && g.sounding?.kind == CORE) releasedAt = g.time
        }
        g.start(GameChapter.FURNACE)
        var ruptures = 0
        var lastRupture = 0f
        var cleared = false
        while (!g.menu && g.time < 489f) {
            g.advance()
            if (g.time < releasedAt) continue
            if (g.time == releasedAt) {
                assertEquals(4, g.objects.count { it.kind == TURRET && it.slot in 12..15 && it.targetable })
            }
            if (!g.cinematic && g.instruction == "熔炉失压崩解 · 巨鲸正从深渊蓄力冲顶") cleared = true
            // Escort drones keep exploding through 483 s. Recover the full
            // diameter from the growing flare to isolate the hull ruptures.
            if (cleared && g.objects.any { it.kind == BURST && it.age < .02f && it.size / sqrt(it.progress) > 7f }) {
                if (ruptures > 0) assertEquals(2.4f, g.time - lastRupture, .5f)
                lastRupture = g.time
                ruptures++
            }
        }
        assertTrue(releasedAt < 480f && cleared)
        assertTrue(ruptures >= 3)
        assertEquals(488.6f, lastRupture, .02f)
    }

    @Test fun whaleRamsTheKeelWhileTheFlagshipStillFillsTheView() {
        val g = Game()
        g.start(GameChapter.FURNACE)
        val nose = GameObject(-1, WAKE, .1f)
        var adultId = -1
        var previousY = 0f
        var contact = false
        while (!g.menu && g.time < 490.5f) {
            g.advance()
            if (g.time < 488f) continue
            val adult = g.objects.single { it.kind == WHALE && it.slot == 0 }
            if (adultId < 0) adultId = adult.id
            else {
                assertEquals(adultId, adult.id)
                val rise = (adult.y - previousY) * 60f
                assertTrue("Breach at ${g.time}: $rise m/s", rise > 40f)
            }
            previousY = adult.y
            if (g.time < 489.5f) {
                val hull = g.objects.single { it.kind == SHIP && it.slot == 1 }
                assertTrue(-hull.z in 45f..58f && hull.y > 3f)
                assertFalse(g.objects.any { it.kind == BOW || it.kind == STERN })
            } else {
                assertFalse(g.objects.any { it.kind == SHIP && it.slot == 1 })
                val bow = g.objects.single { it.kind == BOW }
                val stern = g.objects.single { it.kind == STERN }
                assertTrue(-(bow.z + stern.z) * .5f in 45f..58f && (bow.y + stern.y) * .5f > 3f)
                if (!contact) {
                    assertEquals(489.5f, g.time, .001f)
                    // Measured GLB muzzle and midship keel in the shared flight frame.
                    nose.attach(adult, 0f, 0f, -241.5f / GameKun.RADIUS)
                    assertTrue(hypot(nose.x - bow.x, nose.z - bow.z) < .1f)
                    assertEquals(4.86f, bow.y - nose.y, .1f)
                    assertTrue(g.objects.any { it.kind == DEBRIS })
                    val flash = g.objects.single { it.kind == BURST && it.age < .02f }
                    assertEquals(28f, flash.size / sqrt(flash.progress), .001f)
                    contact = true
                }
                if (g.time >= 490.4f) {
                    assertTrue(abs(stern.x - bow.x) > 10f)
                    assertTrue(bow.pitch * stern.pitch < 0f && bow.roll * stern.roll < 0f)
                }
            }
        }
        assertTrue(contact)
        assertFalse(g.menu)
    }

    @Test fun liveTowLinesPullForwardAndUpWithoutCrossingInAllThreePasses() {
        val g = Game()
        var flagshipReleased = false
        g.onCue = {
            if (it == GameCue.SNAP && g.convoyActive && g.sounding?.kind == CORE) flagshipReleased = true
        }
        val prologue = IntArray(4)
        val arch = IntArray(4)
        val convoy = IntArray(5)
        val stations = floatArrayOf(.22f, .02f, -.16f, -.33f, -.33f)
        val aligned = cos(Math.toRadians(.3)).toFloat()
        g.start()
        while (g.time < 480f && !g.menu) {
            g.advance()
            val samples = when (g.time) {
                in .4f..23.7f -> prologue
                in 84.5f..122.5f -> arch
                in 158f..480f -> convoy
                else -> continue
            }
            val whale = g.objects.single { it.kind == WHALE && it.slot == 0 }
            // Rotated local -Z is the nose, including the pitch of the animal.
            val nx = -sin(whale.yaw) * cos(whale.pitch)
            val ny = sin(whale.pitch)
            val nz = -cos(whale.yaw) * cos(whale.pitch)
            var previous: GameObject? = null
            for (slot in samples.indices) {
                // Ignore falling strands only after the corresponding winch or furnace breaks.
                if (g.convoyActive) {
                    if (slot >= 3 && flagshipReleased) continue
                    if (slot < 3 && g.objects.none { it.kind == ANCHOR && it.slot == slot + 6 }) continue
                }
                val line = g.objects.single { it.kind == CHAIN && it.slot == slot }
                val pin = g.objects.single { it.kind == ANCHOR && it.slot == slot }
                val shipSlot = if (g.convoyActive && slot >= 3) 1 else slot + 3
                val ship = g.objects.single { it.kind == SHIP && it.slot == shipSlot }
                val station = ((whale.x - pin.x) * nx + (whale.y - pin.y) * ny + (whale.z - pin.z) * nz) / whale.size
                // The two aft pins flex with the animated spine. The brow is rigid.
                assertEquals(stations[slot], station, if (slot < 2) .003f else 1e-5f)
                val dx = line.x - pin.x
                val dy = line.y - pin.y
                val dz = line.z - pin.z
                val forward = dx * nx + dy * ny + dz * nz
                val shipLead = (ship.x - pin.x) * nx + (ship.y - pin.y) * ny + (ship.z - pin.z) * nz
                check(forward > 20f && dy > 18f && shipLead > 20f && ship.y - pin.y > 18f) {
                    "Tow $slot at ${g.time} pulls $forward m forward and $dy m up, ship lead=$shipLead"
                }
                val alongPin = (dx * sin(pin.yaw) + dz * cos(pin.yaw)) * cos(pin.pitch) - dy * sin(pin.pitch)
                check(alongPin / length(dx, dy, dz) >= aligned) { "Pin $slot misaligned at ${g.time}" }
                val prior = previous
                if (prior != null) {
                    // The last pair shares a longitudinal station. Check port-to-starboard
                    // order there and tail-to-nose order everywhere else, at both sockets.
                    val twins = prior.slot == 3 && slot == 4
                    val ax = if (twins) cos(whale.yaw) else nx
                    val ay = if (twins) 0f else ny
                    val az = if (twins) -sin(whale.yaw) else nz
                    val upper = (line.x - prior.x) * ax + (line.y - prior.y) * ay + (line.z - prior.z) * az
                    val lower = (pin.x - prior.x2) * ax + (pin.y - prior.y2) * ay + (pin.z - prior.z2) * az
                    check(upper > 0f && lower > 0f) {
                        "Crossed tows ${prior.slot} and $slot at ${g.time}, lug gap=$upper, pin gap=$lower"
                    }
                }
                previous = line
                samples[slot]++
            }
        }
        assertTrue(prologue.all { it >= 23 * 60 })
        assertTrue(arch.all { it >= 38 * 60 })
        assertTrue(convoy.all { it >= 60 * 60 })
        assertTrue(flagshipReleased)
        assertFalse(g.menu)
    }

    // Deliberately offset the eye so scaling around the flight origin would leave a seam.
    private val vx = .33f
    private val vy = -.41f
    private val vz = .18f
    private fun gap(x: Float, y: Float, z: Float, alpha: Float, socket: GameObject, parentAlpha: Float) =
        length(skyCoordinate(vx, x, alpha) - (vx + (socket.x - vx) * parentAlpha),
            skyCoordinate(vy, y, alpha) - (vy + (socket.y - vy) * parentAlpha),
            skyCoordinate(vz, z, alpha) - (vz + (socket.z - vz) * parentAlpha))

    private val joints = Array(5) { FloatArray(3) }

    private fun checkProjectedChain(o: GameObject, time: Float, start: Float, end: Float) {
        val x0 = skyCoordinate(vx, o.x, start)
        val y0 = skyCoordinate(vy, o.y, start)
        val z0 = skyCoordinate(vz, o.z, start)
        val x1 = skyCoordinate(vx, o.x2, end)
        val y1 = skyCoordinate(vy, o.y2, end)
        val z1 = skyCoordinate(vz, o.z2, end)
        val chord = length(x1 - x0, y1 - y0, z1 - z0)
        val count = ChainCatenary.segmentCount(chord)
        assertEquals(if (chord > 18f) 4 else 1, count)
        for (i in 0..count) {
            val p = joints[i]
            ChainCatenary.samplePoint(i.toFloat() / count, x0, y0, z0, x1, y1, z1,
                chord, time, o.slot, o.progress, p)
            if (i == 0) {
                check(p[0] == x0 && p[1] == y0 && p[2] == z0)
                continue
            }
            if (i == count) check(p[0] == x1 && p[1] == y1 && p[2] == z1)
            if (i == 2) check(p[1] < (y0 + y1) * .5f) { "No sag in chain ${o.slot} at $time" }
            val prev = joints[i - 1]
            val dx = p[0] - prev[0]
            val dy = p[1] - prev[1]
            val dz = p[2] - prev[2]
            val segLen = length(dx, dy, dz)
            if (chord > 18f) {
                check(dx * (x1 - x0) + dy * (y1 - y0) + dz * (z1 - z0) > 0f) {
                    "Reversed chain ${o.slot} segment $i at $time"
                }
            }
            if (segLen == 0f && o.progress >= .999f) continue // Fully collapsed after release.
            val asset = ChainCatenary.segmentAsset(segLen, chord, o.progress, o.fastenedTo != null)
            val span = ChainCatenary.segmentSpan(asset, segLen, o.size >= .5f)
            check(span / segLen in .90f..1.25f) {
                "Chain ${o.slot} segment $i at $time, $asset span=$span, length=$segLen"
            }
            val width = when (asset) {
                "chain" -> .005f
                "chain_loose" -> .086f
                "chain_haul" -> .0082f
                else -> error("Unexpected chain mesh $asset")
            }
            val far = max(length(p[0] - vx, p[1] - vy, p[2] - vz), length(prev[0] - vx, prev[1] - vy, prev[2] - vz))
            check(far + width * span <= 368f) { "Sky clipped chain ${o.slot} segment $i at $time" }
        }
    }

    @Test fun chainSplitsOnlyAboveEighteenMetres() {
        assertEquals(1, ChainCatenary.segmentCount(18f))
        assertEquals(4, ChainCatenary.segmentCount(Math.nextUp(18f)))
    }

    @Test fun zeroSkyDomeClippingAcrossEntire2100sCampaign() {
        val g = Game()
        val sky = SkyEnvelope()
        val socket = GameObject(-1, ANCHOR, 0f)
        var flagshipReleased = false
        g.onCue = {
            if (it == GameCue.SNAP && g.sounding?.kind == CORE && g.convoyActive) flagshipReleased = true
        }
        var liveTowLines = 0
        var splitDepthLines = 0
        g.start()
        for (frame in 0..(Game.DURATION * 60).toInt()) {
            if (frame > 0) g.advance()
            sky.update(g, vx, vy, vz)
            val adult = g.objects.firstOrNull { it.kind == WHALE && it.slot == 0 }
            for (o in g.objects) {
                if (o.age < 0f) continue
                // These effects are emitted directly by LightField, with no Actor mesh.
                when (o.kind) {
                    BOLT, FIREBALL, BURST, WAKE, BEAM -> continue
                    else -> Unit
                }
                val alpha = sky.alpha(o)
                val far = sky.farRadius(o)
                check(alpha > 0f && alpha <= 1f && far * alpha <= 368f) {
                    "${o.kind}#${o.slot} at ${g.time}, radius=$far, alpha=$alpha"
                }
                val distance = length(o.x - vx, o.y - vy, o.z - vz)
                if (o.kind != CHAIN) {
                    val radius = .5f * o.size * actorBoundRadiusFactor(o.kind, o.slot)
                    assertTrue(far >= distance + radius - .001f)
                    if (o.kind == WHALE && o.slot > 0) assertEquals(skyEnvelopeFactor(far), alpha, 0f)
                    if (o.kind == WOUND) assertEquals(sky.alpha(checkNotNull(adult)), alpha, 0f)
                    if (g.convoyActive && o.stamp in 160..162 && (o.kind == TURRET || o.kind == COVER || o.kind == ANCHOR)) {
                        val tug = g.objects.single { it.kind == SHIP && it.slot == 3 + o.stamp - 160 }
                        assertEquals("${o.kind} #${o.slot} detached at ${g.time}", sky.alpha(tug), alpha, 0f)
                    }
                    if (g.convoyActive && o.kind == SHIP) {
                        // A distant flank can have a small forward depth while the player banks.
                        val group = sky.alpha(checkNotNull(adult))
                        val expected = when {
                            o.z >= -120f && far <= 236f -> 1f
                            o.z <= -230f || far >= 260f -> group
                            else -> 1f + (group - 1f) * max(ramp(-o.z, 120f, 230f), ramp(far, 236f, 260f))
                        }
                        assertEquals("Ship #${o.slot} at ${g.time}", expected, alpha, 0f)
                    }
                    continue
                }

                val start = sky.chainStartAlpha(o, alpha)
                checkProjectedChain(o, g.time, start, alpha)
                val endDistance = length(o.x2 - vx, o.y2 - vy, o.z2 - vz)
                val wireRadius = far - max(distance, endDistance)
                assertTrue(wireRadius >= 0f && start * (distance + wireRadius) <= 368f)
                val owner = o.fastenedTo
                if (owner != null) {
                    // A mine or brace may only own one end of the span.
                    val a = sky.alpha(owner)
                    val separation = min(gap(o.x, o.y, o.z, start, owner, a), gap(o.x2, o.y2, o.z2, alpha, owner, a))
                    check(separation < .01f) { "Detached ${owner.kind} end at ${g.time}, gap=$separation" }
                }
                if ((g.time >= GameConvoy.START && !g.convoyActive) || o.slot !in 0..4) continue

                // After SNAP the cable is intentionally falling freely. Only live tow lines
                // have a rigid socket at both ends. Flagship slots 3 and 4 share one vessel.
                val flag = g.convoyActive && o.slot >= 3
                if (g.convoyActive && (if (flag) flagshipReleased else owner == null)) continue
                val shipSlot = if (flag) 1 else o.slot + 3
                val ship = g.objects.single { it.kind == SHIP && it.slot == shipSlot }
                val pin = g.objects.single { it.kind == ANCHOR && it.slot == o.slot }
                when {
                    !g.convoyActive -> socket.attach(ship, 0f, -.108f, .16f)
                    flag -> socket.attach(ship, if (o.slot == 3) -.14f else .14f, -.095f, .52f)
                    else -> socket.attach(ship, if (o.slot == 1) -.158f else .158f, -.092f, .44f)
                }
                assertEquals(sky.alpha(checkNotNull(adult)), sky.alpha(pin), 0f)
                if (!g.convoyActive) assertEquals(alpha, sky.alpha(ship), 0f)
                val shipGap = gap(o.x, o.y, o.z, start, socket, sky.alpha(ship))
                val pinGap = gap(o.x2, o.y2, o.z2, alpha, pin, sky.alpha(pin))
                check(shipGap < .01f && pinGap < .01f) {
                    "Tow ${o.slot} detached at ${g.time}, ship=$shipGap, pin=$pinGap"
                }
                if (start != alpha) splitDepthLines++
                liveTowLines++
            }
        }
        assertTrue(liveTowLines > 10000 && splitDepthLines > 0)
        assertTrue(flagshipReleased)
        assertEquals(GamePhase.WON, g.phase)
        assertEquals(Game.DURATION, g.time, 0f)
    }

    // The jelly's long tentacles hang along local -Y. Project the bounding cylinder
    // measured on both GLBs onto the viewing ray, including pitch and roll.
    private val jellyTop = GameObject(-1, ANCHOR, 0f)

    private fun targetExtent(o: GameObject, distance: Float): Float {
        if (o.kind != JELLY) return .5f * o.size * actorBoundRadiusFactor(o.kind, o.slot)
        jellyTop.attach(o, 0f, 1f, 0f)
        val dot = (o.x - jellyTop.x) * o.x + (o.y - jellyTop.y) * o.y + (o.z - jellyTop.z) * o.z
        val axial = dot / (distance * .5f * o.size)
        val radial = sqrt(max(0f, 1f - axial * axial))
        return .5f * o.size * (.538f * radial + max(.495f * axial, -1.5f * axial))
    }

    @Test fun originalGlbMarkersClearTargetsAndParentHullsWithoutChangingAngularSize() {
        val g = Game()
        val out = FloatArray(7)
        fun vergence(distance: Float) = Math.toDegrees(2 * atan(.032 / distance))
        var hullHits = 0
        for (chapter in GameChapter.entries) {
            if (chapter in listOf(GameChapter.NIGHT, GameChapter.SONG, GameChapter.MIGRATION, GameChapter.HOME)) continue
            g.start(chapter)
            var samples = 0
            while (!g.menu && g.chapter == chapter) {
                if (!g.cinematic) for (o in g.objects) {
                    if (o.age < 0f || !(o.targetable || o.engaged) || o.z >= -1.3f ||
                        abs(o.x) >= -o.z * 1.55f || abs(o.y) >= -o.z * 1.25f) continue
                    val hull = computeParentHullClearDist(g, o, 0f, 0f, 0f)
                    if (hull.isFinite()) hullHits++
                    // Exercise the smallest point in the focus pulse.
                    val pulse = if (o.focused) .985f else 1f
                    computeTargetMarkerPose(o.kind, o.x, o.y, o.z, o.size, 0f, 0f, 0f, pulse, out, hull)
                    val d = -o.z
                    val original = max(.041f * d, o.size * 1.18f).coerceAtMost(d * .141f) / d
                    assertEquals(-out[2], out[6], 1e-5f)
                    assertEquals(original * pulse, out[5] / out[6], 1e-6f)
                    val distance = length(o.x, o.y, o.z)
                    val marker = length(out[0], out[1], out[2])
                    val front = distance - frontClearance(o.kind, o.size)
                    val radius = targetExtent(o, distance)
                    val delta = abs(vergence(marker) - vergence(front))
                    check(marker < distance - radius && marker <= hull + .0001f && delta <= .025) {
                        "${o.kind}#${o.slot} at ${g.time}, marker=$marker, front=$front, radius=$radius, " +
                            "hull=$hull, vergence delta=$delta"
                    }
                    samples++
                }
                g.advance()
            }
            assertTrue("No markers in $chapter", samples > 0)
            assertFalse(g.menu)
        }
        assertTrue(hullHits > 0)
    }
}
