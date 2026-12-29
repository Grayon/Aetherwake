package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import io.aetherwake.sky.GamePhase.*
import kotlin.math.*

/**
 * The viewer always keeps an inertial horizon. Only the mount banks, rolls and changes its
 * chase distance. The velocity of the cloud deck sells a dive without moving the headset.
 */
internal class GameFlight(private val g: Game) {
    companion object {
        // Same frame as the timber deck, fixed toes in the seated pose.
        const val DOCK_SIZE=5.72f
        const val TOE_DROP=.2588f
        private const val MAX_ROLL_ACC = 3.2f
        private const val MAX_ROLL_RATE = 1.05f
        private const val MAX_YAW_RATE = .76f
        private const val MAX_LAT_ACC = 5.8f
        private const val MAX_LAT_VEL = 2.4f
        fun dockX(push:Float)=.339f-.109f*push
        fun dockY(push:Float)=.257f-.229f*push
        fun dockZ(push:Float)=-2.192f+.121f*push
        fun dockYaw(push:Float)=1.58f-.701f*push
        fun deckYield(t: Float) = .068f * smoothPulse(t, 24f, 24.14f, 24.2f, 24.53f)
    }

    private var courseTurnVel = 0f
    private var beamBlend = 0f
    private var evadeCmdX = 0f
    private var evadePosX = 0f
    private var evadeVelX = 0f
    private var evadeRoll = 0f
    private var evadeRollVel = 0f
    private var leadX = 0f
    private var leadVelX = 0f
    private var bankAngle = 0f
    private var rollSpeed = 0f
    private var nose = 0f
    private var intentSmooth = 0f
    private var bankDip = 0f
    private var bankDipSpeed = 0f

    /**
     * Weighty inertial roll with bounded angular acceleration and turn rate.
     * Scripted axial barrel rolls are added afterwards so they never steer the animal.
     */
    private fun integrateRoll(target: Float, dt: Float) {
        if (dt <= 0f) {
            bankAngle = target
            rollSpeed = 0f
            nose = target
            return
        }
        val acc = (12.0f * (target - bankAngle) - 6.6f * rollSpeed).coerceIn(-MAX_ROLL_ACC, MAX_ROLL_ACC)
        rollSpeed = (rollSpeed + acc * dt).coerceIn(-MAX_ROLL_RATE, MAX_ROLL_RATE)
        bankAngle = (bankAngle + rollSpeed * dt).coerceIn(-.88f, .88f)
        nose += (bankAngle - nose) * (1f - exp(-2.6f * dt))
    }

    fun idle() {
        val t = g.phaseTime
        val dock = g.phase == TITLE
        g.turnIntent = 0f
        g.courseTurn = 0f
        g.courseHeading = 0f
        g.clearConvoy()
        g.speed = 0f
        g.dive = 0f
        g.dawn = if (dock) 0f else 1f
        g.flap = if (dock) 0f else .44f
        g.storm = if (g.phase == LOST) .7f else 0f
        val d = g.dragon
        if (dock) {
            d.place(dockX(0f),dockY(0f),dockZ(0f))
            d.size = DOCK_SIZE
            d.yaw = dockYaw(0f)
            d.pitch = 0f
            d.roll = 0f
        } else {
            d.place(1.82f + .068f * sin(t * .31f), -1.044f + .066f * sin(t), -4.37f)
            d.size = 2.62f
            d.yaw = .63f + .13f * cos(t * .3f)
            d.pitch = .04f * cos(t * .7f)
            d.roll = .1f * sin(t)
            // Keep the report on the left and the wet eye on the right.
            // The rider still has the same wingspan after the last shot.
            val w = g.actor(WHALE, 0, GameKun.LENGTH, 0f)
            val range = (if (g.phase == WON) 25.6f else 41.4f) + 1.52f * cos(.26f*t)
            GameKun.broadside(w,range*(.367f+.056f*sin(.187f*t)),
                range*(.159f+.032f*cos(.46f*t)),range,.082f+.019f*cos(.23f*t))
        }
    }

