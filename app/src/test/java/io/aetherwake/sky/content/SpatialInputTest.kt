package io.aetherwake.sky.content

import io.aetherwake.sky.Game
import io.aetherwake.sky.GameChapter
import io.aetherwake.sky.GameCue
import io.aetherwake.sky.GameKind
import org.junit.Assert.*
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.sin
import kotlin.math.sqrt

class SpatialInputTest {
    private val frame = 1f / 60f

    @Test fun rayProjectionCompensatesSeatedAndStandingEyeOffset() {
        val out = FloatArray(2)
        // User sits 0.48 m below FlightOrigin while looking straight at a target at (0, 0, -MARK_DEPTH).
        val eyeY = -0.48f
        val dy = -eyeY
        val dz = -SweepAim.MARK_DEPTH
        val len = sqrt(dy * dy + dz * dz)
        assertTrue(projectRayToAim(0f, eyeY, 0f, 0f, dy / len, dz / len, out))
        assertEquals(0f, out[0], 1e-4f)
        assertEquals(0f, out[1], 1e-4f)

        // Ray pointing behind the user must be rejected.
        assertFalse(projectRayToAim(0f, 0f, 0f, 0f, 0f, 0.5f, out))
    }

    @Test fun eyeFilterSmoothsJitterSnapsSaccadesHoldsBlinksAndTimesOutStaleData() {
        val f = EyeAimFilter()
        // Uninitialized timestamp == 0 must stay inactive.
        f.update(1f / 60f, 0.2f, 0.1f, true, 0L)
        assertFalse(f.active)

        // First real sample snaps immediately.
        f.update(1f / 60f, 0.30f, 0.20f, true, 100L)
        assertTrue(f.active)
        assertEquals(0.30f, f.x, 1e-5f)
        assertEquals(0.20f, f.y, 1e-5f)

        // Small micro-jitter during fixation is damped (< 50% of single-frame jump).
        f.update(1f / 60f, 0.34f, 0.20f, true, 116L)
        assertTrue(f.x in 0.305f..0.330f)

        // Fast saccade across the sky snaps rapidly (> 75% in one frame).
        f.update(1f / 60f, -0.70f, 0.40f, true, 133L)
        assertTrue(f.x < -0.45f)
        assertTrue(f.y > 0.32f)
        val beforeBlinkX = f.x
        val beforeBlinkY = f.y

        // Brief natural blink droop downward is rejected and held steady for < 220 ms.
        repeat(6) { i ->
            f.update(1f / 60f, beforeBlinkX, -0.95f, true, 150L + i * 16L)
            assertTrue(f.active)
            assertEquals(beforeBlinkY, f.y, 1e-5f)
        }

        // Stale unchanging timestamp falls back gracefully to inactive after > 350 ms.
        repeat(30) { f.update(1f / 60f, 0f, 0f, true, 230L) }
        assertFalse(f.active)
    }

    @Test fun handPinchTriggerUsesHysteresisAndReleasesOnTrackingLoss() {
        val p = HandPinchTrigger()
        assertFalse(p.update(1f / 60f, true, 0.50f, false, 0f))
        assertFalse(p.freshPress)
        assertTrue(p.update(1f / 60f, true, 0.72f, false, 0f))
        assertTrue(p.freshPress)
        // Hysteresis keeps pinch steady at 0.55 without false premature release.
        assertTrue(p.update(1f / 60f, true, 0.55f, false, 0f))
        assertFalse(p.freshPress)
        // Drops cleanly below 0.42.
        assertFalse(p.update(1f / 60f, true, 0.38f, false, 0f))

        // Right hand alone also engages, and sustained tracking loss releases cleanly.
        assertTrue(p.update(1f / 60f, false, 0f, true, 0.85f))
        repeat(10) { p.update(1f / 60f, false, 0f, false, 0f) }
        assertFalse(p.pinched)
        assertFalse(p.freshPress)
    }

    @Test fun freshPressIsIndependentForEachHandEvenBeforeTheRestingTimeout() {
        val p = HandPinchTrigger()
        for (leftFirst in listOf(true, false)) {
            p.reset()
            fun sample(other: Float) {
                assertTrue(p.update(frame, true, if (leftFirst) .80f else other,
                    true, if (leftFirst) other else .80f))
            }
            sample(0f)
            assertTrue(p.freshPress)
            repeat(3) {
                sample(0f)
                assertFalse(p.freshPress)
                sample(.85f)
                assertTrue(p.freshPress)
                sample(.85f)
                assertFalse(p.freshPress)
            }
        }
    }

