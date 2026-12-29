package io.aetherwake.sky.content

import android.util.Log
import android.util.SparseArray
import com.pico.spatial.core.ecs.Entity
import com.pico.spatial.core.math.Quat
import com.pico.spatial.core.math.Vector3
import io.aetherwake.sky.*
import io.aetherwake.sky.GameKind.*
import kotlinx.coroutines.CancellationException
import kotlin.math.*

private val modelNames=GameKind.entries.map {
    when(it) {
        BOLT, FIREBALL, BURST, WAKE, BEAM->null // emitted directly by LightField
        else->it.name.lowercase()
    }
}
private val GameObject.hasModel get() = modelNames[kind.ordinal]!=null
private fun GameObject.model(far:Boolean):String = when(kind) {
    DRAGON->"dragon"
    DEBRIS->if(slot%3==1)"wreck_rib" else "wreck_plate"
    ISLAND->if(slot%4==1) { if(far)"beacon_far" else "beacon" } else if(far)"island_far" else "island"
    WHALE->if(slot==0) "whale" else "whale_far"
    SHIP->if(far)"dreadnought_far" else "dreadnought"
    CINDER->if(far)"cinder_far" else "cinder"
    JELLY->if(far)"jelly_far" else "jelly"
    RUIN->if(far)"ruin_far" else "ruin"
    ICE->if(far)"ice_far" else "ice"
    else->checkNotNull(modelNames[kind.ordinal])
}
private fun GameKind.hasMistEnvelope():Boolean = when(this) {
    WHALE,SHIP,DRONE,ISLAND,ARCH,ICE,RUIN,JELLY,RAY,ECLIPSE,CINDER->true
    else->false
}
private fun GameKind.appearDuration():Float = when(this) {
    DRONE,JELLY->.32f
    else->.55f
}
private const val FADE_OUT_DURATION=.45f
private const val APPEAR_MIST_RANGE=135f
private const val EXIT_MIST_RANGE=140f

private fun hasExplosionNear(
    objects:List<GameObject>,dt:Float,x:Float,y:Float,z:Float,size:Float
):Boolean {
    val maxAge=min(dt,.25f)+.04f
    val radius=max(4f,size*.75f)
    val r2=radius*radius
    for(i in objects.indices) {
        val e=objects[i]
        val k=e.kind
        if((k==BURST || k==DEBRIS || k==BOW || k==STERN) && e.age>=0f && e.age<=maxAge) {
            val dx=e.x-x
            val dy=e.y-y
            val dz=e.z-z
            if(dx*dx+dy*dy+dz*dz<=r2)return true
        }
    }
    return false
}

/** The retention pass and the drawing pass share the same projected sockets and split. */
internal class ChainChord {
    var sourceIndex=0
    private var sx=0f
    private var sy=0f
    private var sz=0f
    private var ex=0f
    private var ey=0f
    private var ez=0f
    var length=0f
        private set
    var count=1
        private set
    var eyeYaw=0f
    var eyePitch=0f

    fun project(o:GameObject,skyEnvelope:SkyEnvelope?,viewerX:Float,viewerY:Float,viewerZ:Float) {
        val endAlpha=skyEnvelope?.alpha(o) ?: 1f
        val startAlpha=skyEnvelope?.chainStartAlpha(o,endAlpha) ?: 1f
        sx=skyCoordinate(viewerX,o.x,startAlpha)
        sy=skyCoordinate(viewerY,o.y,startAlpha)
        sz=skyCoordinate(viewerZ,o.z,startAlpha)
        ex=skyCoordinate(viewerX,o.x2,endAlpha)
        ey=skyCoordinate(viewerY,o.y2,endAlpha)
        ez=skyCoordinate(viewerZ,o.z2,endAlpha)
        val dx=ex-sx
        val dy=ey-sy
        val dz=ez-sz
        length=sqrt(dx*dx+dy*dy+dz*dz)
        count=ChainCatenary.segmentCount(length)
    }

    fun actorId(id:Int,seg:Int)=if(count==1)id else -100_000-id*ChainCatenary.MAX_SEGMENTS-seg

    fun sample(u:Float,o:GameObject,time:Float,out:FloatArray) =
        ChainCatenary.samplePoint(u,sx,sy,sz,ex,ey,ez,length,time,o.slot,o.progress,out)

    // Ease the collar back to the dorsal rig as the released link leaves the socket.
    fun engagement(pin:GameObject,line:GameObject):Float {
        val dx=pin.x-line.x2
        val dy=pin.y-line.y2
        val dz=pin.z-line.z2
        return smoothStep(.25f*pin.size*pin.size,0f,dx*dx+dy*dy+dz*dz)
    }
}

/** Preserve the first wake per wing even if the effect has a delayed start.
 * Only modeled subjects of nonnegative age can retain a pooled actor. */
internal inline fun retainActors(
    objects:List<GameObject>,wakes:Array<GameObject?>,
    chords:MutableList<ChainChord> = ArrayList(),skyEnvelope:SkyEnvelope?=null,
    viewerX:Float=0f,viewerY:Float=0f,viewerZ:Float=0f,retain:(Int)->Unit
):Int {
    wakes.fill(null)
    var chainIndex=0
    for(i in objects.indices) {
        val o=objects[i]
        if(o.kind==WAKE && o.slot in wakes.indices && wakes[o.slot]==null)wakes[o.slot]=o
        if(o.age<0f || !o.hasModel)continue
        if(o.kind==CHAIN) {
            if(chainIndex==chords.size)chords.add(ChainChord())
            val chord=chords[chainIndex++]
            chord.sourceIndex=i
            chord.project(o,skyEnvelope,viewerX,viewerY,viewerZ)
            for(seg in 0 until chord.count)retain(chord.actorId(o.id,seg))
        } else retain(o.id)
    }
    return chainIndex
}

