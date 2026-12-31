package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import kotlin.math.*

/**
 * Second act, 16:37–35:00. Every cue is relative to a chapter boundary so that straight
 * flight, chapter select and retries all enter on the same beat. All subjects stay at
 * true physical scale, emerging naturally from far downrange or outside the VR FOV.
 */
internal class GameSecondAct(private val g: Game, text: ObjectiveText) {
    private companion object {
        const val WING_HP = 28
        const val MANTA_PLATE_HP = 32
        const val SUN_ARM_HP = 16
        const val SUN_OUTER_HP = 36
        // sanctuary.py places the furnace below the bearing of the rotating wheel.
        const val FURNACE_Y = -.207f
        const val FURNACE_Z = .171f
        const val ARM_RADIUS = .782f
        const val ARM_Z = .117f
        val latches = Array(5) { "天锁 ${it + 1}/5 · 击落外环锁扣" }
        val latchesEn = Array(5) { "Sky-Lock ${it + 1}/5 · Clear Outer Latches" }
        val cores = Array(5) { "天锁 ${it + 1}/5 · 击碎内层锁芯" }
        val coresEn = Array(5) { "Sky-Lock ${it + 1}/5 · Shatter Lock Core" }
    }

    // Countdown starts at core exposure (76 s for the ray, 101 s for the sun).
    private val rayCountdown = Array(46) { text.countdown("核心 · 击穿巨鳐心核", it) }
    private val rayCountdownEn = Array(46) { ObjectiveText().countdown("Core · Pierce Giant Ray Heart", it) }
    private val sunCountdown = Array(41) { text.countdown("核心 · 焚尽日心", it) }
    private val sunCountdownEn = Array(41) { ObjectiveText().countdown("Core · Shatter the Solar Heart", it) }
    private val path = FlightPath()
    private val s get() = g.chapterTime
    private var dt = 0f
    private var lastChapter: GameChapter? = null
    private var previous = -1f
    private var fallenAt = Float.POSITIVE_INFINITY
    private var gates = 0
    private var nextGate = 0f

    fun sample(step: Float): Boolean {
        dt = step
        if (step == 0f || lastChapter != g.chapter) {
            lastChapter = g.chapter
            previous = -1f
            fallenAt = Float.POSITIVE_INFINITY
            gates = 0
            nextGate = 3f
        }
        terrain()
        if (g.time in 1525f..1567f) {
            // The whale is already moving offscreen. Carry half the traverse at a
            // steady pace so the quintic's midpoint doesn't race through the trench.
            val u = .5f * ((g.time - 1525f) / 42f + smoothRamp(g.time, 1525f, 1567f))
            val near = smoothPulse(g.time, 1531f, 1545f, 1549f, 1563f)
            val w = whale(
                0,
                GameKun.LENGTH,
                -360f + 753f * u,
                83f - 230f * u,
                314f - 105f * near,
                -1.61f
            )
            w.pitch = -.52f * near
            w.roll = .19f * sin((g.time - 1547f) * .63f)
            if (g.chapter == GameChapter.CURRENT && crossed(124f)) g.onCue(GameCue.WHALE)
        }
        val failed = when (g.chapter) {
            GameChapter.MIRROR -> { mirror(); false }
            GameChapter.FROST -> { convoy(false); false }
            GameChapter.TIDE -> { tide(); false }
            GameChapter.CITY -> { ruins(); false }
            GameChapter.CURRENT -> ray()
            GameChapter.CALDERA -> { caldera(); false }
            GameChapter.ASH -> { convoy(true); false }
            GameChapter.ZENITH -> zenith()
            GameChapter.ECLIPSE -> eclipse()
            GameChapter.HOME -> { home(); false }
            else -> false
        }
        previous = s
        return failed
    }

    private fun crossed(at: Float) = previous < at && s >= at
    private fun side(i: Int) = if (i % 2 == 0) -1f else 1f

    /** Integral of ramp, in seconds. Speed changes ease through the cue and phase
     * can be evaluated on either side of a checkpoint without a frame counter. */
    private fun elapsed(t: Float, start: Float, end: Float): Float {
        if (t <= start) return 0f
        if (t >= end) return t - (start + end) * .5f
        val u = (t - start) / (end - start)
        return (t - start) * u * u * (1f - .5f * u)
    }

    /** Parallax follows the roll and pull-out beats in GameFlight. The horizon
     * stays level. Each surge adds ground speed, then lets the rider coast. */
    private fun terrainTravel(t: Float, up: Boolean): Float {
        val surge = when {
            up -> 38f * ramp(t, 1768f, 1784f) + 56f * ramp(t, 1867f, 1888f)
            t < 1197f -> 41f * pulse(t, 1005f, 1017f, 1019f, 1036f)
            t < 1429f -> 48f * pulse(t, 1308f, 1319f, 1324f, 1344f)
            else -> 45f * pulse(t, 1576f, 1588f, 1590f, 1608f) +
                54f * pulse(t, 1619f, 1631f, 1634f, 1654f)
        }
        return (t - GameChapter.MIRROR.start) * (if (up) 9.5f else 13f) + 5f * sin(.72f * t) + surge
    }

    /** Full-size rows enter from the flanks, pass the camera, then recycle off screen. */
    private fun terrain() {
        val t = g.time
        if (t >= 1903f || t in 1429f..1539f) return
        val kind = when {
            t < 1197f -> ICE
            t < 1546f -> RUIN
            t < 1768f -> CINDER
            else -> RUIN
        }
        val up = t >= 1768f
        val city = ramp(t, 1304f, 1316f)
        val width = when {
            up -> 29f
            kind == ICE -> 24f
            kind == CINDER -> 32f
            else -> 13f + 21f * city
        }
        val strength = when {
            t < 1197f -> pulse(t, 998f, 1007f, 1193f, 1197f)
            t < 1429f -> pulse(t, 1201f, 1210f, 1416f, 1429f) * (.42f + .58f * ramp(t, 1300f, 1312f))
            t < 1546f -> 0f
            t < 1768f -> pulse(t, 1547f, 1556f, 1761f, 1768f)
            else -> pulse(t, 1768f, 1776f, 1882f, 1903f)
        }
        if (strength < .01f) return
        val n = if (up) 10 else 12
        val cycle = 186f
        val travel = terrainTravel(t, up)
        val open = if (kind == RUIN && !up) pulse(t, 1201f, 1210f, 1416f, 1429f) else strength
        for (i in 0 until n) {
            val phase = (travel + i * cycle / n) % cycle
            val d = if (up) 44f + 23f * cos(i * 2.7f) else 174f - phase
            if (d < 2f || (up && phase !in 1f..185f)) continue
            val radius = width * (.33f + .18f * sin(i * 2.17f))
            val o = g.actor(kind, i, radius * 2f, dt)
            val margin = if (kind == RUIN) .97f else 1.59f
            // At the wrap both ends must be clear, including the tips of the taller spires.
            val entry = if (up) pulse(phase, 0f, 23f, cycle - 23f, cycle) else ramp(phase, 0f, 88f)
            val flank = (1f - open * entry) * (.72f * d + 1.3f * radius)
            val lane = 7.4f + radius * margin + d * .48f + flank
            val curve = if (up) 0f else g.curveOffset(max(0f, d))
            val x = lane * side(i) + curve
            val height = when {
                up -> 98f - phase + 6f * sin(2.4f * i)
                kind == ICE -> -6f + 10f * sin(2.4f * i) + 15f * g.dive
                kind == CINDER -> GameMagma.rock(x, max(0f, d), radius, i, t, g.dive)
                else -> {
                    val trench = -25f + 6f * sin(.41f * t + i)
                    val tower = -9f + 18f * sin(2.4f * i) + 13f * g.dive
                    trench + (tower - trench) * city
                }
            }
            o.place(x, height, -d)
            o.yaw = if (kind == RUIN) -.55f * side(i) + .36f * sin(2.73f * i)
            else i * 2.13f + sin(.11f * t) * .08f
            o.roll = if (up) side(i) * .16f else .11f * cos(i * 1.34f)
            o.pitch = if (kind == ICE && i % 3 == 0) 3.14159f else .07f * sin(2.8f * i)
        }
        val opening = when {
            t < 1200f -> 1f - pulse(t, 1020f, 1044f, 1148f, 1172f)
            t < 1547f -> 0f
            else -> 1f - pulse(t, 1558f, 1582f, 1713f, 1737f) - ramp(t, 1770f, 1792f)
        }
        val shelf = 1f - (if (t < 1100f) .56f else .42f) * opening
        for (i in 0..3) {
            val drift = cos(t * .074f + i)
            val o = g.actor(kind, 16 + i, (74f + 26f * drift) * strength * shelf, dt)
            val d = (204f + 48f * sin(t * .063f + 3.2f * i)) * shelf
            val curve = if (up) 0f else g.curveOffset(d) * 1.2f
            val x = (76f * (i - 1.5f) + curve) * shelf
            val y = if (kind == CINDER) GameMagma.rock(x, d, o.size * .5f, 16 + i, t, g.dive)
            else (-45f - 24f * drift) * shelf
            o.place(x, y, -d)
            o.yaw = 2f * i
            o.roll = .14f * sin(1.4f * i) + .039f * opening * sin(.83f * t + 1.4f * i)
        }
    }

