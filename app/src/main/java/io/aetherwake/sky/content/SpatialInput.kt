package io.aetherwake.sky.content

import io.aetherwake.sky.DetailLevel
import io.aetherwake.sky.Game
import io.aetherwake.sky.GameConvoy
import io.aetherwake.sky.GameIceSurface
import io.aetherwake.sky.GameKind
import io.aetherwake.sky.GameObject
import io.aetherwake.sky.ramp
import io.aetherwake.sky.sightHitFraction
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.sin
import kotlin.math.sqrt

internal object TrackingPermissions {
    const val EYE = "com.picovr.permission.EYE_TRACKING"
    const val HAND = "com.picovr.permission.HAND_TRACKING"
    val ALL = arrayOf(EYE, HAND)
}

internal const val MAX_AIM = 1.65f

/**
 * Intersect a 3D ray (origin P, direction D) in the calibrated flight frame (-Z forward)
 * with the live reticle plane at z = -aimDepth and normalize to
 * Game aim coordinates in [-MAX_AIM, MAX_AIM]. Returns false when the ray points away from the plane.
 */
internal fun projectRayToAim(
    originX: Float, originY: Float, originZ: Float,
    dirX: Float, dirY: Float, dirZ: Float,
    out: FloatArray,
    aimDepth: Float = SweepAim.MARK_DEPTH
): Boolean {
    if (!originX.isFinite() || !originY.isFinite() || !originZ.isFinite() ||
        !dirX.isFinite() || !dirY.isFinite() || !dirZ.isFinite() || !aimDepth.isFinite()
    ) return false
    if (dirZ >= -0.15f) return false
    val depth = aimDepth.coerceIn(4f, 120f)
    val planeZ = -depth
    val dzToPlane = planeZ - originZ
    if (dzToPlane >= -0.2f) return false
    val t = dzToPlane / dirZ
    if (!t.isFinite() || t <= 0.1f) return false
    val hitX = originX + t * dirX
    val hitY = originY + t * dirY
    out[0] = (hitX / (depth * Game.SLOPE_X)).coerceIn(-MAX_AIM, MAX_AIM)
    out[1] = (hitY / (depth * Game.SLOPE_Y)).coerceIn(-MAX_AIM, MAX_AIM)
    return true
}

/** Distance from the visual centre to the safe bracket plane, in metres. */
internal fun frontClearance(kind: GameKind, size: Float): Float = when (kind) {
    GameKind.MISSILE -> .62f * size + .28f
    GameKind.JELLY -> .62f * size + .35f
    GameKind.RAY -> .60f * size + .35f
    GameKind.TURRET, GameKind.ANCHOR -> .72f * size + .42f
    GameKind.COVER, GameKind.CORE -> .64f * size + .48f
    GameKind.CINDER, GameKind.ECLIPSE, GameKind.RUIN, GameKind.SHIP -> .68f * size + .45f
    else -> .60f * size + .32f // DRONE and other small targets
}

/** Mounted targets can sit inside a rail. Test the same oriented boxes as route visibility
 * from the live head pose. Ignore foreground occluders beyond the bracket's travel range. */
internal fun computeParentHullClearDist(
    g: Game, target: GameObject, viewerX: Float, viewerY: Float, viewerZ: Float
): Float {
    var nearest = 1f
    val objects = g.objects
    for (i in objects.indices) {
        val hull = objects[i]
        if (hull === target || hull.expired || hull.age < 0f) continue
        when (hull.kind) {
            GameKind.SHIP, GameKind.BOW, GameKind.STERN, GameKind.CINDER,
            GameKind.RUIN, GameKind.ECLIPSE, GameKind.ISLAND -> {
                val hit = hull.sightHitFraction(viewerX, viewerY, viewerZ, target.x, target.y, target.z, g.dive)
                if (hit >= .78f && hit < nearest) nearest = hit
            }
            else -> continue
        }
    }
    if (nearest == 1f) return Float.POSITIVE_INFINITY
    val dx = target.x - viewerX
    val dy = target.y - viewerY
    val dz = target.z - viewerZ
    return nearest * sqrt(dx * dx + dy * dy + dz * dz) - .32f
}

