package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import kotlin.math.*

/**
 * The route is cued in film seconds. All enemies emerge naturally from far downrange
 * (growing by true perspective), fly in from outside the VR field of view, or launch
 * directly from an active enemy airship — never inflating in place in front of the pilot.
 */
internal class GameRoute(private val g: Game) {
    private val ocean = GameOcean(g)
    private val text = ObjectiveText()
    private val convoy = GameConvoy(g, text)
    private val secondAct = GameSecondAct(g, text)
    private val flight = GameFlight(g)
    private val t get() = g.time
    private var dt = 0f
    var failed = false
        private set

    private enum class Formation { VEE, CROSS, HELIX, DIVE, RISE, LINE }
    private class Wing(val at: Float, val count: Int, val form: Formation, val duration: Float = 10.6f)
    private val path = FlightPath()

    // One launch record per DRONE bank. A wing retains even a free-flight decision until
    // it peels away, regardless of camera motion, a winch breaking or a new engagement.
    private class Launch {
        var wave = -1
        var ship: GameObject? = null
        val deck = FloatArray(8 * 3)
    }
    private val launches = Array(4) { Launch() }

    private val starboard = Wing(362f, 6, Formation.CROSS, 7.6f)
    private val port = Wing(417f, 6, Formation.CROSS, 7.6f)
    private val wings = arrayOf(
        // Start first canyon wing 2.2 s early so its 148 m distant approach reaches lock range right at 51.5 s.
        Wing(47.8f, 4, Formation.VEE, 11.2f), Wing(54.2f, 6, Formation.LINE, 10.8f),
        Wing(61.5f, 7, Formation.CROSS, 10.4f), Wing(71.5f, 4, Formation.DIVE, 10.4f),
        Wing(77.5f, 6, Formation.RISE, 10.4f), Wing(85.5f, 5, Formation.CROSS, 10.4f),
        Wing(103.5f, 7, Formation.HELIX, 10.6f), Wing(111.5f, 5, Formation.DIVE, 10.4f),
        Wing(119.5f, 8, Formation.LINE, 10.6f), Wing(126.8f, 6, Formation.VEE, 10.2f),
        Wing(141.5f, 5, Formation.CROSS, 9.6f), Wing(149.8f, 4, Formation.RISE, 8.2f),
        Wing(164f, 4, Formation.DIVE, 8.2f),
        Wing(175f, 5, Formation.RISE, 9.8f), Wing(182f, 5, Formation.CROSS, 9.8f),
        Wing(189f, 8, Formation.HELIX, 9.8f), Wing(197f, 5, Formation.LINE, 9.8f),
        Wing(206f, 7, Formation.DIVE, 9.8f), Wing(213f, 8, Formation.VEE, 9.8f),
        Wing(232.5f, 5, Formation.RISE, 9.2f), Wing(240.5f, 6, Formation.CROSS, 9.2f), Wing(248.5f, 6, Formation.HELIX, 9.2f),
        Wing(255.5f, 4, Formation.RISE, 7.4f),
        Wing(288.5f, 4, Formation.DIVE, 9.2f), Wing(296.5f, 6, Formation.CROSS, 9.2f),
        Wing(303.5f, 4, Formation.LINE, 7.8f),
        Wing(314.5f, 6, Formation.VEE, 9.4f), Wing(321.5f, 7, Formation.RISE, 9.4f),
        Wing(340.5f, 4, Formation.DIVE, 9.2f), Wing(349.5f, 5, Formation.CROSS, 7.8f),
        Wing(370.5f, 4, Formation.CROSS, 9.2f),
        Wing(388.5f, 5, Formation.HELIX, 9.2f), Wing(404.5f, 6, Formation.RISE, 9.2f),
        Wing(421.5f, 4, Formation.LINE, 9.2f), Wing(444.5f, 4, Formation.DIVE, 9.2f),
        Wing(463.5f, 6, Formation.CROSS, 9.2f), Wing(474.5f, 8, Formation.HELIX, 9.2f),
        Wing(494.5f, 7, Formation.DIVE, 9.4f), Wing(502.5f, 4, Formation.VEE, 9.4f),
        Wing(513.5f, 8, Formation.RISE, 9.4f), Wing(520.5f, 5, Formation.CROSS, 9.4f),
        // Chapter 8 (08 北溟): polar glacier blockade, high-altitude pod escort, and Sky-Gate.
        Wing(781.5f, 5, Formation.VEE, 10.2f), Wing(790f, 6, Formation.CROSS, 9.0f),
        Wing(799.5f, 5, Formation.HELIX, 9.2f), Wing(812.5f, 6, Formation.RISE, 9.0f),
        Wing(821.5f, 5, Formation.DIVE, 9.0f), Wing(833f, 6, Formation.LINE, 9.5f),
        Wing(850.8f, 6, Formation.CROSS, 8.8f),
        Wing(869f, 6, Formation.DIVE, 9.4f), Wing(877.5f, 7, Formation.HELIX, 9.2f),
        Wing(887f, 6, Formation.CROSS, 9.2f), Wing(895.5f, 5, Formation.VEE, 8.8f),
        Wing(917f, 4, Formation.VEE, 8.0f),
        Wing(936.5f, 5, Formation.CROSS, 8.8f), Wing(946.5f, 6, Formation.HELIX, 8.8f),
        Wing(955f, 5, Formation.RISE, 8.4f)
    )

    fun reset(time: Float) {
        gateBrokenAt = Float.POSITIVE_INFINITY
        for (launch in launches) launch.wave = -1
        convoy.reset(time)
    }

    fun portrait() = flight.idle()