    /** Signed half-lane sweep. Breaking a live emitter during windup immediately cancels its attack. */
    private fun sweep(
        source: GameObject, slot: Int, age: Float, safe: Float, width: Float = .42f,
        windup: Float = 2.4f, duration: Float = 1.55f
    ) {
        if (source.expired || age < 0f || age > windup + duration) return
        val charge = ramp(age, 0f, windup)
        val p = ((age - windup) / duration).coerceIn(0f, 1f)
        val line = g.actor(BEAM, slot, width * (.25f + .75f * charge), dt)
        source.atEmitter { x, y, z -> line.place(x, y, z) }
        line.x2 = safe * (-2.4f + 2.63f * ease(p))
        line.y2 = -.44f + .16f * sin(p * 3.14159f)
        line.z2 = g.dragon.z
        line.flash = charge
        line.trail = pulse(p, 0f, .12f, .88f, 1f)
        g.evadeSide = safe
        if (crossed(s - age + windup)) g.onCue(GameCue.SHOT)
        if (line.trail > .18f && abs(g.dragon.x - line.x2) < .23f + .5f * line.size &&
            abs(g.dragon.y - line.y2) < .58f + .5f * line.size && line.fired == 0) {
            line.fired++
            g.hurt()
        }
    }

    /**
     * Three staggered ranks swoop in from genuinely outside the VR lateral FOV (> 60 deg off-axis)
     * at true 100% scale, bank through the combat lane, and break cleanly behind/past our flanks.
     */
    private fun kites(start: Float, count: Int, sign: Float, calf: GameObject? = null, near: Boolean = false) {
        val age = s - (start - 1.2f)
        if (age !in 0f..11.4f) return
        val stamp = (g.chapter.start + start).toInt()
        for (i in 0 until count) {
            val row = i / 3
            val lane = i % 3 - 1
            val p = (age - row * .83f - abs(lane) * .22f) / 9.0f
            if (p !in 0f..1f) continue
            val side = if (row == 1) -sign else sign
            val o = g.actor(
                DRONE, ((start.toInt() / 5) % 4) * 10 + i,
                if (near) 1.55f else 2.25f, dt,
                if (lane == 0 && !near) 2 else 1, stamp
            )
            if (o.expired) continue
            path.follow(o, p, 9f, sin(g.time * 2.1f + i)) { q, offset, at ->
                val entry = 1f - ramp(q, 0f, .28f)
                // Leave enough time for the final homing bolt to catch a guard
                // in frame before it peels up past the rider.
                val breakaway = if (near) smoothRamp(q, .86f, 1f) else ramp(q, .70f, 1f)
                val baseDepth = 11.5f + (if (near) 14f else 26f) * (1f - ramp(q, .14f, .76f)) + 1.2f * abs(lane)
                val depth = baseDepth + (if (near) 34f else 62f) * entry - 22f * breakaway
                val dPos = max(2.5f, depth)
                // Escorts dive for the calf. Boss guards fan out from opposite
                // shoulders, leaving the exposed heart between their ranks.
                val strike = pulse(q, .16f, .34f, .48f, .7f)
                val split = if (near) .44f * strike else 0f
                val plunge = if (g.chapter == GameChapter.ASH) .38f * (1f - ramp(q, .2f, .54f)) else 0f
                val cx = (side * (.32f - .72f * q + .32f * lane + split)) * Game.SLOPE_X * dPos +
                    side * entry * dPos * 1.72f + breakaway * (lane * 10f + side * 28f)
                val cy = (.44f - .44f * row + abs(lane) * .18f + plunge + .18f * sin(g.time + offset + lane)) * Game.SLOPE_Y * dPos +
                    entry * dPos * .48f + breakaway * 22f
                path.point(at, cx, cy, -depth)
            }
            o.trail = .2f + .8f * ramp(p, .28f, .66f)
            if (p in .24f.. .76f && o.z < -4.2f && !isSightOccluded(g, o)) g.target(o)
            // The escort torpedo tracks the calf independently of the pilot's sight line.
            if (o.fired != 0) continue
            if (lane == 0 && p > (if (calf != null) .23f else .285f)) {
                o.fired++
                if (calf != null) g.torpedo(o, calf) else g.fire(o, row == 0)
            } else if (lane == 1 && row == 0 && p > .48f) {
                o.fired++
                g.fire(o)
            }
        }
    }

    private fun whale(slot: Int, size: Float, x: Float, y: Float, depth: Float, yaw: Float): GameObject {
        val w = g.actor(WHALE, slot, size, dt)
        w.place(x, y, -depth)
        w.pitch = .07f * sin(.53f * s + slot)
        w.yaw = yaw
        w.roll = .083f * cos(.37f * s + slot)
        return w
    }

