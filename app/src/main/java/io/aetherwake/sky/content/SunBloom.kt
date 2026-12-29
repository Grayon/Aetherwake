package io.aetherwake.sky.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.math.Color4
import io.aetherwake.sky.Game
import kotlin.math.*

/**
 * Pure-Kotlin geometry & radiance generator for sky-anchored HDR solar photosphere,
 * Mie corona, atmospheric bloom, diffraction rays, and subtle anamorphic horizon glare.
 * All vertices project onto the R = 380 m sphere (strictly inside the 404/410 m sky domes
 * and behind foreground actors so hardware depth testing gives true backlit silhouettes).
 */
internal class SunBloomFrame {
    companion object {
        const val SPHERE_RADIUS = 380f
        private const val SEGMENTS = 24
        private const val RINGS = 4
        private const val RAYS = 12
        private const val RAY_BASE = 1 + RINGS * SEGMENTS // 97
        private const val STREAK_BASE = RAY_BASE + RAYS * 4 // 145
        const val VERTICES = STREAK_BASE + 11 // 156

        private val ringRadii = floatArrayOf(.023f, .072f, .190f, .440f)
        private val cosSeg = FloatArray(SEGMENTS) { cos(2f * PI.toFloat() * it / SEGMENTS) }
        private val sinSeg = FloatArray(SEGMENTS) { sin(2f * PI.toFloat() * it / SEGMENTS) }

        // Per-horizon HDR solar bloom intensity, color tint, and linear additive gain.
        // Indices follow SkyPassage.horizons:
        // 0:vesper, 1:morning, 2:tempest, 3:golden, 4:aurora, 5:trench, 6:volcano, 7:corona, 8:meridian
        // Keep tempest (2) at 0 so ominous thunderclouds never grow artificial sun spikes.
        private val baseStrength = floatArrayOf(.26f, .86f, 0f, 1.00f, .10f, 0f, .62f, .44f, .28f)
        private val baseGain = floatArrayOf(1.18f, 1.56f, 1f, 1.76f, 1.05f, 1f, 1.46f, 1.36f, 1.15f)
        private val tintR = floatArrayOf(1.00f, 1.00f, .76f, 1.00f, .62f, 0f, 1.00f, .74f, .86f)
        private val tintG = floatArrayOf(.64f, .92f, .86f, .82f, .94f, 0f, .62f, .90f, .92f)
        private val tintB = floatArrayOf(.32f, .74f, 1.00f, .48f, .96f, 0f, .28f, 1.00f, 1.00f)

        fun buildIndices(): ShortArray {
            val out = ShortArray((SEGMENTS + (RINGS - 1) * SEGMENTS * 2 + RAYS * 2 + 12) * 3)
            var k = 0
            // Innermost disc fan from center (0) to ring 0.
            for (s in 0 until SEGMENTS) {
                val next = (s + 1) % SEGMENTS
                out[k++] = 0
                out[k++] = (1 + s).toShort()
                out[k++] = (1 + next).toShort()
            }
            // Concentric annular bands (ring 0->1, 1->2, 2->3).
            for (r in 0 until RINGS - 1) {
                val a0 = 1 + r * SEGMENTS
                val b0 = a0 + SEGMENTS
                for (s in 0 until SEGMENTS) {
                    val next = (s + 1) % SEGMENTS
                    out[k++] = (a0 + s).toShort()
                    out[k++] = (b0 + s).toShort()
                    out[k++] = (b0 + next).toShort()
                    out[k++] = (a0 + s).toShort()
                    out[k++] = (b0 + next).toShort()
                    out[k++] = (a0 + next).toShort()
                }
            }
            // 12 radial diffraction spikes (2 soft-edged triangles per ray).
            for (i in 0 until RAYS) {
                val v = RAY_BASE + i * 4
                out[k++] = v.toShort(); out[k++] = (v + 2).toShort(); out[k++] = (v + 1).toShort()
                out[k++] = v.toShort(); out[k++] = (v + 1).toShort(); out[k++] = (v + 3).toShort()
            }
            // Symmetric horizontal anamorphic lens streak (12 triangles across 11 vertices).
            val s = STREAK_BASE
            fun tri(a: Int, b: Int, c: Int) {
                out[k++] = (s + a).toShort()
                out[k++] = (s + b).toShort()
                out[k++] = (s + c).toShort()
            }
            tri(0, 1, 4); tri(0, 4, 3); tri(0, 3, 5); tri(0, 5, 2)
            tri(3, 4, 6); tri(3, 6, 5)
            tri(0, 7, 8); tri(0, 8, 1); tri(0, 2, 9); tri(0, 9, 7)
            tri(7, 10, 8); tri(7, 9, 10)
            return out
        }
    }