    fun fly(step: Float, previous: Float) {
        dt = step
        failed = false
        if (t < 922f) gateBrokenAt = Float.POSITIVE_INFINITY

        val inConvoy = convoy.sampleCamera(t)
        flight.fly(step)
        if (t >= GameChapter.MIRROR.start) {
            failed = secondAct.sample(step)
            return
        }
        ocean.sample(step)
        ocean.harbourWhale?.let { lookout(it) }
        ocean.horizonWhale?.let { fleet(it) }
        when {
            t in 36f..146f -> canyon(t - 36f)
            t in 780f..863.5f -> polarCorridor()
        }

        when {
            t >= 45f && t < 51.5f -> g.instruction = g.tr("眼追或转头瞄准 · 等待敌机出现标记", "Aim with Eyes or Head · Await Markers")
            t in 51.5f..66f -> g.instruction = when {
                g.assisted -> g.tr("眼追或转头扫过标记 · 自动齐射", "Sweep Across Markers · Auto-Salvo")
                g.lockCount == Game.MAX_LOCKS -> g.tr("锁定已满 · 松开发射导弹", "Max Locks · Release to Fire Salvo")
                g.locked -> g.tr("保持捏住继续扫锁 · 松开发射导弹", "Keep Holding to Chain · Release to Fire")
                g.bestChain > 0 -> g.tr("捏住或按住一次可连扫八锁 · 松开齐射", "Hold Once to Chain 8 Locks · Release")
                else -> g.tr("单手捏住不放眼追扫锁 · 或按住扳机/拖动", "Pinch & Sweep · Hold Trigger or Drag")
            }
            t in 68f..76f -> g.instruction = g.tr("扫过标记 · 拦截来弹", "Sweep Markers · Intercept Shots")
            t in 94f..98.5f -> g.instruction = g.tr("穿过石拱 · 远方锁链舰队正押送巨鲸", "Through the Arch · Fleet Tows the Whale")
            t in 128f..136f -> g.instruction = g.tr("舰队后卫侦察舰脱离编队 · 迎击突围", "Rearguard Corvette Breaking Off · Engage")
            t in 154f..161f -> g.instruction = g.tr("潜入风暴 · 追上受缚巨鲸", "Dive into Storm · Catch Chained Whale")
            t in 164f..178f -> g.instruction = g.tr("伴飞受缚巨鲸 · 沿锁链追踪上方牵引飞艇", "Fly Beside Whale · Trace Chains Above")
            t in 183f..198f -> g.instruction = g.tr("拦截飞艇起飞的护卫群", "Intercept Escort Wing Launching Ahead")
            t in 209f..221f -> g.instruction = g.tr("右转爬升 · 飞向第一艘牵引飞艇", "Bank Right & Climb · First Tow Airship")
            t in 312f..325f -> g.instruction = g.tr("循鲸背转向 · 追击第三艘重型飞艇", "Turn Over Whale · Pursue Heavy Airship")
            t in 405f..417f -> g.instruction = g.tr("俯冲穿过舰腹 · 绕至左舷", "Dive Under Hull · Come Around Port")
            t in 495f..506f -> g.instruction = g.tr("拦截残余护卫 · 护送自由巨鲸", "Clear Remaining Escorts · Guard Whale")
            t in 513f..526f -> g.instruction = g.tr("伴随巨鲸向上冲破云海", "Ascend Through the Clouds Together")
            t in 530f..536f -> g.instruction = g.tr("追随巨鲸冲出风暴", "Break Free of the Storm Together")
            t in 780f..804.5f -> g.instruction = g.tr("闯入北溟哨线 · 击碎浮空雷链", "Breach Polar Line · Clear Mine Chains")
            t in 804.5f..841.5f -> g.instruction = g.tr("摧毁信标炮塔 · 阻断极光扫射", "Destroy Beacon Turrets · Stop Beams")
            t in 869f..903f -> g.instruction = g.tr("护卫北迁鲸群 · 拦截高空追兵", "Guard Migrating Pod · Intercept Raiders")
            t in 918f..924f -> g.instruction = g.tr("穿越极光云隙 · 接近北溟天闸", "Cross Aurora Rift · Approach Sky-Gate")
        }

        // Update unified 3D whale + tethered captor airships before formations so escort drones
        // can physically scramble straight off the engaged airship's hull.
        // The disabled scout continues falling for the first three seconds of the plunge.
        var launchHost = if (t in 126f..161f) vanguardScout(126f, 35f, 4) else null
        if (inConvoy) {
            failed = convoy.update(step, starboardWing, portWing)
            launchHost = convoy.engagedShip
        } else {
            when {
                t >= 783f && t < 841f -> polarBlockade()
                t in 841f..866.5f -> launchHost = twinCorvettes()
                t in 867f..904.5f -> polarPursuit()
                t in 921f..964.5f -> launchHost = polarGate()
            }
        }

        ocean.emitCalls(previous)
        for (i in wings.indices) {
            val wing = wings[i]
            val age = t - wing.at
            if (age in 0f..wing.duration) formation(wing, i, age, launchHost)
        }
    }

    /** Floating canyon crags enter from far downrange (175 m) and pass cleanly behind the viewer. */
    private fun canyon(s: Float) {
        val density = pulse(s, 18f, 34f, 61f, 76f)
        val opening = pulse(s, 0f, 8f, 92f, 110f)
        if (opening <= .01f) return
        for (i in 0..13) {
            val cycle = 190f
            val travel = (s * 12.6f + 13.5f * i) % cycle
            val depth = 178f - travel
            val side = if (i % 2 == 0) -1f else 1f
            val radius = (3.8f + (i % 4) * 1.71f + density * 2.85f)
            // Keep full true physical size while visible; only softly taper far downrange (> 165 m).
            val farMask = opening * ramp(travel, 0f, 12f)
            if (farMask <= .02f || depth < -10f) continue
            val rock = g.actor(ISLAND, i, 2f * radius * (.65f + .35f * farMask), dt)
            val aisle = 7.4f + radius + (1f - density) * 5.2f + max(0f, depth) * .24f
            rock.place(side * aisle + g.curveOffset(max(0f, depth)), -3.6f + 7.6f * sin(i * 3.56f), -depth)
            rock.yaw = i * 2.67f
            rock.roll = .08f * sin(i * 1.38f)
        }
        val archTime = s - 61f
        if (archTime in -13.5f..1.4f) {
            val archDepth = 3.2f - archTime * 11.8f
            val arch = g.actor(ARCH, 0, 18f, dt)
            arch.place(-.3f + g.curveOffset(max(0f, archDepth)), -.55f, -archDepth)
            arch.roll = .09f
        }
    }

    private fun lookout(whale: GameObject) = broadsideTow(whale, 18f, 48f)

    private fun fleet(whale: GameObject) = broadsideTow(whale, 20f, 50f)