    private fun mirror() {
        if (crossed(4f) || crossed(83f)) g.onCue(GameCue.WHALE)
        if (s < 28f) {
            // Continues seamlessly from GameOcean.returningPod() at (-67, 17, -313), yaw = -0.77.
            val breath = pulse(s, 0f, 4f, 5f, 9f)
            val dive = ramp(s, 6f, 22f)
            val submerge = ramp(s, 20f, 28f)
            // Take the flukes past the right edge of the ice shelf as the body submerges.
            val w = whale(
                0,
                GameKun.LENGTH,
                -67f + 146f * dive + 45f * submerge + 7f * breath,
                17f - 247f * dive - 185f * submerge + 9f * breath,
                313f - 77f * dive + 60f * ramp(s, 12f, 18f) - 15f * submerge,
                -.77f + .93f * dive - .075f * breath
            )
            w.pitch = .055f * breath - .92f * pulse(s, 3f, 12f, 17f, 23f) - .42f * submerge
            w.roll = .1f * breath - .54f * dive
            g.wound(w, dt)
        }
        when {
            s < 10f -> g.instruction = g.tr("追随巨鲸 · 潜入镜海", "Follow the Whale · Dive into Mirror Sea")
            s < 22f -> g.instruction = g.tr("自动闪避电弧 · 准备反击", "Evading Arcs · Prepare to Counter")
            s < 40f -> g.instruction = g.tr("扫过发光触须 · 阻断蓄能", "Sweep Glowing Tentacles · Stop Charge")
            s < 65f -> g.instruction = g.tr("追击冰隙中的扑翼机", "Pursue Raiders Through the Ice Rift")
            s < 83f -> g.instruction = g.tr("拦截来弹 · 追上鲸犊", "Intercept Shots · Catch Up to Calf")
        }
        // Let each bell rise early without moving its target window or sweep.
        for (i in 0..2) {
            val startAt = 7.5f + i * 7.5f
            val age = s - startAt
            if (age !in -1.4f..11.2f) continue
            // The old bell is still clearing the lane when its successor arrives.
            val o = g.actor(JELLY, 10 + i, 10f, dt, if (i == 2) 4 else 0)
            val approach = 1f - smoothRamp(age, -1.4f, 2.8f)
            val exit = ramp(age, 8.6f, 11.2f)
            val depth = 56f - 3.3f * max(0f, age - 2.5f) + 56f * approach - 36f * exit
            val dPos = max(4f, depth)
            o.place(
                side(i) * .65f * Game.SLOPE_X * dPos + side(i) * 24f * exit,
                (.44f + .17f * cos(age)) * Game.SLOPE_Y * dPos + 28f * exit - 88f * approach,
                -depth
            )
            o.roll = -.24f * side(i)
            if (i == 2 && age in 3.2f..8.8f) g.target(o)
            sweep(o, i, age - 3.85f, -side(i), .41f, 3f)
        }
        kites(30f, 3, 1f)
        kites(37f, 6, -1f)
        kites(47f, 6, 1f)
        kites(54f, 3, -1f)
        kites(61f, 8, 1f)
        medusae(70f, 4, 0)
        medusae(80f, 5, 1)
        if (s >= 76f) {
            val inOff = 1f - ramp(s, 76f, 83f)
            val u = ramp(s, 82f, 98f)
            val calf = whale(
                1,
                13f,
                16f - 18f * u + 125f * inOff,
                8f - 12.6f * u + 75f * inOff,
                68f - 50f * u + 45f * inOff,
                .72f - .93f * u
            )
            calf.pitch *= 1f - u
            calf.roll *= 1f - u
            if (s > 89f) listen(calf, 20, 1.35f)
        }
    }

    private fun convoy(ash: Boolean) {
        val endAt = if (ash) 109.8f else 104.8f
        val leaveStart = if (ash) 100f else 95f
        val leave = ramp(s, leaveStart, endAt)
        // In the ash the calf banks first, then slips below each battery.
        val duck = if (ash) pulse(s, 1f, 6f, 93f, 99f) * pulse(s % 11f, 2f, 5.7f, 6.9f, 10.8f) else 0f
        val chase = sin(s * (if (ash) .31f else .21f))
        val calfExit = ramp(s, endAt - 5.2f, endAt)
        val calf = if (s < endAt) {
            whale(
                1,
                13f,
                3.2f * chase - 2f * (1f - ramp(s, 0f, 4f)) + 34f * calfExit,
                -4.6f + .48f * sin(.66f * s) + 7f * leave + 112f * calfExit - .86f * duck,
                18f + 2f * sin(.29f * s) + 41f * leave + 130f * calfExit + 2.1f * duck,
                -.21f * cos(.31f * s)
            ).also {
                it.roll = .28f * chase + .19f * duck * cos(.31f * s)
                it.pitch = .17f * sin(.7f * s) + .44f * leave - .14f * duck
            }
        } else null
        if (crossed(1f) || crossed(94f)) g.onCue(GameCue.WHALE)
        if (s >= 52f && s < endAt) {
            // Cross the horizon throughout the escort, climbing clear as the calf leaves.
            val join = smoothRamp(s, 52f, endAt)
            val outOff = smoothRamp(s, endAt - 17f, endAt)
            // Stay beyond the volcanic shelf in Ash so the near fin clears the cinders.
            val depth = if (ash) 339f else 339f - 43f * join
            val w = whale(
                0,
                GameKun.LENGTH,
                -278f + 333f * join + 190f * outOff,
                92f - 91f * join + 165f * outOff,
                depth,
                -1.50f + .43f * join
            )
            w.pitch += .09f + .31f * leave
        }
        g.instruction = when {
            leave > .01f -> g.tr("鲸犊脱险 · 回到鲸群", "Calf Safe · Rejoin the Pod")
            s < 14f -> g.tr("击落追向鲸犊的鱼雷", "Shoot Down Torpedoes Chasing Calf")
            ash -> g.tr("摧毁发射台 · 护住鲸犊", "Destroy Launchers · Protect the Calf")
            else -> g.tr("击落领机 · 阻止鱼雷发射", "Down Lead Raider · Stop Torpedoes")
        }
        if (leave > .01f && calf != null && calfExit < .25f) listen(calf, if (ash) 22 else 21, 1.3f)
        if (ash) {
            kites(5f, 3, -1f, calf)
            kites(24f, 6, 1f, calf)
            kites(45f, 6, -1f, calf)
            kites(60f, 3, 1f, calf)
            kites(78f, 6, -1f, calf)
            kites(89f, 6, 1f, calf)
            // The last launcher can still be passing the rider 1.2 s into the next wave.
            val current = (s / 11f).toInt()
            for (wave in max(0, current - 1)..min(8, current)) {
                val age = s - wave * 11f
                val count = if (wave < 2) 2 else if (wave % 2 == 0) 4 else 3
                for (i in 0 until count) {
                    val u = age - i * .9f
                    if (u !in 0f..9.5f) continue
                    val p = u / 9.5f
                    val depth = 148f - 158f * p
                    val dPos = max(4f, depth)
                    val pass = ramp(p, .80f, 1f)
                    val drop = 1f - ramp(p, 0f, .42f)
                    val x = (.58f + .16f * cos(s * .7f + i)) * side(i + wave)
                    val y = (if (i < 2) .29f else .76f) + .09f * sin(s + i)
                    val tube = g.actor(TURRET, 20 + i, 3.2f, dt, 3, wave)
                    tube.place(
                        x * Game.SLOPE_X * dPos + side(i + wave) * (18f * pass + 94f * drop),
                        y * Game.SLOPE_Y * dPos + 172f * drop,
                        -depth
                    )
                    tube.roll = s * .43f + i
                    if (depth in 14f..60f) g.target(tube)
                    if (tube.fired == 0 && depth < 48f && !tube.expired && calf != null) {
                        tube.fired = 1
                        g.torpedo(tube, calf)
                    }
                    if (tube.fired == 1 && depth < 32f && !tube.expired && calf != null) {
                        tube.fired = 2
                        g.torpedo(tube, calf)
                    }
                }
            }
        } else {
            kites(3f, 3, -1f, calf)
            kites(11f, 3, 1f, calf)
            kites(19f, 6, -1f, calf)
            kites(27f, 6, 1f, calf)
            kites(34f, 3, -1f, calf)
            kites(40f, 6, 1f, calf)
            kites(49f, 6, 1f, calf)
            kites(56f, 6, 1f, calf)
            kites(64f, 3, 1f, calf)
            kites(72f, 6, -1f, calf)
            kites(79f, 6, 1f, calf)
            kites(86f, 6, 1f, calf)
        }
    }