/**
 * Move an opaque bracket along the eye-to-target ray, keeping its apparent size and centre.
 * Writes x, y, z, yaw, pitch, scale and forward depth into the caller's seven floats.
 */
internal fun computeTargetMarkerPose(
    kind: GameKind,
    ox: Float, oy: Float, oz: Float, size: Float,
    viewerX: Float, viewerY: Float, viewerZ: Float,
    pulse: Float,
    out: FloatArray,
    maxClearDist: Float = Float.POSITIVE_INFINITY
) {
    val dx = ox - viewerX
    val dy = oy - viewerY
    val dz = oz - viewerZ
    val targetDist = sqrt(dx * dx + dy * dy + dz * dz).coerceAtLeast(.5f)
    val surfaceDist = targetDist - frontClearance(kind, size)
    val clearDist = if (maxClearDist.isFinite()) min(surfaceDist, maxClearDist) else surfaceDist
    val placeDist = clearDist.coerceAtLeast(max(3.4f, .82f * targetDist))
    val ratio = placeDist / targetDist
    val mx = viewerX + ratio * dx
    val my = viewerY + ratio * dy
    val mz = viewerZ + ratio * dz
    val markerDepth = (-mz).coerceAtLeast(1.5f)

    // Yaw then pitch turns local +Z toward the viewer without rolling the brackets.
    val toEyeX = viewerX - mx
    val toEyeY = viewerY - my
    val toEyeZ = viewerZ - mz
    val yaw = atan2(toEyeX, toEyeZ)
    val pitch = -atan2(toEyeY, max(0.001f, hypot(toEyeX, toEyeZ)))
    // Preserve the original projected width at the new surface depth, including off-axis targets.
    val targetDepth = (-oz).coerceAtLeast(.5f)
    val headScale = max(.041f * targetDepth, size * 1.18f).coerceAtMost(targetDepth * .141f)
    val baseScale = headScale * (markerDepth / targetDepth)
    val scale = baseScale * pulse
    out[0] = mx
    out[1] = my
    out[2] = mz
    out[3] = yaw
    out[4] = pitch
    out[5] = scale
    out[6] = markerDepth
}

/** Track target depth crisply both inward and outward so the reticle stays fused in stereo VR. */
internal fun stepReticleDepth(
    current: Float,
    targetDepth: Float,
    dt: Float,
    snap: Boolean = false
): Float {
    val goal = if (targetDepth.isFinite()) targetDepth.coerceIn(4.5f, 110f) else SweepAim.MARK_DEPTH
    if (snap || !dt.isFinite() || dt <= 0f || !current.isFinite()) return goal
    val cur = current.coerceIn(4.5f, 110f)
    val step = dt.coerceIn(0f, 0.25f)
    val rate = if (goal < cur) 18f else 10f
    return (cur + (goal - cur) * (1f - exp(-rate * step))).coerceIn(4.5f, 110f)
}

/** Sample the projected tow between its two sockets, in metres, with +Y up and +Z aft. */
internal object ChainCatenary {
    const val MAX_SEGMENTS = 4

    fun segmentCount(length: Float): Int = if (length > 18f) MAX_SEGMENTS else 1

    fun samplePoint(
        u: Float,
        x0: Float, y0: Float, z0: Float,
        x1: Float, y1: Float, z1: Float,
        chordLen: Float, time: Float, slot: Int, progress: Float,
        out: FloatArray
    ) {
        // Copy the sockets exactly, even when the endpoint magnitudes differ greatly.
        if (u <= 0f || u >= 1f) {
            out[0] = if (u <= 0f) x0 else x1
            out[1] = if (u <= 0f) y0 else y1
            out[2] = if (u <= 0f) z0 else z1
            return
        }
        val w = 4f * u * (1f - u)
        val baseSag = (.068f * chordLen).coerceIn(1.3f, 7.2f)
        val strain = 1f + .14f * sin(time * 1.35f + slot * 1.73f)
        val releaseWhip = if (progress > 0f) 1f + 1.55f * sin(progress.coerceIn(0f, 1f) * 3.1415927f) else 1f
        val sagY = baseSag * strain * releaseWhip * w
        val slipZ = (.024f * chordLen).coerceIn(.35f, 2.5f) * w
        val tremor = .16f * sin(time * 5.2f + u * 6.2831853f + slot * 1.1f) * w
        out[0] = x0 + (x1 - x0) * u + tremor
        out[1] = y0 + (y1 - y0) * u - sagY
        out[2] = z0 + (z1 - z0) * u + slipZ
    }