    /** Weave with the four mine gates, flatten between the corvettes and give the
     * lead calf a quiet interval before the climb to the polar gate. */
    private fun northernCourse(t: Float): Float = when {
        t < 782f || t >= 964f -> 0f
        t < 841f -> .48f * smoothPulse(t, 782f, 788f, 835f, 841f) *
            sin((t - 783f) * .243f)
        t < 866.5f -> -.42f * smoothPulse(t, 841f, 845.8f, 848f, 853f) +
            .46f * smoothPulse(t, 851f, 856f, 859f, 865.5f)
        t < 916f -> .48f * smoothPulse(t, 867f, 873f, 878f, 886f) -
            .54f * smoothPulse(t, 883f, 890f, 896f, 905f)
        else -> .43f * smoothPulse(t, 916f, 921f, 923f, 928f) +
            .32f * smoothPulse(t, 928f, 932f, 957f, 964f) * sin((t - 928f) * .37f)
    }

    private fun convoyWeight(t: Float) =
        if (g.convoyActive) smoothPulse(t, GameConvoy.START, 162f, 554f, GameConvoy.END) else 0f

    /** Positive bends right. Sampling ahead must never advance the rail or its sky heading. */
    private fun authoredCourse(t: Float): Float {
        if (t >= GameChapter.MIRROR.start) {
            val slalom = pulse(t, 1032f, 1044f, 1084f, 1094f) + pulse(t, 1315f, 1325f, 1412f, 1423f) +
                pulse(t, 1434f, 1446f, 1496f, 1508f) + pulse(t, 1570f, 1580f, 1644f, 1655f)
            return slalom * .62f * sin(t * .30f) +
                pulse(t, 1005f, 1015f, 2018f, 2028f) * (1f - slalom) * .36f * sin(t * .23f)
        }
        if (t >= GameConvoy.END) return northernCourse(t)
        // The convoy's turn already includes its own lookahead along the 3D path.
        if (t >= 160f) return convoyWeight(t) * g.convoyTurn
        val canyonTurn = .64f * pulse(t, 65f, 68f, 71.5f, 74.5f) -
            .74f * pulse(t, 76f, 79f, 82.5f, 85.5f) +
            .86f * pulse(t, 87.5f, 90.2f, 93.4f, 95.6f)
        val launchTurn = -.74f * smoothPulse(t, 24.5f, 27.2f, 32.9f, 38.3f)
        val archTurn = .67f * smoothPulse(t, 105.1f, 108.4f, 114.8f, 120.4f)
        return (launchTurn + archTurn +
            pulse(t, 44f, 47f, 65f, 68f) * .42f * sin((t - 44f) * .28f) + canyonTurn +
            smoothPulse(t, 119.5f, 126f, 155f, 160f) * .36f * sin(t * .25f) +
            convoyWeight(t) * g.convoyTurn).coerceIn(-1f, 1f)
    }