    /** Drifting siphonophores emerging from 142 m downrange & rising cleanly out of upper VR FOV. */
    private fun medusae(start: Float, count: Int, shape: Int) {
        val age = s - (start - 1.6f)
        if (age !in 0f..13.2f) return
        val leader = count / 2
        val sign = side(shape)
        for (i in 0 until count) {
            val lane = i - (count - 1) * .5f
            val p = (age - abs(lane) * .33f) / 11.4f
            if (p !in 0f..1f) continue
            val lead = i == leader
            val bell = g.actor(
                JELLY, (shape % 2) * 8 + i,
                if (lead) 7f else 4.7f, dt,
                if (lead) 6 else 2, (g.chapter.start + start).toInt()
            )
            if (bell.expired) continue
            path.follow(bell, p, 11.4f, sin(s * .85f + i)) { q, offset, at ->
                val time = s + offset
                val drift = sin(time * .85f + i)
                val x: Float
                val y: Float
                when (shape % 3) {
                    0 -> {
                        x = lane * .32f + .1f * sin(.42f * time)
                        y = .6f - abs(lane) * .42f + .16f * drift
                    }
                    1 -> {
                        x = lane * .31f + .08f * drift
                        y = .49f * side(i) + .19f * sin(.47f * time)
                    }
                    else -> {
                        val a = 6.2831853f * i / count + q * 1.81f
                        x = .79f * cos(a)
                        y = .69f * sin(a)
                    }
                }
                val entry = 1f - ramp(q, 0f, .24f)
                val advance = ramp(q, .16f, .76f)
                val rise = ramp(q, .74f, 1f)
                val depth = 55f - 32f * advance + 88f * entry - 24f * rise + abs(lane) * 2f
                val dPos = max(4f, depth)
                path.point(at,
                    (x + sign * rise * .85f) * Game.SLOPE_X * dPos + sign * 16f * rise,
                    y * Game.SLOPE_Y * dPos - entry * dPos * 1.38f + rise * (dPos * 1.45f + 22f),
                    -depth
                )
            }
            if (p in .20f.. .76f && bell.z < -5f) g.target(bell)
            if (lead) {
                sweep(bell, 2, age - 3.7f, sign)
            } else if ((i == 0 || i == count - 1) && p > .48f && bell.fired == 0) {
                bell.fired++
                g.fire(bell)
            }
        }
    }

    private fun tide() {
        g.instruction = when {
            s < 16f -> g.tr("瞄准伞心 · 打断电弧", "Target Bell Core · Interrupt Arcs")
            s < 44f -> g.tr("击落带电的水母", "Clear Charged Jellyfish")
            s < 72f -> g.tr("穿过潮汐 · 避开触须", "Thread the Tide · Clear Tentacles")
            else -> g.tr("驱散水母群 · 下潜", "Clear the Bloom · Dive Deeper")
        }
        // Stagger complete, full-size rises. Every bell starts below the camera and
        // clears the top of the view before the next one takes over that lane.
        val rate = .043f
        for (i in 0..6) {
            val offset = i / 7f
            val phase = s * rate - offset
            val cycle = phase.toInt()
            if (phase < 0f || cycle + 1f + offset > 110f * rate) continue
            val u = phase - cycle
            val depth = 118f + i * 6f
            val drift = sin(.07f * s + i * 3.56f)
            // Tentacles can hang another .75 spans below the bell.
            val edge = ramp(u, .77f, 1f) - (1f - ramp(u, 0f, .23f))
            val bell = g.actor(JELLY, 20 + i, 17f + 7f * sin(i * 2.4f), dt, stamp = cycle)
            bell.place(52f * drift, -95f + 195f * u + edge * (depth - 54f), -depth)
            bell.roll = .42f * cos(s * .32f + i)
        }
        medusae(3f, 3, 0)
        medusae(13f, 5, 1)
        medusae(22f, 6, 2)
        medusae(31f, 4, 3)
        medusae(39f, 6, 4)
        medusae(48f, 7, 5)
        medusae(58f, 5, 6)
        medusae(66f, 5, 7)
        medusae(74f, 8, 8)
        medusae(84f, 6, 9)
        medusae(93f, 6, 10)
        if (s >= 87.5f) {
            // First glimpse of the same 48 m ray. It crosses high against the
            // surface light, turns down the trench and reappears beyond the city.
            val u = (s - 87.5f) / 22.5f
            val bank = pulse(u, .12f, .43f, .53f, .84f)
            val sound = ramp(u, .42f, .92f)
            val shadow = g.actor(RAY, 0, 48f, dt)
            shadow.place(235f - 470f * u, 52f - 31f * bank - 143f * sound, -185f + 80f * sin(PI.toFloat() * u))
            shadow.yaw = GameKun.SIDE + .61f * cos(PI.toFloat() * u)
            shadow.roll = -.62f * bank
            shadow.pitch = -.72f * sound
        }
    }

    /** Chain mines approach smoothly from 150 m downrange at true physical scale and pass behind viewer. */
    private fun mines(start: Float, lanes: Int, layout: Int, hot: Boolean = false) {
        val age = s - (start - 2.6f)
        if (age !in 0f..12.6f) return
        for (i in 0 until lanes) {
            val u = age - i * .26f
            if (u !in 0f..10.6f) continue
            val p = u / 10.6f
            val f = i.toFloat() / (lanes - 1).coerceAtLeast(1)
            val rise = ramp(p, 0f, .24f)
            val rush = ramp(p, .68f, 1f)
            val d = 150f - 160f * p
            val dPos = max(3.5f, d)
            val x = (.5f - f) * 1.65f * side(layout) + .05f * sin(s + i)
            val y = when (layout % 4) {
                0 -> .53f * side(i)
                1 -> .69f * sin(4.7f * f + .33f * s)
                2 -> (f - .5f) * 1.36f * side(layout / 2)
                else -> abs(f - .5f) * 2f - .34f
            }
            val slot = 16 + (layout % 2) * 8 + i
            val mine = g.actor(
                ANCHOR, slot, if (hot) 3.5f else 2.77f,
                dt, if (hot) 3 else 2, (g.chapter.start + start).toInt()
            )
            if (mine.expired) continue
            val laneY = (y + .07f * cos(s * 1.45f + i)) * Game.SLOPE_Y * dPos
            // Both ends of the 24 m chain stay within the uncompressed sky
            // volume, including the lowest lane of the first submerged row.
            mine.place(
                (x + side(i) * rush * .62f) * Game.SLOPE_X * dPos + side(i) * 14f * rush,
                -178f + (178f + laneY) * rise + rush * 26f,
                -d
            )
            mine.roll = u * .78f * side(i)
            if (d in 12f..82f) g.target(mine)
            if (d > 22f) {
                val tether = g.actor(CHAIN, slot, .21f, dt)
                val hang = ramp(d, 22f, 34f)
                tether.fastenedTo = mine
                tether.place(mine.x, mine.y, mine.z)
                tether.x2 = mine.x + (side(i) * 1.6f + 1.25f * sin(.82f * u + i)) * hang
                tether.y2 = mine.y - 24f * hang
                tether.z2 = mine.z - 1.6f * hang
            }
            if (mine.fired == 0 && d < 42f) {
                mine.fired++
                g.fire(mine, !hot)
            }
            if (hot && mine.fired == 1 && d < 26f) {
                mine.fired++
                g.fire(mine)
            }
        }
    }

    private fun ruins() {
        g.instruction = when {
            s < 17f -> g.tr("在水雷脱链前将它击碎", "Detonate Mines Before Chains Snap")
            s < 53f -> g.tr("扫清沉城中的雷阵", "Clear Minefields in the Sunken City")
            s < 84f -> g.tr("追踪水母 · 避开电弧", "Track Jellyfish · Evade Arcs")
            else -> g.tr("清出通往深海的航道", "Clear the Passage into the Deep")
        }
        mines(4f, 4, 0)
        mines(12f, 5, 1)
        mines(20f, 6, 2)
        kites(29f, 6, 1f)
        mines(36f, 7, 3)
        mines(44f, 8, 4)
        medusae(52f, 4, 2)
        medusae(61f, 5, 3)
        mines(70f, 7, 5)
        mines(78f, 6, 6)
        kites(85f, 6, -1f)
        mines(93f, 8, 7)
        if (s >= 94f) ray()
    }

