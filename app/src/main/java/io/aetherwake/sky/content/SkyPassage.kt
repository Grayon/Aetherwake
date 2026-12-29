package io.aetherwake.sky.content

import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.ecs.ModelComponent
import com.pico.spatial.core.ecs.SortAsUIElementComponent
import com.pico.spatial.core.ecs.TransformComponent
import com.pico.spatial.core.ecs.resource.BlendingMode
import com.pico.spatial.core.ecs.resource.MaterialCullingMode
import com.pico.spatial.core.ecs.resource.TextureResource
import com.pico.spatial.core.ecs.resource.UnlitMaterial
import com.pico.spatial.core.ecs.resource.PhysicallyBasedMaterial
import com.pico.spatial.core.math.Color4
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import io.aetherwake.sky.Game
import io.aetherwake.sky.GamePhase
import io.aetherwake.sky.GameFlight
import kotlin.math.*

internal val Entity.pose get() = checkNotNull(components[TransformComponent::class.java])
internal fun Entity.node(name:String):Entity {
    val child=Entity()
    return withRollback({ if(child.valid)child.destroy() }) {
        child.setName(name)
        check(addChild(child)) { "Cannot attach $name" }
        child
    }
}
internal fun Entity.show(on:Boolean) {
    if(selfEnabled!=on) enabled=on
}
internal val xAxis=Vector3(1f,0f,0f)
internal val yAxis=Vector3(0f,1f,0f)
internal val zAxis=Vector3(0f,0f,1f)
internal fun attitude(yaw:Float,pitch:Float,roll:Float)=
    Quat(yAxis,yaw)*Quat(xAxis,pitch)*Quat(zAxis,roll)
internal fun window(t:Float,a:Float,b:Float,c:Float,d:Float)=smoothStep(a,b,t)*smoothStep(d,c,t)

/**
 * Pure deterministic sky crossfade schedule across the entire 2,100 s campaign.
 * Each transition spans 11–20 seconds of dual-shell crossfade and lighting interpolation.
 */
internal object SkyTimeline {
    data class Blend(val primary:Int, val secondary:Int, val mix:Float) {
        /** Dominant sky index for discrete lookups (IBL swap at exact midpoint mix = 0.5). */
        val dominant:Int get() = if(secondary>=0 && mix>=.5f) secondary else primary
    }

    private data class Transition(val start:Float, val end:Float, val from:Int, val to:Int)

    private val transitions = arrayOf(
        Transition(24.5f, 44.5f, 0, 1), // vesper -> morning dawn climb (synced with launch bank)
        Transition(146f, 164f, 1, 2),   // morning -> tempest storm entry
        Transition(538f, 554f, 2, 3),   // tempest -> golden sunrise breakthrough
        Transition(768f, 786f, 3, 0),   // golden -> vesper northern polar twilight
        Transition(836f, 850f, 0, 2),   // vesper -> tempest polar blizzard
        Transition(898f, 914f, 2, 4),   // tempest -> aurora polar clearing (continuous into Mirror Sea!)
        Transition(1195f, 1206f, 4, 5), // aurora -> trench deep ocean plunge
        Transition(1542f, 1558f, 5, 6), // trench -> volcano caldera breach
        Transition(1762f, 1778f, 6, 7), // volcano -> corona upper sky climb
        Transition(2022f, 2038f, 7, 8)  // corona -> meridian starlit return
    )

    fun sample(time:Float, phase:GamePhase):Blend {
        if(phase==GamePhase.TITLE) return Blend(0, -1, 0f)
        if(phase==GamePhase.WON) return Blend(8, -1, 0f)
        if(phase==GamePhase.LOST) return Blend(2, -1, 0f)
        for(tr in transitions) {
            if(time<tr.start) return Blend(tr.from, -1, 0f)
            if(time<=tr.end) {
                val u=smoothStep(tr.start, tr.end, time)
                return when {
                    u<=.001f -> Blend(tr.from, -1, 0f)
                    u>=.999f -> Blend(tr.to, -1, 0f)
                    else -> Blend(tr.from, tr.to, u)
                }
            }
        }
        return Blend(8, -1, 0f)
    }
}

// Inactive secondary skies always have zero mix. A sky can be arriving or receding.
private fun SkyPassage.weightOf(index:Int):Float = when(index) {
    skyPrimary -> 1f-skyMix
    skySecondary -> skyMix
    else -> 0f
}

