package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import kotlin.math.*

/**
 * The great whale outside the Act 1 storm rescue (which GameConvoy owns continuously from
 * 158 s to 562 s): prologue harbour sighting, canyon horizon convoy, golden dawn passage,
 * pod migration, polar pod escort, and seamless dive handoff into Mirror Sea.
 */
internal class GameOcean(private val g: Game) {
    private val t get() = g.time
    private var dt = 0f
    internal var harbourWhale: GameObject? = null
        private set
    internal var horizonWhale: GameObject? = null
        private set
    private val callTimes = floatArrayOf(18f, 169f, 268f, 355f, 488f, 533f, 573f, 600f, 624f, 875f, 917f, 966f)

    /** Both route owners have now placed the adult for this tick, so audio can follow its brow. */
    fun emitCalls(previous: Float) {
        // Chapter entry includes only a cue exactly at the start. Use the actual
        // previous sample on forward steps to avoid rounding a second Float window.
        for (at in callTimes) {
            if ((previous < at && at <= t) || (dt == 0f && at == t)) g.onCue(GameCue.WHALE)
        }
    }

    fun sample(step: Float) {
        dt = step
        harbourWhale = null
        horizonWhale = null
        // The calf crosses the 562 s change of route owner on a single continuous track.
        if (t in 548.5f..608.5f) juvenile()
        when {
            t in .4f..23.7f -> {
                // Glide down and to port at 36 m/s. Keep the brow on the skyline for
                // the 17.5 s breath, then bank the trailing flukes below the pier view.
                val x = -34.8f * (t - 15.8f)
                val y = -9f * (t - 12f)
                val depth = 265f + .65f * (t - .4f)
                val w = whale(GameKun.LENGTH, x, y, -depth, 1.05f)
                w.pitch = .024f + .16f * smoothRamp(t, .4f, 23.7f)
                w.roll = .095f - .495f * smoothRamp(t, 13.5f, 23.7f)
                harbourWhale = w
            }
            t in 84.5f..122.5f -> {
                // Frame the muzzle at 97 s. The blowholes are 136 m ahead of the
                // pivot in X and reach the centre at the 99.5 s breath.
                val run = t - 103f
                val x = 29.5f * (t - 99.5f) - 136f
                val depth = 325f + 1.15f * (t - 84.5f)
                val w = whale(GameKun.LENGTH, x, 13f - 1.2f * run + 3.5f * cos(.32f * run), -depth, -1.14f)
                w.pitch = .022f - .024f * sin(.26f * run)
                w.roll = .025f * sin(.35f * run)
                horizonWhale = w
            }
            t >= GameConvoy.END && t < 610f -> passage()
            t >= 610f && t < 780f -> migration(t - 610f)
            t in 863.5f..927.5f -> polarPod()
            t >= 965f -> returningPod()
        }
    }

    private fun whale(size: Float, x: Float, y: Float, z: Float, yaw: Float, slot: Int = 0): GameObject {
        val w = g.actor(WHALE, slot, size, dt)
        w.place(x, y, z)
        w.yaw = yaw
        w.pitch = .044f * sin(.56f * t + slot)
        w.roll = .058f * sin(.35f * t + slot)
        return w
    }

    private fun juvenile() {
        val p = smoothRamp(t, 548.5f, 578f)
        val entry = 1f - smoothRamp(t, 548.5f, 554.5f)
        val sway = smoothRamp(t, 565f, 578f)
        val escort = smoothRamp(t, 578f, 608.5f)
        // Rise over the near pectoral fin before the eye sweeps across the rider's lane.
        val climb = smoothRamp(t, 571f, 592f)
        val w = whale(
            17f,
            -32f + 56f * p - 68f * entry + 42f * sway * sin(.18f * (t - 578f)) - 124f * escort,
            -16f + 24f * p - 46f * entry + 160f * climb + 112f * escort + 4f * sway * sin(.32f * t),
            -54f + 18f * sin(3.14159f * p) - 65f * entry - 115f * escort,
            -.77f + .56f * p + .65f * escort,
            1
        )
        w.pitch = .34f * p * (1f - escort) + .06f + .4f * smoothPulse(t, 572f, 579f, 589f, 604f)
        w.roll = -.22f * cos(.8f * t) * (1f - .5f * escort)
        if (t in 557f..564f) follow(w, 31, g.tr("注视蓝光 · 跟随鲸犊", "Hold Gaze on Blue Light · Follow Calf"))
    }

