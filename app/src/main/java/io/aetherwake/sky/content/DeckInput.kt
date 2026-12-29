package io.aetherwake.sky.content

import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin

// Avoid an extra frame at exact timer boundaries after accumulating float deltas.
private const val TIMER_EPS_S = 1e-6f
private fun inputStep(dt: Float) = if (dt.isFinite()) dt.coerceAtLeast(0f) else 0f

/** Each hand has its own press edge, tracking grace and resting-finger latch. */
internal class HandPinchTrigger {
    companion object {
        const val ENGAGE = 0.68f
        const val RELEASE = 0.42f
        const val AUTO_RELEASE_S = 2.4f
        const val MANUAL_RELEASE_S = 4.2f
        private const val LOSS_GRACE_S = 0.12f
    }

    private class HandState {
        var active = false
        var holdTime = 0f
        private var missingTime = 0f
        private var strongTime = 0.0
        private var resting = false

        fun reset() {
            active = false
            holdTime = 0f
            missingTime = 0f
            strongTime = 0.0
        }

        /** Return only the rising edge. A lost sample cannot rearm a resting hand. */
        fun update(dt: Float, ready: Boolean, value: Float, limit: Float): Boolean {
            if (!ready || !value.isFinite()) {
                strongTime = 0.0
                if (active) {
                    missingTime += dt
                    if (missingTime >= LOSS_GRACE_S - TIMER_EPS_S) reset()
                }
                return false
            }
            missingTime = 0f
            if (value <= RELEASE) {
                resting = false
                reset()
                return false
            }
            if (resting || (!active && value < ENGAGE)) return false

            val pressed = !active
            active = true
            holdTime += dt
            // Hysteresis keeps a light squeeze active. Only continuous firm contact latches.
            strongTime = if (value >= ENGAGE) strongTime + dt else 0.0
            if (strongTime > limit + TIMER_EPS_S) {
                resting = true
                active = false
                holdTime = 0f
                return false
            }
            return pressed
        }
    }

    private val left = HandState()
    private val right = HandState()

    var pinched = false
        private set
    var freshPress = false
        private set
    var pinchDuration = 0f
        private set

    /** Clear live samples on provider shutdown. A resting hand still needs a real release. */
    fun reset() {
        left.reset()
        right.reset()
        pinched = false
        freshPress = false
        pinchDuration = 0f
    }

    fun update(
        dt: Float,
        leftReady: Boolean, leftValue: Float,
        rightReady: Boolean, rightValue: Float,
        auto: Boolean = false
    ): Boolean {
        val step = inputStep(dt)
        val limit = if (auto) AUTO_RELEASE_S else MANUAL_RELEASE_S
        val pressedLeft = left.update(step, leftReady, leftValue, limit)
        val pressedRight = right.update(step, rightReady, rightValue, limit)
        freshPress = pressedLeft || pressedRight
        pinched = left.active || right.active
        pinchDuration = max(left.holdTime, right.holdTime)
        return pinched
    }
}

/** Shared placement in flight-space metres and layout in Controls panel dp. */
internal object DeckBar {
    const val WIDTH_DP = 900
    const val HEIGHT_DP = 112
    const val WIDTH_M = 1.64f
    const val HEIGHT_M = WIDTH_M * HEIGHT_DP / WIDTH_DP
    const val CENTER_X = 0f
    const val CENTER_Y = -1.24f
    const val CENTER_Z = -2.06f
    const val PITCH_RAD = -0.56f

    const val SLOT_PAUSE_W = 136
    const val SLOT_MODE_W = 196
    const val SLOT_CENTER_W = 136
    const val SLOT_HOME_W = 144
    const val SLOT_GAP_DP = 10