    @Test fun manualRestingLatchSurvivesModeChangesAndTrackingGapsUntilMeasuredRelease() {
        val p = HandPinchTrigger()
        assertEquals(2.4f, HandPinchTrigger.AUTO_RELEASE_S, 0f)
        assertEquals(4.2f, HandPinchTrigger.MANUAL_RELEASE_S, 0f)
        repeat(252) { assertTrue(p.update(frame, true, .80f, true, 0f, auto = false)) }
        assertFalse(p.update(frame, true, .80f, true, 0f, auto = false))
        assertEquals(0f, p.pinchDuration, 0f)
        repeat(30) { assertFalse(p.update(frame, false, 0f, true, 0f, auto = true)) }
        for (value in listOf(.8f, .55f, .8f, .30f)) {
            assertFalse(p.update(frame, true, value, true, 0f, auto = false))
            assertFalse(p.freshPress)
        }
        assertTrue(p.update(frame, true, .80f, true, 0f, auto = false))
        assertTrue(p.freshPress)
    }

    @Test fun postureHeightIgnoresSmallHeadMotionAndGlidesOnSeatedStandingSwitch() {
        val h = PostureHeight()
        h.reset(1.65f) // Started standing.
        // Normal 10 cm head bobbing in flight never moves originY.
        repeat(120) {
            assertEquals(0f, h.update(1f / 60f, 1.55f, inMenu = false), 0f)
        }
        assertEquals(1.65f, h.originY, 1e-5f)

        // Player sits down (-0.55 m to 1.10 m) mid-flight: holds briefly then glides smoothly.
        var moved = false
        repeat(240) {
            val dy = h.update(1f / 60f, 1.10f, inMenu = false)
            assertTrue(abs(dy) <= 0.72f / 60f + 1e-4f)
            if (dy != 0f) moved = true
        }
        assertTrue(moved)
        assertEquals(1.10f, h.originY, 0.02f)

        // Player stands back up (+0.58 m to 1.68 m) in menu: adapts smoothly to standing height.
        repeat(240) { h.update(1f / 60f, 1.68f, inMenu = true) }
        assertEquals(1.68f, h.originY, 0.02f)
    }

    @Test fun eyeTrackingOverridesIndirectPanelDragDuringPinchAndLocksDronesWithLapPinch() {
        val s = SweepAim()
        // Hover updates reticle before pinch when eye tracking is unavailable.
        s.hover(0.75f, 0.25f)
        s.sample(1f / 60f, 0f, 0f, trigger = false, eyeActive = false, handPinch = false)
        assertFalse(s.firing)
        assertTrue(s.x > 0.3f && s.y > 0.3f)

        // When live eye tracking IS active, an indirect 2D panel drag at (0.1, 0.9) triggers firing
        // without hijacking eye aim (-0.35, 0.22)!
        s.press(0.10f, 0.90f)
        s.sample(1f / 60f, -0.35f, 0.22f, trigger = false, eyeActive = true, handPinch = false)
        assertTrue(s.firing)
        assertEquals(-0.35f, s.x, 1e-5f)
        assertEquals(0.22f, s.y, 1e-5f)
        s.release()

        // Switch to manual while the left hand is still curled in the lap.
        val controls = DeckControls()
        repeat(180) { controls.sample(headY = -.25f) }
        repeat(30) { controls.sample() }
        assertEquals(1, controls.sample(right = .9f))
        assertFalse(controls.auto)
        repeat(30) { controls.sample(headY = 0f, eyeY = 0f) }
        assertFalse(controls.gaze.lookingDown)
        assertFalse(controls.gate.suppressingWeapon)
        assertFalse(controls.hands.pinched)

        // Sweep four live drones using only the right hand and eye tracking.
        val g = Game()
        val cues = mutableListOf<GameCue>()
        g.start(GameChapter.PASS)
        fun fly(right: Float, eyeX: Float, eyeY: Float) {
            assertEquals(-1, controls.sample(headY = 0f, eyeY = 0f, right = right))
            assertFalse(controls.gate.suppressingWeapon)
            s.sample(frame, eyeX, eyeY, trigger = false, eyeActive = true, handPinch = controls.hands.pinched)
            g.step(frame, s.x, s.y, s.firing, auto = controls.auto, eyeAssisted = true)
        }
        repeat(480) { fly(0f, 0f, 0f) }
        g.onCue = { cues += it }
        val targets = g.objects.filter { it.targetable && it.kind == GameKind.DRONE }
        assertEquals(4, targets.size)
        targets.forEachIndexed { i, o ->
            // Exercise all four diagonal calibration offsets (~1.2° at centre).
            val eyeX = o.nx + (if (i % 2 == 0) .04f else -.04f)
            val eyeY = o.ny + (if (i < 2) -.04f else .04f)
            fly(.85f, eyeX, eyeY)
            assertTrue(o.locked)
            assertEquals(i + 1, g.lockCount)
            repeat(3) { fly(.85f, eyeX, eyeY) }
            assertTrue(s.firing)
            assertFalse(GameCue.VOLLEY in cues)
        }
        fly(0f, 0f, 0f)
        assertFalse(s.firing)
        assertEquals(1, cues.count { it == GameCue.VOLLEY })
        assertTrue(targets.all { it.enRoute == 1 })
    }