    /** Build both crossings from the same four skin sockets as the rescue. Keep both
     * the hull centres and their ventral lugs ahead of and above the corresponding pin. */
    private fun broadsideTow(whale: GameObject, size: Float, height: Float) {
        val forwardX = -sin(whale.yaw)
        val forwardZ = -cos(whale.yaw)
        for (i in 0..3) {
            val pin = convoy.harness.pin(whale, i, dt)
            val ship = g.actor(SHIP, i + 3, size + 2.6f * i, dt)
            val beat = .32f * t - .64f * i
            val lead = 47.5f + 1.25f * sin(beat)
            val lift = height + 2.1f * cos(beat) + (i % 2) * 1.7f
            // A little outboard purchase keeps the aft line clear of the rising tail.
            val spread = if (i == 0) 4f else 0f
            ship.place(pin.x + forwardX * lead - forwardZ * spread, pin.y + lift,
                pin.z + forwardZ * lead + forwardX * spread)
            ship.yaw = whale.yaw
            ship.pitch = .028f + .014f * cos(beat)
            ship.roll = whale.roll + .018f * sin(beat)
            val chain = g.actor(CHAIN, i, whale.size * .0032f, dt)
            chain.attach(ship, 0f, -.108f, .16f)
            chain.x2 = pin.x
            chain.y2 = pin.y
            chain.z2 = pin.z
            convoy.harness.aim(pin, chain, whale)
        }
    }

    // GameConvoy takes non-inline callbacks. Bind them once per route.
    private val starboardWing = { batteryWing(starboard) }
    private val portWing = { batteryWing(port) }

    private fun batteryWing(wing: Wing) {
        val wave = floor((t - wing.at) / wing.duration).toInt()
        formation(wing, 70 + wave, t - wing.at - wave * wing.duration, convoy.engagedShip)
    }

    private fun launchHost(wing: Wing, host: GameObject?): GameObject? {
        if (wing.at !in 132f..485f && wing.at !in 844f..864f && wing.at < 926f) return null
        if (host != null && !host.expired && host.z in -150f..-12f) return host
        // Tug 1 is already on the approach at 213 s, nine seconds before engagement.
        var nearest: GameObject? = null
        val objects = g.objects
        for (i in objects.indices) {
            val b = objects[i]
            if (b.kind == SHIP && !b.expired && b.z in -130f..-12f && abs(b.nx) < 1.85f &&
                (nearest == null || b.z > nearest.z)) nearest = b
        }
        return nearest
    }

    /** Sample each staggered release once. Flying clear of the deck decouples the drone
     * from subsequent ship motion, especially during the 405–417 s keel dive. */
    private fun launchPoint(o: GameObject, parent: GameObject, i: Int, lane: Float, deck: FloatArray) {
        val dx = -parent.x
        val dy = -parent.y
        val dz = -parent.z
        val dist = sqrt(dx * dx + dy * dy + dz * dz)
        parent.toLocal(dx, dy, dz) { lx, ly, lz ->
            val flank = if (lx >= 0f) 1f else -1f
            val u = flank * (.36f + .05f * (i % 2))
            val v = if (ly < -.35f * dist) -.22f else .14f + .07f * (i % 2)
            val w = (lane * .42f + .28f * lz / max(.01f, abs(lx) + abs(lz))).coerceIn(-.82f, .82f)
            o.attach(parent, u, v, w)
        }
        val pull = 1.8f / dist
        deck[3 * i] = o.x + dx * pull
        deck[3 * i + 1] = o.y + dy * pull
        deck[3 * i + 2] = o.z + dz * pull
    }

    private fun formation(wing: Wing, index: Int, age: Float, host: GameObject?) {
        val squadron = if (index >= 70) 3 else index % 3
        val launch = launches[squadron]
        if (launch.wave != index) {
            launch.wave = index
            launch.ship = launchHost(wing, host)
        }
        val parent = launch.ship
        val shipLaunched = parent != null
        val span = if (shipLaunched) 1.55f else 2.35f
        val ready = if (shipLaunched) .16f else .22f
        for (i in 0 until wing.count) {
            val duration = wing.duration - .074f * i
            val p = (age - .074f * i) / duration
            if (p !in 0f..1f) continue
            val o = g.actor(DRONE, squadron * 8 + i, span, dt, 1, index)
            if (o.expired) continue
            val lane = i * 2f / (wing.count - 1).coerceAtLeast(1) - 1f
            if (parent != null && o.age <= dt) launchPoint(o, parent, i, lane, launch.deck)
            path.follow(o, p, duration, sin(t * 2.1f + i)) { progress, offset, at ->
                formationPoint(wing, i, lane, progress, t + offset, launch, at)
            }
            o.trail = ramp(p, .34f, .70f)

            val targetable = p in ready.. .78f && o.z < -4.2f
            val lead = i == wing.count / 2
            val escort = !shipLaunched && i == 0
            val fire = o.fired == 0 && (lead && p > .31f || escort && p > .29f)
            if ((!targetable && !fire) || isSightOccluded(g, o)) continue
            if (targetable) g.target(o)
            if (fire) {
                o.fired++
                g.fire(o, lead && index % 3 == 0)
            }
        }
    }