/** The calibration is a reference frame. Movement remains in metres, even on the eye pass. */
internal class FlightWorld private constructor(val stage:Entity,private val debuggable:Boolean) {
    val listener=ListeningPoint()
    val sweep=SweepAim()
    private val forward=Vector3(0f,0f,-1f)
    private val origin=stage.node("FlightOrigin")
    private val scene=origin.node("Flight")
    private val silkView=Pennant.View()
    private val sunlight=Relighting(scene)
    private val air=AerialLight()
    private val irradiance=SkyIrradiance(stage)
    private var heading=Quat(yAxis,0f)
    var recoveryPose=RecoveryPose()
        private set
    private val templates=mutableMapOf<String,Entity>()
    // Procedural meshes, materials and atlases can be created before their
    // enclosing sky or light helper finishes construction. Own each immediately.
    private val scenery=FlightResources()
    private val pools=mutableMapOf<String,MutableList<Actor>>()
    private val active=SparseArray<Actor>()
    // Chords follow the order of live lines in g.objects. Reuse the previous knot as
    // the next section's start so each join is sampled once and is bit-identical.
    private val chainChords=MutableList(12) { ChainChord() }
    private val chainPoint=FloatArray(3)
    private val chainTwists=Array(ChainCatenary.MAX_SEGMENTS) { Quat(yAxis,it*.7854f) }
    private val dorsalLines=arrayOfNulls<ChainChord>(5)
    private val fading=ArrayList<Actor>(16)
    private var hasLastFrame=false
    private var lastDrawTime=0f
    private val wingWakes=arrayOfNulls<GameObject>(2)
    private val wingOffsets=arrayOf(Vector3(-.058f,-.026f,-.015f),Vector3(.058f,-.026f,-.015f))
    private val targetModes=listOf("mark","focus","lock","ice_lock")
    private val markers=mutableListOf<Entity>()
    private val markerMode=mutableListOf<Int>()
    private val markerPoses=mutableListOf<SightPose>()
    private val markerPoseBuf=FloatArray(7)
    private val skyEnvelope=SkyEnvelope()
    private var viewerX=0f
    private var viewerY=0f
    private var viewerZ=0f
    private val reticlePose=SightPose()
    private var reticleDepth=SweepAim.MARK_DEPTH
    private val titlePosition=Vector3(-1.24f,.171f,-2.37f)
    private val galleryPosition=Vector3(-1.342f,.031f,-2.48f)
    private val pausePosition=Vector3(-.67f,.031f,-2.32f)
    private var menuPosition:Vector3?=null
    private var usedMarkers=0
    private var motion=FlightMotion()
    private lateinit var atmosphere:SkyPassage
    private lateinit var lights:LightField
    private var iceWater:IceWater?=null
    private lateinit var reticle:Entity
    private lateinit var menu:Entity
    private lateinit var hud:Entity
    private lateinit var deck:Entity
    var browsing=false
    private var closed=false
    private var calibrated=false
    private var originHeight=0f
    private var originPos=Vector3(0f,0f,0f)
    private val posture=PostureHeight()
    private val eyeFilter=EyeAimFilter()
    private val deckGaze=DeckGazeTracker()
    private val rayBuf=FloatArray(2)
    private var lastEyePosX=0f
    private var lastEyePosY=0f
    private var lastEyePosZ=0f
    private var lastEyeDirX=0f
    private var lastEyeDirY=0f
    private var lastEyeDirZ=-1f
    private var hasLastEyeRay=false
    val panelsAttached get() = !closed && ::menu.isInitialized
    private var clock=0f
    var aimX=0f
        private set
    var aimY=0f
        private set
    var eyeActive=false
        private set
    var lookingDown=false
        private set
    val deckGazeU get() = deckGaze.u
    val deckGazeV get() = deckGaze.v
    val deckGazeOnBar get() = deckGaze.gazeOnBar
    val deckGazeVisible get() = deckGaze.gazeVisible
    val deckHoveredSlot get() = deckGaze.hoveredSlot
    val downstroke get() = motion.impulse

    fun preview(position:Vector3,orientation:Quat) {
        // Some runtimes first publish a valid rotation in a temporary
        // floor frame. Follow that origin change, never normal head motion.
        if(!calibrated || abs(stage.convertPositionFrom(position,null).y-originHeight)>.4f)
            follow(position,orientation,true)
    }