    @Test fun controllerTriggerRetainsTheHoverRayAndReachesBothPeripheralLimits() {
        val aim = SweepAim()
        aim.hover(.82f, .24f)
        repeat(8) {
            aim.sample(frame, -.3f, -.2f, trigger = true, eyeActive = false)
            assertTrue(aim.firing)
            assertEquals(.32f * SweepAim.WIDTH / (SweepAim.DEPTH * Game.SLOPE_X), aim.x, 1e-5f)
            assertEquals((.26f * SweepAim.HEIGHT + SweepAim.RISE) / (SweepAim.DEPTH * Game.SLOPE_Y), aim.y, 1e-5f)
        }
        assertEquals(1.65f, MAX_AIM, 0f)
        // An offset viewer can reach both limits with a ray still inside the panel.
        for (sign in listOf(1f, -1f)) {
            aim.eye(-.28f * sign, -.25f * sign, 0f)
            val u = .5f + .5f * sign
            aim.hover(u, 1f - u)
            aim.sample(frame, 0f, 0f, trigger = true, eyeActive = false)
            assertEquals(sign * MAX_AIM, aim.x, 1e-5f)
            assertEquals(sign * MAX_AIM, aim.y, 1e-5f)
            aim.press(1f - u, u)
            aim.move(u, 1f - u)
            aim.sample(frame, 0f, 0f, trigger = false, eyeActive = false)
            assertEquals(sign * MAX_AIM, aim.x, 1e-5f)
            assertEquals(sign * MAX_AIM, aim.y, 1e-5f)
            aim.reset()
        }
    }

    @Test fun wideAngleRayProjectionAndEyeFilterReachPeripheralRangeUpTo165() {
        val out = FloatArray(2)
        // Looking ~34 deg sideways and ~22 deg upward reaches ~1.50 in normalized aim coordinates
        // (well past the legacy 1.0 panel edge) so high/wide incoming missiles can be targeted.
        val targetX = 1.50f * SweepAim.MARK_DEPTH * Game.SLOPE_X
        val targetY = 1.48f * SweepAim.MARK_DEPTH * Game.SLOPE_Y
        val targetZ = -SweepAim.MARK_DEPTH
        val len = sqrt(targetX * targetX + targetY * targetY + targetZ * targetZ)
        assertTrue(projectRayToAim(0f, 0f, 0f, targetX / len, targetY / len, targetZ / len, out))
        assertEquals(1.50f, out[0], 1e-4f)
        assertEquals(1.48f, out[1], 1e-4f)

        // Extreme rays beyond MAX_AIM (1.65) clamp cleanly to [-1.65, 1.65].
        val extremeX = 2.40f * SweepAim.MARK_DEPTH * Game.SLOPE_X
        val extremeY = -2.20f * SweepAim.MARK_DEPTH * Game.SLOPE_Y
        val extremeLen = sqrt(extremeX * extremeX + extremeY * extremeY + targetZ * targetZ)
        assertTrue(projectRayToAim(0f, 0f, 0f, extremeX / extremeLen, extremeY / extremeLen, targetZ / extremeLen, out))
        assertEquals(MAX_AIM, out[0], 1e-5f)
        assertEquals(-MAX_AIM, out[1], 1e-5f)

        // EyeAimFilter tracks peripheral saccades beyond 1.0 and clamps at MAX_AIM.
        val f = EyeAimFilter()
        f.update(1f / 60f, -1.52f, 1.44f, true, 100L)
        assertTrue(f.active)
        assertEquals(-1.52f, f.x, 1e-5f)
        assertEquals(1.44f, f.y, 1e-5f)

        f.update(1f / 60f, 2.20f, 2.10f, true, 116L)
        assertTrue(f.x <= MAX_AIM && f.y <= MAX_AIM)
        repeat(20) { i -> f.update(1f / 60f, 2.20f, 2.10f, true, 132L + i * 16L) }
        assertEquals(MAX_AIM, f.x, 1e-3f)
        assertEquals(MAX_AIM, f.y, 1e-3f)
    }