    /**
     * Four-layer peeling Abyssal Manta Ray Boss (逆流 · 巨鳐):
     * Layer 1: Twin wing turbine engines (TURRET 0..1)
     * Layer 2: Heavy outer dorsal carapace (COVER 0)
     * Layer 3: Counter-spinning inner containment shell (COVER 1)
     * Layer 4: Exposed abyssal heart core (CORE 0)
     */
    private fun ray(): Boolean {
        // The last 16 seconds of CITY and the entire fight use one equipped
        // manta, including the two collars and their chains at the checkpoint.
        val t = g.time - GameChapter.CURRENT.start
        val arrival = 1f - ramp(t, -16f, 0f)
        val swim = t * ramp(t, 0f, 4f)
        val approach = 1f - ramp(t, 0f, 8f)
        val port = pulse(t, 24f, 30f, 34f, 40f)
        val starboard = pulse(t, 63f, 68f, 73f, 78f)
        val rush = port + starboard
        val surge = pulse(t, 83f, 96f, 110f, 119f)
        val dead = fallenAt.isFinite()
        val after = t - fallenAt
        val dive = if (dead) ramp(after, 0f, min(11f, 129.8f - fallenAt)) else 0f
        if (dive >= 1f) {
            g.instruction = g.tr("摆脱追兵 · 冲出深海", "Shake Pursuers · Ascend from the Deep")
            kites(103f, 6, 1f, near = true)
            kites(112f, 6, -1f, near = true)
            return false
        }
        // A high bank reveals the silhouette, then the rider closes on the
        // dorsal plates. Opposite rolls open a lane for the two escort waves.
        val depth = 56f + 37f * approach + 52f * arrival - 12f * rush - 9f * surge +
            5f * sin(swim * .43f) + 185f * dive
        val ray = g.actor(RAY, 0, 48f, dt)
        ray.place(
            209f * arrival + (5.1f + 8f * rush) * sin(.33f * swim) - 55f * dive,
            -4.4f - 8.6f * approach + 107f * arrival + 3.6f * sin(.49f * swim) +
                4f * rush - 305f * dive * dive,
            -depth
        )
        ray.yaw = -.14f * cos(.33f * swim) + 1.43f * arrival + .62f * (starboard - port) + .74f * dive
        ray.roll = .61f * sin(PI.toFloat() * arrival) + .29f * sin(.36f * swim) +
            6.2831853f * (ramp(t, 25f, 36f) - ramp(t, 64f, 75f)) + 1.92f * dive
        ray.pitch = .26f + .08f * cos(.31f * swim) + .18f * surge - .02f * approach -
            .69f * arrival - 1.16f * dive
        if (rush > 0f) {
            for (i in 0..1) {
                val wash = g.actor(WAKE, 6 + i, .39f, dt)
                wash.attach(ray, .61f * side(i), .077f, .11f)
                wash.x2 = wash.x + 4.5f * sin(ray.roll) * side(i)
                wash.y2 = wash.y - 4.5f * cos(ray.roll) * side(i)
                wash.z2 = wash.z + 12f
                wash.trail = .67f * rush
            }
        }
        if (dead) {
            g.instruction = if (after < 5f) g.tr("双翼熄灭 · 追上暗流", "Turbines Out · Ride the Deep Current")
            else g.tr("摆脱追兵 · 冲出深海", "Shake Pursuers · Ascend from the Deep")
            if (crossed(fallenAt + 1.4f) || crossed(fallenAt + 3.2f)) g.blast(ray, 22f)
            kites(103f, 6, 1f, near = true)
            kites(112f, 6, -1f, near = true)
            return false
        }

        val innerHp = 28
        val coreHp = 58

        val outer = g.actor(COVER, 0, 6.2f, dt, MANTA_PLATE_HP)
        outer.attach(ray, 0f, .18f, .072f)
        outer.roll = ray.roll + .22f * t + .30f * elapsed(t, 23f, 31f)
        var wings = 0
        for (i in 0..1) {
            val engine = g.actor(TURRET, i, 4.9f, dt, WING_HP)
            if (engine.expired) continue
            engine.attach(ray, .563f * side(i), .09f, .095f)
            wings += engine.hp
            g.actor(CHAIN, i, .24f, dt).link(outer, engine, engine)
            val collar = g.actor(ANCHOR, 10 + i, 1.55f, dt)
            collar.fastenedTo = engine
            collar.attach(ray, .28f * side(i), .155f, .086f)
            collar.roll = ray.roll
            if (t >= 5f && rush < .14f) g.target(engine)
            if (t >= 5f && crossed(6.4f + i * 10.2f)) g.fire(engine, true)
        }
        if (t < 0f) {
            if (t >= -11f) g.instruction = g.tr("右侧巨鳐正在蓄能", "Giant Ray Charging to Starboard")
            sweep(outer, 8, t + 6f, -1f, .51f)
            return false
        }
        val armed = wings == 0 && s >= 38f
        if (s < 5f) {
            g.instruction = g.tr("巨鳐逼近 · 追上它的双翼", "Giant Ray Closing · Match Its Wings")
            return false
        }
        if (armed && rush < .14f && !outer.expired) g.target(outer)

        val inner = if (outer.expired) {
            g.actor(COVER, 1, 5.0f, dt, innerHp).also {
                it.attach(ray, 0f, .175f, .070f)
                it.roll = ray.roll - s * .96f
                if (armed && rush < .14f && !it.expired) g.target(it)
            }
        } else null

        val core = if (outer.expired && inner?.expired == true) {
            g.actor(CORE, 0, 4.5f, dt, coreHp).also {
                it.attach(ray, 0f, .17f, .069f)
                it.roll = ray.roll + s * 1.48f
                it.flash = max(it.flash, .24f * (.5f + .5f * sin(s * 8.2f)))
                if (s >= 76f) g.target(it)
            }
        } else null

        val heart = core ?: inner ?: outer
        val totalMax = (2 * WING_HP + MANTA_PLATE_HP + innerHp + coreHp).toFloat()
        g.bossActive = true
        g.bossHp = (wings + outer.hp + (inner?.hp ?: innerHp) + (core?.hp ?: coreHp)) / totalMax
        if (core?.expired == true) {
            fallenAt = s
            g.blast(core, 26f)
            return false
        }
        if (wings == 0) rayBraces(ray, heart)
        g.instruction = when {
            rush > .14f -> g.tr("巨鳐翻滚 · 迎击护卫", "Giant Ray Rolling · Intercept Escorts")
            wings > 0 -> g.tr("一层 · 击断巨鳐两翼涡轮", "Layer 1 · Disable Both Wing Turbines")
            !armed -> g.tr("追上巨鳐 · 扫清护卫", "Close on Giant Ray · Clear Escorts")
            !outer.expired -> g.tr("二层 · 击碎巨鳐外骨背甲", "Layer 2 · Break Dorsal Carapace")
            inner != null && !inner.expired -> g.tr("三层 · 击穿深海压舱内壳", "Layer 3 · Breach Ballast Shell")
            s < 76f -> g.tr("追踪流光 · 躲避尾刺", "Track Glints · Evade Tail Barbs")
            else -> {
                val idx = ceil(121f - s).toInt().coerceIn(0, rayCountdown.lastIndex)
                g.tr(rayCountdown[idx], rayCountdownEn[idx])
            }
        }
        for (i in 0..7) {
            val at = when (i) {
                0 -> 11f
                1 -> 21f
                2 -> 46f
                3 -> 57f
                4 -> 80f
                5 -> 91f
                6 -> 102f
                else -> 113f
            }
            sweep(heart, 8 + i, s - at, side(i), .46f + i * .038f)
            if (i >= 2 && crossed(at + 5.8f)) g.fire(heart, i % 3 == 0)
        }
        kites(21f, 3, 1f, near = true)
        kites(27f, 6, -1f, near = true)
        kites(33f, 6, 1f, near = true)
        kites(55f, 3, -1f, near = true)
        kites(62f, 6, 1f, near = true)
        kites(69f, 6, -1f, near = true)
        kites(103f, 6, 1f, near = true)
        kites(112f, 6, -1f, near = true)
        return s >= 121f
    }