    fun follow(
        position:Vector3,
        orientation:Quat,
        recenter:Boolean=false,
        dt:Float=0f,
        inMenu:Boolean=false,
        eyePos:Vector3?=null,
        eyeRot:Quat?=null,
        eyeTimestamp:Long=0L,
        useEye:Boolean=false
    ) {
        val headStage=stage.convertPositionFrom(position,null)
        if(!calibrated||recenter) {
            val gaze=stage.convertRotationFrom(orientation,null).rotateVector(forward)
            val yaw=atan2(-gaze.x,-gaze.z)
            originPos=headStage
            originHeight=headStage.y
            posture.reset(headStage.y)
            eyeFilter.reset()
            deckGaze.reset()
            hasLastEyeRay=false
            heading=Quat(yAxis,yaw)
            recoveryPose=RecoveryPose(originPos+heading.rotateVector(Vector3(0f,0f,-2.32f)),heading)
            origin.pose.setPosition(originPos).setQuaternion(heading)
            silkView.center(position,stage.convertRotationTo(heading,null))
            if(!calibrated)menu.show(true)
            calibrated=true
            if(debuggable)Log.i(TAG,"Flight origin $originPos yaw=$yaw")
        } else {
            val dy=posture.update(dt,headStage.y,inMenu)
            if(dy!=0f) {
                originPos=Vector3(originPos.x,posture.originY,originPos.z)
                originHeight=posture.originY
                recoveryPose=RecoveryPose(originPos+heading.rotateVector(Vector3(0f,0f,-2.32f)),heading)
                origin.pose.setPosition(originPos)
            }
        }
        silkView.follow(position)
        val local=origin.convertRotationFrom(orientation,null)
        val eye=origin.convertPositionFrom(position,null)
        viewerX=eye.x
        viewerY=eye.y
        viewerZ=eye.z
        sweep.eye(eye.x,eye.y,eye.z)
        listener.move(eye.x,eye.y,eye.z,local.x,local.y,local.z,local.w)
        val v=local.rotateVector(forward)
        val headX:Float
        val headY:Float
        if(projectRayToAim(eye.x,eye.y,eye.z,v.x,v.y,v.z,rayBuf,reticleDepth)) {
            headX=rayBuf[0]
            headY=rayBuf[1]
        } else {
            headX=(v.x/max(.2f,-v.z)/Game.SLOPE_X).coerceIn(-MAX_AIM,MAX_AIM)
            headY=(v.y/max(.2f,-v.z)/Game.SLOPE_Y).coerceIn(-MAX_AIM,MAX_AIM)
        }
        if(useEye) {
            val validEye=eyePos!=null && eyeRot!=null && eyeTimestamp>0L &&
                eyeRot.isFinite() && eyeRot.length()>.9f &&
                eyePos.x.isFinite() && eyePos.y.isFinite() && eyePos.z.isFinite()
            if(validEye) {
                val ePos=origin.convertPositionFrom(eyePos,null)
                val eDir=origin.convertRotationFrom(eyeRot,null).rotateVector(forward)
                lastEyePosX=ePos.x; lastEyePosY=ePos.y; lastEyePosZ=ePos.z
                lastEyeDirX=eDir.x; lastEyeDirY=eDir.y; lastEyeDirZ=eDir.z
                hasLastEyeRay=true
                val hit=projectRayToAim(ePos.x,ePos.y,ePos.z,eDir.x,eDir.y,eDir.z,rayBuf,reticleDepth)
                eyeFilter.update(dt,rayBuf[0],rayBuf[1],hit,eyeTimestamp)
            } else {
                eyeFilter.update(dt,0f,0f,false,0L)
            }
        } else {
            eyeFilter.reset()
            hasLastEyeRay=false
        }
        eyeActive=useEye && eyeFilter.active
        val useEyeRay=eyeActive && hasLastEyeRay
        deckGaze.update(
            dt,inMenu,
            eye.x,eye.y,eye.z,v.x,v.y,v.z,
            useEyeRay,
            lastEyePosX,lastEyePosY,lastEyePosZ,
            lastEyeDirX,lastEyeDirY,lastEyeDirZ
        )
        lookingDown=deckGaze.lookingDown
        if(eyeActive) {
            aimX=eyeFilter.x
            aimY=eyeFilter.y
        } else {
            aimX=headX
            aimY=headY
        }
    }

    fun attachPanels(main:Entity,status:Entity,controls:Entity,dpInMetres:Float) {
        fun place(e:Entity,x:Float,y:Float,z:Float,width:Float,dp:Float) {
            check(origin.addChild(e)) { "Cannot attach flight panel" }
            e.pose.setPosition(Vector3(x,y,z)).setScaleVector(Vector3(width/(dp*dpInMetres)))
        }
        menuPosition=null
        menu=main;hud=status;deck=controls
        menu.enabled=false
        place(main,-1.24f,.171f,-2.37f,1.23f,640f)
        place(status,0f,SweepAim.RISE,-SweepAim.DEPTH,SweepAim.WIDTH,SweepAim.WIDTH_DP.toFloat())
        place(controls,DeckBar.CENTER_X,DeckBar.CENTER_Y,DeckBar.CENTER_Z,DeckBar.WIDTH_M,DeckBar.WIDTH_DP.toFloat())
        deck.pose.setQuaternion(Quat(xAxis,DeckBar.PITCH_RAD))
        hud.enabled=false
        deck.enabled=false
    }

    private suspend fun load(path:String):Entity {
        val model=Entity.loadSuspend("asset://$path.glb")
        if(closed) {
            withRollback({ if(model.valid)model.destroy() }) { throw CancellationException() }
        }
        return model
    }
    suspend fun prepare() {
        // Reveal the very same 3-D horizon on which the pilot will launch.
        // It stays in place while the heavier meshes and probes are decoded.
        val first=SkyPassage.horizons.first()
        templates[first]=load("air/$first")
        val blueHour=scene.node(first).apply {
            instance(first,this)
            pose.setScaleVector(Vector3(410f)).setQuaternion(attitude(0f,.035f,0f))
        }
        for(name in listOf("dragon","wing_l","wing_r","whale","whale_far","island","drone",
                           "dreadnought","bow","stern","beacon","arch","dreadnought_far","beacon_far","island_far")) templates[name]=load("flight/$name")
        for(name in SkyPassage.horizons.drop(1)) templates[name]=load("air/$name")
        for(name in listOf("sight","chain","chain_haul","chain_loose","core","cover",
                           "anchor","turret","wreck_plate","wreck_rib","missile","wound","mark","lock","focus","ice_lock",
                           "cirrus","squall","terns","jetty","landing","roost","underpier")) templates[name]=load("air/$name")
        for(name in listOf("ice","ruin","jelly","cinder","ray","eclipse","eclipse_wheel",
                           "ice_far","ruin_far","jelly_far","cinder_far"))
            templates[name]=load("abyss/$name")
        irradiance.prepare()
        irradiance.prepareWater()
        if(closed)throw CancellationException()
        sunlight.prepare()
        reticle=instance("sight",scene).also { it.enabled=false }
        atmosphere=SkyPassage(scene,::instance,blueHour,scenery)
        lights=LightField(scene,scenery)
        iceWater=IceWater.load(scene,scenery)
        // Skin enumeration requires an attached, enabled clone. Validate every
        // rig before launch and keep the validated actors for the first spawn.
        for(key in listOf("dragon","whale","whale_far","wound","dreadnought","island","drone",
                          "jelly","jelly_far","ray")) {
            createActor(key,hidden=true)
        }
        preparedStages++
        if(debuggable)Log.i(TAG,"Loaded ${templates.size} models, flight rig, 96 Hz silk and ${SkyPassage.horizons.size} skies")
    }
    private fun instance(key:String,parent:Entity):Entity {
        val e=checkNotNull(templates.getValue(key).clone(Entity.CloneOptions(true,false))) {key}
        return withRollback({ if(e.valid)e.destroy() }) {
            check(parent.addChild(e)) { "Cannot attach $key" }
            sunlight.dress(e,key)
            e
        }
    }

