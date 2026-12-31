package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import kotlin.math.*

/**
 * Unified 3D convoy space for the Act 1 whale rescue (158–562 s).
 *
 * The great whale and all four captor airships (three flanking tugs + the lead flagship)
 * cruise forward along a steady world heading (-Z). The airships never spin in place:
 * instead, the player's wyvern maneuvers around the steady formation in 3D space, banking
 * from the whale's back up each taut tether chain to knock out each airship's winch one by
 * one, diving underneath the flagship's keel from starboard to port, and finally shattering
 * its furnace so the freed whale can surge continuously up from below.
 *
 * Destroying each airship's winch (or the flagship's furnace core) immediately snaps and
 * drops its physical chains from the whale's back rather than waiting on hardcoded timers.
 */
internal class GameConvoy(private val g: Game, private val text: ObjectiveText) {
    companion object {
        const val START = 158f
        const val END = 562f
        private const val CHAIN_DROP_SECONDS = 2.4f
        private const val TUG_FALL_SECONDS = 9.5f
        private const val V_TOW = 24f
        private const val TURN_LEAD = .35f

        // Convoy coordinates are in metres. Negative Z is the common tow direction.
        private val tugX = floatArrayOf(54f, -58f, 58f)
        private val tugY = floatArrayOf(34f, 38f, 42f)
        private val tugZ = floatArrayOf(48f, -52f, -148f)
        private val tugSide = floatArrayOf(1f, -1f, 1f) // +1 starboard, -1 port
        private val tugGunZh = arrayOf("摧毁第 1 艘飞艇舰炮", "摧毁第 2 艘飞艇舰炮", "摧毁第 3 艘飞艇舰炮")
        private val tugGunEn = arrayOf("Destroy Airship 1 Guns", "Destroy Airship 2 Guns", "Destroy Airship 3 Guns")
        private val tugWinchZh = arrayOf("摧毁绞盘 · 切断第 1 条锁链", "摧毁绞盘 · 切断第 2 条锁链", "摧毁绞盘 · 切断第 3 条锁链")
        private val tugWinchEn = arrayOf("Destroy Winch · Sever Chain 1", "Destroy Winch · Sever Chain 2", "Destroy Winch · Sever Chain 3")
        private val chainSeveredZh = Array(4) { "锁链已断 ($it/3) · 转向下一艘飞艇" }
        private val chainSeveredEn = Array(4) { "Chain Severed ($it/3) · Next Airship" }
        private val tugStart = floatArrayOf(222f, 279f, 326f)
        private val tugEnd = floatArrayOf(257f, 311f, 353f)
        private val tugGuns = intArrayOf(5, 5, 7)

        // Lead Flagship Dreadnought ahead of the whale's bow collar.
        private const val FLAG_X = 0f
        private const val FLAG_Y = 48f
        private const val FLAG_Z = -252f
        private const val FLAG_SIZE = 79f
        private const val RUPTURE_INTERVAL = 2.4f
        private const val LAST_VENT = 483.4f
        const val BREACH_LAUNCH = 486.2f
        private const val IMPACT = 489.5f
        private const val BREACH_PITCH = 1.52f
        private const val MUZZLE = 241.5f // Forward extent of whale.glb at 504 m.
    }

    /** Camera pose in convoy space. Positive heading = player turned RIGHT (+courseHeading). */
    private class Key(val t: Float, val x: Float, val y: Float, val z: Float, val heading: Float)

    private val keys = arrayOf(
        // Start astern of the flukes. Catch the wake before crossing to the first winch.
        Key(158f, -28f, 330f, 324f, 0f),
        Key(166f, -23f, 32f, 306f, .065f),
        Key(176f, -17f, 12f, 277f, .09f),
        Key(190f, 18f, 18f, 212f, -.08f),
        Key(202f, 45f, 26f, 162f, -.27f),
        Key(212f, 71f, 31f, 109f, -.49f),
        Key(222f, 89f, 34f, 53f, -1.31f),
        Key(241f, 86f, 32f, 56f, -1.26f),
        Key(252f, 86f, 27f, 68f, -.98f),
        // Hold the gunwale through release. Face along the port crossing until
        // the lateral speed dies away, then turn in towards the eye.
        Key(254.5f, 86f, 27f, 62f, -1.06f),
        Key(257f, 51f, 23f, -7f, -.42f),
        Key(260.7f, -35f, 10f, -58f, -.57f),
        Key(262.8f, -79f, -9f, -95f, .06f),
        Key(266.5f, -79.3f, -54f, -133.56f, GameKun.SIDE),
        Key(274.5f, -79.3f, -54f, -133.56f, GameKun.SIDE),
        Key(277.8f, -99f, 12f, -80f, 1.51f),
        Key(280.3f, -96f, 38f, -47f, 1.35f),
        Key(297f, -92f, 39f, -45f, 1.26f),
        Key(308f, -90f, 32f, -31f, .99f),
        // Follow the starboard chain across the ridge before opening the broadside.
        Key(312f, -70f, 25f, -12f, .33f),
        Key(316f, -17f, 19f, -36f, .41f),
        Key(321f, 61f, 24f, -92f, .28f),
        Key(326f, 94f, 40f, -143f, -1.31f),
        Key(342f, 91f, 42f, -140f, -1.26f),
        Key(350f, 90f, 36f, -127f, -.98f),
        Key(355f, 85f, 36f, -172f, -1.15f),
        Key(359f, 62f, 41f, -224f, -1.34f),
        // Opposing galleries with a level, open passage under the keel.
        Key(363f, 49f, 47f, -250f, -1.49f),
        Key(382f, 47f, 49f, -263f, -1.52f),
        Key(401f, 46f, 44f, -252f, -1.46f),
        Key(405f, 44f, 39f, -245f, -1.37f),
        Key(411f, 0f, 10f, -238f, 0f),
        Key(417f, -45f, 43f, -252f, 1.47f),
        Key(437f, -45f, 47f, -245f, 1.48f),
        Key(450f, -44f, 50f, -234f, 1.48f),
        Key(463f, -45f, 44f, -255f, 1.48f),
        Key(476f, -44f, 48f, -237f, 1.48f),
        // Hold below the port rail until the hull folds, then climb clear of the fin.
        Key(480f, -49f, 40f, -244f, 1.46f),
        Key(484f, -49f, 39f, -246f, 1.48f),
        Key(IMPACT, -50f, 39.5f, -248f, 1.515f),
        Key(490.8f, -51f, 41f, -248.5f, 1.53f),
        Key(494.5f, -94f, 88f, -263f, 1.43f),
        Key(503f, -138f, 148f, -278f, 1.09f),
        Key(514f, -102f, 211f, -314f, .78f),
        Key(524f, -50f, 245f, -346f, .54f),
        Key(538f, 5f, 281f, -377f, .23f),
        Key(548f, 31f, 315f, -420f, .06f),
        Key(556f, 13f, 366f, -457f, -.04f),
        Key(562f, 0f, 380f, -477f, 0f)
    )