    @Test fun handPinchAutoUnsticksRestingLapHandInAutoModeAndRearmsWhenOpened() {
        val p = HandPinchTrigger()
        val dt = 0.05f

        // In manual mode (auto = false), a deliberate 3.5s pinch hold never drops prematurely.
        repeat(70) {
            assertTrue(p.update(dt, true, 0.78f, false, 0f, auto = false))
        }
        assertTrue(p.pinched)
        assertTrue(p.pinchDuration > 3.0f)
        p.reset()

        // A lighter squeeze maintains the hold but interrupts the resting-hand timer.
        repeat(40) {
            assertTrue(p.update(dt, true, 0.78f, false, 0f, auto = true))
        }
        assertTrue(p.update(dt, true, .55f, false, 0f, auto = true))
        repeat(48) {
            assertTrue(p.update(dt, true, .78f, false, 0f, auto = true))
            assertFalse(p.freshPress)
        }
        assertTrue(p.pinchDuration > 4f)
        assertFalse(p.update(dt, true, .78f, false, 0f, auto = true))
        assertEquals(0f, p.pinchDuration, 0f)
        repeat(30) {
            assertFalse(p.update(dt, true, 0.78f, false, 0f, auto = true))
        }

        // Opening the fingers below RELEASE (0.42) re-arms manual pinch cleanly.
        assertFalse(p.update(dt, true, 0.25f, false, 0f, auto = true))
        assertTrue(p.update(dt, true, 0.80f, false, 0f, auto = true))
    }

    private fun DeckGazeTracker.look(headY: Float, eyeY: Float = -.52f, centerDp: Float = 373f) {
        val x = (centerDp / 900f - .5f) * DeckBar.WIDTH_M
        val z = DeckBar.CENTER_Z
        val scale = sqrt((1f - eyeY * eyeY) / (x * x + z * z))
        update(frame, inMenu = false, 0f, 0f, 0f,
            0f, headY, -sqrt(1f - headY * headY), eyeActive = true,
            eyeDirX = x * scale, eyeDirY = eyeY, eyeDirZ = z * scale)
    }

    /** Each sample keeps the left hand tracked and curled, including during mode transitions. */
    private inner class DeckControls {
        val gaze = DeckGazeTracker()
        val hands = HandPinchTrigger()
        val gate = DeckClickGate()
        var auto = true
            private set

        fun sample(headY: Float = -.52f, eyeY: Float = -.52f, right: Float = 0f, trigger: Boolean = false): Int {
            gaze.look(headY, eyeY)
            hands.update(frame, true, .80f, true, right, auto)
            val slot = gate.update(frame, gaze.hoveredSlot, hands.freshPress, trigger, hands.pinched)
            if (slot == 1) auto = !auto
            return slot
        }

        fun composeClick(): Boolean {
            if (!gate.allowComposeClick()) return false
            auto = !auto
            return true
        }
    }

    @Test fun tenSecondsOfDownwardCombatWithACurledHandNeverOpensOrActivatesTheDeck() {
        val controls = DeckControls()
        repeat(600) {
            assertEquals(-1, controls.sample(headY = -.25f, eyeY = -.45f))
            assertFalse(controls.gaze.lookingDown)
            assertFalse(controls.gaze.gazeVisible)
            assertEquals(-1, controls.gaze.hoveredSlot)
            assertFalse(controls.gate.suppressingWeapon)
            assertTrue(controls.auto)
        }
        assertFalse(controls.hands.pinched)
        repeat(18) { assertEquals(-1, controls.sample(headY = -.52f)) }
        assertTrue(controls.gaze.lookingDown)
        assertTrue(controls.auto)
    }