    fun segmentAsset(segLen: Float, totalLen: Float, progress: Float, fastened: Boolean): String =
        DetailLevel.chainAsset(segLen, totalLen, progress, fastened)

    fun segmentSpan(asset: String, segLen: Float, heavy: Boolean): Float =
        DetailLevel.chainSpan(asset, segLen, heavy)
}

internal const val SKY_ENVELOPE_START = 300f
internal const val SKY_ENVELOPE_MARGIN = 62f

/** Compress the farthest surface smoothly inside the sun, preserving its angular extent. */
internal fun skyEnvelopeFactor(maxFarRadius: Float): Float {
    if (maxFarRadius <= SKY_ENVELOPE_START) return 1f
    val excess = maxFarRadius - SKY_ENVELOPE_START
    return (SKY_ENVELOPE_START + SKY_ENVELOPE_MARGIN * excess / (SKY_ENVELOPE_MARGIN + excess)) / maxFarRadius
}

/** Conservative GLB sphere radii in half-size units, including far meshes. */
internal fun actorBoundRadiusFactor(kind: GameKind, slot: Int = 0): Float = when (kind) {
    GameKind.WHALE -> 1.16f
    GameKind.WOUND -> 1.60f
    GameKind.TURRET -> 1.36f
    GameKind.SHIP, GameKind.BOW, GameKind.STERN -> 1.05f
    GameKind.ISLAND -> if (slot % 4 == 1) 1.92f else 2.98f
    GameKind.ARCH -> 2.20f
    GameKind.ICE -> 1.62f
    GameKind.RUIN -> 1.48f
    GameKind.CINDER -> 1.15f
    GameKind.JELLY -> 1.54f
    GameKind.RAY -> 1.06f
    GameKind.ECLIPSE -> 1.36f
    else -> 1.10f
}

internal fun skyCoordinate(eye: Float, value: Float, alpha: Float): Float =
    if (alpha == 1f) value else eye + (value - eye) * alpha

/** One projection per frame, shared by both eyes. Keep all simulation coordinates physical. */
internal class SkyEnvelope {
    private var eyeX = 0f
    private var eyeY = 0f
    private var eyeZ = 0f
    private var dive = 0f
    private var scenic = false
    private var rescue = false
    private var convoyAlpha = 1f
    // GameConvoy: three tug slots (3..5), then the flagship (1) carrying both bow lines.
    private val shipAlpha = FloatArray(4)

    private fun range(x: Float, y: Float, z: Float): Float {
        val dx = x - eyeX
        val dy = y - eyeY
        val dz = z - eyeZ
        return sqrt(dx * dx + dy * dy + dz * dz)
    }

    fun farRadius(o: GameObject): Float {
        val r = range(o.x, o.y, o.z)
        if (o.kind == GameKind.CHAIN) {
            val dx = o.x2 - o.x
            val dy = o.y2 - o.y
            val dz = o.z2 - o.z
            val length = sqrt(dx * dx + dy * dy + dz * dz)
            val key = DetailLevel.chain(o)
            // Maximum local XZ radius of the three link meshes, rounded outwards.
            val width = when (key) {
                "chain" -> .005f
                "chain_loose" -> .086f
                else -> .0082f
            }
            return max(r, range(o.x2, o.y2, o.z2)) + width * DetailLevel.chainSpan(key, o.size, length)
        }
        val distance = if (o.kind == GameKind.ICE) max(r, range(o.x, GameIceSurface.height(o, dive), o.z)) else r
        return distance + .5f * o.size * actorBoundRadiusFactor(o.kind, o.slot)
    }

    fun fadeAlpha(kind: GameKind, slot: Int, size: Float, x: Float, y: Float, z: Float): Float =
        skyEnvelopeFactor(range(x, y, z) + .5f * size * actorBoundRadiusFactor(kind, slot))