    private fun formationPoint(
        wing: Wing, i: Int, lane: Float, p: Float, time: Float, launch: Launch, at: Int
    ) {
        val side = if (i % 2 == 0) -1f else 1f
        val a = lane * 3.14f + p * 3.3f
        val spread = .83f * lane
        val pass = ramp(p, .74f, 1f)

        val combatX: Float
        val combatY: Float
        when (wing.form) {
            Formation.VEE -> {
                combatX = spread + .10f * sin(time)
                combatY = -.26f + abs(lane) * .80f + .16f * sin(time * .73f)
            }
            Formation.CROSS -> {
                combatX = side * (1.20f - 2.45f * p) + lane * .18f
                combatY = .62f * lane + .16f * sin(6f * p)
            }
            Formation.HELIX -> {
                val angle = i * (6.2831853f / wing.count) + p * 2.83f
                combatX = .78f * cos(angle)
                combatY = .70f * sin(angle)
            }
            Formation.DIVE -> {
                combatX = spread * .88f + .14f * cos(a)
                combatY = .92f - 1.95f * p + .24f * sin(a * 1.4f)
            }
            Formation.RISE -> {
                combatX = spread - .11f * sin(a)
                combatY = -.88f + 1.55f * p + .24f * cos(a)
            }
            Formation.LINE -> {
                combatX = spread + .09f * sin(time)
                combatY = .28f + .36f * cos(a)
            }
        }

        if (launch.ship != null) {
            val deck = launch.deck
            val k = 3 * i
            // Get ahead of the bow before crossing the hull. Distant carriers can
            // still send the wing through the full 29 m approach.
            val release = 1f - ramp(p, 0f, .20f)
            val start = 17f + 12f * ramp(-deck[k + 2], 44f, 80f)
            val attackDepth = 13.5f + (start - 13.5f) * (1f - ramp(p, .10f, .76f)) + sin(a + i)
            val x = combatX * attackDepth * Game.SLOPE_X + pass * side * 24f
            val y = combatY * attackDepth * Game.SLOPE_Y + pass * (6f + side * 7f)
            val z = -attackDepth + pass * 22f
            path.point(at, x + (deck[k] - x) * release, y + (deck[k + 1] - y) * release,
                z + (deck[k + 2] - z) * release)
            return
        }

        // Distant perspective approach (VEE/LINE/HELIX) or true off-VR-FOV sweep (CROSS/DIVE/RISE).
        val offAxisEntry = wing.form == Formation.CROSS || wing.form == Formation.DIVE || wing.form == Formation.RISE
        val entry = 1f - ramp(p, 0f, .28f)
        val startDepth = if (offAxisEntry) 54f else 148f
        val combatDepth = 12f + (31f - 12f) * (1f - ramp(p, .22f, .76f)) + 1.25f * sin(a + i)
        val depth = combatDepth + (startDepth - combatDepth) * entry - pass * 20f
        val dPos = max(2f, depth)
        var ox = combatX * dPos * Game.SLOPE_X
        var oy = combatY * dPos * Game.SLOPE_Y
        if (entry > 0f) {
            when (wing.form) {
                // Start > 60 deg horizontally off-axis (|x / depth| > 1.75) outside VR FOV.
                Formation.CROSS -> ox += side * entry * dPos * 1.45f
                // Start > 57 deg above eye level (y / depth > +1.55) outside VR FOV.
                Formation.DIVE -> oy += entry * dPos * 1.42f
                // Start > 57 deg below eye level (y / depth < -1.55) outside VR FOV.
                Formation.RISE -> oy -= entry * dPos * 1.42f
                else -> Unit
            }
        }
        // Break cleanly past the viewer's flanks (exiting > 62 deg off-axis / behind camera).
        val exitLateral = if (wing.form == Formation.CROSS) -side * 34f else side * 26f
        val exitVert = when (wing.form) {
            Formation.DIVE -> -22f
            Formation.RISE -> 24f
            else -> 4f + side * 6f
        }
        path.point(at, ox + pass * exitLateral, oy + pass * exitVert, -depth)
    }

    /**
     * Chapter 2 climax (126..161 s): the fleet's rear vanguard scout breaks away from the
     * distant horizon convoy. It closes diagonally from the right to block our entry into the storm.
     */
    private fun vanguardScout(at: Float, duration: Float, count: Int): GameObject {
        val p = ((t - at) / duration).coerceIn(0f, 1f)
        val approach = 1f - smoothRamp(p, 0f, .32f)
        val fall = smoothRamp(p, .80f, 1f)
        val hull = g.actor(SHIP, 0, 29f, dt, stamp = at.toInt())
        // Steady heading facing broadside-forward as we sweep alongside its starboard flank.
        hull.yaw = 1.18f + .10f * sin(t * .51f) + .35f * fall
        hull.pitch = .06f * sin(t * .62f) - .54f * fall
        hull.roll = .07f * cos(.78f * t) + .72f * fall
        hull.place(
            3.2f * sin(t * .48f) + 115f * approach + 65f * fall,
            2.1f * sin(t * .64f) + 26f * approach - 185f * fall * fall,
            -31f - 95f * approach + 1.8f * cos(t * .5f) - 20f * fall
        )
        if (p < .20f || t >= GameConvoy.START) return hull
        var destroyed = 0
        for (i in 0 until count) {
            val gun = g.actor(TURRET, i, 1.92f, dt, 2, at.toInt())
            val z = i * 1.08f / (count - 1) - .54f
            val railX = if (i == 0) .160f else rail(z)
            gun.attach(hull, -railX, if (i % 2 == 0) gallery(z) else -.014f, z)
            if (gun.expired) destroyed++ else if (p < .80f) g.target(gun)
            if (!gun.expired && p >= .26f + .44f * i / count && i % 2 == 0 && gun.fired == 0) {
                gun.fired++
                g.fire(gun, true)
            }
        }
        if (destroyed < count && p < .78f && g.instruction.isEmpty()) {
            g.instruction = text.progress(g.tr("摧毁后卫舰舰炮", "Destroy Corvette Guns"), destroyed, count)
        }
        if (p >= .80f && hull.fired == 0) {
            hull.fired++
            if (destroyed < count / 2) g.hurt()
            g.blast(hull, 13f)
        }
        return hull
    }

    private fun rail(z: Float) = when {
        z < -.52f -> .139f
        z < -.32f -> .158f
        abs(z - .164f) < .09f -> .2f
        else -> .177f
    }

    private fun gallery(z: Float) = if (abs(z) > .483f) .083f else .114f

    private var gateBrokenAt = Float.POSITIVE_INFINITY
    private val pylons = arrayOfNulls<GameObject>(4)
    private var pylonAngle = 0f
    // Build the bounded readouts before flight, including every possible second from 925.8.
    private val pylonStatus = Array(5) { text.progress("一层 · 击碎四枚极光旋锁", it, 4) }
    private val pylonStatusEn = Array(5) { ObjectiveText().progress("Layer 1 · Break Four Aurora Locks", it, 4) }
    private val gateOuter = Array(25) { text.countdown("二层 · 击破天闸外甲", it) }
    private val gateOuterEn = Array(25) { ObjectiveText().countdown("Layer 2 · Breach Gate Outer Armor", it) }
    private val gateInner = Array(25) { text.countdown("三层 · 击碎内压闸膜", it) }
    private val gateInnerEn = Array(25) { ObjectiveText().countdown("Layer 3 · Shatter Inner Gate Seal", it) }
    private val gateCore = Array(25) { text.countdown("核心 · 击穿天闸极光核心", it) }
    private val gateCoreEn = Array(25) { ObjectiveText().countdown("Core · Pierce Sky-Gate Core", it) }

    /** Stage 8A: High-latitude polar glacier spires advancing cleanly from 178 m past the viewer. */
    private fun polarCorridor() {
        val s = t - 780f
        // Clear the last ice spires before the northern pod enters at 863.5 s.
        val env = (.45f + .55f * ramp(t, 780f, 786f)) * (1f - ramp(t, 858f, 863.5f))
        if (env <= .01f) return
        for (i in 0..9) {
            val cycle = 192f
            val travel = (s * 12.8f + i * 19.2f) % cycle
            val depth = 178f - travel
            if (depth < -12f) continue
            val side = if (i % 2 == 0) -1f else 1f
            val farMask = env * ramp(travel, 0f, 14f)
            if (farMask <= .02f) continue
            val beacon = i == 1 || i == 5
            val kind = if (beacon) ISLAND else ICE
            val radius = (if (beacon) 6.2f else 8.4f + (i % 3) * 2.4f) * (.65f + .35f * farMask)
            val spire = g.actor(kind, i, 2f * radius, dt)
            val aisle = 21f + radius * 1.45f + max(0f, depth) * .32f
            val y = if (beacon) -4f + 5f * sin(i * 2.1f)
            else -8f + 9f * sin(i * 2.3f) + 12f * g.dive
            spire.place(side * aisle + g.curveOffset(max(0f, depth)), y, -depth)
            spire.yaw = i * 2.19f
            spire.roll = .09f * sin(i * 1.4f)
            spire.pitch = if (!beacon && i % 3 == 0) 3.14159f else .06f * cos(i * 1.7f)
        }
    }