    @Test fun openingRequiresASustainedNodThenDwellOnTheSameSlotAndHoldsThroughBlinks() {
        val uv = FloatArray(2)
        val cLen = sqrt(DeckBar.CENTER_Y * DeckBar.CENTER_Y + DeckBar.CENTER_Z * DeckBar.CENTER_Z)
        assertTrue(projectRayToDeck(0f, 0f, 0f, 0f, DeckBar.CENTER_Y / cLen, DeckBar.CENTER_Z / cLen, uv))
        assertEquals(0.5f, uv[0], 1e-4f)
        assertEquals(0.5f, uv[1], 1e-4f)
        val centers = listOf(197f, 373f, 549f, 699f)
        for ((i, center) in centers.withIndex()) {
            assertEquals(i, DeckBar.hitSlot(center / 900f, .5f, expanded = true))
            assertEquals(-1, DeckBar.hitSlot(center / 900f, .5f, expanded = false))
        }
        assertEquals(-1, DeckBar.hitSlot(.5f, .5f, expanded = false))

        val tracker = DeckGazeTracker()
        repeat(13) {
            tracker.look(-.52f)
            assertFalse(tracker.lookingDown)
        }
        tracker.look(0f) // Interrupt the first nod before 0.22 s.
        repeat(18) {
            tracker.look(-.52f)
            assertEquals(it >= 13, tracker.lookingDown)
            assertEquals(-1, tracker.hoveredSlot)
        }
        assertTrue(tracker.lookingDown)
        assertTrue(tracker.gazeVisible)

        // Each slot starts a new 140 ms timer, even if the previous one was already highlighted.
        for ((slot, center) in centers.withIndex()) {
            repeat(8) {
                tracker.look(-.52f, centerDp = center)
                assertEquals(-1, tracker.hoveredSlot)
            }
            tracker.look(-.52f, centerDp = center)
            assertEquals(slot, tracker.hoveredSlot)
        }
        repeat(23) { tracker.look(-.05f, eyeY = .05f) }
        assertTrue(tracker.lookingDown)
        repeat(2) { tracker.look(0f, eyeY = .05f) }
        assertFalse(tracker.lookingDown)
        assertEquals(-1, tracker.hoveredSlot)
    }

    @Test fun deliberateHeadRayAlsoWorksWhenEyeTrackingIsUnavailable() {
        val tracker = DeckGazeTracker()
        fun look(y: Float) {
            tracker.update(frame, false, 0f, 0f, 0f, 0f, y, -sqrt(1f - y * y), eyeActive = false)
        }
        repeat(60) { look(-.44f) }
        assertFalse(tracker.lookingDown)
        repeat(21) {
            look(-.52f)
            assertEquals(-1, tracker.hoveredSlot)
        }
        look(-.52f)
        assertEquals(1, tracker.hoveredSlot)
        tracker.update(frame, true, 0f, 0f, 0f, 0f, -.52f, -.85f)
        assertFalse(tracker.lookingDown)
        assertEquals(-1, tracker.hoveredSlot)
    }

    @Test fun eachInputCanToggleWhileLeftHandIsStillInsideItsFirstHold() {
        val controls = DeckControls()
        repeat(30) { assertEquals(-1, controls.sample()) }
        assertTrue(controls.hands.pinched)
        assertEquals(1, controls.sample(right = .85f))
        assertFalse(controls.auto)
        repeat(20) { assertEquals(-1, controls.sample()) }
        assertEquals(1, controls.sample(trigger = true))
        assertTrue(controls.auto)
        repeat(20) { assertEquals(-1, controls.sample()) }
        assertTrue(controls.composeClick())
        assertFalse(controls.auto)
        assertTrue(controls.hands.pinched)
    }

    private enum class ClickSource { PINCH, TRIGGER, COMPOSE }

    @Test fun fiveConsecutiveDoubleRoundTripsPerInputWhileLeftHandRemainsCurled() {
        for (source in ClickSource.entries) {
            val controls = DeckControls()
            repeat(180) { assertEquals(-1, controls.sample(headY = -.25f)) }
            repeat(30) { assertEquals(-1, controls.sample()) }
            assertEquals(1, controls.gaze.hoveredSlot)
            repeat(5) { round ->
                assertTrue(controls.auto)
                for (expected in listOf(false, true, false, true)) {
                    val label = "$source round ${round + 1}, expected auto=$expected"
                    if (source == ClickSource.COMPOSE) {
                        assertTrue(label, controls.composeClick())
                    } else {
                        val pinch = source == ClickSource.PINCH
                        val right = if (pinch) .85f else 0f
                        assertEquals(label, 1, controls.sample(right = right, trigger = !pinch))
                        assertEquals(label, pinch, controls.hands.freshPress)
                        repeat(6) {
                            assertEquals(label, -1, controls.sample(right = right, trigger = !pinch))
                            assertFalse(label, controls.hands.freshPress)
                            assertTrue(label, controls.gate.suppressingWeapon)
                        }
                        assertEquals(label, -1, controls.sample())
                        assertFalse(label, controls.gate.suppressingWeapon)
                    }
                    // A duplicate pointer-up must never toggle the mode a second time.
                    assertFalse(label, controls.composeClick())
                    assertEquals(label, expected, controls.auto)
                    repeat(21) {
                        assertEquals(label, -1, controls.sample())
                        assertEquals(label, 1, controls.gaze.hoveredSlot)
                        assertFalse(label, controls.hands.pinched)
                        assertEquals(label, expected, controls.auto)
                    }
                }
            }
        }
    }