    val x = FloatArray(VERTICES)
    val y = FloatArray(VERTICES)
    val z = FloatArray(VERTICES)
    val color = IntArray(VERTICES)
    var gain = 1f
        private set
    var active = false
        private set

    private var rx = 1f; private var ry = 0f; private var rz = 0f
    private var ux = 0f; private var uy = 1f; private var uz = 0f
    private var sx = 0f; private var sy = 0f; private var sz = -1f

    private fun setVertex(index: Int, u: Float, v: Float, rgba: Int) {
        val px = sx + rx * u + ux * v
        val py = sy + ry * u + uy * v
        val pz = sz + rz * u + uz * v
        val inv = SPHERE_RADIUS / sqrt(px * px + py * py + pz * pz).coerceAtLeast(1e-5f)
        x[index] = px * inv
        y[index] = py * inv
        z[index] = pz * inv
        color[index] = rgba
    }

    /**
     * Recompute the 156 sky-sphere vertices and linear additive colors.
     * Anchors the solar disc directly onto the dominant sunlit sky's baked sun vector
     * (never sliding sideways across clouds during crossfades) and fades smoothly with mix.
     */
    fun update(
        primary: Int,
        secondary: Int,
        mix: Float,
        pSunX: Float, pSunY: Float, pSunZ: Float,
        sSunX: Float, sSunY: Float, sSunZ: Float,
        gazeX: Float, gazeY: Float, gazeZ: Float,
        time: Float,
        eyePass: Float,
        daylight: Float
    ): Boolean {
        val p = primary.coerceIn(0, baseStrength.lastIndex)
        val hasSec = secondary in baseStrength.indices && mix > .001f
        val m = if (hasSec) mix.coerceIn(0f, 1f) else 0f

        val pStr = baseStrength[p]
        val sStr = if (hasSec) baseStrength[secondary] else 0f
        // Lock position to the emerging or receding real baked sun rather than sliding mid-air.
        val useSecondary = hasSec && sStr > pStr
        val anchorIdx = if (useSecondary) secondary else p
        val strength = when {
            !hasSec -> pStr
            useSecondary -> sStr * m
            else -> pStr * (1f - m)
        }
        val sunX = if (useSecondary) sSunX else pSunX
        val sunY = if (useSecondary) sSunY else pSunY
        val sunZ = if (useSecondary) sSunZ else pSunZ

        val sunLen = sqrt(sunX * sunX + sunY * sunY + sunZ * sunZ)
        if (strength <= .008f || sunLen < 1e-4f) {
            active = false
            gain = 1f
            return false
        }
        val invS = 1f / sunLen
        sx = sunX * invS; sy = sunY * invS; sz = sunZ * invS

        // Fade smoothly when the sun rotates far behind the headset hemisphere.
        val hemiFade = smoothStep(.35f, -.18f, sz)
        if (hemiFade <= .004f) {
            active = false
            gain = 1f
            return false
        }

        // Optical exposure response: looking closer to the sun subtly swells bloom & streak.
        val gLen = sqrt(gazeX * gazeX + gazeY * gazeY + gazeZ * gazeZ).coerceAtLeast(1e-4f)
        val lookDot = ((gazeX * sx + gazeY * sy + gazeZ * sz) / gLen).coerceIn(-1f, 1f)
        val gazeBoost = .76f + .36f * smoothStep(.32f, .98f, lookDot)
        val closeUpDamp = 1f - .38f * eyePass.coerceIn(0f, 1f)
        val exposure = (strength * hemiFade * gazeBoost * closeUpDamp * (.72f + .28f * daylight.coerceIn(0f, 1.25f)))
            .coerceIn(0f, 1.35f)
        if (exposure <= .006f) {
            active = false
            gain = 1f
            return false
        }

        // Build right-handed orthonormal tangent frame around sunDir keeping horizon level.
        // right = normalize(sunDir x worldUp)
        val rawRx = -sz
        val rawRz = sx
        val rLen = sqrt(rawRx * rawRx + rawRz * rawRz)
        if (rLen > 1e-4f) {
            rx = rawRx / rLen; ry = 0f; rz = rawRz / rLen
        } else {
            rx = 1f; ry = 0f; rz = 0f
        }
        // up = right x sunDir
        ux = ry * sz - rz * sy
        uy = rz * sx - rx * sz
        uz = rx * sy - ry * sx

        val tr = tintR[anchorIdx]
        val tg = tintG[anchorIdx]
        val tb = tintB[anchorIdx]
        val targetGain = baseGain[anchorIdx]
        val activeMix = if (!hasSec) 1f else if (useSecondary) m else (1f - m)
        gain = (1f + (targetGain - 1f) * activeMix) * (.86f + .24f * smoothStep(.45f, .98f, lookDot))
        active = true

        val breathe = 1f + .035f * sin(1.1f * time) + .022f * cos(2.3f * time)
        val e = exposure * breathe

        // Center photosphere core: high warm-white luminance pushing to display peak.
        val coreColor = DynamicSurface.rgba(
            (e * (.82f + .18f * tr)).coerceIn(0f, 1f),
            (e * (.74f + .24f * tg)).coerceIn(0f, 1f),
            (e * (.62f + .28f * tb)).coerceIn(0f, 1f)
        )
        // Ring 0: golden photosphere lip.
        val rim0Color = DynamicSurface.rgba(
            (e * .84f * tr).coerceIn(0f, 1f),
            (e * .74f * tg).coerceIn(0f, 1f),
            (e * .58f * tb).coerceIn(0f, 1f)
        )
        // Ring 1: chromatic inner Mie corona.
        val rim1Color = DynamicSurface.rgba(
            (e * .44f * tr).coerceIn(0f, 1f),
            (e * .27f * tg).coerceIn(0f, 1f),
            (e * .15f * tb).coerceIn(0f, 1f)
        )
        // Ring 2: broad atmospheric bloom halo washing gently over cloud edges.
        val rim2Color = DynamicSurface.rgba(
            (e * .14f * tr).coerceIn(0f, 1f),
            (e * .078f * tg).coerceIn(0f, 1f),
            (e * .042f * tb).coerceIn(0f, 1f)
        )
        val zero = DynamicSurface.rgba(0f, 0f, 0f, 0f)

        setVertex(0, 0f, 0f, coreColor)
        val ringColors = intArrayOf(rim0Color, rim1Color, rim2Color, zero)
        val radiusScale = .92f + .16f * strength
        for (r in 0 until RINGS) {
            val rad = ringRadii[r] * radiusScale * (if (r >= 2) (.92f + .18f * gazeBoost) else 1f)
            val c = ringColors[r]
            val base = 1 + r * SEGMENTS
            for (s in 0 until SEGMENTS) {
                setVertex(base + s, cosSeg[s] * rad, sinSeg[s] * rad, c)
            }
        }

        // 12 delicate optical diffraction shimmer rays (soft retinal/lens glow, not hard star spikes).
        val spin = .018f * sin(.29f * time)
        for (i in 0 until RAYS) {
            val angle = i * (2f * PI.toFloat() / RAYS) + spin + (if (i % 2 == 0) .04f else -.04f)
            val ca = cos(angle)
            val sa = sin(angle)
            val major = i % 2 == 0
            val pulse = .78f + .22f * sin(.93f * time + i * 1.73f)
            val rStart = .018f
            val rEnd = (if (major) .24f else .16f) * radiusScale * (.90f + .14f * pulse)
            val rMid = rStart + (rEnd - rStart) * .32f
            val halfW = (if (major) .028f else .020f) * radiusScale
            val rayE = e * pulse * (if (major) .13f else .085f)
            val rayCol = DynamicSurface.rgba(
                (rayE * tr).coerceIn(0f, 1f),
                (rayE * .82f * tg).coerceIn(0f, 1f),
                (rayE * .64f * tb).coerceIn(0f, 1f)
            )
            val v = RAY_BASE + i * 4
            setVertex(v, ca * rStart, sa * rStart, rayCol)
            setVertex(v + 1, ca * rEnd, sa * rEnd, zero)
            setVertex(v + 2, ca * rMid - sa * halfW, sa * rMid + ca * halfW, zero)
            setVertex(v + 3, ca * rMid + sa * halfW, sa * rMid - ca * halfW, zero)
        }

        // Subtle horizontal anamorphic lens flare streak across the solar horizon.
        val streakE = e * (.24f * smoothStep(.28f, .96f, lookDot) + .06f)
        val streakCenter = DynamicSurface.rgba(
            (streakE * tr).coerceIn(0f, 1f),
            (streakE * .88f * tg).coerceIn(0f, 1f),
            (streakE * .72f * tb).coerceIn(0f, 1f)
        )
        val streakMid = DynamicSurface.rgba(
            (streakE * .34f * tr).coerceIn(0f, 1f),
            (streakE * .26f * tg).coerceIn(0f, 1f),
            (streakE * .18f * tb).coerceIn(0f, 1f)
        )
        val spanMid = .155f * radiusScale
        val spanEnd = .480f * radiusScale * (.85f + .22f * smoothStep(.35f, .98f, lookDot))
        val hCenter = .021f * radiusScale
        val hMid = .011f * radiusScale
        val st = STREAK_BASE
        setVertex(st + 0, 0f, 0f, streakCenter)
        setVertex(st + 1, 0f, hCenter, zero)
        setVertex(st + 2, 0f, -hCenter, zero)
        setVertex(st + 3, -spanMid, 0f, streakMid)
        setVertex(st + 4, -spanMid, hMid, zero)
        setVertex(st + 5, -spanMid, -hMid, zero)
        setVertex(st + 6, -spanEnd, 0f, zero)
        setVertex(st + 7, spanMid, 0f, streakMid)
        setVertex(st + 8, spanMid, hMid, zero)
        setVertex(st + 9, spanMid, -hMid, zero)
        setVertex(st + 10, spanEnd, 0f, zero)
        return true
    }
}