    // Adjacent quintics share the same velocity and acceleration at each key.
    private val slopeX = pchipSlopes { it.x }
    private val slopeY = pchipSlopes { it.y }
    private val slopeZ = pchipSlopes { it.z }
    private val slopeH = pchipSlopes { it.heading }
    private val accelX = accelerations(slopeX) { it.x }
    private val accelY = accelerations(slopeY) { it.y }
    private val accelZ = accelerations(slopeZ) { it.z }
    private val accelH = accelerations(slopeH) { it.heading }
    private val pathX = segments(slopeX, accelX) { it.x }
    private val pathY = segments(slopeY, accelY) { it.y }
    private val pathZ = segments(slopeZ, accelZ) { it.z }
    private val pathH = segments(slopeH, accelH) { it.heading }

    private fun pchipSlopes(get: (Key) -> Float): FloatArray {
        val n = keys.size
        val h = FloatArray(n - 1) { keys[it + 1].t - keys[it].t }
        val delta = FloatArray(n - 1) { (get(keys[it + 1]) - get(keys[it])) / h[it] }
        val m = FloatArray(n)
        for (i in 1 until n - 1) {
            val d0 = delta[i - 1]
            val d1 = delta[i]
            if (d0 * d1 <= 0f) {
                m[i] = 0f
            } else {
                val w1 = 2f * h[i] + h[i - 1]
                val w2 = h[i] + 2f * h[i - 1]
                m[i] = (w1 + w2) / (w1 / d0 + w2 / d1)
            }
        }
        m[0] = 0f
        m[n - 1] = 0f
        return m
    }

    // Bound the change in secant speed using the local tangent and the longer span.
    // Zero PCHIP tangents give zero acceleration at extrema and both ends of a hold.
    private fun accelerations(slope: FloatArray, get: (Key) -> Float): FloatArray {
        val a = FloatArray(keys.size)
        for (i in 1 until keys.lastIndex) {
            if (slope[i] == 0f) continue
            val left = keys[i].t - keys[i - 1].t
            val right = keys[i + 1].t - keys[i].t
            val before = (get(keys[i]) - get(keys[i - 1])) / left
            val after = (get(keys[i + 1]) - get(keys[i])) / right
            val limit = 2f * abs(slope[i]) / max(left, right)
            a[i] = (2f * (after - before) / (left + right)).coerceIn(-limit, limit)
        }
        return a
    }

    private fun segments(slope: FloatArray, accel: FloatArray, get: (Key) -> Float) =
        Array(keys.lastIndex) { i ->
            val h = (keys[i + 1].t - keys[i].t).toDouble()
            Quintic(
                get(keys[i]).toDouble(), get(keys[i + 1]).toDouble(),
                h * slope[i], h * slope[i + 1],
                .5 * h * h * accel[i], .5 * h * h * accel[i + 1]
            )
        }

    // Normalized Hermite coefficients. Keep the cancellation near u=1 in Double.
    private class Quintic(
        private val p: Double, end: Double,
        private val v: Double, w: Double,
        private val a: Double, b: Double
    ) {
        private val c = 10 * (end - p) - 6 * v - 4 * w - 3 * a + b
        private val d = -15 * (end - p) + 8 * v + 7 * w + 3 * a - 2 * b
        private val e = 6 * (end - p) - 3 * v - 3 * w - a + b

        fun value(u: Double) = (p + u * (v + u * (a + u * (c + u * (d + u * e))))).toFloat()
        fun derivative(u: Double) = v + u * (2 * a + u * (3 * c + u * (4 * d + u * 5 * e)))
    }

    // Live tether release state: indices 0..2 are the three towing airships, index 3 is the flagship.
    private val broken = BooleanArray(4)
    private val brokenAt = FloatArray(4) { Float.POSITIVE_INFINITY }
    private var lastSampleTime = Float.POSITIVE_INFINITY
    private var activeShip: GameObject? = null
    private var headingCos = 1f
    private var headingSin = 0f

    val engagedShip: GameObject? get() = activeShip
    val releasedTugs get() = (0..2).count { broken[it] }
    val flagshipFreed get() = broken[3]

    fun reset(time: Float) {
        lastSampleTime = time
        activeShip = null
        // Pre-populate past tether states when jumping directly to a later chapter.
        for (k in 0..2) {
            if (time >= tugEnd[k]) {
                broken[k] = true
                brokenAt[k] = tugEnd[k] - 4f
            } else {
                broken[k] = false
                brokenAt[k] = Float.POSITIVE_INFINITY
            }
        }
        if (time >= 480f) {
            broken[3] = true
            brokenAt[3] = 476f
        } else {
            broken[3] = false
            brokenAt[3] = Float.POSITIVE_INFINITY
        }
    }

    /** Publish one flight frame before either the mount or the convoy is placed. */
    fun sampleCamera(time: Float): Boolean {
        if (time < START || time >= END) {
            g.clearConvoy()
            return false
        }
        g.convoyActive = true
        if (time < lastSampleTime - .01f || time - lastSampleTime > 2f) {
            reset(time)
        }
        lastSampleTime = time
        evaluateCamera(time)
        return true
    }

    private var camX = 0f
    private var camY = 0f
    private var camZ = 0f