    fun fly(dt: Float) {
        val t = g.time
        if (dt == 0f) {
            courseTurnVel = 0f
            beamBlend = 0f
            evadeCmdX = 0f
            evadePosX = 0f
            evadeVelX = 0f
            evadeRoll = 0f
            evadeRollVel = 0f
            leadX = 0f
            leadVelX = 0f
            intentSmooth = 0f
            bankDip = 0f
            bankDipSpeed = 0f
            g.courseTurn = 0f
            g.courseHeading = 0f
        }
        val deck = t < 24f
        val leap = smoothRamp(t, 24f, 27f)
        val opening = smoothPulse(t, 24.8f, 28f, 32.5f, 37.6f)
        val plunge = smoothPulse(t, 156.5f, 160.8f, 164.2f, 170f)
        val hull = smoothPulse(t, 404.8f, 409f, 412f, 417f)
        val spout = smoothPulse(t, 531f, 541f, 548f, 557f)
        g.storm = smoothPulse(t, 148f, 163f, 539f, 553f) +
            smoothPulse(t, 844f, 853f, 899f, 908f) + smoothPulse(t, 924f, 930f, 956f, 963f)
        val descent = pulse(t, 1005f, 1010f, 1013f, 1018f) + pulse(t, 1196f, 1200f, 1203f, 1208f) +
            pulse(t, 1308f, 1312f, 1316f, 1320f) + pulse(t, 1543f, 1546f, 1550f, 1554f) +
            pulse(t, 1619f, 1624f, 1627f, 1631f)
        val ascent = pulse(t, 1576f, 1580f, 1583f, 1588f) + pulse(t, 1766f, 1774f, 1781f, 1788f) +
            pulse(t, 1867f, 1876f, 1881f, 1889f) + pulse(t, 2061f, 2072f, 2081f, 2089f)
        g.dawn = if (t < 997f) smoothRamp(t, 32f, 42f) - .42f * smoothPulse(t, 780f, 792f, 958f, 972f)
        else 1f - ramp(t, 997f, 1005f) + .15f * ramp(t, 1195f, 1205f) +
            .50f * ramp(t, 1540f, 1556f) + .25f * ramp(t, 1760f, 1778f) - .90f * ramp(t, 2024f, 2060f)
        g.dive = opening + plunge + hull + descent
        val cruise = .5f + .33f * sin(t * .83f) + .17f * sin(t * .27f)
        g.speed = if (deck) 0f else leap * (10f + cruise * 5f + 15f * g.dive + 9f * spout + 11f * ascent)

        val drift = .024f * sin(.52f * t) + .016f * cos(.29f * t)
        val zoom = ease(g.eyePass)
        val reunion = smoothPulse(t, 734f, 744f, 777f, 781f) + pulse(t, 970f, 982f, 1001f, 1006f) +
            .327f * ramp(t, 2078f, 2093f)
        val farewell = smoothPulse(t, 741f, 752f, 778f, 781f) + pulse(t, 978f, 987f, 1000f, 1005f) +
            .113f * ramp(t, 2085f, 2099f)
        // At the end of the escort let the rider climb against open sky.
        // When the whale turns its shoulder towards us he arcs back into
        // view before disappearing above the cloud deck.
        val depart = smoothPulse(t, 735f, 748f, 776f, 780f) + pulse(t, 971f, 986f, 998f, 1004f)
        val arc = smoothPulse(t, 748f, 755f, 758f, 767f) + pulse(t, 984f, 991f, 993f, 1000f)
        val star = ramp(t, 2028f, 2034f)
        val panorama = GameKun.wide(t) * (1f - reunion) * (1f - zoom)
        val approach = ease(GameKun.approach(t))
        val turnAway = sin(approach * 3.1415927f)
        val look = (1f - .91f * zoom) * (1f - .47f * panorama)
        val d = g.dragon
        // Return to the launch mark with 1.4 seconds to read the rider's stance.
        val push = smoothRamp(t, 0f, 9.5f)
        val overlook = smoothPulse(t, 9.5f, 12.2f, 19.6f, 22.6f)
        // Arc around the dock as the eye crosses, bringing the near wing down out of the skyline.
        val pan = smoothRamp(t, 12.2f, 19.6f)
        val px = dockX(push) + (2.28f + .49f * pan - dockX(push)) * overlook
        val py = dockY(push) + (-1.25f - .18f * pan - dockY(push)) * overlook
        val pz = dockZ(push) + (-5.65f - .46f * pan - dockZ(push)) * overlook
        val mooring = dockYaw(push) + (1.045f + .29f * pan - dockYaw(push)) * overlook
        val diveZ = 1.22f * opening + .64f * plunge + .38f * hull + .64f * descent + .45f * ascent
        // No change in the viewer's field of view. The mount recedes into
        // the convoy, then sweeps back into a three-quarter view at the eye.
        val wideZ = -3.2f - 4.29f * panorama - diveZ + .08f * sin(t * .72f) -
            10.3f * reunion - (14.9f - 5.46f * depart - 7.03f * arc) * farewell
        // Follow the cheek from the camera side. The mount stays full size and clears
        // the skin even at the closest approach to the two moving eyelids.
        val sunrise = smoothPulse(t, 587f, 594f, 609f, 616f)
        val close = smoothPulse(t, 259f, 264f, 276f, 282f) + sunrise
        val eyeZ = -4.18f + .052f * turnAway + .014f * sin(.72f * t)
        val z = wideZ + (eyeZ - wideZ) * close
        val eyeLane = -z * (.402f - .123f * approach + .022f * sin(.73f * t))
        val eyeHeight = -z * (-.206f - .18f * sunrise + .042f * turnAway + .015f * cos(.62f * t))
        // Cross the dark throat grooves before the sun catches the
        // pectoral fin. The tip of the fin and the signalling glint need
        // separate screen space, especially when turning above the clouds.
        val jaw = smoothPulse(t, 569f, 579f, 586f, 594f) + smoothPulse(t, 607f, 612f, 616f, 621f)
        val lane = smoothPulse(t, 538f, 541f, 544f, 546f) + pulse(t, 1756f, 1759f, 1763f, 1766f)
        val midLane = -z * (.072f + .106f * sin(.196f * (t - 575f)) - .236f * jaw - .212f * lane +
            .063f * star * cos(.119f*t))
        // Before the rescued calf sings, break to port. Lateral separation
        // keeps the two wings clear of the response light as it rises.
        val aside = pulse(t, 1186f, 1190.2f, 1192.1f, 1196f) +
            .79f * pulse(t, 1756f, 1760.15f, 1762.5f, 1766f)
        val high = .38f * smoothPulse(t, 24f, 25.6f, 26f, 28f) + .24f * spout + .23f * ascent
        val carve = (.23f - .45f * approach + .116f * sin(.78f * t)) * zoom +
            .24f * jaw * cos(.52f * t) + depart * (.23f - .43f * arc) +
            .19f * aside * cos(.85f * (t - if (t < 1500f) 1188f else 1758f))

        val evadeSide = g.lastEvadeSide
        val targetEvadeRoll: Float
        if (dt > 0f) {
            beamBlend += ((if (evadeSide != 0f) 1f else 0f) - beamBlend) * (1f - exp(-3.5f * dt))
            val evadeGoalX = evadeSide * 1.18f
            evadeCmdX += (evadeGoalX - evadeCmdX) * (1f - exp(-3.6f * dt))
            val eErr = evadeCmdX - evadePosX
            targetEvadeRoll = (-(.68f * eErr - .32f * evadeVelX) - .06f * evadeSide).coerceIn(-.58f, .58f)
            val erAcc = (12.0f * (targetEvadeRoll - evadeRoll) - 6.6f * evadeRollVel)
                .coerceIn(-MAX_ROLL_ACC, MAX_ROLL_ACC)
            evadeRollVel = (evadeRollVel + erAcc * dt).coerceIn(-MAX_ROLL_RATE, MAX_ROLL_RATE)
            evadeRoll = (evadeRoll + evadeRollVel * dt).coerceIn(-.70f, .70f)
            val eLatAcc = (-7.4f * sin(evadeRoll) - 2.45f * evadeVelX + .74f * eErr)
                .coerceIn(-MAX_LAT_ACC, MAX_LAT_ACC)
            evadeVelX = (evadeVelX + eLatAcc * dt).coerceIn(-MAX_LAT_VEL, MAX_LAT_VEL)
            evadePosX = (evadePosX + evadeVelX * dt).coerceIn(-1.50f, 1.50f)
        } else {
            targetEvadeRoll = 0f
        }

        // Leave enough lift for a readable bank throughout the opening dive.
        val lift = 1f - .25f * opening - .85f * (plunge + hull + descent)
        val free = smoothRamp(t, 24f, 24.6f) *
            (1f - zoom) * (1f - reunion) * (1f - farewell) *
            (1f - depart) * (1f - aside) * (1f - .55f * panorama) * lift * (1f - beamBlend)
        val courseTarget = (authoredCourse(t) * free).coerceIn(-1f, 1f)
        if (dt > 0f) {
            val ctAcc = (5.0f * (courseTarget - g.courseTurn) - 4.4f * courseTurnVel).coerceIn(-1.4f, 1.4f)
            courseTurnVel = (courseTurnVel + ctAcc * dt).coerceIn(-.85f, .85f)
            g.courseTurn = (g.courseTurn + courseTurnVel * dt).coerceIn(-1f, 1f)
            if (g.convoyActive) {
                // Smoothly lock sky heading 1:1 to our wyvern's real 3D heading around the convoy.
                val k = 1f - exp(-3.5f * dt)
                g.courseHeading += (g.convoyHeading - g.courseHeading) * k
            } else {
                // Integrate gentle sky heading only while turning (zero drift on straight legs).
                // Gently relax heading back toward 0 just before entering the convoy at 158 s.
                val settle = smoothPulse(t, 148f, 156f, 158f, 160f)
                val room = (1f - (g.courseHeading / .55f).let { it * it }).coerceIn(0f, 1f)
                val hRate = if (g.courseTurn * g.courseHeading > 0f) .095f * room else .095f
                g.courseHeading = (g.courseHeading + hRate * g.courseTurn * dt - settle * g.courseHeading * 1.4f * dt)
                    .coerceIn(-.52f, .52f)
            }
        } else {
            g.courseTurn = courseTarget
            courseTurnVel = 0f
            g.courseHeading = if (g.convoyActive) g.convoyHeading else 0f
        }

        // Right turn (+courseTurn) -> right wing down (-roll), nose right (-yaw), dragon framed
        // off-center LEFT (-leadX) opening ~65% lead room toward the curving canyon on the right.
        // Allow for the inertia of the roll so the inside wing drops before the camera turns.
        val leadCourse = (.38f * g.courseTurn + .62f * authoredCourse(t + .36f) * free +
            .10f * courseTurnVel).coerceIn(-1f, 1f)
        val trim = drift * free * (1f - ramp(abs(leadCourse), 0f, .4f))
        val targetBank = ((-.56f * leadCourse + targetEvadeRoll + trim) * (1f - .78f * zoom) + carve)
            .coerceIn(-.85f, .85f)
        integrateRoll(targetBank, dt)
        val leadGoalX = -1.12f * g.courseTurn * (1f - .78f * zoom)
        if (dt > 0f) {
            val leadAcc = (6.5f * (leadGoalX - leadX) - 5.1f * leadVelX).coerceIn(-3.6f, 3.6f)
            leadVelX = (leadVelX + leadAcc * dt).coerceIn(-1.6f, 1.6f)
            leadX = (leadX + leadVelX * dt).coerceIn(-1.25f, 1.25f)
        } else {
            leadX = leadGoalX
            leadVelX = 0f
        }

        val course = smoothRamp(t, 32f, 44f) * (1f - zoom) * (1f - reunion) * (1f - .81f * g.dive)
        val lateral = sin(bankAngle)
        val load = sqrt(lateral * lateral + .0064f) - .08f
        val convoy = convoyWeight(t)
        val climbAngle = g.convoyPitch * convoy * (1f - .32f * zoom)
        val belowSight = (.388f + .46f * load - .13f * climbAngle) * course
        val soarY = .10f * sin(.37f * t) * free
        val soarPitch = .037f * cos(.37f * t) * free
        // Transfer the push through the feet before the first downstroke.
        // This lives outside the longer glide away from the mooring.
        val jump = .27f * smoothPulse(t, 24.09f, 24.63f, 24.84f, 25.86f)
        val spring = smoothPulse(t, 24.18f, 24.82f, 25.22f, 26.8f)
        d.place(
            px + leap * (look * (leadX + evadePosX) + eyeLane * zoom + midLane * panorama -
                px - 3.3f * reunion - 5.3f * farewell),
            py - deckYield(t) + jump + leap * (look * soarY - .45f + high - .39f * g.dive + (eyeHeight + .45f) * zoom -
                (.47f + .41f * jaw) * panorama - belowSight - py +
                2.1f * reunion + 4.1f * farewell - star * (.31f + 1.63f * ramp(t, 2074f, 2093f))),
            pz + leap * (z - pz) - .19f * spring
        )
        if (aside > 0f) d.x += (-.432f * -z - d.x) * aside
        if (depart > 0f) {
            val skyline = .367f + .046f * sin(t * .426f)
            d.x += ((.465f + .108f * sin(.3f*t))*z - d.x) * depart
            d.y += (-z*skyline - d.y) * depart
        }
        val chase = 2.62f + .13f * opening + .17f * spout
        d.size = DOCK_SIZE + (chase - DOCK_SIZE) * leap
        // Send the turn to the neck and wings while the body is still rolling into it.
        val rawIntent = (.34f * bankAngle + 1.20f * targetBank).coerceIn(-1f, 1f)
        if (dt <= 0f) intentSmooth = rawIntent
        else intentSmooth += (rawIntent - intentSmooth) * (1f - exp(-5.2f * dt))
        g.turnIntent = leap * intentSmooth
        val targetYaw = mooring * (1f - leap) + leap *
            (-.16f * leadCourse + .30f * bankAngle + .18f * nose - .055f * evadeVelX +
                g.convoySlipYaw * convoy * (1f - zoom) +
                zoom * (.54f + .23f * turnAway) + panorama * (.117f - .211f * jaw))
        if (dt <= 0f || t <= 24f) d.yaw = targetYaw
        else {
            val step = MAX_YAW_RATE * dt
            d.yaw += ((targetYaw - d.yaw) * (1f - exp(-8f * dt))).coerceIn(-step, step)
        }
        d.pitch = .086f * spring + leap * (soarPitch * (1f - .73f * zoom) + zoom * (.038f + .089f * cos(approach * 3.1415927f)) -
            .94f * opening - .43f * plunge * (1f - convoy) + climbAngle +
            .55f * spout + .34f * smoothPulse(t, 33f, 36f, 37f, 42f) + .79f * high +
            .39f * ascent - .58f * descent + depart*(.143f - .186f*arc))
        if (g.convoyActive) {
            // Exact critically damped response to lost lift in a bank. Follow the
            // vertical speed with the nose, pitching up again as the wings level.
            val goal = -.56f * load - .24f * hull
            val omega = 3.2f
            val decay = exp(-omega * dt)
            val error = bankDip - goal
            val impulse = (bankDipSpeed + omega * error) * dt
            bankDip = goal + (error + impulse) * decay
            bankDipSpeed = (bankDipSpeed - omega * impulse) * decay
            val weight = convoy * (1f - zoom)
            d.y += bankDip * weight
            d.pitch += .32f * bankDipSpeed * weight
        }
        val roll = -ramp(t, 1008f, 1013.7f) +
            ramp(t, 1310f, 1315f) - ramp(t, 1544f, 1549f) + ramp(t, 1873f, 1879f)
        d.roll = leap * bankAngle + (2.0 * PI).toFloat() * roll
        // The cloud-deck dive outlasts the descent. Open the wings as the nose lifts.
        val climb = ramp(d.pitch, 0f, .30f)
        val tuck = max(g.dive, ramp(-d.pitch, .08f, .50f)) * (1f - climb)
        val carveGlide = 1f - .42f * ramp(abs(bankAngle), .24f, .62f) * (1f - climb)
        g.flap = smoothRamp(t, 24f, 24.35f) * ((.16f + .56f * cruise + .58f * climb +
            .14f * abs(rollSpeed) + (1f - leap)) * carveGlide).coerceIn(0f, 1f) * (1f - tuck * .85f)

        val wake = max(g.dive, abs(bankAngle) * .85f + abs(evadeVelX) * .22f)
        if (leap > .6f && wake > .27f && reunion < .1f) {
            for (i in 0..1) {
                val w = g.actor(WAKE, i, .024f * wake, dt)
                w.attach(d, if (i == 0) -.92f else .92f, .07f, .05f)
                w.x2 = w.x + bankAngle * .52f
                w.y2 = w.y - d.pitch * .6f
                w.z2 = min(-1.55f, w.z + 1.45f * wake)
                w.trail = ramp(wake, .27f, .78f)
            }
        }
    }
}

/** Quintic easing with zero endpoint velocity and acceleration, also for long, metre-scale shots. */
internal fun smoothRamp(t: Float, from: Float, to: Float): Float {
    if (t <= from) return 0f
    if (t >= to) return 1f
    val x = (t - from).toDouble() / (to - from)
    return (x * x * x * (10.0 + x * (6.0 * x - 15.0))).toFloat()
}

internal fun smoothPulse(t: Float, a: Float, b: Float, c: Float, d: Float) =
    smoothRamp(t, a, b) * (1f - smoothRamp(t, c, d))