    @Test fun deckClickGateArmsOnlyOnFreshPressAndBoundsCooldownAndWeaponSuppression() {
        for (pinch in listOf(true, false)) {
            val gate = DeckClickGate()
            fun press(slot: Int, fresh: Boolean) = gate.update(frame, slot,
                freshPinchPress = pinch && fresh, triggerPressed = !pinch, pinchHeld = pinch)
            fun idle() = gate.update(frame, 1, false, false)

            // Moving an existing weapon hold onto a newly armed button is not a click.
            assertEquals(-1, press(-1, fresh = true))
            assertEquals(-1, press(1, fresh = false))
            assertEquals(-1, idle())
            assertEquals(1, press(1, fresh = true))
            repeat(19) {
                assertEquals(-1, press(1, fresh = false))
                assertTrue(gate.suppressingWeapon)
                assertFalse(gate.allowComposeClick())
            }
            // A 320 ms cooldown expires even during a continuous hold.
            assertEquals(-1, press(1, fresh = false))
            assertTrue(gate.allowComposeClick())
            assertFalse(gate.allowComposeClick())
            repeat(12) { assertEquals(-1, press(1, fresh = false)) }
            assertTrue(gate.suppressingWeapon)
            repeat(2) { assertEquals(-1, press(1, fresh = false)) }
            assertFalse(gate.suppressingWeapon) // 550 ms safety timeout.
            repeat(38) { assertEquals(-1, press(1, fresh = false)) }
            // A fresh press on the other source must work without releasing this one.
            assertEquals(1, gate.update(frame, 1, freshPinchPress = !pinch, triggerPressed = true, pinchHeld = true))
            assertTrue(gate.suppressingWeapon)
            assertEquals(-1, idle())
            assertFalse(gate.suppressingWeapon)
            assertFalse(gate.allowComposeClick())
        }
    }

    @Test fun frontClearanceAccountsForEachTargetProfile() {
        // Two sizes distinguish a fixed safety margin from the size-dependent projection.
        fun verify(kind: GameKind, atTwo: Float, atFive: Float) {
            assertEquals(kind.name, atTwo, frontClearance(kind, 2f), 1e-5f)
            assertEquals(kind.name, atFive, frontClearance(kind, 5f), 1e-5f)
        }
        verify(GameKind.MISSILE, 1.52f, 3.38f)
        verify(GameKind.DRONE, 1.52f, 3.32f)
        verify(GameKind.FIREBALL, 1.52f, 3.32f)
        verify(GameKind.JELLY, 1.59f, 3.45f)
        verify(GameKind.RAY, 1.55f, 3.35f)
        for (kind in listOf(GameKind.TURRET, GameKind.ANCHOR)) verify(kind, 1.86f, 4.02f)
        for (kind in listOf(GameKind.COVER, GameKind.CORE)) verify(kind, 1.76f, 3.68f)
        for (kind in listOf(GameKind.CINDER, GameKind.ECLIPSE, GameKind.RUIN, GameKind.SHIP)) {
            verify(kind, 1.81f, 3.85f)
        }
    }