    private fun evaluateCamera(t: Float) {
        var lo = 0
        var hi = keys.lastIndex - 1
        while (lo < hi) {
            val mid = (lo + hi + 1) ushr 1
            if (keys[mid].t <= t) lo = mid else hi = mid - 1
        }
        val span = keys[lo + 1].t - keys[lo].t
        val u = (t - keys[lo].t).toDouble() / span
        camX = pathX[lo].value(u)
        camY = pathY[lo].value(u)
        camZ = pathZ[lo].value(u)
        val heading = pathH[lo].value(u)
        g.convoyHeading = heading
        headingCos = cos(heading)
        headingSin = sin(heading)

        // The rail is convoy-relative. Restore the tow speed before resolving
        // the air velocity in camera axes. The eye's breathing is framing only.
        val vx = (pathX[lo].derivative(u) / span).toFloat()
        val vy = (pathY[lo].derivative(u) / span).toFloat()
        val vz = (pathZ[lo].derivative(u) / span).toFloat()
        val localRightVel = vx * headingCos + (vz - V_TOW) * headingSin
        val localForwardVel = vx * headingSin - (vz - V_TOW) * headingCos
        val horizontal = hypot(localRightVel, localForwardVel).coerceAtLeast(18f)
        g.convoyPitch = atan2(vy, horizontal).coerceIn(-.58f, .54f)

        // A broadside hold needs a small nose correction but no sustained bank.
        // Only relative motion across the formation adds lateral steering.
        val sweep = smoothRamp(hypot(vx, vz), 0f, 14f)
        val steering = .16f * sweep * tanh(localRightVel / 14f)
        g.convoySlipYaw = -.22f * tanh(localRightVel / V_TOW)

        // Every span is longer than the lookahead. Cross a knot without
        // extrapolating the current quintic or mutating the sampled camera.
        val ahead = min(t + TURN_LEAD, END)
        val next = if (ahead >= keys[lo + 1].t && lo + 1 < keys.lastIndex) lo + 1 else lo
        val nextSpan = keys[next + 1].t - keys[next].t
        val nextU = (ahead - keys[next].t).toDouble() / nextSpan
        val activeHeadingRate = headingRate(lo, t, span, u)
        val leadRate = headingRate(next, ahead, nextSpan, nextU)
        val turnRate = .36f * activeHeadingRate + .64f * leadRate + steering
        g.convoyTurn = .92f * tanh(turnRate / (.22f * .92f))

        // Keep the camera outside the moving cornea. Match the same YXZ pose used by
        // placeWhale including the exact lift of any player-released tow.
        val hold = smoothPulse(t, 262.8f, 266.5f, 274.5f, 277.8f)
        if (hold > 0f) {
            val eye = passageTarget
            captivePose(eye, t)
            eye.attach(eye, GameKun.EYE_X, GameKun.EYE_Y, GameKun.EYE_Z)
            camX += (eye.x - 23.65f - camX) * hold
            camY += (eye.y - 1.2f - camY) * hold
            camZ += (eye.z - camZ) * hold
        }
    }

    // Match the shared linear tangent on each side of a knot for a C2 heading rate.
    private fun headingRate(i: Int, t: Float, span: Float, u: Double): Float {
        val rate = (pathH[i].derivative(u) / span).toFloat()
        val knot = if (u < .5) i else i + 1
        val offset = t - keys[knot].t
        if (abs(offset) >= .25f) return rate
        val tangent = slopeH[knot] + accelH[knot] * offset
        return tangent + (rate - tangent) * smoothRamp(abs(offset), 0f, .25f)
    }

    private fun whaleFreedomLift(t: Float): Float {
        var freed = 0f
        for (k in 0..3) {
            if (broken[k]) freed += .25f * smoothRamp(t - brokenAt[k], 0f, 3.6f)
        }
        return 14f * freed
    }

    /** Transform a convoy-space point and yaw into the player's inertial flight frame. */
    private fun toFlight(
        obj: GameObject, ox: Float, oy: Float, oz: Float,
        oyaw: Float, opitch: Float, oroll: Float
    ) {
        val dx = ox - camX
        val dy = oy - camY
        val dz = oz - camZ
        val c = headingCos
        val s = headingSin
        obj.place(dx * c + dz * s, dy, -dx * s + dz * c)
        obj.yaw = oyaw + g.convoyHeading
        obj.pitch = opitch
        obj.roll = oroll
    }

    private val passageTarget = GameObject(-1, WHALE, GameKun.LENGTH)
    val harness = DorsalHarness(g)
    private val lug = GameObject(-1, ANCHOR, 1f)

    /**
     * Step the unified convoy for t in [START, END]. Returns true if the furnace deadline expired.
     */
    fun update(dt: Float, starboardWing: () -> Unit, portWing: () -> Unit): Boolean {
        val t = g.time
        // GameRoute has already sampled this pose for the mount's bank.
        if (t != lastSampleTime) sampleCamera(t)
        activeShip = null

        val whale = placeWhale(t, dt)

        // Update the three flanking tether airships and their real live chains to the whale.
        for (k in 0..2) {
            updateTug(k, whale, t, dt)
        }

        // Update the lead Flagship Dreadnought (or its broken bow & stern after 489.5 s).
        val failed = updateFlagship(whale, t, dt, starboardWing, portWing)

        // Show the battle scar once the whale begins rising free.
        if (t >= 496f) g.wound(whale, dt)

        // First dawn whale-song call during the joint ascent out of the storm.
        if (t in 537.4f..543.5f) {
            val glint = g.actor(WAKE, 3, .1f, dt)
            glint.attach(whale, GameKun.EYE_X - .003f, GameKun.EYE_Y + .002f, GameKun.EYE_Z)
            glint.size = (-glint.z * .0043f).coerceIn(.015f, .35f)
            glint.x2 = glint.x + glint.size * 1.8f
            glint.y2 = glint.y + glint.size * .5f
            glint.z2 = glint.z + glint.size * 3f
            glint.trail = 1f
            g.listen(glint, 30, dt, g.tr("跟随蓝光 · 回应鲸歌", "Follow the Blue Glint · Answer Song"))
        }

        return failed
    }

    /** Integral of a smoothstep velocity ramp, in seconds at full speed. */
    private fun travel(t: Float, from: Float, to: Float): Float {
        if (t <= from) return 0f
        if (t >= to) return t - .5f * (from + to)
        val u = (t - from) / (to - from)
        return (t - from) * u * u * (1f - .5f * u)
    }