    private fun createActor(key:String,hidden:Boolean=false):Actor = sunlight.binding {
        FlightResources.acquire { rollback ->
            val root=rollback.own(scene.node(key)) { if(it.valid)it.destroy() }
            val actor=Actor(key,root,rollback)
            if(hidden)actor.visible(false)
            pools.getOrPut(key){mutableListOf()}.add(actor)
            actor
        }
    }

    private inner class Actor(val key:String,val root:Entity,rollback:FlightResources) {
        var inUse=false
        var retained=false
        var fadingOut=false
            private set
        var spawnedInFlight=false
            private set
        var actorAge=0f
            private set
        private var fadeTime=0f
        private var lastAppear=1f
        var lastKind=DRAGON
            private set
        private var lastSlot=0
        var lastSize=1f
            private set
        var lastX=0f
            private set
        var lastY=0f
            private set
        var lastZ=0f
            private set
        private var lastYaw=0f
        private var lastPitch=0f
        private var lastRoll=0f
        private var lastTrail=0f
        private var lastSkyAlpha=1f
        private var vx=0f
        private var vy=0f
        private var vz=0f
        var hasLastPos=false
            private set
        private var hasVelocity=false
        private var lastObject:GameObject?=null
        private var shown=true
        private val position=VectorState()
        private val angles=VectorState()
        private val scaling=VectorState()
        private val spin=if(key=="eclipse")VectorState() else null
        private var rotation=Quat(yAxis,0f)
        fun visible(on:Boolean) {
            if(shown==on)return
            root.enabled=on
            shown=on
            invalidatePose()
        }
        val distant=key.endsWith("_far")
        private val transform=root.pose
        private val visual=instance(key,root)
        private val colored=if(key=="dragon")null else Pigment(visual,when(key){
            "whale","wound"->1.204f
            "whale_far"->1.369f
            "island","arch","ruin","beacon","island_far","beacon_far","ruin_far"->1.22f
            "dreadnought","dreadnought_far","bow","stern"->1.46f
            "drone"->1.72f
            "chain","chain_haul","chain_loose"->1.47f
            "missile","turret","core","cover","anchor","wreck_plate","wreck_rib"->1.41f
            "ice","ice_far"->1.39f
            "jelly","jelly_far","ray"->1.77f
            "eclipse","eclipse_wheel"->1.61f
            "cinder","cinder_far"->1.18f
            else->1f
        },key,if(key=="ruin")irradiance.ripples else emptyList())
        private val wheel=if(key=="eclipse")instance("eclipse_wheel",root) else null
        private val rotor=wheel?.let { Pigment(it,1.61f,"eclipse_wheel") }
        private val dragon=key=="dragon"
        private val greatWhale=key=="whale" || key=="wound"
        private val cetacean=greatWhale || key=="whale_far"
        private val rigKey=if(key=="jelly_far")"jelly" else key
        private val rig=if(dragon || cetacean || rigKey=="jelly" || key=="ray" || key=="drone")
            CreatureRig(visual,rigKey) else null
        private val silk=if(dragon)rollback.own(Pennant.create(root),Pennant::close) else null
        private val wings=if(dragon) List(2) { i ->
            val name=if(i==0)"wing_l" else "wing_r"
            val e=instance(name,root)
            e.pose.setPosition(wingOffsets[i])
            CreatureRig(e,name)
        } else emptyList()
        private var rigTime=-1f

        private fun invalidatePose() {
            position.invalidate()
            angles.invalidate()
            scaling.invalidate()
            spin?.invalidate()
            rig?.resetPose()
            for(wing in wings)wing.resetPose()
            silk?.invalidate()
        }

        private fun place(x:Float,y:Float,z:Float) {
            position.write(x,y,z) { transform.setPosition(Vector3(x,y,z)) }
        }

        fun activate(inFlightSpawn:Boolean,kind:GameKind,inheritFrom:Actor?=null) {
            inUse=true
            fadingOut=false
            fadeTime=0f
            lastObject=null
            lastKind=kind
            if(inheritFrom!=null) {
                spawnedInFlight=inheritFrom.spawnedInFlight
                actorAge=inheritFrom.actorAge
                lastAppear=inheritFrom.lastAppear
                lastSlot=inheritFrom.lastSlot
                lastSize=inheritFrom.lastSize
                lastX=inheritFrom.lastX
                lastY=inheritFrom.lastY
                lastZ=inheritFrom.lastZ
                lastYaw=inheritFrom.lastYaw
                lastPitch=inheritFrom.lastPitch
                lastRoll=inheritFrom.lastRoll
                lastTrail=inheritFrom.lastTrail
                lastSkyAlpha=inheritFrom.lastSkyAlpha
                vx=inheritFrom.vx
                vy=inheritFrom.vy
                vz=inheritFrom.vz
                hasLastPos=inheritFrom.hasLastPos
                hasVelocity=inheritFrom.hasVelocity
            } else {
                spawnedInFlight=inFlightSpawn
                actorAge=0f
                lastAppear=if(inFlightSpawn)0f else 1f
                hasLastPos=false
                hasVelocity=false
                vx=0f
                vy=0f
                vz=0f
            }
        }

        fun wasExpired():Boolean =
            lastObject?.let { it.expired || it.fastenedTo?.expired==true }==true

        fun beginFadeOut() {
            fadingOut=true
            fadeTime=0f
            lastObject=null
            visible(true)
        }

        fun updateChain(o:GameObject,time:Float,seg:Int,count:Int,
                        x:Float,y:Float,z:Float,dx:Float,dy:Float,dz:Float,segLen:Float) {
            val midZ=z+dz*.5f
            place(x+dx*.5f,y+dy*.5f,midZ)
            angles.write(dx,dy,dz,seg.toFloat()) {
                // Rotate local +Y onto the tangent, then compose the link twist in
                // local space. Expand the product to avoid temporary axes and quats.
                val horizontal=sqrt(dx*dx+dz*dz)
                val half=.5f*atan2(horizontal,dy)
                val s=sin(half)
                val c=cos(half)
                val qx=if(horizontal==0f)s else dz/horizontal*s
                val qz=if(horizontal==0f)0f else -dx/horizontal*s
                val twist=chainTwists[seg]
                transform.setQuaternion(Quat(qx*twist.w-qz*twist.y,c*twist.y,
                    qz*twist.w+qx*twist.y,c*twist.w))
            }
            // Each GLB spans [-.5, .5] on Y. Overlap only the crowns of adjacent sections.
            val span=ChainCatenary.segmentSpan(key,segLen,o.size>=.5f)
            val height=if(count==1)segLen else segLen*1.028f
            scaling.write(span,height,span) { transform.setScaleVector(Vector3(span,height,span)) }
            colored?.shade(.78f+.22f*atmosphere.redLight,.78f+.22f*atmosphere.greenLight,
                .78f+.22f*atmosphere.blueLight)
            colored?.haze(max(0f,-midZ),atmosphere,time,o.slot)
        }

        fun update(o:GameObject,g:Game,dt:Float) {
            val size=o.size
            lastObject=o
            lastKind=o.kind
            lastSkyAlpha=skyEnvelope.alpha(o)
            actorAge+=dt
            val y=when {
                dragon -> o.y+motion.heave
                o.kind==ICE && iceWater!=null -> GameIceSurface.height(o,g.dive)
                else -> o.y
            }
            var yaw=o.yaw
            var pitch=if(dragon) o.pitch+motion.nod else o.pitch
            if(o.kind==ANCHOR && !o.targetable && o.slot in dorsalLines.indices) {
                val line=dorsalLines[o.slot]
                if(line!=null) {
                    val pull=line.engagement(o,g.objects[line.sourceIndex])
                    val turn=line.eyeYaw-yaw
                    yaw+=pull*atan2(sin(turn),cos(turn))
                    pitch+=pull*(line.eyePitch-pitch)
                }
            }
            if(hasLastPos && dt>1e-4f) {
                val instVx=((o.x-lastX)/dt).coerceIn(-90f,90f)
                val instVy=((y-lastY)/dt).coerceIn(-60f,60f)
                val instVz=((o.z-lastZ)/dt).coerceIn(-90f,120f)
                if(hasVelocity) {
                    vx+=(instVx-vx)*.45f
                    vy+=(instVy-vy)*.45f
                    vz+=(instVz-vz)*.45f
                } else {
                    vx=instVx; vy=instVy; vz=instVz
                    hasVelocity=true
                }
            }
            lastSlot=o.slot
            lastSize=size
            lastX=o.x; lastY=y; lastZ=o.z
            lastYaw=yaw; lastPitch=pitch; lastRoll=o.roll
            lastTrail=o.trail
            hasLastPos=true
            val appear=if(spawnedInFlight && o.kind.hasMistEnvelope() && o.z< -95f) {
                smoothStep(0f,o.kind.appearDuration(),actorAge)
            } else 1f
            lastAppear=appear
            // Haze follows the physical track. Project only at the final pose write.
            val extraHaze=(1f-appear)*APPEAR_MIST_RANGE
            renderSubject(o.kind,o.slot,size,o.x,y,o.z,yaw,pitch,o.roll,o.flash,o.trail,
                lastSkyAlpha,extraHaze,appear,g,dt)
        }

        fun updateFadeOut(g:Game,dt:Float):Boolean {
            fadeTime+=dt
            if(fadeTime>=FADE_OUT_DURATION)return false
            if(dt>0f) {
                lastX+=vx*dt
                lastY+=vy*dt
                lastZ+=vz*dt
            }
            if(lastX*lastX+lastY*lastY+lastZ*lastZ<2.25f)return false
            val fadeOut=1f-smoothStep(0f,FADE_OUT_DURATION,fadeTime)
            val envelope=fadeOut*lastAppear
            // A departing escort keeps its last group projection as it drifts into the mist.
            val alpha=min(lastSkyAlpha,skyEnvelope.fadeAlpha(lastKind,lastSlot,lastSize,lastX,lastY,lastZ))
            val extraHaze=(1f-fadeOut)*EXIT_MIST_RANGE+(1f-lastAppear)*APPEAR_MIST_RANGE
            renderSubject(lastKind,lastSlot,lastSize,lastX,lastY,lastZ,lastYaw,lastPitch,lastRoll,
                0f,lastTrail,alpha,extraHaze,envelope,g,dt)
            return true
        }

        private fun renderSubject(
            kind:GameKind,slot:Int,size:Float,
            x:Float,y:Float,z:Float,yaw:Float,pitch:Float,roll:Float,
            amber:Float,trail:Float,skyAlpha:Float,extraHaze:Float,envelope:Float,
            g:Game,dt:Float
        ) {
            val k=when(kind) {
                DRAGON,ISLAND,SHIP,BOW,STERN,DRONE,WHALE,ARCH,ICE,RUIN,JELLY,RAY,ECLIPSE,CINDER->.5f*size
                else->size
            }
            if(wheel!=null)spin!!.write(0f,0f,1f,trail) { wheel.pose.setQuaternion(Quat(zAxis,trail)) }
            val t=g.time
            val modelLight=atmosphere.daylight
            val light=if(kind==TURRET || kind==CORE || kind==COVER || kind==ANCHOR) 1f
                else if(kind==SHIP || kind==BOW || kind==STERN || kind==DEBRIS) .78f+.22f*modelLight
                else modelLight
            val scale=max(.001f,k*skyAlpha)
            place(skyCoordinate(viewerX,x,skyAlpha),skyCoordinate(viewerY,y,skyAlpha),
                skyCoordinate(viewerZ,z,skyAlpha))
            angles.write(yaw,pitch,roll) {
                rotation=attitude(yaw,pitch,roll)
                transform.setQuaternion(rotation)
            }
            scaling.write(scale,scale,scale) { transform.setScaleVector(Vector3(scale)) }
            val tone=if(g.harbourPass && !dragon) .738f else if(cetacean)max(light,.99f) else light
            val marine=if(cetacean && atmosphere.horizon!=8).33f+.67f*g.storm else 0f
            // A close-up sees the cornea dozens of metres ahead of the
            // centre of the skull. Scale the haze to that surface and keep
            // the sky reflection readable when the head spans the horizon.
            val range=when(key) {
                "whale" -> max(0f,-z-.112f*size)*.43f
                "wound" -> max(0f,-z)*.43f
                else -> max(0f,-z-size*.13f)
            }
            val hazeRange=range+extraHaze
            val depth=smoothStep(4f,117f,hazeRange)
            val ridge=kind==ISLAND || kind==ARCH || kind==ICE ||
                (kind==RUIN && atmosphere.horizon!=5)
            if(ridge) {
                val sun=atmosphere.sunlight
                air.sample(x,y,z-extraHaze,size,sun.x,sun.y,sun.z,t,atmosphere.horizon)
            }
            val attenuation=when(kind) {
                RUIN -> if(atmosphere.horizon==5) {
                    // Passing shafts illuminate one face of a tower at a time.
                    val shaft=sin(.86f*t+.089f*x+.123f*z)
                    (1.237f+.296f*shaft)*(1f-.796f*depth)
                } else air.exposure
                ISLAND,ARCH,ICE -> air.exposure
                CINDER -> 1f-.54f*depth
                SHIP,BOW,STERN -> 1f-.334f*depth
                JELLY,RAY -> 1f-.58f*depth
                else -> if(envelope<1f) 1f-.55f*(1f-envelope)*depth else 1f
            }
            val reflected=tone*attenuation
            val tintR=reflected*atmosphere.redLight*(1+.024f*marine)+amber*1.14f
            val tintG=reflected*atmosphere.greenLight*(1-.119f*marine)+amber*.25f
            val tintB=reflected*atmosphere.blueLight*(1-.006f*marine)+amber*.076f
            colored?.shade(tintR,tintG,tintB)
            colored?.haze(hazeRange,atmosphere,t,slot,if(ridge)air else null)
            rotor?.shade(tintR,tintG,tintB)
            rotor?.haze(hazeRange,atmosphere,t,slot)
            if(dragon) {
                rig!!.dragon(motion)
                sunlight.orientWings(rotation,silkView,atmosphere,x,y,z,scale)
                for((i,wing) in wings.withIndex()) {
                    val side=2f*i-1f
                    wing.wing(motion,side)
                    sunlight.transmit(i,wing,atmosphere,g,motion.perch)
                    val wake=wingWakes[i]
                    if(wake!=null) {
                        val tip=wing.fingerTip+wingOffsets[i]
                        val global=rotation.rotateVector(tip*k)+Vector3(x,y,z)
                        lights.vapor(global,wake)
                    }
                }
                silk!!.update(dt,motion,rig.scarfKnot,atmosphere,g.storm,g.eyePass,
                    silkView,rotation,x,y,z,scale)
            } else if(rig!=null) {
                // Stagger independent secondary motions. Nearby wings and the
                // great eye get a new pose on every rendered frame.
                val cadence=when {
                    greatWhale || z> -13f -> 0f
                    key=="drone" || z> -38f -> .023f
                    else -> .041f
                }
                // A 500 m animal can sweep its flukes through a school of
                // calves. The validated path and the bend must share the
                // story clock, also after jumping from the chapter menu.
                val poseTime=if(!cetacean)clock else if(g.menu)t+g.phaseTime else t
                if(rig.needsPose || poseTime-rigTime>=cadence || rigTime>poseTime) {
                    val local=clock+.761f*slot
                    when(rigKey) {
                        "drone" -> rig.hunter(local,roll)
                        "ray" -> rig.manta(local,roll)
                        "jelly" -> rig.jelly(local)
                        "whale","wound" -> rig.whale(.53f*poseTime,roll,t,if(g.menu)g.phaseTime else -1f)
                        else -> rig.whale(poseTime+3.38f*slot,roll,t)
                    }
                    rigTime=poseTime
                }
            }
        }
        fun release() {
            visible(false)
            rigTime=-1f
            inUse=false
            fadingOut=false
            spawnedInFlight=false
            actorAge=0f
            fadeTime=0f
            lastAppear=1f
            hasLastPos=false
            hasVelocity=false
            lastObject=null
        }
        fun rewind() {
            silk?.reset()
            rigTime=-1f
        }
        fun close() {
            lastObject=null
            invalidatePose()
            silk?.close()
        }
    }