/**
 * ECS owner for the additive un-tonemapped HDR solar bloom layer.
 * Sorts at -13.5f (in front of the -15f crossfading sky domes, behind -12f lightning,
 * -8f MistBanks, -4f LightField, and 0f HUD panels) with hardware depth testing enabled.
 */
internal class SunBloom(scene: Entity, resources: FlightResources) {
    private val frame = SunBloomFrame()
    private val surface = DynamicSurface(
        resources, scene, "SunBloom", SunBloomFrame.VERTICES,
        SunBloomFrame.buildIndices(), 400f, BlendingMode.ADD, sortBias = -13.5f
    ).apply {
        material.setApplyToneMapping(false)
        material.setDepthTest(true)
        material.setDepthWrite(false)
        entity.enabled = false
    }
    private var lastGainQuant = -1

    fun update(g: Game, sky: SkyPassage) {
        val pSun = sky.primarySun
        val sSun = sky.secondarySun
        val visible = frame.update(
            primary = sky.skyPrimary,
            secondary = sky.skySecondary,
            mix = sky.skyMix,
            pSunX = pSun.x, pSunY = pSun.y, pSunZ = pSun.z,
            sSunX = sSun.x, sSunY = sSun.y, sSunZ = sSun.z,
            gazeX = g.aimX * Game.SLOPE_X, gazeY = g.aimY * Game.SLOPE_Y, gazeZ = -1f,
            time = g.time,
            eyePass = g.eyePass,
            daylight = sky.daylight
        )
        if (!visible) {
            surface.entity.show(false)
            return
        }
        val gainQuant = (frame.gain * 64f).roundToInt()
        if (gainQuant != lastGainQuant) {
            val k = frame.gain
            surface.material.setBaseColor(Color4(k, k, k, 1f))
            lastGainQuant = gainQuant
        }
        val accepted = surface.flush {
            for (i in 0 until SunBloomFrame.VERTICES) {
                surface.point(i, frame.x[i], frame.y[i], frame.z[i], frame.color[i])
            }
        }
        surface.entity.show(accepted)
    }
}