    // Build to 59 m/s, ease to 7 m/s past the hull, then resume the 17 m/s dawn climb.
    private fun rise(t: Float) = 59f * travel(t, BREACH_LAUNCH, 488f) -
        52f * travel(t, 491.5f, 492.5f) + 10f * travel(t, 497.5f, 503.5f)

    private fun flagX(t: Float) = FLAG_X + 1.8f * sin(.21f * t)
    private fun flagY(t: Float) = FLAG_Y + 1.8f * sin(.41f * t)
    private fun flagZ(t: Float) = FLAG_Z + .74f * cos(.29f * t)

    // The keel is 4.86 m below the pivot. Solve the low point for first contact at the split.
    private val diveFloor = flagY(IMPACT) - 4.86f - MUZZLE * sin(BREACH_PITCH) - rise(IMPACT)
    private fun breachDepth(t: Float) = flagZ(t) + MUZZLE * cos(BREACH_PITCH)

    private fun captivePose(whale: GameObject, t: Float) {
        val flagSlide = smoothRamp(t, 348f, 366f)
        val coil = smoothRamp(t, 480f, 485.5f)
        val dive = smoothRamp(t, 476f, 485.5f)
        val level = -48f + whaleFreedomLift(t) + 2.8f * sin(.37f * t)
        val pitch = .036f * sin(.48f * t) * (1f - dive) -
            .29f * smoothPulse(t, 476f, 479.5f, 481f, 484.5f) + BREACH_PITCH * coil
        val idleZ = -20f * flagSlide
        whale.place(
            flagX(t),
            level + (diveFloor - level) * dive,
            idleZ + (breachDepth(t) - idleZ) * coil
        )
        whale.yaw = .009f * sin(.23f * t) * (1f - dive)
        whale.pitch = pitch
        whale.roll = .027f * sin(.31f * t) * (1f - dive)
    }

    /** One adult from storm entry to the first broadside in sunlight, including the split. */
    private fun placeWhale(t: Float, dt: Float): GameObject {
        val whale = g.actor(WHALE, 0, GameKun.LENGTH, dt)
        if (t < 485.5f) {
            captivePose(whale, t)
            toFlight(whale, whale.x, whale.y, whale.z, whale.yaw, whale.pitch, whale.roll)
            return whale
        }

        val climb = smoothRamp(t, 494f, 546f)
        val riseY = diveFloor + rise(t)
        val x = flagX(t) * (1f - climb) +
            (155f + 55f * smoothRamp(t, 505f, 546f)) * climb
        val y = riseY * (1f - climb) + (210f + 58f * smoothRamp(t, 502f, 546f) + 6f * sin(.31f * t)) * climb
        val glide = smoothRamp(t, 494f, 540f)
        val stroke = (t - IMPACT) * smoothRamp(t, IMPACT, IMPACT + .6f)
        val z = (breachDepth(t) - 18f * stroke) * (1f - glide) +
            (FLAG_Z - 350f - 45f * smoothRamp(t, 515f, 546f)) * glide
        val pitch = BREACH_PITCH * (1f - smoothRamp(t, 494f, 508f)) +
            .34f * smoothPulse(t, 498f, 508f, 536f, 550f) + .05f * sin(.42f * t) * climb
        toFlight(whale, x, y, z, .42f * climb, pitch, .08f * sin(.36f * t) * climb)

        // Complete the blend before the ownership change. Both sides of 562 s then
        // evaluate exactly the same pose, including velocity and acceleration.
        if (t >= 561.5f) {
            GameOcean.passagePose(whale, t)
        } else if (t > 546f) {
            val join = smoothRamp(t, 546f, 561.5f)
            val target = passageTarget
            GameOcean.passagePose(target, t)
            whale.place(
                whale.x + (target.x - whale.x) * join,
                whale.y + (target.y - whale.y) * join,
                whale.z + (target.z - whale.z) * join
            )
            whale.yaw += (target.yaw - whale.yaw) * join
            whale.pitch += (target.pitch - whale.pitch) * join
            whale.roll *= 1f - join
        }
        return whale
    }

    private fun GameObject.attachWinch(tug: GameObject, side: Float) {
        attach(tug, side * .158f, -.092f, .44f)
    }