    // Each slot can switch between four separate marker entities.
    private class SightPose {
        private val position=VectorState()
        private val angles=VectorState()
        private val scaling=VectorState()
        fun invalidate() {
            position.invalidate()
            angles.invalidate()
            scaling.invalidate()
        }
        fun place(entity:Entity,x:Float,y:Float,z:Float,yaw:Float,pitch:Float,scale:Float) {
            position.write(x,y,z) { entity.pose.setPosition(Vector3(x,y,z)) }
            angles.write(yaw,pitch,0f) { entity.pose.setQuaternion(attitude(yaw,pitch,0f)) }
            scaling.write(scale,scale,scale) { entity.pose.setScaleVector(Vector3(scale)) }
        }
    }

    // Preserve the GLBs' native opaque unlit material and normal depth writes.
    private fun target(o:GameObject,n:Int,g:Game):Float {
        val modes=targetModes
        val at=n*modes.size
        if(at>=markers.size) {
            val group=FlightResources.acquire { rollback ->
                modes.map { key ->
                    rollback.own(instance(key,scene)) { if(it.valid)it.destroy() }.also {
                        it.enabled=false
                    }
                }
            }
            markers.addAll(group)
            markerMode.add(-1)
            markerPoses.add(SightPose())
        }
        val mode=when {
            o.engaged && atmosphere.horizon==6 -> 3
            o.engaged -> 2
            o.focused -> 1
            else -> 0
        }
        val old=markerMode[n]
        if(old!=mode) {
            markerPoses[n].invalidate()
            if(old>=0)markers[at+old].enabled=false
            markers[at+mode].enabled=true
            markerMode[n]=mode
        }
        val pulse=if(o.focused)1.04f+.055f*sin(11*clock) else 1f
        val hullClear=computeParentHullClearDist(g,o,viewerX,viewerY,viewerZ)
        computeTargetMarkerPose(o.kind,o.x,o.y,o.z,o.size,viewerX,viewerY,viewerZ,pulse,markerPoseBuf,
            maxClearDist=hullClear)
        markerPoses[n].place(markers[at+mode],markerPoseBuf[0],markerPoseBuf[1],markerPoseBuf[2],
            markerPoseBuf[3],markerPoseBuf[4],markerPoseBuf[5])
        return markerPoseBuf[6]
    }