internal class Pigment(entity:Entity,private val scale:Float=1f,label:String="",
                       private val ripples:List<TextureResource> = emptyList()) {
    private var ripple=-1
    private val arsenal=when(label) {
        "core" -> Color4(1.15f,.96f,.71f,1f)
        "wreck_plate","wreck_rib" -> Color4(.82f,.57f,.32f,1f)
        "missile" -> Color4(.50f,.38f,.28f,1f)
        "turret","anchor","cover" -> Color4(.65f,.55f,.42f,1f)
        else -> null
    }
    private val iris=label=="whale"
    private val calf=label=="whale_far"
    private val bell=label=="jelly" || label=="jelly_far"
    private val vent=label=="ray"
    private val lava=label=="cinder" || label=="cinder_far"
    private val glass=label=="bow" || label=="stern" || label=="drone" ||
        label=="dreadnought" || label=="dreadnought_far"
    private val skyTinted=!bell && !vent && !lava && !glass
    private val flat=ArrayList<UnlitMaterial>(1)
    private val lit=ArrayList<PhysicallyBasedMaterial>(1)
    private fun collect(e:Entity) {
        e.components[ModelComponent::class.java]?.materials?.forEach {
            when(it) {
                is UnlitMaterial->flat+=it
                is PhysicallyBasedMaterial->lit+=it
            }
        }
        e.getChildren().forEach(::collect)
    }
    init {
        collect(entity)
        if(arsenal!=null)for(m in lit)m.setEmissiveColor(arsenal)
    }
    private var last=-1L
    private var atmosphere=-1L
    fun shade(r:Float,g:Float,b:Float,a:Float=1f) {
        val key=(r*61f).roundToLong()*16777216L+(g*61f).roundToLong()*65536L+
            (b*61f).roundToLong()*256L+(a*255f).roundToLong()
        if(key==last)return
        last=key
        for(i in flat.indices)flat[i].setBaseColor(Color4(r,g,b,a))
        for(i in lit.indices)lit[i].setBaseColor(Color4(scale*r,scale*g,scale*b,a))
    }
    fun haze(depth:Float,sky:SkyPassage,time:Float,slot:Int,path:AerialLight?=null) {
        if(lit.isEmpty() || arsenal!=null)return
        val haze=path?.mist ?: smoothStep(4f,105f,depth)
        val forward=path?.forward ?: 0f
        val submerged=ripples.isNotEmpty() && sky.horizon==5
        val pulse=when {
            submerged -> .76f+.22f*sin(.91f*time+slot*2.19f)
            bell->.76f+.19f*sin(2.51f*time+2.28f*slot)+.05f*cos(5.7f*time+slot)
            vent->.87f+.12f*cos(6.71f*time)
            lava->.79f+.125f*sin(2.15f*time+.92f*slot)+.069f*sin(4.44f*time+slot)
            else->1f
        }
        // One byte each for haze, pulse, daylight and forward scatter. The next
        // byte holds two sky indices, then six bits of mix and a separate wet flag.
        var key=(haze*65f).roundToLong() or ((pulse*19f).roundToLong() shl 8)
        if(submerged)key=key or (1L shl 48)
        else if(skyTinted) {
            key=key or ((sky.daylight*13f).roundToLong() shl 16) or
                ((forward*haze*34f).roundToLong() shl 24) or
                (sky.skyPrimary.toLong() shl 32) or ((sky.skySecondary+1).toLong() shl 36) or
                ((sky.skyMix*63f).roundToLong() shl 40)
        }
        if(ripples.isNotEmpty()) {
            val dry=ripples.lastIndex
            val frame=if(!submerged) dry else ((13.6f*time+7.384f*slot).toInt()%dry)
            if(ripple!=frame) {
                for(i in lit.indices)lit[i].setEmissiveTexture(ripples[frame])
                ripple=frame
            }
        }
        if(atmosphere==key)return
        val color=when {
            submerged -> {
                val level=pulse*(1f-.737f*haze)
                Color4(.027f*level+.006f*haze,.147f*level+.071f*haze,.171f*level+.112f*haze,1f)
            }
            calf -> sky.aerial(haze*.38f,forward)
            iris -> {
                val energy=.159f+.143f*sky.daylight
                val veil=smoothStep(.46f,1f,haze)
                val golden=sky.weightOf(3)
                val meridian=sky.weightOf(8)
                val base=1f-golden-meridian
                Color4(
                    base*(.90f*energy+.84f*veil)+golden*(1.149f*energy+2.92f*veil)+meridian*(1.28f*energy+.37f*veil),
                    base*(1.16f*energy+1.34f*veil)+golden*(1.112f*energy+1.67f*veil)+meridian*(1.35f*energy+.62f*veil),
                    base*(1.06f*energy+1.76f*veil)+golden*(.93f*energy+1.08f*veil)+meridian*(1.39f*energy+.80f*veil),1f)
            }
            bell -> {
                val radiance=pulse*(1f-.74f*haze)
                Color4(.108f*radiance,.724f*radiance,.869f*radiance,1f)
            }
            vent -> {
                val jet=pulse*(1f-.59f*haze)
                Color4(1.55f*jet,1.35f*jet,.84f*jet,1f)
            }
            lava -> {
                val heat=pulse*(1f-.69f*haze)
                Color4(1.38f*heat,.837f*heat,.616f*heat,1f)
            }
            glass -> Color4(1.27f+.62f*haze,.819f+.78f*haze,.472f+1.38f*haze,1f)
            else -> sky.aerial(haze,forward)
        }
        for(i in lit.indices)lit[i].setEmissiveColor(color)
        atmosphere=key
    }
}