    private fun rayBraces(ray: GameObject, hub: GameObject) {
        val core = hub.kind == CORE
        val count = if (core) 2 else if (hub.slot == 1) 3 else 4
        val span = if (core) .23f else if (count == 3) .12f else .14f
        for (i in 0 until count) {
            // attach() already applies the ray's own bank.
            val a = hub.roll - ray.roll + 6.2831853f * i / count
            val strut = g.actor(CHAIN, 2 + i, if (core) .18f else .20f, dt)
            val end = if (core) strut else {
                val lug = g.actor(ANCHOR, 12 + i, if (count == 3) 1.2f else 1.35f, dt)
                lug.fastenedTo = hub
                lug.roll = ray.roll + a
                lug
            }
            end.attach(ray, span * cos(a), .195f, .072f + (if (core) .14f else .085f) * sin(a))
            strut.link(hub, end, hub)
        }
    }

    private fun caldera() {
        g.instruction = when {
            s < 11f -> g.tr("沿地火上升 · 远离裂隙", "Ride the Updraft · Clear Lava Rifts")
            s < 35f -> g.tr("拦截熔岩弹", "Intercept Magma Bombs")
            s < 66f -> g.tr("扫过喷口 · 关闭火幕", "Sweep Vents · Shut Down Fire Curtain")
            s < 85f -> g.tr("急降 · 追上鲸犊", "Steep Dive · Catch Up to the Calf")
            else -> g.tr("击穿封锁线", "Break Through the Blockade")
        }
        mines(5f, 4, 0, true)
        kites(13f, 6, 1f)
        mines(21f, 6, 1, true)
        kites(28f, 6, -1f)
        // Four volcanic fissures advance smoothly from 148 m downrange at true 5.4 m scale.
        for (i in 0..3) {
            val u = s - (33.5f + 8f * i)
            if (u !in 0f..12.2f) continue
            val p = u / 12.2f
            val depth = 148f - 158f * p
            val dPos = max(4f, depth)
            // Rise under the rim, give the pilot a clear shot before ignition,
            // then pass well outside the rider even with a salvo still in flight.
            val rise = ramp(p, 0f, .27f)
            val pass = ramp(p, .7f, .94f)
            val vent = g.actor(COVER, i + 2, 5.4f, dt, 10)
            vent.place(
                side(i) * (.59f * Game.SLOPE_X * dPos + 24f * pass),
                (-.55f + .36f * sin(u * .58f)) * Game.SLOPE_Y * dPos - 164f * (1f - rise),
                -depth
            )
            vent.roll = .77f * u
            if (depth in 25f..102f) g.target(vent)
            if (vent.fired == 0 && depth < 50f && !vent.expired) {
                vent.fired++
                g.fire(vent)
            }
            sweep(vent, 24 + i, u - 6.1f, -side(i), .68f, 2.5f)
        }
        kites(66f, 6, -1f)
        mines(74f, 6, 2, true)
        mines(89f, 7, 3, true)
        if (s >= 84.5f) {
            val inOff = 1f - ramp(s, 84.5f, 91f)
            val u = ramp(s, 90f, 110f)
            val calf = whale(
                1,
                13f,
                17f - 19f * u + 135f * inOff,
                -28f + 23.4f * u - 85f * inOff,
                74f - 56f * u + 45f * inOff,
                .73f - .94f * u
            )
            calf.pitch = .59f * (1f - u)
            calf.roll *= 1f - u
            if (crossed(96f)) g.onCue(GameCue.WHALE)
        }
        kites(82f, 6, 1f)
        kites(97f, 6, -1f)
    }

    /** Five suspended sky-locks approach cleanly from high above/downrange at true physical scale. */
    private fun zenith(): Boolean {
        if (gates == 5) {
            g.instruction = g.tr("天锁尽解 · 穿云而上", "All Sky-Locks Broken · Ascend")
            // A late fifth lock still gets the whole approach from above the horizon.
            val approachAt = max(90f, nextGate - 2.8f)
            if (s >= approachAt) {
                // Start the entire armed wheel above the view but inside 300 m.
                // The Eclipse chapter takes over at (0, 34, -144) at s = 110.
                val u = ramp(s, approachAt, 110f)
                val sun = g.actor(ECLIPSE, 0, 53f, dt)
                sun.place(32f * (1f - u), 34f + 156f * (1f - u), -144f - 10f * (1f - u))
                sun.pitch = .42f * u
                sun.yaw = -.48f * sin(PI.toFloat() * u)
                sun.roll = -.23f * sin(PI.toFloat() * u)
                sun.trail = (s - 110f) * .099f
                val outer = solarPlate(sun)
                solarArms(sun, 0, SUN_ARM_HP, active = false)
                if (s >= 94f) {
                    g.instruction = g.tr("日轮升起 · 留意赤色光束", "Sunbird Rising · Watch Crimson Beams")
                    if (nextGate <= 103f) sweep(outer, 24, s - 101f, 1f, .67f)
                }
            }
            if (nextGate <= 77f) kites(77f, 3, 1f)
            if (nextGate <= 84f) kites(84f, 6, -1f)
            if (nextGate <= 92f) kites(92f, 8, 1f)
            return false
        }
        if (s >= 104f) return true
        val age = s - nextGate
        if (age < 0f) {
            g.instruction = if (gates == 0) g.tr("攀上断塔 · 寻找天锁", "Climb Broken Spire · Find Sky-Locks")
            else g.tr("天锁断开 · 继续攀升", "Sky-Lock Broken · Keep Climbing")
            return false
        }
        val n = 4 + gates
        val sign = side(gates)
        // The entire tilted ring starts above the view. Ease all three axes together.
        val ingress = 1f - smoothRamp(age, 0f, 4.2f)
        val depth = 30f + 58f * ingress + 2.1f * sin(s * .63f)
        val lock = g.actor(COVER, 9, 4.7f, dt, 11 + 2 * gates, gates)
        lock.place(
            .11f * sin(s * .5f) * Game.SLOPE_X * depth + sign * 20f * ingress,
            .07f * sin(.71f * s) * Game.SLOPE_Y * depth + 50f * ingress,
            -depth
        )
        lock.roll = .21f * sign * age
        // Incline a rigid ring about X. The near edge trades sides between
        // locks, so the rider looks up through each successive set of latches.
        val tilt = sign * (.99f + .25f * ingress + .06f * sin(.48f * age))
        val radius = 10f
        val height = radius * cos(tilt)
        val reach = radius * sin(tilt)
        var remaining = 0
        for (i in 0 until n) {
            val a = 6.2831853f * i / n + .34f * gates + sign * age * .13f
            val anchor = g.actor(ANCHOR, i, 2.6f, dt, if (gates < 2) 2 else 3, gates)
            if (anchor.expired) continue
            remaining++
            anchor.place(lock.x + radius * cos(a), lock.y + height * sin(a), lock.z + reach * sin(a))
            anchor.roll = a
            g.actor(CHAIN, i, .22f, dt).link(lock, anchor, anchor)
            if (age > 1.8f) g.target(anchor)
            if (i == n / 2 && age > 2.4f && anchor.fired == 0) {
                anchor.fired++
                g.fire(anchor, true)
            }
        }
        g.bossActive = true
        g.bossHp = (4f - gates + (remaining + lock.hp.toFloat() / lock.maxHp) / (n + 1)) / 5f
        g.instruction = if (remaining > 0) g.tr(latches[gates], latchesEn[gates])
        else g.tr(cores[gates], coresEn[gates])
        if (remaining == 0 && age > 1.8f) g.target(lock)
        val cycle = floor(age / 10f).toInt()
        sweep(lock, 16 + gates, age - 4.5f - 10f * cycle, sign * side(cycle), .48f + .053f * gates)
        if (lock.expired) {
            g.blast(lock, 12f)
            gates++
            nextGate = s + 2.8f
            if (gates == 5) g.onCue(GameCue.WHALE)
        }
        return false
    }