    private fun cancelFading() {
        for(i in fading.indices)fading[i].release()
        fading.clear()
    }

    private fun actorFor(o:GameObject,id:Int,model:String?=null,inFlight:Boolean=false):Actor {
        val previous=active[id]
        val key=model ?: o.model(DetailLevel.distant(o,previous?.distant==true))
        if(previous!=null && previous.key==key)return previous
        val actor=pools[key]?.firstOrNull { !it.inUse } ?: createActor(key)
        actor.activate(previous==null && inFlight && o.kind.hasMistEnvelope(),o.kind,previous)
        previous?.release()
        active.put(id,actor)
        actor.visible(true)
        return actor
    }

    private fun drawChain(o:GameObject,chord:ChainChord,time:Float) {
        chord.sample(0f,o,time,chainPoint)
        for(seg in 0 until chord.count) {
            val x=chainPoint[0]
            val y=chainPoint[1]
            val z=chainPoint[2]
            chord.sample((seg+1f)/chord.count,o,time,chainPoint)
            val dx=chainPoint[0]-x
            val dy=chainPoint[1]-y
            val dz=chainPoint[2]-z
            val segLen=sqrt(dx*dx+dy*dy+dz*dz).coerceAtLeast(.001f)
            val key=ChainCatenary.segmentAsset(segLen,chord.length,o.progress,o.fastenedTo!=null)
            val actor=actorFor(o,chord.actorId(o.id,seg),key)
            actor.updateChain(o,time,seg,chord.count,x,y,z,dx,dy,dz,segLen)
            // The eye's local +Z points back up the last link, after sag and projection.
            if(seg==chord.count-1 && time<GameConvoy.END && o.slot in dorsalLines.indices) {
                chord.eyeYaw=atan2(-dx,-dz)
                chord.eyePitch=atan2(dy,hypot(dx,dz))
                dorsalLines[o.slot]=chord
            }
        }
    }