    @Test fun originalGlbMarkersKeepTheirAngularSizeAtTheFrontSurfaceAndFaceTheLiveViewer() {
        val out = FloatArray(7)
        computeTargetMarkerPose(GameKind.DRONE, 0f, 0f, -48f, 3.4f, 0f, 0f, 0f, 1f, out)
        val front = 48f - (.60f * 3.4f + .32f)
        assertEquals(0f, out[0], 1e-5f)
        assertEquals(0f, out[1], 1e-5f)
        assertEquals(-front, out[2], 1e-5f)
        assertEquals(front, out[6], 1e-5f)
        assertEquals(3.4f * 1.18f / 48f, out[5] / out[6], 1e-6f)
        assertTrue(out[6] < 48f - 3.4f / 2f)
        // 64 mm IPD. Vergence is the full angle between the two sight rays.
        fun vergence(distance: Float) = Math.toDegrees(2 * atan(.032 / distance))
        assertTrue(abs(vergence(front) - vergence(out[6])) <= .025)

        // Distant ordnance uses the angular minimum. A close, oversized cover hits both caps.
        computeTargetMarkerPose(GameKind.MISSILE, 0f, 0f, -75f, 1.38f, 0f, 0f, 0f, 1f, out)
        assertEquals(.041f, out[5] / out[6], 1e-6f)
        computeTargetMarkerPose(GameKind.COVER, 0f, 0f, -24f, 8.4f, 0f, 0f, 0f, 1f, out)
        assertEquals(.82f * 24f, out[6], 1e-5f)
        assertEquals(.141f, out[5] / out[6], 1e-6f)
        computeTargetMarkerPose(GameKind.COVER, 0f, 0f, -24f, 8.4f, 0f, 0f, 0f, 1f, out, 12f)
        assertEquals(.82f * 24f, out[6], 1e-5f)
        computeTargetMarkerPose(GameKind.MISSILE, 0f, 0f, -3.5f, 1.38f, 0f, 0f, 0f, 1f, out)
        assertEquals(3.4f, out[6], 1e-5f)

        // Pull along the live eye-to-target ray so head motion cannot displace the brackets.
        val vx = 0.35f
        val vy = -0.42f
        val vz = 0.18f
        val ox = 14.5f
        val oy = 6.2f
        val oz = -36.0f
        computeTargetMarkerPose(
            GameKind.DRONE,
            ox = ox, oy = oy, oz = oz, size = 3.4f,
            viewerX = vx, viewerY = vy, viewerZ = vz,
            pulse = 1.05f,
            out = out
        )
        val mx = out[0]
        val my = out[1]
        val mz = out[2]
        val yaw = out[3]
        val pitch = out[4]
        val scale = out[5]
        val dx = ox - vx
        val dy = oy - vy
        val dz = oz - vz
        val ratio = 1f - 2.36f / sqrt(dx * dx + dy * dy + dz * dz)
        assertEquals(vx + ratio * dx, mx, 1e-5f)
        assertEquals(vy + ratio * dy, my, 1e-5f)
        assertEquals(vz + ratio * dz, mz, 1e-5f)
        assertEquals(-mz, out[6], 1e-5f)
        val toEyeX = vx - mx
        val toEyeY = vy - my
        val toEyeZ = vz - mz
        val toEyeLen = sqrt(toEyeX * toEyeX + toEyeY * toEyeY + toEyeZ * toEyeZ)
        // Attitude(yaw, pitch, 0) transforms local +Z to (sin(yaw)*cos(pitch), -sin(pitch), cos(yaw)*cos(pitch)).
        val fwdX = sin(yaw) * cos(pitch)
        val fwdY = -sin(pitch)
        val fwdZ = cos(yaw) * cos(pitch)
        assertEquals(toEyeX / toEyeLen, fwdX, 1e-4f)
        assertEquals(toEyeY / toEyeLen, fwdY, 1e-4f)
        assertEquals(toEyeZ / toEyeLen, fwdZ, 1e-4f)
        assertEquals(3.4f * 1.18f / -oz * 1.05f, scale / out[6], 1e-6f)
    }