    /**
     * Four-layer peeling Eclipse Sun Boss (蚀日 · 日轮):
     * Layer 1: 4 outer solar arms (TURRET 0..3)
     * Layer 2: Broad outer coronal carapace (COVER 0)
     * Layer 3: Reversing wheel's 4 regenerated inner arms (TURRET 4..7) + inner coronal membrane (COVER 1)
     * Layer 4: Exposed blazing solar heart (CORE 0)
     */
    private fun eclipse(): Boolean {
        val after = s - fallenAt
        // A last-second win must finish the collapse before the HOME handoff.
        val rupture = if (fallenAt.isFinite()) ramp(after, 0f, min(12f, 149.9f - fallenAt)) else 0f
        val entry = 1f - ramp(s, 0f, 10f)
        val press = pulse(s, 31f, 41f, 56f, 65f) + pulse(s, 96f, 107f, 132f, 144f)
        // Brake to a stop through both changes of direction. Integrating the
        // change in speed keeps the phase of the forged sockets continuous.
        val wheel = .099f * s + .045f * elapsed(s, 20f, 28f) - .258f * elapsed(s, 61f, 69f) +
            .293f * elapsed(s, 96f, 104f) + 1.75f * rupture
        val drift = s * ramp(s, 0f, 4f)
        val sun = g.actor(ECLIPSE, 0, 53f * (1f - rupture), dt)
        val depth = 76f + 68f * entry - press * 24f + 5.5f * sin(drift * .41f) + 140f * rupture
        sun.place((5f + 2f * press) * sin(drift * .31f), 34f * entry + 2.8f * sin(drift * .37f), -depth)
        sun.yaw = .21f * sin(.42f * drift) + .53f * pulse(s, 35f, 39f, 42f, 47f) -
            .58f * pulse(s, 56f, 59f, 61f, 65f)
        sun.pitch = .11f * cos(.34f * s) + .31f * entry
        sun.roll = .17f * sin(.39f * drift) + 1.27f * rupture
        sun.trail = wheel
        if (fallenAt.isFinite()) {
            g.instruction = g.tr("日冕坍缩 · 脱离火海", "Corona Collapsing · Clear the Fire")
            if (rupture >= 1f) sun.expired = true
            sun.flash = pulse(after, 0f, 1.6f, 5f, 11f)
            for (i in 1..6) {
                if (crossed(fallenAt + i * 1.24f)) g.blast(sun, 18f + 5f * i)
            }
            for (i in 0..9) {
                val p = (after - .38f * i) / 9.2f
                if (p !in 0f..1f) continue
                val a = i * 2.4f + .62f * p
                val radius = 6f + 27f * p
                val streak = g.actor(WAKE, 8 + i, .42f + p * .5f, dt)
                streak.place(
                    sun.x * (1f - p) + radius * cos(a),
                    sun.y * (1f - p) + radius * sin(a), -79f + 62f * p
                )
                streak.x2 = (radius - 6f) * cos(a - .18f)
                streak.y2 = (radius - 6f) * sin(a - .18f)
                streak.z2 = streak.z - 15f
                streak.trail = pulse(p, 0f, .16f, .67f, 1f)
            }
            val entryAt = fallenAt + 3f
            val spawnAt = fallenAt + .4f
            if (s >= spawnAt) {
                // After a late victory shorten the mother's path from the edge of
                // the view, keeping both her pace and the HOME handoff intact.
                val reach = min(1f, (150f - entryAt) / 16f)
                val inOff = 1f - smoothRamp(s, spawnAt, entryAt + 4.5f)
                val u = ramp(s, entryAt, 150f)
                val w = whale(
                    0,
                    GameKun.LENGTH,
                    93f + reach * (154f * (1f - u) + 55f * inOff),
                    -42f - reach * (153f * (1f - u) + 35f * inOff),
                    205f + reach * 90f * (1f - u),
                    1.31f
                )
                w.pitch = .21f + .39f * sin(3.1415927f * u)
                w.roll *= 1f - u
                if (crossed(entryAt + 2f)) g.onCue(GameCue.WHALE)
                // Even a late rescue carries the first calf into GamePod.home.
                // Only offer its song when there is still time for a reply.
                val calfIn = 1f - ramp(s, spawnAt, entryAt + 2.4f)
                val calf = whale(
                    1,
                    13f,
                    -17f + 21f * u - 73f * u * u * u - 125f * calfIn,
                    -14f + 34f * u - 65f * u * u - 95f * calfIn,
                    68f - 21f * u + 73f * u * u + 25f * calfIn,
                    .89f * u
                )
                calf.pitch *= 1f - u
                calf.roll *= 1f - u
                if (entryAt < 136f && u in .11f.. .72f && s < 142f) listen(calf, 6, 1.5f)
            }
            return false
        }

        val arm2Hp = 13
        val innerHp = 28
        val heartHp = 58
        val outer = solarPlate(sun)
        val first = solarArms(sun, 0, SUN_ARM_HP, active = s >= 6f)
        if (s < 6f) {
            g.instruction = g.tr("逆光接近日轮", "Approach the Sunbird Against the Glare")
            return false
        }
        val exposed = s >= 38f && first == 0
        if (exposed && !outer.expired) g.target(outer)
        if (first == 0 && !outer.expired) solarBraces(sun, outer)

        val inner = if (outer.expired) {
            g.actor(COVER, 1, sun.size * .092f, dt, innerHp).also {
                it.attach(sun, 0f, FURNACE_Y, FURNACE_Z)
                it.yaw = sun.yaw
                it.pitch = sun.pitch
                it.roll = sun.roll + .86f * wheel - .071f * elapsed(s, 79f, 86f)
            }
        } else null
        val second = if (inner != null && s >= 61f) {
            solarArms(sun, 1, arm2Hp, active = s >= 64f)
        } else 4 * arm2Hp
        if (inner != null && !inner.expired) {
            if (second == 0) {
                solarBraces(sun, inner)
                if (s >= 86f) g.target(inner)
            }
        }

        val core = if (inner?.expired == true) {
            g.actor(CORE, 0, sun.size * .058f, dt, heartHp).also {
                it.attach(sun, 0f, FURNACE_Y, FURNACE_Z)
                it.yaw = sun.yaw
                it.pitch = sun.pitch
                it.roll = sun.roll - wheel * 2.15f
                it.flash = max(it.flash, .28f * (.5f + .5f * sin(s * 9f)))
                if (!it.expired) solarBraces(sun, it)
                if (s >= 101f) g.target(it)
            }
        } else null

        val totalMax = (4 * SUN_ARM_HP + SUN_OUTER_HP + 4 * arm2Hp + innerHp + heartHp).toFloat()
        g.bossActive = true
        g.bossHp = (first + outer.hp + second + (inner?.hp ?: innerHp) + (core?.hp ?: heartHp)) / totalMax
        if (core?.expired == true) {
            fallenAt = s
            g.blast(core, 31f)
            return false
        }
        g.instruction = when {
            first > 0 -> g.tr("一层 · 扫过日轮外环四枚羽腕", "Layer 1 · Sweep Four Outer Pinions")
            !exposed -> g.tr("等待日轮倾斜 · 拦截护卫", "Await Wheel Tilt · Clear Escorts")
            !outer.expired -> g.tr("二层 · 击碎外层日冕炉壳", "Layer 2 · Shatter Outer Corona Shell")
            s < 64f -> g.tr("远离日冕 · 击落护卫", "Pull Clear of Corona · Down Escorts")
            second > 0 -> g.tr("三层 · 外轮反转 · 摧毁内环羽腕", "Layer 3 · Wheel Reversing · Inner Pinions")
            inner != null && !inner.expired -> g.tr("三层 · 剥离内层日冕护膜", "Layer 3 · Strip Inner Corona Shield")
            s < 101f -> g.tr("拦截最后一队护卫", "Intercept the Final Escort Wing")
            else -> {
                val idx = ceil(141f - s).toInt().coerceIn(0, sunCountdown.lastIndex)
                g.tr(sunCountdown[idx], sunCountdownEn[idx])
            }
        }
        val emitter = core ?: inner ?: outer
        for (i in 0..11) {
            val at = 10f + 10.8f * i
            val sign = side(i + i / 3)
            val wide = (i + 1) % 3 == 0
            sweep(emitter, 24, s - at, sign, if (wide) .84f else .48f, 2.6f, 1.62f)
            if (wide) sweep(emitter, 25, s - at - .64f, sign, .51f, 2.6f, 1.62f)
            if (crossed(at + 5.1f) || (i >= 9 && crossed(at + 6.2f))) g.fire(emitter, true)
        }
        kites(26f, 6, 1f, near = true)
        kites(33f, 6, -1f, near = true)
        kites(54f, 6, 1f, near = true)
        kites(60f, 3, -1f, near = true)
        kites(89f, 6, 1f, near = true)
        kites(95f, 6, -1f, near = true)
        return s >= 141f
    }