    private const val ROW_WIDTH_DP = SLOT_PAUSE_W + SLOT_MODE_W + SLOT_CENTER_W + SLOT_HOME_W + 3 * SLOT_GAP_DP
    private const val ROW_LEFT_DP = (WIDTH_DP - ROW_WIDTH_DP) * 0.5f
    private const val SPLIT_0_1 = ROW_LEFT_DP + SLOT_PAUSE_W + SLOT_GAP_DP * 0.5f
    private const val SPLIT_1_2 = SPLIT_0_1 + SLOT_GAP_DP + SLOT_MODE_W
    private const val SPLIT_2_3 = SPLIT_1_2 + SLOT_GAP_DP + SLOT_CENTER_W
    private const val ROW_RIGHT_DP = ROW_LEFT_DP + ROW_WIDTH_DP

    fun hitSlot(u: Float, v: Float, expanded: Boolean): Int {
        // Only Compose handles direct clicks on the collapsed pause pill.
        if (!expanded || !u.isFinite() || !v.isFinite()) return -1
        val xDp = u * WIDTH_DP
        if (v * HEIGHT_DP !in 12f..100f) return -1
        return when {
            xDp in (ROW_LEFT_DP - 8f)..<SPLIT_0_1 -> 0
            xDp in SPLIT_0_1..<SPLIT_1_2 -> 1
            xDp in SPLIT_1_2..<SPLIT_2_3 -> 2
            xDp in SPLIT_2_3..(ROW_RIGHT_DP + 8f) -> 3
            else -> -1
        }
    }
}

/** Project a flight-space ray onto the tilted Controls panel. Compose UV starts at top left. */
internal fun projectRayToDeck(
    originX: Float, originY: Float, originZ: Float,
    dirX: Float, dirY: Float, dirZ: Float,
    out: FloatArray
): Boolean {
    if (!originX.isFinite() || !originY.isFinite() || !originZ.isFinite() ||
        !dirX.isFinite() || !dirY.isFinite() || !dirZ.isFinite()
    ) return false
    val cosP = cos(DeckBar.PITCH_RAD)
    val sinP = sin(DeckBar.PITCH_RAD)
    // Panel front normal is (0, -sinP, cosP).
    val denom = dirZ * cosP - dirY * sinP
    if (denom >= -0.08f) return false
    val dx = DeckBar.CENTER_X - originX
    val dy = DeckBar.CENTER_Y - originY
    val dz = DeckBar.CENTER_Z - originZ
    val t = (dz * cosP - dy * sinP) / denom
    if (!t.isFinite() || t <= 0.1f) return false
    val hx = t * dirX - dx
    val hy = t * dirY - dy
    val hz = t * dirZ - dz
    val localY = hy * cosP + hz * sinP
    out[0] = 0.5f + hx / DeckBar.WIDTH_M
    out[1] = 0.5f - localY / DeckBar.HEIGHT_M
    return true
}

/** Head pitch opens the deck. Eyes (or the head ray) then select an individual button. */
internal class DeckGazeTracker {
    companion object {
        private const val HEAD_OPEN_Y = -0.44f
        private const val OPEN_DWELL_S = 0.22f
        private const val HEAD_STAY_Y = -0.32f
        private const val HOLD_S = 0.40f
        private const val SLOT_DWELL_S = 0.14f
        private const val SMOOTH_RATE = 20f
    }

    private val uvBuf = FloatArray(2)
    private var openTime = 0f
    private var leaveTime = 0f
    private var candidate = -1
    private var slotTime = 0f

    var lookingDown = false
        private set
    var u = 0.5f
        private set
    var v = 0.5f
        private set
    var gazeOnBar = false
        private set
    var gazeVisible = false
        private set
    var hoveredSlot = -1
        private set

    fun reset() {
        openTime = 0f
        leaveTime = 0f
        candidate = -1
        slotTime = 0f
        lookingDown = false
        u = 0.5f
        v = 0.5f
        gazeOnBar = false
        gazeVisible = false
        hoveredSlot = -1
    }