    private val gates = floatArrayOf(783.2f, 795.8f, 809.8f, 824.2f)

    /** Stage 8A: Tether-mine gates & polar plasma emitters advancing naturally from 155 m downrange. */
    private fun polarBlockade() {
        for (w in gates.indices) {
            val start = gates[w]
            val age = t - start
            if (age !in 0f..10.4f) continue
            val bank = 16 + (w % 2) * 4
            val stamp = start.toInt()
            var prevMine: GameObject? = null
            for (i in 0..3) {
                val p = (age - (i / 2) * .28f) / 9.8f
                if (p !in 0f..1f) continue
                val pair = i / 2
                val side = if (i % 2 == 0) -1f else 1f
                val mine = g.actor(ANCHOR, bank + i, 2.85f, dt, 2, stamp)
                if (mine.expired) {
                    if (i % 2 == 0) prevMine = null
                    continue
                }
                // Open the jaws before the near pass. A final salvo can pursue a mine
                // past lock range without bringing its bracket inside the stereo limit.
                val depth = 152f - 162f * p - pair * 3.2f
                val pass = smoothRamp(p, .795f, .925f)
                val dPos = max(3f, depth)
                val nx = side * (.48f - .08f * p) + .04f * sin(t + i)
                val ny = (if (pair == 0) .42f else -.32f) + .08f * cos(t * .9f + w + i)
                mine.place(
                    nx * Game.SLOPE_X * dPos + g.curveOffset(max(0f, depth)) * .25f + side * 14f * pass,
                    ny * Game.SLOPE_Y * dPos,
                    -depth
                )
                mine.roll = age * .75f * side
                if (depth in 12f..58f) g.target(mine)
                if (mine.fired == 0 && depth < 36f && i % 2 == w % 2) {
                    mine.fired++
                    g.fire(mine, pair == 0)
                }
                if (i % 2 == 0) {
                    prevMine = mine
                } else if (prevMine != null && depth > 10f) {
                    val cable = g.actor(CHAIN, bank + pair, .24f, dt)
                    cable.fastenedTo = prevMine
                    cable.place(prevMine.x, prevMine.y, prevMine.z)
                    cable.x2 = mine.x
                    cable.y2 = mine.y
                    cable.z2 = mine.z
                    prevMine = null
                }
            }
        }
        for (k in 0..2) {
            val start = 803.2f + k * 12f
            val age = t - start
            if (age !in 0f..12.2f) continue
            val side = if (k % 2 == 0) -1f else 1f
            val emitter = g.actor(TURRET, 20 + k, 3.4f, dt, 4, start.toInt())
            if (emitter.expired) continue
            // Approach smoothly from 158 m downrange past the player's flank.
            val p = age / 12.2f
            val depth = 158f - 168f * p
            val dPos = max(4f, depth)
            val pass = smoothRamp(p, .795f, .925f)
            emitter.place(
                side * .54f * Game.SLOPE_X * dPos + side * 18f * pass,
                (.32f + .11f * cos(age)) * Game.SLOPE_Y * dPos,
                -depth
            )
            if (depth in 14f..60f) g.target(emitter)
            polarSweep(emitter, 4 + k, age - 3.65f, -side, .46f, 2.5f, 1.5f)
        }
    }

    private fun polarSweep(
        source: GameObject, slot: Int, age: Float, safe: Float,
        width: Float, windup: Float, duration: Float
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
        if (line.trail > .18f && abs(g.dragon.x - line.x2) < .23f + .5f * line.size &&
            abs(g.dragon.y - line.y2) < .58f + .5f * line.size && line.fired == 0) {
            line.fired++
            g.hurt()
        }
    }

    /** Stage 8A Climax: Twin polar corvettes close from opposite flanks at true 28 m scale. */
    private fun twinCorvettes(): GameObject? {
        val p = ((t - 841f) / 25.5f).coerceIn(0f, 1f)
        val approach = 1f - smoothRamp(p, 0f, .28f)
        val sink = smoothRamp(p, .82f, 1f)
        var destroyed = 0
        val totalGuns = 6
        var leadHull: GameObject? = null
        for (k in 0..1) {
            val side = if (k == 0) -1f else 1f
            val slot = if (k == 0) 0 else 2
            val hull = g.actor(SHIP, slot, 28f, dt, stamp = 844)
            if (k == 0) leadHull = hull
            // Steady forward heading on both corvettes until they break and plunge below.
            hull.yaw = side * 1.24f + .06f * sin(t * .51f + k) + side * .35f * sink
            hull.pitch = .05f * sin(t * .63f + k) - .54f * sink
            hull.roll = -side * .09f + .06f * cos(t * .71f + k) + side * .74f * sink
            hull.place(
                side * (18.5f + 3.5f * p + 94f * approach + 55f * sink) + 1.6f * sin(t * .49f + k),
                (if (k == 0) 3.4f else -2.1f) + 2f * cos(t * .57f + k) + 24f * approach - 175f * sink * sink,
                -(if (k == 0) 38f else 42f) - 40f * approach - 25f * sink + 1.8f * sin(t * .43f + k)
            )
            if (p < .18f) continue
            val flank = -side
            var hullBroken = 0
            for (i in 0..2) {
                val gun = g.actor(TURRET, k * 3 + i, 2.05f, dt, 2, 844)
                val z = i * .48f - .48f
                gun.attach(hull, flank * rail(z), if (i == 1) -.014f else gallery(z), z)
                if (gun.expired) {
                    destroyed++
                    hullBroken++
                } else if (p < .80f) {
                    g.target(gun)
                }
                if (p >= .24f + .15f * i + .08f * k && gun.fired == 0 && !gun.expired) {
                    gun.fired++
                    g.fire(gun, i != 1)
                }
            }
            if (p >= .82f && hull.fired == 0) {
                hull.fired++
                if (hullBroken < 2) g.hurt()
                g.blast(hull, 12f)
            }
        }
        if (p in .18f.. .80f) {
            g.instruction = if (destroyed < totalGuns) {
                text.progress(g.tr("迎击双舷猎舰 · 摧毁舷炮", "Engage Twin Corvettes · Clear Guns"), destroyed, totalGuns)
            } else g.tr("双舰失能 · 突入极光航道", "Corvettes Disabled · Enter Aurora Lane")
        }
        return leadHull
    }