    private fun solarPlate(sun: GameObject): GameObject {
        val outer = g.actor(COVER, 0, sun.size * .122f, dt, SUN_OUTER_HP)
        outer.attach(sun, 0f, FURNACE_Y, FURNACE_Z)
        outer.yaw = sun.yaw
        outer.pitch = sun.pitch
        outer.roll = sun.roll - .48f * sun.trail - .069f * elapsed(g.time - GameChapter.ECLIPSE.start, 24f, 31f)
        return outer
    }

    private fun solarBraces(sun: GameObject, hub: GameObject) {
        val core = hub.kind == CORE
        val count = if (core) 3 else 4
        val radius = if (core) .34f else if (hub.slot == 1) .16f else .21f
        val width = if (core || hub.slot == 1) .20f else .22f
        for (i in 0 until count) {
            val a = hub.roll - sun.roll + 6.2831853f * i / count
            val strut = g.actor(CHAIN, 4 + i, width, dt)
            val end = if (core) strut else {
                val lug = g.actor(ANCHOR, 10 + i, if (hub.slot == 1) 1.5f else 1.8f, dt)
                lug.fastenedTo = hub
                lug.roll = sun.roll + a
                lug
            }
            end.attach(sun, radius * cos(a), FURNACE_Y + radius * sin(a), if (core) .178f else .185f)
            strut.link(hub, end, hub)
        }
    }

    private fun solarArms(sun: GameObject, generation: Int, hp: Int, active: Boolean): Int {
        var remaining = 0
        for (i in 0..3) {
            val arm = g.actor(TURRET, 4 * generation + i, 4.95f, dt, hp, generation)
            if (arm.expired) continue
            val a = sun.trail + 1.5707964f * i
            arm.attach(sun, ARM_RADIUS * cos(a), ARM_RADIUS * sin(a), ARM_Z)
            arm.roll = sun.roll + a
            // A spoke runs from the wheel bearing under the bronze mask to
            // exactly one fire chamber. The lower furnace has its own braces.
            val spoke = g.actor(CHAIN, i, if (generation == 0) .26f else .24f, dt)
            spoke.attach(sun, 0f, 0f, .29f)
            spoke.link(spoke, arm, arm)
            if (generation == 1) arm.flash = max(arm.flash, .72f * pulse(arm.age, 0f, .45f, .7f, 2.6f))
            if (active) g.target(arm)
            remaining += arm.hp
            val at = (if (generation == 0) 7f else 71f) + 10.8f * i
            if (active && i < 3 && crossed(at)) g.fire(arm)
        }
        return remaining
    }

    private fun listen(calf: GameObject, phrase: Int, duration: Float) {
        val wake = g.actor(WAKE, 3, .38f, dt)
        GameKun.call(wake, calf)
        wake.x2 = calf.x + 1.3f * sin(s)
        wake.y2 = calf.y + cos(s)
        wake.z2 = calf.z + 7f
        wake.trail = 1f
        g.listen(wake, 100 + phrase, dt, g.tr("凝望鲸犊 · 回应鲸歌", "Gaze on the Calf · Answer Its Song"), duration)
    }

    /** A faint pair of streaks trails the pectoral fins, well below the
     * listening glint. Both endpoints use the same bank as the calf. */
    private fun finWake(calf: GameObject, light: Float) {
        for (i in 0..1) {
            val side = side(i)
            val line = g.actor(WAKE, 16 + 2 * calf.slot + i, calf.size * .009f, dt)
            line.attach(calf, side * .61f, -.36f, 1.28f + .19f * light)
            line.x2 = line.x
            line.y2 = line.y
            line.z2 = line.z
            line.attach(calf, side * .51f, -.30f, .35f)
            line.trail = .57f * light
        }
    }

    private fun home() {
        if (crossed(1.3f) || crossed(30f) || crossed(55f) || crossed(66f)) g.onCue(GameCue.WHALE)
        val approach = ramp(s, 0f, 18f)
        val turn = ramp(s, 11f, 30f)
        val rise = ramp(s, 32f, 51f)
        val far = ramp(s, 49f, 70f)
        val flukes = 52f * pulse(s, 10f, 16f, 24f, 31f) +
            73f * pulse(s, 29f, 36f, 43f, 52f) + 29f * pulse(s, 50f, 56f, 63f, 69f)
        val guide = whale(
            0, GameKun.LENGTH, 93f - 172f * approach + 79f * turn,
            -42f + 66f * approach + 11f * sin(s * .29f) + 72f * far,
            205f - 56f * approach + 110f * turn + 95f * far + flukes,
            1.31f * (1f - turn) + .63f * turn + .109f * sin(.27f * s)
        )
        guide.pitch = .21f * (1f - turn) + .47f * pulse(s, 33f, 44f, 50f, 62f)
        guide.roll = .17f * sin(.31f * s)
        val verse = ((s - 6f) / 8.5f).toInt().coerceIn(0, 4)
        val arc = GamePod.meridian(s)
        for (i in 0..7) {
            val voice = i == verse && s in 6f..48.5f
            val lift = if (voice) pulse(s - 8.5f * i, 6f, 8f, 12f, 14.5f) else 0f
            val w = g.actor(WHALE, i + 1, 13f + 1.7f * i, dt)
            GamePod.home(w, s, lift, rise, far, arc)
            if (voice) listen(w, i, 1.42f)
            // The last voice hands the light to both sides of the pod as
            // they climb into the star field. Leave the final glide quiet.
            val chorus = pulse(s - 1.15f * abs(i - 4), 48.5f, 52f, 57.5f, 63.5f)
            if (lift + chorus > 0f) finWake(w, lift + chorus)
        }
        if (s >= 49f && s < 56f) g.instruction = g.tr("随鲸群飞向星海", "Fly with the Pod Toward the Stars")
    }
}