    /** Free northern pod escort in Chapter 8 (北溟). Enters from below/left outside VR FOV. */
    private fun polarPod() {
        val s = t - 866.5f
        val inOff = 1f - smoothRamp(t, 863.5f, 875f)
        val outOff = smoothRamp(t, 916.0f, 927.5f)
        val traverse = smoothRamp(t, 868f, 924f)
        val w = whale(
            GameKun.LENGTH,
            -44f + 84f * traverse + 16f * sin(.16f * s) - 72f * inOff + 64f * outOff,
            -64f + 9f * sin(.21f * s) - 104f * inOff - 96f * outOff,
            -228f - 14f * cos(.14f * s),
            1.34f + .10f * sin(.15f * s)
        )
        w.pitch = .08f * sin(.19f * s) + .24f * inOff - .26f * outOff
        w.roll = .07f * sin(.23f * s)
        g.wound(w, dt)

        // The adult rises first. Leave the calves on their original escort clock.
        if (s < 0f) return
        val song = smoothPulse(t, 904.8f, 907.8f, 915.8f, 919.2f)
        for (i in 1..3) {
            val calfIn = 1f - smoothRamp(t, 867f + (i - 1) * .9f, 873f + (i - 1) * .9f)
            val lane = i - 2
            val phase = .32f * s + i * 1.9f
            val baseX = lane * 26f + 3.4f * sin(phase)
            val baseY = -12.5f + 2.6f * cos(.83f * phase) - (i % 2) * 3.2f
            val baseZ = -63f - i * 4.5f + 3.2f * sin(.71f * phase)
            val leadSong = if (i == 1) song else 0f
            val cx = baseX + (-9f - baseX) * leadSong + lane * 45f * calfIn + lane * 38f * outOff
            val cy = baseY + (-5.2f - baseY) * leadSong - 95f * calfIn - 105f * outOff
            val cz = baseZ + (-38f - baseZ) * leadSong - 45f * calfIn - 45f * outOff
            val calf = whale(13.8f + 1.6f * i, cx, cy, cz, .14f * cos(phase) + .08f * lane, i)
            calf.pitch = .11f * sin(phase) - .24f * outOff + .14f * leadSong
            calf.roll = .16f * sin(.74f * phase)
            if (i == 1 && t in 906.8f..915.5f) follow(calf, 35, g.tr("凝望掉队幼鲸 · 校准入海航向", "Gaze on Straying Calf · Guide Dive"))
        }
    }

    /**
     * One continuous golden-dawn track seamlessly taking over WHALE slot 0 from GameConvoy at 562 s.
     * The adult is completely free of chains and carries only its battle scar.
     */
    private fun passage(): GameObject {
        val w = whale(GameKun.LENGTH, 0f, 0f, 0f, GameKun.SIDE)
        passagePose(w, t)
        if (t < 610f) g.wound(w, dt)
        if (t in 574f..580f) follow(w, 32, g.tr("望向鲸眼 · 听它回应", "Look into Her Eye · Hear Her Answer"))
        if (t in 593f..606f) follow(w, 33, g.tr("凝望鲸眼", "Meet Her Gaze"))
        return w
    }