    private fun updateTug(k: Int, whale: GameObject, t: Float, dt: Float) {
        val isBroken = broken[k]
        val fallAge = if (isBroken) t - brokenAt[k] else 0f
        if (isBroken && fallAge > TUG_FALL_SECONDS) return

        val side = tugSide[k]
        val heave = t * .31f + k * 1.47f
        val fall = if (isBroken) smoothRamp(fallAge, 0f, TUG_FALL_SECONDS) else 0f
        val drop = fall * fall

        // Tug keeps a steady forward heading (oyaw ~ 0) until broken and tumbling into the abyss.
        // Lose altitude before drifting outboard, even on a last-second release.
        val ox = tugX[k] + 2.4f * sin(.29f * t + k) + side * 54f * drop * fall
        val oy = tugY[k] + 2.2f * sin(heave) - 18f * fall - 175f * drop
        val oz = tugZ[k] + 2.6f * cos(heave) + 10f * fall + 50f * drop
        val oyaw = .045f * sin(.34f * t + k) + side * .52f * fall
        val opitch = .04f * cos(heave) - .58f * smoothRamp(fallAge, 0f, 4.5f)
        val oroll = .05f * sin(heave) + side * .88f * smoothRamp(fallAge, 0f, 5f)

        val tug = g.actor(SHIP, 3 + k, 34f, dt, stamp = 160 + k)
        toFlight(tug, ox, oy, oz, oyaw, opitch, oroll)

        // Anchor pin on the whale's dorsal ridge for this tether.
        val pinVisible = !isBroken || fallAge < CHAIN_DROP_SECONDS
        val pin = if (pinVisible) harness.pin(whale, k, dt) else null

        // Destroyed tug plunges downward with trailing secondary bursts; its chain falls away cleanly.
        if (isBroken) {
            if (pin != null) {
                lug.attachWinch(tug, side)
                harness.aim(pin, lug, whale)
                dropChain(k, pin, lug, side, fallAge, dt)
            }
            if (tug.fired < 3 && fallAge > .6f + tug.fired * 1.1f) {
                tug.fired++
                g.blast(tug, 9f)
            }
            return
        }

        // Live tug: attach the actual ventral-stern winch that holds Chain #k to the whale!
        val engaging = t in tugStart[k]..tugEnd[k]
        val p = if (engaging) ((t - tugStart[k]) / (tugEnd[k] - tugStart[k])).coerceIn(0f, 1f) else 0f
        if (engaging) activeShip = tug

        val winch = g.actor(ANCHOR, 6 + k, 2.9f, dt, 6, 160 + k)
        winch.attachWinch(tug, side)
        if (pin != null) harness.aim(pin, winch, whale)

        // Check immediately if the player just shattered the winch!
        if (winch.expired) {
            snapTether(k, tug, t)
            if (pin != null) dropChain(k, pin, winch, side, 0f, dt)
            return
        }

        // Mount this tug's broadside turrets once approaching or engaging.
        val count = tugGuns[k]
        if (t >= tugStart[k] - 14f) {
            var destroyed = 0
            for (i in 0 until count) {
                val gun = g.actor(TURRET, i, 1.92f, dt, 2, 160 + k)
                val z = i * 1.08f / (count - 1) - .54f
                val railX = if (i == 0) .160f else rail(z)
                gun.attach(tug, side * railX, if (i % 2 == 0) gallery(z) else -.014f, z)
                if (gun.expired) {
                    destroyed++
                } else if (engaging && p < .88f) {
                    g.target(gun)
                }
                if (engaging && !gun.expired && p >= .16f + .48f * i / count && i % 2 == 0 && gun.fired == 0) {
                    gun.fired++
                    g.fire(gun, true)
                }
            }

            // The armour travels in on the hull. Only its targeting state changes
            // when the broadside begins and the gun line gives way.
            if (!engaging) winchAssembly(k, tug, winch, false, dt)
            if (engaging && p < .93f) {
                val openAt = if (k == 0) .36f else .30f
                val active = p > .16f && (destroyed == count || p > openAt)
                winchAssembly(k, tug, winch, active, dt)
                if (!active && destroyed == count) {
                    g.instruction = g.tr("舰炮全毁 · 转向船尾绞盘", "Guns Silenced · Turn to Stern Winch")
                } else if (!active && g.instruction.isEmpty()) {
                    g.instruction = text.progress(g.tr(tugGunZh[k], tugGunEn[k]), destroyed, count)
                }
            }

            // If time expires on the pass before the player broke the winch, penalize if guns remain
            // and tear the clamp free under the whale's strain so the flight continues cleanly.
            if (engaging && p >= .93f) {
                if (destroyed < count / 2) g.hurt()
                winch.expired = true
                snapTether(k, tug, t)
                if (pin != null) dropChain(k, pin, winch, side, 0f, dt)
                return
            }
        }

        if (pin != null) {
            val approach = ramp(t, tugStart[k] - 8f, tugStart[k])
            val chain = g.actor(CHAIN, k, .34f + (whale.size * .0034f - .34f) * (1f - approach), dt)
            chain.fastenedTo = winch
            chain.place(winch.x, winch.y, winch.z)
            chain.x2 = pin.x
            chain.y2 = pin.y
            chain.z2 = pin.z
        }
    }

    private fun winchAssembly(k: Int, tug: GameObject, winch: GameObject, active: Boolean, dt: Float) {
        val side = tugSide[k]
        var livePins = 0
        if (k == 2) {
            for (i in 0..1) {
                val lock = g.actor(ANCHOR, 14 + i, 2.15f, dt, 2, 160 + k)
                if (lock.expired) continue
                val offset = if (i == 0) -.17f else .17f
                lock.attach(tug, side * .178f, -.092f, .44f + offset)
                livePins++
                if (active) g.target(lock)
            }
        }
        val shroud = if (k == 0) null else {
            val size = if (k == 1) 3.25f else 3.35f
            g.actor(COVER, 1 + k, size, dt, 2 + k, 160 + k).also {
                it.attach(tug, side * .168f, -.092f, .44f)
            }
        }
        if (!active) return
        when {
            livePins > 0 -> g.instruction = text.progress(g.tr("击碎绞盘两侧锁销", "Shatter Winch Lock-Pins"), 2 - livePins, 2)
            shroud != null && !shroud.expired -> {
                g.target(shroud)
                g.instruction = if (k == 1) g.tr("击破绞盘护甲 · 露出绞盘", "Break Winch Armor · Expose Winch")
                else g.tr("摧毁重型护罩 · 露出绞盘", "Shatter Heavy Shield · Expose Winch")
            }
            else -> {
                g.target(winch)
                g.instruction = g.tr(tugWinchZh[k], tugWinchEn[k])
            }
        }
    }

    private fun snapTether(k: Int, tug: GameObject, t: Float) {
        if (broken[k]) return
        broken[k] = true
        brokenAt[k] = t
        g.blast(tug, 13f)
        val idx = releasedTugs.coerceIn(0, 3)
        g.instruction = g.tr(chainSeveredZh[idx], chainSeveredEn[idx])
    }

    /** Keep the live cable's endpoint order. Both offsets are exactly zero at release. */
    private fun dropChain(k: Int, pin: GameObject, upper: GameObject, side: Float, age: Float, dt: Float) {
        val fade = ramp(age, 1.65f, CHAIN_DROP_SECONDS)
        val width = if (k < 3) .34f else .42f
        val chain = g.actor(CHAIN, k, width * (1f - .95f * fade), dt)
        chain.fastenedTo = null
        chain.progress = fade // Contract the projected endpoints along with the physical strand.

        // Rotate the outboard kick and aft drift with the convoy, even in a broadside view.
        val c = headingCos
        val s = headingSin
        val kick = side * (5f * (1f - exp(-2.4f * age)) + 3.8f * sin(8f * age) * exp(-1.85f * age))
        val draw = .62f * ramp(age, 0f, CHAIN_DROP_SECONDS)
        val x = upper.x + (pin.x - upper.x) * draw + c * kick + s * 3f * age * age
        val y = upper.y + (pin.y - upper.y) * draw - 4.905f * age * age
        val z = upper.z + (pin.z - upper.z) * draw - s * kick + c * 3f * age * age

        // The tension wave reaches the dorsal pin later. The loose strand folds
        // into the slipstream, shortening its visible span as it leaves the scene.
        val loose = max(0f, age - .22f)
        val tumble = side * 2.6f * loose * sin(5f * loose) * exp(-.9f * loose)
        val aft = 4f * loose * loose
        chain.x2 = pin.x + c * tumble + s * aft
        chain.y2 = pin.y - 4.905f * loose * loose
        chain.z2 = pin.z - s * tumble + c * aft
        chain.place(x + (chain.x2 - x) * fade, y + (chain.y2 - y) * fade, z + (chain.z2 - z) * fade)
    }