    /** Stage 8B: High-altitude pursuit cutters sweep in from far ahead/above at true 24 m scale. */
    private fun polarPursuit() {
        val outOff = smoothRamp(t, 896f, 904.5f)
        val offset = 1f - smoothRamp(t, 867f, 875.5f) + outOff
        val p = ((t - 867f) / 37.5f).coerceIn(0f, 1f)
        for (k in 0..1) {
            val side = if (k == 0) -1f else 1f
            val ship = g.actor(SHIP, 3 + k, 24f, dt, stamp = 869)
            ship.yaw = -side * 1.28f + .08f * sin(t * .37f + k)
            ship.pitch = -.06f + .05f * cos(t * .43f + k) + .36f * outOff
            ship.roll = side * (.12f + .44f * outOff)
            ship.place(
                side * (33f + 74f * offset) + 3.5f * sin(t * .34f + k),
                (if (k == 0) 28.5f else 31.5f) + 68f * offset + 2.2f * cos(t * .41f + k),
                -(if (k == 0) 124f else 132f) - 25f * offset + 3.6f * sin(t * .29f + k)
            )
            if (t !in 872.5f..898f) continue
            val toward = ship.z * sin(ship.yaw) - ship.x * cos(ship.yaw)
            val flank = if (toward < 0f) -1f else 1f
            for (i in 0..1) {
                val gun = g.actor(TURRET, 6 + k * 2 + i, 2.3f, dt, 2, 869)
                val z = if (i == 0) -.28f else .24f
                gun.attach(ship, flank * .185f, -.055f, z)
                if (!gun.expired && t < 897f) g.target(gun)
                if (!gun.expired && gun.fired == 0 && p >= .20f + .16f * (k * 2 + i)) {
                    gun.fired++
                    g.fire(gun, true)
                }
            }
        }
    }

    /**
     * Stage 8C: Multi-layer peeling Polar Sky-Gate Boss (北溟天闸) descending from overhead:
     * Layer 1: 4 outer revolving tether pylons (ANCHOR 0..3)
     * Layer 2: Outer armored gate ring (COVER 0)
     * Layer 3: Counter-spinning inner pressure baffle (COVER 1)
     * Layer 4: Exposed Sky-Gate Aurora Core (CORE 0)
     */
    private fun polarGate(): GameObject? {
        val defeated = gateBrokenAt.isFinite()
        val after = if (defeated) t - gateBrokenAt else 0f
        val collapse = if (defeated) smoothRamp(after, .4f, 6.5f) else 0f
        val approach = 1f - smoothRamp(t, 920.5f, 927.5f)
        val endSink = smoothRamp(t, 959f, 964.5f)
        val sink = max(collapse, endSink)
        if (defeated && collapse >= 1f) {
            g.instruction = g.tr("北溟天闸洞开 · 迎归极光鲸群", "Sky-Gate Open · Lead the Pod Through")
            return null
        }

        val command = g.actor(SHIP, 1, 46f, dt, stamp = 924)
        command.yaw = 1.57f + .07f * cos(t * .31f)
        command.pitch = .05f * sin(t * .37f) - .52f * sink
        command.roll = .10f * sin(t * .41f) + .74f * sink
        command.place(
            4.5f * sin(t * .33f) + 65f * sink,
            23f + 76f * approach - 195f * sink * sink,
            -94f - 28f * approach - 25f * sink
        )

        val hubX = 5.6f * cos((t - 924f) * .32f)
        val hubY = 6.2f + .7f * sin(t * .48f) + 64f * approach - 155f * sink * sink
        val hubZ = -43f - 35f * approach - 20f * sink
        val outerHp = 10
        val innerHp = 9
        val coreHp = 14

        val outer = g.actor(COVER, 0, 6.5f, dt, outerHp, 924)
        outer.place(hubX, hubY, hubZ)
        if (defeated) {
            g.instruction = g.tr("北溟天闸洞开 · 迎归极光鲸群", "Sky-Gate Open · Lead the Pod Through")
            if (command.fired == 0 && after >= .35f) {
                command.fired = 1
                g.blast(command, 22f)
            }
            return command
        }

        var livePylons = 0
        var pylonHp = 0
        for (i in pylons.indices) {
            val pylon = g.actor(ANCHOR, i, 3f, dt, 2, 924)
            pylons[i] = pylon
            if (pylon.expired) continue
            livePylons++
            pylonHp += pylon.hp
        }
        // Integrate speed changes so a broken pylon never teleports its neighbours.
        if (livePylons == 4) pylonAngle = (t - 924f) * .58f
        else pylonAngle += dt * (.58f + (4 - livePylons) * .12f)
        if (livePylons > 0) outer.roll = -(t - 924f) * .36f
        else outer.roll -= .78f * dt
        for (i in pylons.indices) {
            val pylon = pylons[i]!!
            if (pylon.expired) continue
            val a = pylonAngle + i * 1.5707964f
            pylon.place(hubX + 11f * cos(a), hubY + 3.8f * sin(a), hubZ + 1.2f)
            pylon.roll = a
            g.actor(CHAIN, i, .26f, dt).link(outer, pylon, pylon)
            if (t >= 925.8f) {
                g.target(pylon)
                val salvo = floor((t - 927.4f - i * 2.1f) / 8.8f).toInt()
                if (salvo >= 0 && salvo >= pylon.fired) {
                    pylon.fired++
                    g.fire(pylon, true)
                }
            }
        }
        for (i in pylons.indices) {
            val pylon = pylons[i]!!
            val next = pylons[(i + 1) % 4]!!
            if (!pylon.expired && !next.expired) {
                g.actor(CHAIN, 6 + i, .18f, dt).link(pylon, next, pylon)
            }
        }

        val inner = if (outer.expired) {
            g.actor(COVER, 1, 5.3f, dt, innerHp, 924).also {
                it.place(hubX, hubY, hubZ)
                it.roll = (t - 924f) * .96f
            }
        } else null

        val core = if (outer.expired && inner?.expired == true) {
            g.actor(CORE, 0, 4.6f, dt, coreHp, 924).also {
                it.place(hubX, hubY, hubZ)
                it.roll = -(t - 924f) * 1.35f
                it.flash = max(it.flash, .22f * (.5f + .5f * sin(t * 7.5f)))
            }
        } else null

        val hub = core ?: inner ?: outer
        if (!hub.expired) {
            for (i in 0..1) {
                val strut = g.actor(CHAIN, 4 + i, .24f, dt)
                strut.attach(command, -.09f, -.11f, if (i == 0) -.48f else .48f)
                strut.link(hub, strut, hub)
            }
            if (livePylons == 0) gateBraces(hub)
        }
        if (t < 925.8f) {
            g.instruction = g.tr("极光风暴汇聚 · 北溟天闸逼近", "Aurora Storm Gathering · Gate Ahead")
            return command
        }

        val maxTotal = (8 + outerHp + innerHp + coreHp).toFloat()
        val curTotal = pylonHp + outer.hp + (inner?.hp ?: innerHp) + (core?.hp ?: coreHp)
        g.bossActive = true
        g.bossHp = curTotal / maxTotal

        if (core?.expired == true) {
            gateBrokenAt = t
            g.bossActive = false
            g.blast(core, 24f)
            g.blast(command, 20f)
            g.instruction = g.tr("北溟天闸洞开 · 迎归极光鲸群", "Sky-Gate Open · Lead the Pod Through")
            return command
        }

        val deadline = 949.5f
        val left = ceil(deadline - t).toInt().coerceIn(0, gateOuter.lastIndex)
        val beamSource: GameObject
        when {
            livePylons > 0 -> {
                beamSource = outer
                g.instruction = g.tr(pylonStatus[4 - livePylons], pylonStatusEn[4 - livePylons])
            }
            !outer.expired -> {
                beamSource = outer
                g.target(outer)
                g.instruction = g.tr(gateOuter[left], gateOuterEn[left])
            }
            inner != null && !inner.expired -> {
                beamSource = inner
                g.target(inner)
                g.instruction = g.tr(gateInner[left], gateInnerEn[left])
            }
            else -> {
                beamSource = core!!
                g.target(core)
                g.instruction = g.tr(gateCore[left], gateCoreEn[left])
            }
        }
        if (t >= deadline) failed = true

        for (k in 0..2) {
            val at = 929.5f + k * 8.5f
            polarSweep(beamSource, 8 + k, t - at, if (k % 2 == 0) 1f else -1f, .52f, 2.5f, 1.5f)
        }
        return command
    }