    private fun follow(w: GameObject, key: Int, prompt: String) {
        val glint = g.actor(WAKE, 3, .1f, dt)
        when {
            w.slot == 0 -> glint.attach(w, GameKun.EYE_X - .003f, GameKun.EYE_Y + .002f, GameKun.EYE_Z)
            else -> GameKun.call(glint, w)
        }
        glint.size = (-glint.z * .0043f).coerceIn(.015f, .35f)
        glint.x2 = glint.x + glint.size * 1.8f
        glint.y2 = glint.y + glint.size * .5f
        glint.z2 = glint.z + glint.size * 3f
        glint.trail = if (key == 33) .46f else 1f
        g.listen(glint, key, dt, prompt)
    }

    private fun migration(s: Float) {
        val flock = ramp(s, 121f, 135f)
        val wingPass = pulse(s, 64f, 91f, 112f, 128f)
        val join = smoothRamp(s, 9f, 36f)
        // Start the adult's climb first so even the low fin clears the glacier cut.
        val northernExit = smoothRamp(s, 144f, 169.8f)
        val x = -93f + 151f * wingPass + 56f * sin(s * .068f) + 103f * flock + 104f * northernExit
        val y = 25f + 22f * sin(s * .117f) + 22f * wingPass + 12f * flock + 200f * northernExit
        val z = -225f - 27f * cos(s * .093f) + 34f * wingPass -
            17.7f * pulse(s, 18f, 36f, 47f, 61f) - 23.6f * pulse(s, 63f, 81f, 117f, 132f) -
            13.1f * ramp(s, 128f, 151f) - 35f * northernExit
        val yaw = 1.29f + .184f * sin(s * .126f) + .12f * wingPass
        val pitch = .118f * sin(s * .128f) + .093f * flock + .14f * northernExit
        if (s < 36f) {
            val w = passage()
            w.place(w.x + (x - w.x) * join, w.y + (y - w.y) * join, w.z + (z - w.z) * join)
            w.yaw += (yaw - w.yaw) * join
            w.pitch += (pitch - w.pitch) * join
            w.roll = join * .091f * sin(.225f * s)
            g.wound(w, dt)
        } else {
            val w = whale(GameKun.LENGTH, x, y, z, yaw)
            w.pitch = pitch
            w.roll = .091f * sin(.225f * s)
            g.wound(w, dt)
        }

        if (s < 11f) return
        val call = (s / 13f).toInt()
        val lead = call % 5
        val speak = s in 19f..123f && s % 13f > 2f
        val swing = GamePod.river(s)
        val vx = (GamePod.river(s + .1f) - GamePod.river(s - .1f)) * 5f
        val calfExit = smoothRamp(s, 160f, 169.8f)
        for (i in 0..6) {
            val entry = 11f + i * 3.35f
            if (s < entry) continue
            val f = s * (.22f + .018f * i) + i * 2.43f
            val show = if (lead == i) pulse(s % 13f, 0f, 3f, 10f, 13f) *
                pulse(s, 14f, 18f, 126f, 129f) else 0f
            val calf = g.actor(WHALE, i + 1, 13.5f + (i % 3) * 2.7f, dt)
            GamePod.migration(calf, s, show, flock, swing, vx)
            if (calfExit > 0f) {
                calf.place(
                    calf.x + (i - 3) * 18f * calfExit,
                    calf.y + 48f * calfExit,
                    calf.z - 125f * calfExit
                )
            }
            if (i == lead && speak) {
                val line = g.actor(WAKE, 3, max(.01f, .48f * show), dt)
                GameKun.call(line, calf)
                line.x2 = calf.x + 2f * sin(f)
                line.y2 = calf.y + cos(f)
                line.z2 = calf.z + 14f
                line.trail = show
                g.listen(line, call, dt, g.tr("跟随领航幼鲸 · 聆听鲸歌", "Follow Lead Calf · Listen to Song"))
            }
        }
    }