    /**
     * Lead Flagship Dreadnought: visible ahead of the whale's bow from storm entry (158 s),
     * pulling the twin heavy bow chains. Our wyvern flies down its starboard side (362–405 s),
     * dives smoothly beneath its keel (405–417 s), clears its port batteries (417–437 s),
     * and shatters its furnace (437–480 s) to release the last chains before the whale's breach.
     */
    private fun updateFlagship(
        whale: GameObject, t: Float, dt: Float,
        starboardWing: () -> Unit, portWing: () -> Unit
    ): Boolean {
        if (t >= IMPACT) {
            if (t <= 500f) updateWreck(t, dt)
            return false
        }

        val brokenLead = broken[3]
        val leadFallAge = if (brokenLead) t - brokenAt[3] else 0f
        val listRoll = if (brokenLead) .14f * smoothRamp(leadFallAge, 0f, 5f) else 0f

        // Flagship holds a steady forward course (oyaw ~ 0) — NEVER spinning 180 degrees!
        val ship = g.actor(SHIP, 1, FLAG_SIZE, dt, stamp = 160)
        placeFlagship(ship, t, listRoll)

        // Twin heavy bow chains (#3 port collar, #4 starboard collar) connecting the Flagship's
        // aft towing winches directly down to the Great Whale's brow harness.
        if (!brokenLead || leadFallAge < CHAIN_DROP_SECONDS) {
            for (c in 0..1) {
                val pinIdx = 3 + c
                val side = if (c == 0) -1f else 1f
                val pin = harness.pin(whale, pinIdx, dt)
                lug.attach(ship, side * .14f, -.095f, .52f)
                harness.aim(pin, lug, whale)
                if (!brokenLead) {
                    val width = .42f + (whale.size * .0038f - .42f) * (1f - ramp(t, 344f, 352f))
                    val cable = g.actor(CHAIN, pinIdx, width, dt)
                    cable.place(lug.x, lug.y, lug.z)
                    cable.x2 = pin.x
                    cable.y2 = pin.y
                    cable.z2 = pin.z
                } else {
                    dropChain(pinIdx, pin, lug, side, leadFallAge, dt)
                }
            }
        }

        if (t < 358f) return false
        activeShip = ship
        if (t < 362f) {
            g.instruction = g.tr("沿主锁链逼近捕鲸旗舰", "Follow Main Chains to the Flagship")
            return false
        }

        // Reveal the furnace as we round the keel. Do not materialize the plate
        // in the middle of the port gallery when its attack window opens.
        if (t >= 405f && t < 437f) {
            furnacePlate(ship, 437f, dt)
            for (i in 0..3) furnaceVent(ship, 437f, i, dt)
        }
        return when {
            t < 405f -> {
                battery(ship, 362f, 405f, 1f, 10, dt, starboardWing)
                false
            }
            t < 417f -> {
                g.instruction = g.tr("俯冲穿过舰腹 · 绕至左舷", "Dive Under Hull · Come Around Port")
                false
            }
            t < 437f -> {
                battery(ship, 417f, 437f, -1f, 7, dt, portWing)
                false
            }
            else -> furnace(ship, 437f, 480f, dt)
        }
    }

    private fun battery(
        hull: GameObject, from: Float, to: Float, side: Float, count: Int,
        dt: Float, scrambleWing: () -> Unit
    ) {
        val t = g.time
        val p = ((t - from) / (to - from)).coerceIn(0f, 1f)
        var destroyed = 0
        for (i in 0 until count) {
            val gun = g.actor(TURRET, i, 3.1f, dt, 4, from.toInt())
            val z = i * 1.27f / (count - 1) - .635f
            gun.attach(hull, side * rail(z), if (i % 2 == 0) gallery(z) else -.016f, z)
            if (gun.expired) destroyed++
            if (p >= .11f + .78f * i / count && i % 2 == 0 && gun.fired == 0 && !gun.expired) {
                gun.fired++
                g.fire(gun, i % 4 == 0)
            }
            if (!gun.expired && abs(sin(hull.yaw)) > .45f) g.target(gun)
        }
        if (destroyed == count) {
            g.instruction = g.tr("火力压制完成", "Batteries Silenced")
            if (p < .76f) scrambleWing()
        } else {
            g.instruction = text.progress(
                if (side > 0f) g.tr("右舷炮台", "Starboard Guns") else g.tr("左舷炮台", "Port Guns"),
                destroyed, count
            )
        }
    }

    private fun furnacePlate(ship: GameObject, from: Float, dt: Float): GameObject {
        val plate = g.actor(COVER, 0, ship.size * .096f, dt, 26, from.toInt())
        plate.attach(ship, -.204f, .015f, .164f)
        plate.roll = (g.time - from) * .18f
        return plate
    }

    private fun furnaceVent(ship: GameObject, from: Float, i: Int, dt: Float): GameObject {
        val vent = g.actor(TURRET, i + 12, 2.6f, dt, 3, from.toInt())
        vent.attach(ship, -.179f, .115f, (i - 1.5f) * .244f)
        return vent
    }