    private fun gateBraces(hub: GameObject) {
        val count = if (hub.kind == CORE) 2 else if (hub.slot == 1) 3 else 4
        val radius = if (count == 3) 3.4f else 3.8f
        val width = when (count) {
            4 -> .22f
            3 -> .20f
            else -> .18f
        }
        for (i in 0 until count) {
            val a = hub.roll + 6.2831853f * i / count
            val strut = g.actor(CHAIN, 10 + i, width, dt)
            val end = if (count == 3) {
                g.actor(ANCHOR, 10 + i, 1.35f, dt).also {
                    it.fastenedTo = hub
                    it.roll = a
                }
            } else strut
            end.place(hub.x + radius * cos(a), hub.y + radius * sin(a), hub.z + .8f)
            strut.link(hub, end, hub)
        }
    }
}

/** For bare struts, attach the chain itself at the far end before setting the span. */
internal fun GameObject.link(from: GameObject, to: GameObject, owner: GameObject) {
    fastenedTo = owner
    x2 = to.x
    y2 = to.y
    z2 = to.z
    place(from.x, from.y, from.z)
}

/** GLB coordinates, before the common half-size scale. Round sphere radii outwards. */
private class SightBounds(
    val radius: Float,
    val minX: Float, val minY: Float, val minZ: Float,
    val maxX: Float, val maxY: Float, val maxZ: Float,
    val pad: Float = .06f
)

private val beaconBounds = SightBounds(1.883f, -1f, -1.87f, -.70f, 1f, 1.42f, .77f)
private val sightBounds = arrayOfNulls<SightBounds>(GameKind.entries.size).apply {
    this[SHIP.ordinal] = SightBounds(1.012f, -.19f, -.12f, -1f, .19f, .31f, 1f, .08f)
    this[BOW.ordinal] = SightBounds(1.012f, -.18f, -.13f, -1f, .18f, .31f, 0f)
    this[STERN.ordinal] = SightBounds(1.003f, -.19f, -.14f, 0f, .19f, .30f, 1f)
    this[WHALE.ordinal] = SightBounds(1.123f, -.54f, -.32f, -.96f, .54f, .13f, 1.04f, .08f)
    this[RAY.ordinal] = SightBounds(1.023f, -1f, -.19f, -.40f, 1f, .27f, .99f, .08f)
    // The wheel stays inside the unit disc at every relative roll.
    this[ECLIPSE.ordinal] = SightBounds(1.328f, -1f, -1.33f, -.29f, 1f, 1f, .33f, .08f)
    this[ISLAND.ordinal] = SightBounds(2.944f, -1f, -2.94f, -.61f, 1f, .59f, .60f)
    this[ARCH.ordinal] = SightBounds(2.175f, -1f, -2.04f, -.46f, 1f, 1.46f, .52f)
    this[ICE.ordinal] = SightBounds(1.575f, -1f, -.78f, -.85f, 1f, 1.32f, .85f)
    this[RUIN.ordinal] = SightBounds(1.453f, -.56f, -1f, -.39f, .35f, 1.45f, .38f)
    this[CINDER.ordinal] = SightBounds(1.101f, -1f, -.87f, -.93f, 1f, 1.04f, .93f)
    this[JELLY.ordinal] = SightBounds(1.509f, -.54f, -1.50f, -.46f, .54f, .50f, .46f)
}

/** Inverse of GameObject.attach's Y-X-Z rotation, without translation or scale. */
private inline fun GameObject.toLocal(x: Float, y: Float, z: Float, use: (Float, Float, Float) -> Unit) {
    val cy = cos(yaw)
    val sy = sin(yaw)
    val cp = cos(pitch)
    val sp = sin(pitch)
    val cr = cos(roll)
    val sr = sin(roll)
    val u = x * cy - z * sy
    val w = x * sy + z * cy
    val v = y * cp + w * sp
    use(u * cr + v * sr, v * cr - u * sr, w * cp - y * sp)
}