    fun draw(g:Game,dt:Float,paused:Boolean,head:Vector3?=null) {
        clock+=dt
        val open=paused || g.menu
        val t=g.time
        val timeJump=!hasLastFrame || t<lastDrawTime-.001f || t-lastDrawTime>.65f
        lastDrawTime=t
        hasLastFrame=true
        if(timeJump || g.menu)cancelFading()
        val cinematic=g.cinematic
        menu.show(open)
        if(open) {
            val title=g.phase==GamePhase.TITLE
            // Warm the four harbour tows gradually. No new bindings on a direct chapter start.
            if(title) {
                val target=min(4*ChainCatenary.MAX_SEGMENTS,(g.phaseTime*8f).toInt())
                if((pools["chain_haul"]?.size ?: 0)<target)createActor("chain_haul",hidden=true)
            }
            // Make room for the volume without moving the flight frame.
            val location=when {
                title -> titlePosition
                paused && browsing -> galleryPosition
                else -> pausePosition
            }
            if(menuPosition!==location) {
                menu.pose.setPosition(location)
                menuPosition=location
            }
        } else menuPosition=null
        val clean=if(debuggable)CaptureFlags.cleanMode else CleanMode.OFF
        hud.show(!open && !clean.hideHud)
        deck.show(!open && !clean.hideHud)
        val showReticle=!open && !cinematic && !clean.hideReticle
        reticle.show(showReticle)
        lights.begin(g,dt)
        atmosphere.update(g,dt,lights,head)
        irradiance.update(atmosphere,heading)
        sunlight.update(g,atmosphere,clock,lights.fires)
        val mount=g.dragon
        val rest=when(g.phase) {
            GamePhase.TITLE->1f
            GamePhase.WON,GamePhase.LOST->0f
            else->smoothStep(25.5f,24f,t)
        }
        if(g.phase==GamePhase.WON || g.phase==GamePhase.LOST) {
            // Turn back to the returning pupil without steering at the menu.
            val look=1f-GameKun.blink(t,g.phaseTime)
            motion.rider.watch(Game.DURATION,-.59f-.24f*look,.38f+.22f*look,0f,0f,.36f*look,true)
        } else motion.rider.watch(t,g.aimX,g.aimY,g.charge,g.lastHurt,g.eyePass,g.focused)
        motion.advance(dt,g.speed,g.flap,g.dive,rest,mount.roll,mount.pitch,g.turnIntent)
        val objects=g.objects
        skyEnvelope.update(g,viewerX,viewerY,viewerZ)
        val chainCount=retainActors(objects,wingWakes,chainChords,skyEnvelope,viewerX,viewerY,viewerZ) { id ->
            active[id]?.retained=true
        }
        // Drop the old representation before borrowing its actors for a split or merge.
        for(i in active.size()-1 downTo 0) {
            val actor=active.valueAt(i)
            if(actor.retained)actor.retained=false
            else {
                active.removeAt(i)
                // The two scenic tows leave off-screen. Retire the fleet with its chains so
                // the harbour is clear before takeoff, even if the pilot looks to port.
                val leavingFleet=t<GameConvoy.START && (actor.lastKind==WHALE || actor.lastKind==SHIP)
                val canGracefulExit=!open && !timeJump && !leavingFleet && actor.hasLastPos &&
                    actor.lastKind.hasMistEnvelope() && actor.lastZ< -85f && !actor.wasExpired() &&
                    !hasExplosionNear(objects,dt,actor.lastX,actor.lastY,actor.lastZ,actor.lastSize)
                if(canGracefulExit) {
                    actor.beginFadeOut()
                    fading.add(actor)
                } else {
                    actor.release()
                }
            }
        }
        var fi=fading.lastIndex
        while(fi>=0) {
            val fadingActor=fading[fi]
            if(!fadingActor.updateFadeOut(g,dt)) {
                fadingActor.release()
                val last=fading.lastIndex
                if(fi!=last)fading[fi]=fading[last]
                fading.removeAt(last)
            }
            fi--
        }
        dorsalLines.fill(null)
        for(i in 0 until chainCount) {
            val chord=chainChords[i]
            drawChain(objects[chord.sourceIndex],chord,t)
        }
        val inFlight=!open && t>1f && g.chapterTime>.30f
        var marks=0
        var focusedDepth=Float.POSITIVE_INFINITY
        var nearDist=.55f
        var nearDepth=SweepAim.MARK_DEPTH
        for(i in objects.indices) {
            val o=objects[i]
            if(o.age<0f)continue
            if(o.kind!=CHAIN && o.hasModel) {
                actorFor(o,o.id,inFlight=inFlight).update(o,g,dt)
            }
            if((o.targetable || o.engaged) && !open && !cinematic && !clean.hideMarkers &&
                o.z< -1.3f && abs(o.x)<-o.z*1.55f && abs(o.y)<-o.z*1.25f) {
                val markerDepth=target(o,marks++,g)
                if(o.focused) {
                    focusedDepth=min(focusedDepth,markerDepth)
                } else if(!focusedDepth.isFinite()) {
                    val aimDist=hypot(o.nx-g.aimX,o.ny-g.aimY)
                    if(aimDist<nearDist) {
                        nearDist=aimDist
                        nearDepth=markerDepth
                    }
                }
            }
        }
        for(i in marks until usedMarkers) {
            markers[i*targetModes.size+markerMode[i]].enabled=false
            markerMode[i]=-1
        }
        usedMarkers=marks
        val desiredReticleDepth=when {
            focusedDepth.isFinite() -> focusedDepth
            nearDist<.55f -> nearDepth+(SweepAim.MARK_DEPTH-nearDepth)*smoothStep(.20f,.55f,nearDist)
            else -> SweepAim.MARK_DEPTH
        }
        reticleDepth=stepReticleDepth(reticleDepth,desiredReticleDepth,dt,timeJump)
        if(showReticle) {
            val rx=g.aimX*Game.SLOPE_X*reticleDepth
            val ry=g.aimY*Game.SLOPE_Y*reticleDepth
            val rz=-reticleDepth
            val toEyeX=viewerX-rx
            val toEyeY=viewerY-ry
            val toEyeZ=viewerZ-rz
            val rYaw=atan2(toEyeX,max(.001f,toEyeZ))
            val rPitch=-atan2(toEyeY,max(.001f,hypot(toEyeX,toEyeZ)))
            val scale=(if(g.focused).083f else .104f)*(reticleDepth/4f)
            reticlePose.place(reticle,rx,ry,rz,rYaw,rPitch,scale)
        } else reticlePose.invalidate()
        iceWater?.update(g,head)
        lights.weather(g,dt,atmosphere.bolt)
        lights.flush()
    }