    /**
     * Four-layer peeling boss furnace:
     * Layer 1: Heavy outer blast carapace (COVER 0)
     * Layer 2: 4 inner lock-pins revealed beneath the outer lid (ANCHOR 10..13)
     * Layer 3: Counter-rotating inner pressure shell (COVER 1)
     * Layer 4: Exposed molten reactor core (CORE 0)
     */
    private fun furnace(ship: GameObject, from: Float, deadline: Float, dt: Float): Boolean {
        val t = g.time
        val clampHp = 3
        val innerHp = 24
        val coreHp = 48

        // Layer 1: Heavy outer blast carapace — immediately targetable when approaching the furnace.
        val outer = furnacePlate(ship, from, dt)
        val totalMax = (outer.maxHp + 4 * clampHp + innerHp + coreHp).toFloat()

        // Layer 2 & 3: Once the outer lid blows off, 4 glowing lock-pins clamp the spinning inner shell.
        var liveClamps = 0
        var clampPool = if (outer.expired) 0 else 4 * clampHp
        val inner = if (outer.expired) {
            val shell = g.actor(COVER, 1, ship.size * .078f, dt, innerHp, from.toInt())
            shell.attach(ship, -.198f, .015f, .164f)
            shell.roll = -(t - from) * .62f
            for (i in 0..3) {
                val clamp = g.actor(ANCHOR, 10 + i, 2.35f, dt, clampHp, from.toInt())
                if (clamp.expired) continue
                liveClamps++
                clampPool += clamp.hp
                val a = .7854f + i * 1.5707964f + (t - from) * .32f
                clamp.attach(ship, -.206f, .015f + .14f * sin(a), .164f + .14f * cos(a))
                clamp.roll = a
                g.target(clamp)

                val spoke = g.actor(CHAIN, 10 + i, .26f, dt)
                spoke.fastenedTo = clamp
                spoke.place(shell.x, shell.y, shell.z)
                spoke.x2 = clamp.x
                spoke.y2 = clamp.y
                spoke.z2 = clamp.z
            }
            shell
        } else null

        // Layer 4: Exposed molten reactor core beneath the shattered inner shell.
        val core = if (outer.expired && inner?.expired == true) {
            g.actor(CORE, 0, ship.size * .064f, dt, coreHp, from.toInt()).also {
                it.attach(ship, -.192f, .015f, .164f)
                it.roll = (t - from) * .95f
            }
        } else null

        val curHp = outer.hp + clampPool + (inner?.hp ?: innerHp) + (core?.hp ?: coreHp)
        g.bossActive = true
        g.bossHp = curHp / totalMax

        val finished = core?.expired == true
        if (!finished) {
            val left = ceil(deadline - t).toInt().coerceAtLeast(0)
            when {
                !outer.expired -> {
                    g.target(outer)
                    g.instruction = text.countdown(g.tr("一层 · 击破外层炉盖", "Layer 1 · Breach Outer Lid"), left)
                }
                liveClamps > 0 -> {
                    g.instruction = text.progress(g.tr("二层 · 击碎内环四枚压锁", "Layer 2 · Break Four Inner Clamps"), 4 - liveClamps, 4)
                }
                inner != null && !inner.expired -> {
                    g.target(inner)
                    g.instruction = text.countdown(g.tr("三层 · 击碎内压护壳", "Layer 3 · Shatter Pressure Shell"), left)
                }
                core != null -> {
                    g.target(core)
                    g.instruction = text.countdown(g.tr("核心 · 摧毁熔炉心核", "Core · Destroy Furnace Heart"), left)
                }
            }
            if (t >= deadline) return true
        } else if (!broken[3]) {
            broken[3] = true
            brokenAt[3] = t
            g.cueAt(GameCue.SNAP, core!!)
            g.blast(core, 18f)
        }
        var liveVents = 0
        for (i in 0..3) {
            val vent = furnaceVent(ship, from, i, dt)
            if (vent.expired) continue
            if (!finished) {
                val salvo = floor((t - from - i * 2.42f) / 9.68f).toInt()
                if (salvo >= vent.fired) {
                    vent.fired++
                    g.fire(vent, true)
                }
            } else {
                liveVents++
                g.target(vent)
            }
        }
        if (finished) {
            g.instruction = if (liveVents == 0 || g.cinematic) {
                g.tr("熔炉失压崩解 · 巨鲸正从深渊蓄力冲顶", "Furnace Failing · Whale Rising Below")
            } else {
                text.progress(g.tr("主锁链尽断 · 击毁排气炮", "Main Chains Severed · Clear Vents"), 4 - liveVents, 4)
            }
            // Fit whole beats to the time earned by an early kill. The final short
            // flash clears before the terns, then the whale's launch cracks the hull.
            val span = LAST_VENT - brokenAt[3]
            val beats = (span / RUPTURE_INTERVAL).roundToInt().coerceAtLeast(1)
            val rupture = when {
                t >= BREACH_LAUNCH -> beats + 1 + ((t - BREACH_LAUNCH) / RUPTURE_INTERVAL).toInt()
                t >= LAST_VENT -> beats
                else -> ((t - brokenAt[3]) / span * beats).toInt()
            }
            if (rupture > ship.fired) {
                ship.fired = rupture
                val side = if (rupture % 2 == 0) 1f else -1f
                lug.attach(ship, -.178f, .024f, side * (.15f + .13f * (rupture % 4)))
                g.blast(lug, if (rupture == beats) 8f else 9f + rupture % 3)
            }
        }
        return false
    }

    /** The shared fracture pivot lifts first. Opposite pitch folds both outer ends down. */
    private fun placeFlagship(hull: GameObject, t: Float, listRoll: Float, u: Float = 0f, sign: Float = 0f) {
        val separation = u * ramp(u, 0f, .42f)
        val drift = sign * separation
        val heave = 8.5f * u * exp(-1.15f * u)
        val fold = sign * ramp(u, 0f, 1.2f)
        toFlight(
            hull,
            flagX(t) + 4.9f * drift,
            flagY(t) + heave + 3.2f * separation - 2.6f * u * u,
            flagZ(t) + 10.6f * drift + sign * .6f * u * u,
            .009f * sin(.23f * t) + .09f * drift,
            .022f * sin(.43f * t) + .53f * fold + .16f * drift,
            .027f * sin(.31f * t) + listRoll + .39f * fold + .38f * drift
        )
    }