    private fun member(o: GameObject): Boolean = when (o.kind) {
        // Untethered calves pass close to the rider and keep their own range.
        GameKind.WHALE -> o.slot == 0
        GameKind.WOUND -> true
        GameKind.SHIP -> (rescue && (o.slot == 1 || o.slot in 3..5)) ||
            (scenic && o.slot >= 3 && !o.targetable)
        GameKind.ANCHOR, GameKind.CHAIN -> (scenic || rescue) && o.slot in 0..4 && !o.targetable
        else -> false
    }

    fun update(g: Game, viewerX: Float, viewerY: Float, viewerZ: Float) {
        eyeX = viewerX
        eyeY = viewerY
        eyeZ = viewerZ
        dive = g.dive
        scenic = g.time < GameConvoy.START
        rescue = g.convoyActive
        var far = 0f
        val objects = g.objects
        for (i in objects.indices) {
            val o = objects[i]
            if (o.age >= 0f && member(o)) far = max(far, farRadius(o))
        }
        convoyAlpha = skyEnvelopeFactor(far)
        if (!rescue) return
        shipAlpha.fill(1f)
        for (i in objects.indices) {
            val o = objects[i]
            if (o.age < 0f || o.kind != GameKind.SHIP) continue
            val index = if (o.slot == 1) 3 else o.slot - 3
            if (index !in shipAlpha.indices) continue
            // Keep combat at forward depths through 120 m unscaled. Far off-axis escorts join by 260 m.
            val blend = max(ramp(-o.z, 120f, 230f), ramp(farRadius(o), 236f, 260f))
            shipAlpha[index] = if (blend >= 1f) convoyAlpha else 1f + (convoyAlpha - 1f) * blend
        }
    }

    fun alpha(o: GameObject): Float {
        val group = when {
            rescue && o.kind == GameKind.SHIP && o.slot == 1 -> shipAlpha[3]
            rescue && o.kind == GameKind.SHIP && o.slot in 3..5 -> shipAlpha[o.slot - 3]
            // Guns, winches, shrouds and lock pins all carry the tug's stamp.
            rescue && o.stamp in 160..162 &&
                (o.kind == GameKind.TURRET || o.kind == GameKind.ANCHOR || o.kind == GameKind.COVER) ->
                shipAlpha[o.stamp - 160]
            member(o) -> convoyAlpha
            else -> 1f
        }
        return min(group, skyEnvelopeFactor(farRadius(o)))
    }

    // Only a rescue line can straddle a close combat hull and a distant dorsal pin.
    // Its two endpoints must follow their respective parents, including at release.
    fun chainStartAlpha(o: GameObject, alpha: Float): Float {
        if (!rescue || o.slot !in 0..4) return alpha
        val upper = shipAlpha[min(o.slot, 3)]
        // The released chain contracts to the lower endpoint as progress approaches 1.
        return upper + (alpha - upper) * o.progress
    }
}

/**
 * Saccade-aware adaptive eye-gaze filter with blink-droop rejection and staleness fallback.
 *
 * - During fixation (low angular speed), damps physiological micro-jitter (~4.2 Hz cutoff)
 *   so small targets stay steadily focused.
 * - During saccades (fast eye jump to a new target), opens cutoff up to 32 Hz for sub-frame snap.
 * - During brief natural eye blinks (missing frame or sudden downward eyelid droop), holds the
 *   last clean aim for up to 220 ms so blinking never drops locks or pulls the sight downward.
 */
internal class EyeAimFilter {
    companion object {
        private const val MIN_CUTOFF_HZ = 3.8f
        private const val MAX_CUTOFF_HZ = 30f
        private const val DEAD_SPEED = 3.5f
        private const val SPEED_GAIN = 2.8f
        private const val BLINK_HOLD_S = 0.22f
        private const val STALE_TIMEOUT_S = 0.35f
        private const val BLINK_DROP_Y = -0.78f
        private const val BLINK_JUMP_Y = 0.45f
    }

    private var hasSample = false
    private var lastTimestamp = 0L
    private var staleTime = 0f
    private var blinkHold = 0f

    var active = false
        private set
    var x = 0f
        private set
    var y = 0f
        private set

    fun reset() {
        hasSample = false
        lastTimestamp = 0L
        staleTime = 0f
        blinkHold = 0f
        active = false
        x = 0f
        y = 0f
    }