    @Test fun markerClearsTheNearestRotatedParentAndIgnoresOffAxisAndExpiredHulls() {
        val g = Game()
        val eyeX = .35f
        val eyeY = -.45f
        val eyeZ = .25f
        val gun = g.actor(GameKind.TURRET, 0, 1f, 0f)
        gun.place(eyeX, eyeY, -32f)
        val ship = g.actor(GameKind.SHIP, 0, 20f, 0f)
        ship.place(eyeX, eyeY, -32f)
        ship.yaw = (PI / 2).toFloat()
        fun limit() = computeParentHullClearDist(g, gun, eyeX, eyeY, eyeZ)
        // The ray enters through the local -X side. Include the same .08 pad as the sight OBB.
        val expected = 32f + eyeZ - (.19f + .08f) * 10f - .32f
        assertEquals(expected, limit(), 1e-4f)
        val out = FloatArray(7)
        computeTargetMarkerPose(gun.kind, gun.x, gun.y, gun.z, gun.size,
            eyeX, eyeY, eyeZ, 1f, out, maxClearDist = limit())
        assertEquals(expected, eyeZ - out[2], 1e-4f)
        val front = 32f + eyeZ - frontClearance(gun.kind, gun.size)
        assertTrue(eyeZ - out[2] < front)
        assertTrue(abs(Math.toDegrees(2 * (atan(.032 / (eyeZ - out[2])) - atan(.032 / front)))) <= .025)
        assertEquals(.041f, out[5] / out[6], 1e-6f)
        val nearer = g.actor(GameKind.SHIP, 1, 8f, 0f)
        nearer.place(eyeX, eyeY, -32f)
        assertEquals(32f + eyeZ - 1.08f * 4f - .32f, limit(), 1e-4f)
        nearer.expired = true
        assertEquals(expected, limit(), 1e-4f)
        ship.x += 12f
        assertEquals(Float.POSITIVE_INFINITY, limit(), 0f)
        ship.place(eyeX, eyeY, -40f)
        assertEquals(Float.POSITIVE_INFINITY, limit(), 0f)
    }

    @Test fun skyEnvelopeLeavesNearActorsUntouchedAndApproachesTheInnerSkyLimitSmoothly() {
        assertEquals(1f, skyEnvelopeFactor(0f), 0f)
        assertEquals(1f, skyEnvelopeFactor(300f), 0f)
        assertEquals(331f, 362f * skyEnvelopeFactor(362f), 1e-4f)
        var previous = 300f
        for (r in listOf(300.1f, 301f, 362f, 504f, 950f, 2000f, 10000f)) {
            val projected = skyEnvelopeFactor(r) * r
            assertTrue(projected > previous && projected < 362f && projected < r)
            previous = projected
        }
        assertEquals(1.16f, actorBoundRadiusFactor(GameKind.WHALE), 0f)
        assertEquals(2.98f, actorBoundRadiusFactor(GameKind.ISLAND), 0f)
        assertEquals(1.92f, actorBoundRadiusFactor(GameKind.ISLAND, 5), 0f)
    }

    @Test fun stepReticleDepthPullsInFastOnFocusAndGlidesBackToOpenSkyDepth() {
        assertEquals(42f, SweepAim.MARK_DEPTH, 1e-5f)
        val dt = 1f / 60f

        // Pulling in from open sky to a focused close monster is faster than gliding back out.
        val afterOnePull = stepReticleDepth(SweepAim.MARK_DEPTH, 14f, dt)
        val afterOneGlide = stepReticleDepth(14f, SweepAim.MARK_DEPTH, dt)
        val pullFraction = (SweepAim.MARK_DEPTH - afterOnePull) / (SweepAim.MARK_DEPTH - 14f)
        val glideFraction = (afterOneGlide - 14f) / (SweepAim.MARK_DEPTH - 14f)
        assertEquals(1f - exp(-18f * dt), pullFraction, 1e-5f)
        assertEquals(1f - exp(-10f * dt), glideFraction, 1e-5f)
        assertTrue("Expected pull-in ($pullFraction) faster than outward glide ($glideFraction)", pullFraction > glideFraction * 1.5f)

        // Smooth monotonic pull-in toward focused target depth (14 m).
        var depth = SweepAim.MARK_DEPTH
        repeat(45) {
            val next = stepReticleDepth(depth, 14f, dt)
            assertTrue(next <= depth && next >= 14f - 1e-4f)
            depth = next
        }
        assertEquals(14f, depth, 0.05f)

        // Smooth monotonic glide back to SweepAim.MARK_DEPTH in open sky.
        repeat(60) {
            val next = stepReticleDepth(depth, SweepAim.MARK_DEPTH, dt)
            assertTrue(next >= depth && next <= SweepAim.MARK_DEPTH + 1e-4f)
            depth = next
        }
        assertEquals(SweepAim.MARK_DEPTH, depth, 0.15f)

        // Both current and goal clamp to the same comfortable range.
        for (snap in listOf(true, false)) {
            assertEquals(4.5f, stepReticleDepth(1f, 1f, dt, snap), 1e-5f)
            assertEquals(110f, stepReticleDepth(200f, 200f, dt, snap), 1e-5f)
        }
        assertEquals(SweepAim.MARK_DEPTH, stepReticleDepth(Float.NaN, Float.POSITIVE_INFINITY, dt), 1e-5f)
    }
}