    /** Flagship splits cleanly into BOW and STERN at 489.5 s and sinks below into the storm abyss. */
    private fun updateWreck(t: Float, dt: Float) {
        val u = t - IMPACT
        for (i in 0..1) {
            val sign = if (i == 0) -1f else 1f
            val half = g.actor(if (i == 0) BOW else STERN, 0, FLAG_SIZE, dt)
            // The latest possible release is 480 s. The five-second list has fully settled.
            placeFlagship(half, t, .14f, u, sign)
            if (half.fired == 0) {
                // A single midship fireball throws plating from the shared seam.
                if (i == 0) g.blast(half, 28f)
                half.fired++
                g.cueAt(GameCue.BREAK, half)
            }
            // Stagger the two fronts as they run from the break to the galleries.
            if (half.fired <= 5 && u >= .28f + .25f * i + .74f * (half.fired - 1)) {
                lug.attach(half, -.15f, .02f, sign * (.15f * half.fired))
                g.blast(lug, 15f - half.fired)
                half.fired++
            }
        }
    }

    private fun rail(z: Float) = when {
        z < -.52f -> .139f
        z < -.32f -> .158f
        abs(z - .164f) < .09f -> .2f
        else -> .177f
    }

    private fun gallery(z: Float) = if (abs(z) > .483f) .083f else .114f

}

/**
 * Vertical ray intersections with whale.glb's dorsal triangles. Stations are fractions
 * of the 504 m length, so w in the two-unit GLB is twice the station. U and V are
 * already model coordinates. The last pair shares the same station on either brow.
 */
internal class DorsalHarness(private val g: Game) {
    private val station = floatArrayOf(.22f, .02f, -.16f, -.33f, -.33f)
    private val u = floatArrayOf(.052f, -.058f, .054f, -.062f, .062f)
    private val v = floatArrayOf(-.007203531f, .090552542f, .073473053f, .054835065f, .054647027f)

    // Keel01 is fixed. Only the first two sockets flex, so stop at Keel06.
    private val keel = arrayOf(Keel(-.30f), Keel(.015f), Keel(.175f), Keel(.29f), Keel(.415f), Keel(.54f))
    private var sampleTime = Float.NaN

    fun pin(whale: GameObject, i: Int, dt: Float): GameObject {
        val pin = g.actor(ANCHOR, i, whale.size * .0068f, dt)
        val w = 2f * station[i]
        if (i >= 2) {
            pin.attach(whale, u[i], v[i], w)
            return pin
        }
        if (sampleTime != g.time) {
            sampleTime = g.time
            val t = .53f * sampleTime
            val phase = .83f * t + .22f * sin(.43f * t)
            for (j in 1..keel.lastIndex) keel[j].bend(keel[j - 1], phase, j * .1f)
        }

        // Barycentric weights at the sampled face, grouped by joint. The weighted
        // centroids blend back to the exact bind point above when the back is flat.
        val a = if (i == 0) keel[4] else keel[1]
        val b = if (i == 0) keel[5] else keel[2]
        val mix = if (i == 0) .2f else .15625f
        if (i == 0) b.skin(.05147517f, -.00788963f, .44264f)
        else b.skin(-.05670821f, .09080269f, .04924f)
        val inverse = 1f / (1f - mix)
        a.skin((u[i] - b.bx * mix) * inverse, (v[i] - b.by * mix) * inverse, (w - b.bz * mix) * inverse)
        pin.attach(whale, a.x + (b.x - a.x) * mix, a.y + (b.y - a.y) * mix, a.z + (b.z - a.z) * mix)
        return pin
    }

    /** The collar eye faces along +Z. Keep its top aligned with the projected dorsal normal. */
    fun aim(pin: GameObject, lug: GameObject, whale: GameObject) {
        val dx = lug.x - pin.x
        val dy = lug.y - pin.y
        val dz = lug.z - pin.z
        val c = cos(whale.yaw)
        val s = sin(whale.yaw)
        // Keep the branch cut aft, away from every live cable.
        val relative = PI.toFloat() + atan2(dz * s - dx * c, -dx * s - dz * c)
        pin.yaw = whale.yaw + relative
        pin.pitch = -atan2(dy, hypot(dx, dz))
        val right = -sin(whale.roll)
        val up = cos(whale.pitch) * cos(whale.roll)
        val back = sin(whale.pitch) * cos(whale.roll)
        val x = right * cos(relative) - back * sin(relative)
        val z = right * sin(relative) + back * cos(relative)
        pin.roll = atan2(-x, up * cos(pin.pitch) + z * sin(pin.pitch))
    }

    /** Same YXZ rotations and midpoint transport as FlightPose.whale, without a renderer dependency. */
    private class Keel(private val pivot: Float) {
        private var qx = 0f
        private var qy = 0f
        private var qz = 0f
        private var qw = 1f
        private var px = 0f
        private var py = 0f
        private var pz = pivot
        var x = 0f
        var y = 0f
        var z = 0f
        var bx = 0f
        var by = 0f
        var bz = 0f

        fun bend(parent: Keel, phase: Float, f: Float) {
            val yaw = .5f * .105f * sin(phase * .64f - f * 3f) * f
            val pitch = .5f * .39f * sin(phase - 2.3f * f) * ramp(f, .04f, .78f)
            val roll = .5f * .09f * sin(phase - 1.9f * f) * f
            val cy = cos(yaw)
            val sy = sin(yaw)
            val cp = cos(pitch)
            val sp = sin(pitch)
            val cr = cos(roll)
            val sr = sin(roll)
            qx = cy * sp * cr + sy * cp * sr
            qy = sy * cp * cr - cy * sp * sr
            qz = cy * cp * sr - sy * sp * cr
            qw = cy * cp * cr + sy * sp * sr

            val a = qx + parent.qx
            val b = qy + parent.qy
            val c = qz + parent.qz
            val d = qw + parent.qw
            val span = pivot - parent.pivot
            val k = 2f * span / (a * a + b * b + c * c + d * d)
            px = parent.px + k * (d * b + c * a)
            py = parent.py + k * (c * b - d * a)
            pz = parent.pz + span - k * (a * a + b * b)
        }

        fun skin(u: Float, v: Float, w: Float) {
            bx = u
            by = v
            bz = w
            val dz = w - pivot
            val a = qy * dz - qz * v
            val b = qz * u - qx * dz
            val c = qx * v - qy * u
            x = px + u + 2f * (qw * a + qy * c - qz * b)
            y = py + v + 2f * (qw * b + qz * a - qx * c)
            z = pz + dz + 2f * (qw * c + qx * b - qy * a)
        }
    }
}