    fun update(dt: Float, rawX: Float, rawY: Float, valid: Boolean, timestamp: Long) {
        val step = dt.coerceIn(0f, 0.25f)
        val fresh = valid && timestamp > 0L && rawX.isFinite() && rawY.isFinite()
        if (!fresh) {
            if (hasSample && blinkHold < BLINK_HOLD_S) {
                blinkHold += step
                active = true
            } else {
                active = false
            }
            return
        }

        if (timestamp == lastTimestamp) {
            staleTime += step
            if (staleTime > STALE_TIMEOUT_S) {
                active = false
            }
            return
        }
        lastTimestamp = timestamp
        staleTime = 0f

        val cx = rawX.coerceIn(-MAX_AIM, MAX_AIM)
        val cy = rawY.coerceIn(-MAX_AIM, MAX_AIM)

        // Reject transient downward eyelid-closure droop during natural blinks.
        if (hasSample && cy < BLINK_DROP_Y && (y - cy) > BLINK_JUMP_Y && blinkHold < BLINK_HOLD_S) {
            blinkHold += step
            active = true
            return
        }
        blinkHold = 0f

        if (!hasSample || !active || step <= 0f) {
            x = cx
            y = cy
            hasSample = true
            active = true
            return
        }

        val speed = hypot(cx - x, cy - y) / max(step, 1f / 240f)
        val cutoff = (MIN_CUTOFF_HZ + SPEED_GAIN * max(0f, speed - DEAD_SPEED)).coerceAtMost(MAX_CUTOFF_HZ)
        val alpha = 1f - exp((-2.0 * PI * cutoff * step).toFloat())
        x = (x + (cx - x) * alpha).coerceIn(-MAX_AIM, MAX_AIM)
        y = (y + (cy - y) * alpha).coerceIn(-MAX_AIM, MAX_AIM)
        active = true
    }
}

/**
 * Adaptive seated <-> standing eye-height tracker.
 *
 * Keeps the horizon and flight origin rock-steady during normal small head motion (< 14-18 cm),
 * while smoothly gliding originY to match the user's real eye height whenever they sit down
 * or stand up (both in menus and mid-flight).
 */
internal class PostureHeight {
    companion object {
        private const val MENU_DEADBAND_M = 0.14f
        private const val FLIGHT_DEADBAND_M = 0.18f
        private const val MENU_HOLD_S = 0.40f
        private const val FLIGHT_HOLD_S = 0.65f
        private const val INSTANT_MENU_SHIFT_M = 0.34f
        private const val GLIDE_RATE = 2.6f
        private const val MAX_SPEED_MPS = 0.72f
        private const val SETTLE_M = 0.012f
    }

    var originY = 0f
        private set
    private var driftTime = 0f
    private var adapting = false

    fun reset(eyeStageY: Float) {
        originY = eyeStageY
        driftTime = 0f
        adapting = false
    }

    /** Returns incremental vertical adjustment (in meters) to apply to the flight origin Y. */
    fun update(dt: Float, headStageY: Float, inMenu: Boolean): Float {
        if (!headStageY.isFinite()) return 0f
        val step = dt.coerceIn(0f, 0.25f)
        val dy = headStageY - originY
        val absDy = abs(dy)
        if (!adapting) {
            val deadband = if (inMenu) MENU_DEADBAND_M else FLIGHT_DEADBAND_M
            val hold = if (inMenu) MENU_HOLD_S else FLIGHT_HOLD_S
            if (absDy <= deadband) {
                driftTime = 0f
                return 0f
            }
            if (inMenu && absDy >= INSTANT_MENU_SHIFT_M) {
                adapting = true
                driftTime = 0f
            } else {
                driftTime += step
                if (driftTime < hold) return 0f
                adapting = true
                driftTime = 0f
            }
        }
        if (absDy <= SETTLE_M) {
            originY = headStageY
            adapting = false
            return dy
        }
        if (step <= 0f) return 0f
        val rawDelta = dy * (1f - exp(-GLIDE_RATE * step))
        val limit = MAX_SPEED_MPS * step
        val clamped = rawDelta.coerceIn(-limit, limit)
        val delta = if (abs(clamped) > absDy) dy else clamped
        originY += delta
        return delta
    }
}