    fun clearActors() {
        motion=FlightMotion()
        clock=0f
        viewerX=0f
        viewerY=0f
        viewerZ=0f
        reticleDepth=SweepAim.MARK_DEPTH
        eyeFilter.reset()
        deckGaze.reset()
        hasLastEyeRay=false
        eyeActive=false
        lookingDown=false
        wingWakes.fill(null)
        menuPosition=null
        reticlePose.invalidate()
        markerPoses.forEach { it.invalidate() }
        sunlight.resetPoses()
        pools.values.forEach { it.forEach(Actor::rewind) }
        cancelFading()
        hasLastFrame=false
        for(i in 0 until active.size())active.valueAt(i).release()
        active.clear()
        if(::lights.isInitialized)lights.reset()
    }
    fun close() {
        if(closed)return
        closed=true
        try {
            closeAll(
                { pools.values.flatten().releaseAll(Actor::close) },
                { if(stage.valid)stage.destroy() },
                scenery::close,sunlight::close,irradiance::close,
                { templates.values.releaseAll { if(it.valid)it.destroy() } }
            )
        } finally {
            wingWakes.fill(null)
            templates.clear()
            fading.clear()
            active.clear()
            pools.clear()
        }
    }
    companion object {
        fun create(debuggable:Boolean):FlightWorld {
            val root=Entity()
            return withRollback({ if(root.valid)root.destroy() }) { FlightWorld(root,debuggable) }
        }

        const val TAG="Aetherwake"
        /** Count only stages with their panels, sky, rigs and actor pools ready.
         * The Android launch activity can stay alive after an asset fails. */
        @Volatile var preparedStages=0
            private set
    }
}