/**
 * Dual-shell sky dome crossfade and smooth continuous atmospheric lighting across all 18 chapters.
 * Both primary (-16, 410 m) and incoming (-15, 404 m) sky domes render after opaque actors with
 * depthTest=true and depthWrite=false so TBDR Hi-Z tiles never reject crossfade shells or SunBloom,
 * while actors still occlude the sky and sunlight naturally.
 */
internal class SkyPassage(private val scene:Entity, private val spawn:(String,Entity)->Entity,
                          blueHour:Entity,private val resources:FlightResources) {
    companion object {
        val horizons=listOf("vesper","morning","tempest","golden","aurora","trench","volcano","corona","meridian")
    }
    private fun dressSkyDome(root:Entity,sortBias:Float) {
        fun makeTransparent(e:Entity) {
            val model=e.components[ModelComponent::class.java]
            if(model!=null) {
                for((i,mat) in model.materials.toList().withIndex()) {
                    if(mat is UnlitMaterial) {
                        val tr=resources.own(UnlitMaterial.create(BlendingMode.TRANSPARENT)) { it.close() }.apply {
                            setBaseColorTexture(mat.getBaseColorTexture())
                            setDepthTest(true)
                            setDepthWrite(false)
                            setCullingMode(MaterialCullingMode.NONE)
                        }
                        model.materials[i]=tr
                    }
                }
                // Render primary sky (-16) and secondary crossfade sky (-15) after opaque actors
                // without writing depth so TBDR Hi-Z tiles never reject blendShells or SunBloom (-13.5),
                // while still sorting behind CloudDischarge (-12), IceWater (-9), MistBanks (-8),
                // CloudVeil (-3.6) and transparent UI AttachmentPanels (0). Markers write depth.
                e.components.set(SortAsUIElementComponent(sortBias))
            }
            e.getChildren().forEach(::makeTransparent)
        }
        makeTransparent(root)
        root.components.set(SortAsUIElementComponent(sortBias))
    }

    private val shells=horizons.map { name ->
        (if(name==horizons.first()) blueHour else scene.node(name).apply {
            spawn(name,this)
            pose.setScaleVector(Vector3(410f))
            enabled=false
        }).also { dressSkyDome(it,-16f) }
    }
    private val blendShells=horizons.map { name ->
        scene.node("${name}_blend").apply {
            spawn(name,this)
            dressSkyDome(this,-15f)
            pose.setScaleVector(Vector3(404f))
            enabled=false
        }
    }
    private val paint=shells.map(::Pigment)
    private val blendPaint=blendShells.map(::Pigment)
    private val banks=List(26) {
        spawn(if(it<13) "cirrus" else "squall",scene).also {
            dressSkyDome(it,-8f)
            it.enabled=false
        }
    }
    private val bankVisible=BooleanArray(banks.size)
    private var usedBanks=false
    private val discharge=StormDischarge()
    private val strike=DynamicSurface(resources,scene,"CloudDischarge",discharge.x.size,
        discharge.indices,240f,BlendingMode.ADD,sortBias=-12f).apply { entity.enabled=false }
    private val sunBloom=SunBloom(scene,resources)
    private var interrupted=false
    private val mist=MistBanks.load(scene,resources)
    private val pier=scene.node("Mooring")
    private val glints=DeckGlints(pier,resources)
    private val timbers=spawn("jetty",pier)
    private val pillars=spawn("underpier",pier)
    private val occupied=spawn("roost",pier)
    private val bare=spawn("landing",pier)
    private val passage=TernPassage()
    private val terns=scene.node("Terns")
    private val flock=spawn("terns",terns)
    private val flockRig=resources.own(CreatureRig(flock,"terns"),CreatureRig::resetPose).also { terns.enabled=false }
    private val plumage=Pigment(flock,1f,"terns")
    private val crossing=CloudCrossing()
    private val veil=DynamicSurface(resources,scene,"CloudVeil",CloudCrossing.POINTS,
        DynamicSurface.grid(CloudCrossing.COLS,CloudCrossing.ROWS),12f,BlendingMode.TRANSPARENT,sortBias=-3.6f)
        .apply { material.setDepthTest(true) }
    private var primarySky=0
    private var secondarySky=-1
    private var blendWeight=0f
    private var sky=0
    val horizon get()=sky
    val skyPrimary get()=primarySky
    val skySecondary get()=secondarySky
    val skyMix get()=blendWeight

    private fun incoming(x:Float,y:Float)=attitude(atan2(x,-1f),-atan2(y,sqrt(1f+x*x)),0f)
    private val source=arrayOf(incoming(-.107f,-.081f),incoming(.54f,.215f),incoming(-.46f,.39f),
        incoming(.13f,.123f),incoming(-.78f,.225f),incoming(.37f,.68f),incoming(-.571f,.286f),
        incoming(-.65f,.52f),incoming(-.52f,.58f))
    var orientation=Quat(yAxis,0f)
        private set
    var lightFrame=source[0]
        private set
    var sunlight=lightFrame.rotateVector(zAxis)
        private set
    var primarySun=sunlight
        private set
    var secondarySun=sunlight
        private set

    // Each horizon has a diffuse colour and a linear forward-scatter term.
    private class Scatter(val r:Float,val g:Float,val b:Float,
                          val dr:Float=0f,val dg:Float=0f,val db:Float=0f) {
        fun red(f:Float)=r+dr*f
        fun green(f:Float)=g+dg*f
        fun blue(f:Float)=b+db*f
    }
    private val scatter=arrayOf(
        Scatter(.022f,.044f,.105f,.072f,.032f),
        Scatter(.167f,.265f,.372f,.279f,.103f,-.137f),
        Scatter(.017f,.041f,.071f,.032f,.051f,.059f),
        Scatter(.284f,.156f,.23f,.259f,.143f,-.042f),
        Scatter(.047f,.107f,.147f,.091f,.059f,.045f),
        Scatter(.0026f,.022f,.033f),
        Scatter(.106f,.039f,.023f),
        Scatter(.028f,.068f,.128f),
        Scatter(.046f,.067f,.109f)
    )

    fun aerial(haze:Float,forward:Float):Color4 {
        val a=haze*daylight
        val first=scatter[primarySky]
        var r=first.red(forward)
        var g=first.green(forward)
        var b=first.blue(forward)
        if(secondarySky>=0 && blendWeight>.001f) {
            val next=scatter[secondarySky]
            r+=(next.red(forward)-r)*blendWeight
            g+=(next.green(forward)-g)*blendWeight
            b+=(next.blue(forward)-b)*blendWeight
        }
        return Color4(r*a,g*a,b*a,1f)
    }

    private fun nlerp(a:Quat,b:Quat,t:Float):Quat {
        val dot=a.x*b.x+a.y*b.y+a.z*b.z+a.w*b.w
        val s=if(dot<0f)-1f else 1f
        val x=a.x+(s*b.x-a.x)*t
        val y=a.y+(s*b.y-a.y)*t
        val z=a.z+(s*b.z-a.z)*t
        val w=a.w+(s*b.w-a.w)*t
        val inv=1f/sqrt(x*x+y*y+z*z+w*w).coerceAtLeast(1e-6f)
        return Quat(x*inv,y*inv,z*inv,w*inv)
    }

    private fun skyLightFor(index:Int,t:Float,bolt:Float,deep:Float):Float = when(index) {
        8 -> .93f
        7 -> .978f+.029f*sin(.38f*t)
        6 -> .897f+.044f*cos(t*1.57f)
        5 -> .88f+.1f*cos(.49f*t)
        4 -> .91f
        3 -> 1.15f
        2 -> 1.12f+bolt*.89f
        1 -> 1.19f-deep*.28f
        else -> 1.038f
    }

    private fun gradeFor(index:Int,storm:Float,dawn:Float,bolt:Float,shaft:Float,flash:Float,
                         sunsetGlow:Float,out:FloatArray) {
        when(index) {
            4 -> { out[0]=.76f; out[1]=.98f; out[2]=1.13f; out[3]=.93f+.07f*shaft }
            5 -> { out[0]=.37f+.047f*shaft; out[1]=.93f; out[2]=1.1f; out[3]=.72f+.134f*shaft }
            6 -> { out[0]=1.154f; out[1]=.879f; out[2]=.749f; out[3]=.846f+.08f*flash }
            7 -> { out[0]=1.043f; out[1]=.978f; out[2]=1.07f; out[3]=.92f+.031f*flash }
            8 -> { out[0]=.968f; out[1]=1.01f; out[2]=1.021f; out[3]=.941f+.034f*shaft }
            else -> {
                out[0]=1f-.008f*storm+.12f*sunsetGlow
                out[1]=1f+.019f*storm-.08f*sunsetGlow
                out[2]=1f+.009f*storm-.18f*sunsetGlow
                out[3]=(.62f+.38f*dawn)*(1f-.18f*storm)+.42f*bolt
            }
        }
    }

    private fun pitchFor(index:Int,t:Float,dive:Float):Float = when(index) {
        0 -> .035f+.34f*dive
        1 -> .038f+.051f*sin(t*.58f)
        2 -> -.045f+.11f*sin(t*.34f)
        4 -> .011f*sin(.37f*t)+.12f*dive
        5 -> .018f*cos(.19f*t)+.102f*dive
        6 -> .027f*sin(.19f*t)+.096f*dive
        7 -> -.023f-.111f*smoothStep(1840f,1880f,t)+.017f*sin(.11f*t)
        8 -> -.027f-.19f*window(t,2060f,2080f,2086f,2098f)
        else -> .024f+.18f*window(t,548f,553f,564f,575f)+.044f*sin(t*.117f)
    }

    private val g0=FloatArray(4)
    private val g1=FloatArray(4)
    private var age=0f
    private var transit=0f
    var bolt=0f
        private set
    var pierVisible=false
        private set
    var daylight=0f
        private set
    var redLight=1f
        private set
    var greenLight=1f
        private set
    var blueLight=1f
        private set
    private var px=0f
    private var py=0f
    private var pz=0f
    var nearLamp=Vector3.ZERO
        private set
    var farLamp=Vector3.ZERO
        private set

    fun update(g:Game,dt:Float,lumi:LightField,head:Vector3?) {
        age+=dt
        val menu=g.phase==GamePhase.TITLE
        val t=g.time
        val portrait=g.phase==GamePhase.LOST||g.phase==GamePhase.WON
        val dock=(menu||t<=27.7f)&&!portrait
        pier.show(dock)
        pierVisible=dock
        if(dock) {
            val anchored=menu||t<24f
            pillars.show(t in 11.4f..26.5f)
            occupied.show(anchored)
            bare.show(!anchored)
            val launch=smoothStep(24f,27.7f,t)
            val mount=g.dragon
            // The settled mount and the launch frame coincide at 24 s, including the toe pivot.
            px=if(anchored)mount.x else GameFlight.dockX(1f)
            val deckY=if(anchored)mount.y else GameFlight.dockY(1f)-launch*1.35f-GameFlight.deckYield(t)
            py=deckY-GameFlight.TOE_DROP*GameFlight.DOCK_SIZE*.5f
            pz=if(anchored)mount.z else GameFlight.dockZ(1f)+launch*5.8f
            val yaw=if(anchored)mount.yaw else GameFlight.dockYaw(1f)
            val rot=Quat(yAxis,yaw-GameFlight.dockYaw(0f))
            val deck=Vector3(px,py,pz)+rot.rotateVector(Vector3(0f,0f,-.095f))
            pier.pose.setPosition(deck).setQuaternion(rot)
            val p=.68f+.037f*sin(6.1f*age)+.057f*cos(age*3.4f)
            val eye=if(anchored && head!=null && head.x in -256f..256f &&
                head.y in -256f..256f && head.z in -256f..256f)
                rot.conjugate().rotateVector(scene.convertPositionFrom(head,null)-deck)
            else null
            glints.update(eye,p)
            farLamp=deck+rot.rotateVector(Vector3(1.595f,.492f,-.56f))
            nearLamp=deck+rot.rotateVector(Vector3(-.457f,.111f,.935f))
            with(farLamp){ lumi.flame(x,y,z+.055f,.36f,p) }
            with(nearLamp){ lumi.flame(x,y,z+.063f,.29f,p) }
        }

        val storm=g.storm
        val dawn=g.dawn
        val flight=!menu&&!portrait
        val blend=SkyTimeline.sample(t,g.phase)
        if(primarySky!=blend.primary) {
            shells[primarySky].enabled=false
            primarySky=blend.primary
            shells[primarySky].enabled=true
        }
        val nextSec=if(blend.secondary>=0 && blend.mix>.001f) blend.secondary else -1
        if(secondarySky!=nextSec) {
            if(secondarySky>=0) blendShells[secondarySky].enabled=false
            secondarySky=nextSec
            if(secondarySky>=0) blendShells[secondarySky].enabled=true
        }
        blendWeight=if(secondarySky>=0) blend.mix else 0f
        sky=blend.dominant

        val tStorm=(t+1.35f)%9.63f
        bolt=if(flight) storm*(window(tStorm,0f,.084f,.128f,.47f)+
            .38f*window(tStorm,.52f,.57f,.62f,.91f)) else 0f

        // Subtle warm pre-dawn glow during the harbour sighting (12..25 s) and sunlit arch vista (96..110 s)
        // WITHOUT swapping sky domes or flashing curtains.
        val harbourWarm=window(t,11.6f,14.5f,23.2f,26.0f)
        val archWarm=window(t,95.5f,99f,106.5f,112.5f)
        val deep=window(t,146f,156f,160f,168f)

        val l0=skyLightFor(primarySky,t,bolt,deep)
        paint[primarySky].shade(
            l0*(1f+.038f*storm+.14f*harbourWarm+.10f*archWarm),
            l0*(1f+.018f*storm+.04f*harbourWarm-.06f*archWarm),
            l0*(1f-.018f*storm-.10f*harbourWarm-.16f*archWarm),
            1f
        )
        if(secondarySky>=0) {
            val l1=skyLightFor(secondarySky,t,bolt,deep)
            blendPaint[secondarySky].shade(
                l1*(1f+.038f*storm),
                l1*(1f+.018f*storm),
                l1*(1f-.018f*storm),
                blendWeight
            )
        }

        val shaft=sin(.86f*t+.42f*sin(t*2.7f))
        val flash=sin(.91f*t)+.48f*sin(t*2.72f)+.29f*cos(t*4.73f)
        gradeFor(primarySky,storm,dawn,bolt,shaft,flash,archWarm,g0)
        if(secondarySky>=0) {
            gradeFor(secondarySky,storm,dawn,bolt,shaft,flash,archWarm,g1)
            val m=blendWeight
            redLight=g0[0]+(g1[0]-g0[0])*m
            greenLight=g0[1]+(g1[1]-g0[1])*m
            blueLight=g0[2]+(g1[2]-g0[2])*m
            daylight=g0[3]+(g1[3]-g0[3])*m
        } else {
            redLight=g0[0]; greenLight=g0[1]; blueLight=g0[2]; daylight=g0[3]
        }

        // Single continuous sky heading driven directly by g.courseHeading — zero yaw snaps!
        val idleDrift=if(menu).028f*sin(.048f*age) else 0f
        val starDrift=if(flight && t>=2022f) -.024f*(t-2022f)*smoothStep(2022f,2038f,t) else 0f
        val yaw=idleDrift+g.courseHeading+starDrift
        val p0=pitchFor(primarySky,t,g.dive)
        val pitch=if(secondarySky>=0) p0+(pitchFor(secondarySky,t,g.dive)-p0)*blendWeight else p0
        orientation=attitude(yaw,pitch,0f)
        shells[primarySky].pose.setQuaternion(orientation)
        if(secondarySky>=0) blendShells[secondarySky].pose.setQuaternion(orientation)

        val f0=orientation*source[primarySky]
        primarySun=f0.rotateVector(zAxis)
        if(secondarySky>=0) {
            val f1=orientation*source[secondarySky]
            secondarySun=f1.rotateVector(zAxis)
            lightFrame=nlerp(f0,f1,blendWeight)
        } else {
            secondarySun=primarySun
            lightFrame=f0
        }
        sunlight=lightFrame.rotateVector(zAxis)
        sunBloom.update(g,this)

        val crossingBirds=passage.update(g)
        terns.show(crossingBirds)
        if(crossingBirds) {
            terns.pose.setPosition(Vector3(passage.x,passage.y,passage.z))
                .setQuaternion(attitude(passage.yaw,passage.pitch,passage.roll))
                .setScaleVector(Vector3(passage.scale))
            flockRig.terns(passage)
            val light=(.56f+.44f*daylight)*(1f+.16f*weightOf(3))
            plumage.shade(light*redLight,light*greenLight,light*blueLight)
        }
        val layered=mist?.update(g,sky,lightFrame,bolt,lumi.fires,weightOf(3),weightOf(1))==true
        if(discharge.update(t,tStorm,bolt,g.aimX*Game.SLOPE_X,g.aimY*Game.SLOPE_Y,flight && storm>0f)) {
            strike.entity.show(!interrupted)
            val accepted=strike.flush {
                with(discharge) {
                    for(i in x.indices) strike.point(i,x[i],y[i],z[i],
                        DynamicSurface.rgba(red[i],green[i],blue[i]))
                }
            }
            if(!accepted) {
                interrupted=true
                strike.entity.show(false)
            }
        } else {
            interrupted=false
            strike.entity.show(false)
        }
        transit=(transit+dt*if(flight) (1.4f+g.speed*.78f) else .3f)%130f
        val fallback=!layered && flight && t>26f && !g.showReport && sky!=5
        if(fallback || usedBanks) banks.forEachIndexed { n,e ->
            val i=n%13
            val u=(transit+i*10f)%130f
            val shade=sky==2 || sky==0 || sky==6 || sky==7 || sky==8
            val fog=fallback && shade==(n>=13) && u<121f
            if(bankVisible[n]!=fog) {
                e.enabled=fog
                bankVisible[n]=fog
            }
            if(fog) {
                val m=i%5
                val s=if(i%2==0) 1 else -1
                val w=(27f+3f*(i%6))*smoothStep(0f,12f,u)*smoothStep(121f,105f,u)
                val center=m==1 || m==3
                val x=s*(if(center) 6f else 22f)+2f*sin(i+age*.17f)
                val height=when(sky) {
                    3,8->-13.8f
                    4->if(i%2==0)-18f else -12f
                    6,7->if(center)-18.1f else 13.7f
                    else->if(m==3) 13.7f else if(center) -12.8f else -6.2f+2.1f*m
                }
                e.pose.setPosition(Vector3(x,height+g.dive*7.8f+1.33f*cos(i+age*.25f),u-130f))
                    .setScaleVector(Vector3(max(.001f,w)))
            }
        }
        usedBanks=fallback

        // Smooth dawn breaking as we climb off the harbour pier into the canyon pass (24..44 s).
        val red=g.lastHurt*.20f
        val breakCloud=CloudCrossing.rising(t)*.18f
        val impact=window(t,489.34f,489.56f,489.63f,490.88f)*.18f
        val submerge=window(t,1198.5f,1199.95f,1200.15f,1202.8f)*.28f
        val fade=if(flight) max(max(breakCloud,impact),max(submerge,red)) else 0f
        veil.entity.show(fade>.002f)
        if(fade>.002f) {
            val medium=when(fade) {
                red -> CloudCrossing.Medium.HIT
                submerge -> CloudCrossing.Medium.WATER
                impact -> CloudCrossing.Medium.WARM
                else -> CloudCrossing.Medium.COLD
            }
            val accepted=veil.flush {
                crossing.update(t,fade,medium)
                with(crossing) {
                    for(k in x.indices)veil.point(k,x[k],y[k],z[k],color[k])
                }
            }
            if(!accepted)veil.entity.show(false)
        }
    }
}