/** Fraction of the eye-to-target ray at the padded model box. Shared by aiming and markers. */
internal fun GameObject.sightHitFraction(
    viewerX: Float, viewerY: Float, viewerZ: Float, tx: Float, ty: Float, tz: Float, dive: Float
): Float {
    val box = if (kind == ISLAND && slot % 4 == 1) beaconBounds
        else sightBounds[kind.ordinal] ?: return Float.POSITIVE_INFINITY
    val scale = .5f * size
    val radius = box.radius * scale
    if (scale <= 0f || min(viewerZ, tz) > z + radius) return Float.POSITIVE_INFINITY
    val bx = x - viewerX
    val by = (if (kind == ICE) GameIceSurface.height(this, dive) else y) - viewerY
    val bz = z - viewerZ
    val rx = tx - viewerX
    val ry = ty - viewerY
    val rz = tz - viewerZ
    val cx = by * rz - bz * ry
    val cy = bz * rx - bx * rz
    val cz = bx * ry - by * rx
    val distance2 = rx * rx + ry * ry + rz * rz
    if (cx * cx + cy * cy + cz * cz > radius * radius * distance2) return Float.POSITIVE_INFINITY

    val inv = 1f / scale
    toLocal(-bx * inv, -by * inv, -bz * inv) { ox, oy, oz ->
        toLocal(rx * inv, ry * inv, rz * inv) { dx, dy, dz ->
            var enter = 0f
            var exit = Float.POSITIVE_INFINITY
            for (axis in 0..2) {
                val o: Float
                val d: Float
                val lo: Float
                val hi: Float
                when (axis) {
                    0 -> { o = ox; d = dx; lo = box.minX; hi = box.maxX }
                    1 -> { o = oy; d = dy; lo = box.minY; hi = box.maxY }
                    else -> { o = oz; d = dz; lo = box.minZ; hi = box.maxZ }
                }
                if (d == 0f) {
                    if (o < lo - box.pad || o > hi + box.pad) return Float.POSITIVE_INFINITY
                } else {
                    val a = (lo - box.pad - o) / d
                    val bFar = (hi + box.pad - o) / d
                    enter = max(enter, min(a, bFar))
                    exit = min(exit, max(a, bFar))
                    if (exit < enter || exit <= 0f) return Float.POSITIVE_INFINITY
                }
            }
            if (kind == ARCH) {
                val hx = ox + enter * dx
                val hy = oy + enter * dy
                if (hx * hx + hy * hy < .20f) return Float.POSITIVE_INFINITY
            }
            return enter
        }
    }
    return Float.POSITIVE_INFINITY
}

internal fun isSightOccluded(g: Game, target: GameObject): Boolean {
    val tx = target.x
    val ty = target.y
    val tz = target.z
    val distance2 = tx * tx + ty * ty + tz * tz
    val objects = g.objects
    for (i in objects.indices) {
        val b = objects[i]
        if (b.expired || b.id == target.id) continue
        val enter = b.sightHitFraction(0f, 0f, 0f, tx, ty, tz, g.dive)
        if (enter.isFinite() && (1f - enter) * sqrt(distance2) - .5f * target.size > -.18f) return true
    }
    return false
}

/** Three positions in metres, spaced in seconds so different cue lengths bank consistently.
 * The middle of a flight uses centred differences, the ends use a one-sided stencil. */
internal class FlightPath {
    private val xyz = FloatArray(9)

    fun point(at: Int, x: Float, y: Float, z: Float) {
        xyz[at] = x
        xyz[at + 1] = y
        xyz[at + 2] = z
    }

    inline fun follow(
        o: GameObject, p: Float, duration: Float, sway: Float,
        sample: (progress: Float, seconds: Float, at: Int) -> Unit
    ) {
        val h = .08f
        val dp = h / duration
        sample(p, 0f, 0)
        val forward = p < dp
        val backward = p > 1f - dp
        val left = if (forward) h else -h
        val right = if (forward) 2f * h else if (backward) -2f * h else h
        sample(p + left / duration, left, 3)
        sample(p + right / duration, right, 6)
        orient(o, h, if (forward) 1 else if (backward) -1 else 0, sway)
    }

    fun orient(o: GameObject, h: Float, edge: Int, sway: Float) {
        val v = xyz
        o.place(v[0], v[1], v[2])
        val vx: Float
        val vy: Float
        val vz: Float
        val ax: Float
        val az: Float
        if (edge == 0) {
            vx = (v[6] - v[3]) / (2f * h)
            vy = (v[7] - v[4]) / (2f * h)
            vz = (v[8] - v[5]) / (2f * h)
            ax = (v[6] - 2f * v[0] + v[3]) / (h * h)
            az = (v[8] - 2f * v[2] + v[5]) / (h * h)
        } else {
            vx = edge * (4f * v[3] - 3f * v[0] - v[6]) / (2f * h)
            vy = edge * (4f * v[4] - 3f * v[1] - v[7]) / (2f * h)
            vz = edge * (4f * v[5] - 3f * v[2] - v[8]) / (2f * h)
            ax = (v[6] - 2f * v[3] + v[0]) / (h * h)
            az = (v[8] - 2f * v[5] + v[2]) / (h * h)
        }
        val vh = hypot(vx, vz)
        val left = (ax * vz - az * vx) / max(1f, vh)
        if (o.kind == JELLY) {
            // Pitch local +Y toward the horizontal glide. Tentacles trail along -Y.
            if (vh > .1f) o.yaw = atan2(-vx, -vz)
            o.pitch = -atan2(vh, max(4f, vy + 12f)).coerceIn(0f, .68f)
            o.roll = (atan2(left, 22f) + .14f * sway).coerceIn(-.75f, .75f)
        } else {
            // Nose is -Z. Positive roll raises +X and drops the inside wing in a left turn.
            if (vh > .05f) {
                o.yaw = atan2(-vx, -vz)
                o.pitch = atan2(vy, vh).coerceIn(-.95f, .95f)
            }
            o.roll = (atan2(left, 14f) + .10f * sway).coerceIn(-1.18f, 1.18f)
        }
    }
}

/** One entry per route. Only the displayed integers and caption affect the text. */
internal class ObjectiveText {
    private var caption = ""
    private var value = 0
    private var total = -1
    private var text = ""

    fun countdown(label: String, seconds: Int) = format(label, seconds, 0)
    fun progress(label: String, done: Int, count: Int) = format(label, done, count)

    private fun format(label: String, number: Int, count: Int): String {
        if (caption != label || value != number || total != count) {
            text = if (count == 0) "$label · ${number}s" else "$label · $number / $count"
            caption = label
            value = number
            total = count
        }
        return text
    }
}