    fun update(
        dt: Float,
        inMenu: Boolean,
        headX: Float, headY: Float, headZ: Float,
        headDirX: Float, headDirY: Float, headDirZ: Float,
        eyeActive: Boolean = false,
        eyeX: Float = headX, eyeY: Float = headY, eyeZ: Float = headZ,
        eyeDirX: Float = headDirX, eyeDirY: Float = headDirY, eyeDirZ: Float = headDirZ
    ) {
        if (inMenu) {
            reset()
            return
        }
        val step = inputStep(dt)
        var slotStep = step
        if (!lookingDown) {
            openTime = if (headDirY < HEAD_OPEN_Y) openTime + step else 0f
            if (openTime < OPEN_DWELL_S - TIMER_EPS_S) return
            lookingDown = true
            // The opening dwell never counts toward arming a button.
            slotStep = (openTime - OPEN_DWELL_S).coerceAtLeast(0f)
        } else {
            leaveTime = if (headDirY <= HEAD_STAY_Y) 0f else leaveTime + step
            if (leaveTime >= HOLD_S - TIMER_EPS_S) {
                reset()
                return
            }
        }

        val hit = if (eyeActive) {
            projectRayToDeck(eyeX, eyeY, eyeZ, eyeDirX, eyeDirY, eyeDirZ, uvBuf)
        } else {
            projectRayToDeck(headX, headY, headZ, headDirX, headDirY, headDirZ, uvBuf)
        }
        val rawU = uvBuf[0]
        val rawV = uvBuf[1]
        gazeOnBar = hit && rawU in -0.04f..1.04f && rawV in -0.25f..1.25f
        val visible = hit && rawU in 0f..1f && rawV in 0f..1f
        if (visible) {
            val alpha = if (gazeVisible && step > 0f) 1f - exp(-SMOOTH_RATE * step) else 1f
            u += (rawU - u) * alpha
            v += (rawV - v) * alpha
        }
        gazeVisible = visible

        // Only smooth the drawn cursor. A raw slot change must disarm the old button immediately.
        val slot = if (hit) DeckBar.hitSlot(rawU, rawV, lookingDown) else -1
        if (slot != candidate) {
            candidate = slot
            slotTime = 0f
        }
        if (slot >= 0) slotTime += slotStep
        hoveredSlot = if (slotTime >= SLOT_DWELL_S - TIMER_EPS_S) slot else -1
    }
}

/** Share one click cooldown across the hardware and native Compose ray paths. */
internal class DeckClickGate {
    companion object {
        private const val COOLDOWN_S = 0.32f
        private const val SUPPRESS_S = 0.55f
    }

    private var wasTriggerPressed = false
    private var cooldown = 0f
    private var suppression = 0f
    val suppressingWeapon get() = suppression > 0f

    private fun remaining(timer: Float, step: Float) =
        if (timer - step <= TIMER_EPS_S) 0f else timer - step

    fun reset() {
        wasTriggerPressed = false
        cooldown = 0f
        suppression = 0f
    }

    fun update(
        dt: Float,
        hoveredSlot: Int,
        freshPinchPress: Boolean,
        triggerPressed: Boolean,
        pinchHeld: Boolean = freshPinchPress
    ): Int {
        val step = inputStep(dt)
        cooldown = remaining(cooldown, step)
        suppression = if (pinchHeld || triggerPressed) remaining(suppression, step) else 0f
        val triggerRising = triggerPressed && !wasTriggerPressed
        wasTriggerPressed = triggerPressed
        val hardwareRising = freshPinchPress || triggerRising
        if (hardwareRising && hoveredSlot >= 0 && cooldown <= 0f) {
            cooldown = COOLDOWN_S
            suppression = SUPPRESS_S
            return hoveredSlot
        }
        return -1
    }

    fun allowComposeClick(): Boolean {
        if (cooldown > 0f) return false
        cooldown = COOLDOWN_S
        return true
    }
}