    /**
     * 965..997 s: After opening the Polar Sky-Gate, the free pod emerges from the far aurora
     * horizon and aligns the adult for the dive into Mirror Sea at 997 s.
     */
    private fun returningPod() {
        val s = (t - 965f) * 1.15f + 121f
        val inOff = 1f - smoothRamp(t, 965f, 978.5f)
        val handoff = smoothRamp(t, 987.5f, GameChapter.MIRROR.start)
        val flock = ramp(s, 121f, 135f)
        // Bank the low fin clear at entry without an extra surge in depth.
        val bx = -93f + 56f * sin(s * .068f) + 103f * flock - 80f * inOff
        val by = 25f + 22f * sin(s * .117f) + 12f * flock + 156f * inOff
        val bz = -225f - 27f * cos(s * .093f) - 13.1f * ramp(s, 128f, 151f)
        val byaw = 1.29f + .184f * sin(s * .126f)
        val bpitch = .118f * sin(s * .128f) + .093f * flock - .18f * inOff
        val broll = .091f * sin(.225f * s) + .14f * inOff

        // Lift the sweeping flukes above the rider as the whale turns away.
        // The squared arch adds no velocity or acceleration at either end.
        val remaining = 1f - handoff
        val arch = 4f * handoff * remaining
        val wx = -67f + (bx + 67f) * remaining
        val wy = 17f + (by - 17f) * remaining + 15f * arch * arch
        val wz = -313f + (bz + 313f) * remaining
        val wyaw = -.77f + (byaw + .77f) * remaining
        val wpitch = bpitch * remaining
        val wroll = broll * remaining
        val w = whale(GameKun.LENGTH, wx, wy, wz, wyaw)
        w.pitch = wpitch
        w.roll = wroll
        g.wound(w, dt)

        // Keep the calves in the near lane and clear the flukes before the adult turns away.
        val calfExit = smoothRamp(t, 985f, 995f)
        val swing = GamePod.river(s)
        val vx = (GamePod.river(s + .1f) - GamePod.river(s - .1f)) * 5f
        for (i in 0..6) {
            val calf = g.actor(WHALE, i + 1, 13.5f + (i % 3) * 2.7f, dt)
            GamePod.migration(calf, s, 0f, flock, swing, vx)
            // Enter and leave above the forward cone, including the central lane.
            calf.place(
                calf.x + (i - 3) * (24f * inOff + 28f * calfExit),
                calf.y + 118f * inOff + 145f * calfExit,
                calf.z - 8f * inOff - 18f * calfExit
            )
        }
    }

    companion object {
        /** Shared by the convoy's final approach and the dawn passage on either side of 562 s. */
        internal fun passagePose(w: GameObject, t: Float) {
            val rise = smoothRamp(t, 562f, 578f)
            val glide = smoothRamp(t, 571f, 585f)
            val close = smoothRamp(t, 584f, 598.3f)
            val pass = smoothRamp(t, 604.2f, 621f)
            val shoulder = smoothRamp(t, 612f, 639f)
            val breathe = sin(.42f * t)
            val near = close - pass
            // Ease the cornea from 116 m at the handoff to 94 m at the first call.
            val range = 116f - 22f * rise - 9f * glide - 63.06f * close + 70.86f * pass +
                71f * shoulder + .033f * near * cos(.69f * t)
            val x = (1.43f - 1.29f * rise - .491f * glide + .087f * close -
                .192f * pass + (.031f - .019f * near) * sin(.49f * t)) * range - 145f * shoulder
            val y = range * (-1.36f + 1.38f * rise + .106f * glide + .092f * near + (.031f - .019f * near) * breathe -
                .214f * pass + .172f * shoulder)
            val tilt = .352f - .31f * rise + .07f * close + .073f * pass -
                .104f * shoulder + .024f * cos(t * .41f)
            GameKun.broadside(w, x, y, range, tilt)
        }
    }
}

/** Keep the healed mark attached to the same skin across the convoy, passage and Mirror. */
internal fun Game.wound(w: GameObject, dt: Float) {
    val scar = actor(WOUND, 0, .060f * w.size, dt)
    scar.attach(w, -.20782f, -.024f, -.19f)
    scar.yaw = w.yaw
    scar.pitch = w.pitch
    scar.roll = w.roll
}
