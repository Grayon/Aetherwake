package io.aetherwake.sky.content

import android.content.Context
import io.aetherwake.sky.*
import kotlin.math.*

/** The bank is loaded in this order. Its index and trace label survive writer restarts. */
internal enum class FlightFx(val resource:Int) {
    SHOT(R.raw.fx_shot), HURT(R.raw.fx_hurt), WHALE(R.raw.fx_whale),
    BURST(R.raw.fx_burst), KUN_CHEST(R.raw.fx_kun_chest), KUN_DRAW(R.raw.fx_kun_draw),
    KUN_FIN(R.raw.fx_kun_fin), KUN_SPRAY(R.raw.fx_kun_spray), WIND(R.raw.fx_wind),
    BANK(R.raw.fx_bank), WING(R.raw.fx_wing), RAIN(R.raw.fx_rain),
    THUNDER(R.raw.fx_thunder), BREATH(R.raw.fx_breath), PRISM(R.raw.fx_prism),
    FAN(R.raw.fx_fan), CANNON(R.raw.fx_cannon), FLECK(R.raw.fx_fleck),
    EMBER(R.raw.fx_ember), WINCH(R.raw.fx_winch), CHAIN(R.raw.fx_chain),
    SNAP(R.raw.fx_snap), BOOM(R.raw.fx_boom), ECHO(R.raw.fx_echo),
    DIVE(R.raw.fx_dive), BUBBLES(R.raw.fx_bubbles), ICE(R.raw.fx_ice),
    SUN(R.raw.fx_sun), BEAM(R.raw.fx_beam), ERUPT(R.raw.fx_erupt),
    CHIME(R.raw.fx_chime), LOCK(R.raw.fx_lock), MOTOR(R.raw.fx_motor),
    SALVO2(R.raw.fx_salvo2), SALVO3(R.raw.fx_salvo3), SALVO4(R.raw.fx_salvo4),
    SALVO5(R.raw.fx_salvo5), SALVO6(R.raw.fx_salvo6), SALVO7(R.raw.fx_salvo7),
    SALVO(R.raw.fx_salvo),
    FLECK_ALT(R.raw.fx_fleck_alt),
    BURST_ALT(R.raw.fx_burst_alt), EMBER_ALT(R.raw.fx_ember_alt),
    WING_ALT(R.raw.fx_wing_alt), WING_LIFT(R.raw.fx_wing_lift), CALF(R.raw.fx_calf),
    HARBOUR(R.raw.fx_harbour), NUZZLE(R.raw.fx_nuzzle), SADDLE(R.raw.fx_saddle),
    TAKEOFF(R.raw.fx_takeoff)
}

/** Each family advances only on its own audible events. A new flight starts on
 * the same takes regardless of frame rate or time spent on the title screen. */
internal class FlightTakes {
    private val counts=IntArray(FlightFx.entries.size)
    private val wings=arrayOf(FlightFx.WING, FlightFx.WING_ALT, FlightFx.WING_LIFT,
        FlightFx.WING_ALT, FlightFx.WING, FlightFx.WING_LIFT)

    fun reset() = counts.fill(0)
    fun next(base:FlightFx):FlightFx {
        val i=counts[base.ordinal]++
        if(base==FlightFx.WING)return wings[i % wings.size]
        if(i%2==0)return base
        return when(base) {
            FlightFx.FLECK -> FlightFx.FLECK_ALT
            FlightFx.BURST -> FlightFx.BURST_ALT
            FlightFx.EMBER -> FlightFx.EMBER_ALT
            else -> base
        }
    }
}

/** Two streaming voices share a time line with the flight. A new section is
 * decoded ahead of its entrance. Each previous section has a 1.6 s release. */
internal class FlightAudio private constructor(
    context:Context,private val listener:ListeningPoint,private val resources:FlightResources
) {
    companion object {
        fun open(context:Context,listener:ListeningPoint)=FlightResources.acquire {
            CaptureFlags.refresh(context.applicationContext)
            FlightAudio(context,listener,it)
        }
    }

    private val trace=MixLog.open(context)?.let { resources.own(it,MixLog::close) }
    // Protect loops (4), attack cues and narrative accents (3), then ordinary
    // actions (2). Short secondary impacts (1) can yield if all slots fill.
    private val salvos=arrayOf(FlightFx.SALVO2,FlightFx.SALVO3,FlightFx.SALVO4,
        FlightFx.SALVO5,FlightFx.SALVO6,FlightFx.SALVO7,FlightFx.SALVO)
    private val locks=LockMusic()
    private val takes=FlightTakes()
    private val foley=CreatureFoley()
    private val starts=LockMusic.starts()
    private val tracks=intArrayOf(R.raw.music_port,R.raw.music_sky,R.raw.music_storm,
        R.raw.music_winch,R.raw.music_battery,R.raw.music_core,R.raw.music_inferno,
        R.raw.music_dawn,R.raw.music_pod,R.raw.music_memory,
        R.raw.music_mirror,R.raw.music_frost,R.raw.music_tide,R.raw.music_city,R.raw.music_ray,
        R.raw.music_caldera,R.raw.music_ash,R.raw.music_zenith,R.raw.music_eclipse,R.raw.music_home)
    private val scoreEngine=resources.own(ScoreDecoder.open(context,tracks,starts),FlightScore::close)
    private val pool=resources.own(FlightEffects(context,scoreEngine),FlightEffects::close)
    private val output=AudioOutput()
    private val running get()=output.active
    private var muted=false
    private var frozen=false
    private val mix=FlightMix()
    private var harbour=0
    private var wind=0
    private var rain=0
    private var bubbles=0
    private var motor=0
    private var lastArc=-10f
    private var shotFrame=0
    private var controlTime=1f
    private var elapsedPoints=0f
    private var last=-1f
    private var lastThunder=-30f
    private var lastCannon=-1f
    private var fired=-1
    private var newSortie=true
    private var closed=false
    private val points=Array(32){Point()}
    private var pointSlot=0
    private val brow=GameObject(-1,GameKind.WHALE,0f)

    fun resume() {
        if(!closed)output.resume()
    }
    fun suspendAll() {
        if(closed)return
        if(output.suspendAll()==AudioOutput.Change.PAUSE)pool.pause()
    }
    // Each one-shot keeps its own position for the entire decay, even after
    // its enemy has been removed or the pilot turns away from the explosion.
    private class Point {
        var id=0
        var x=0f
        var y=0f
        var z=0f
        var life=0f
        var level=0f
        var rate=1f
        var gain=0f
        var direction=0
        var anchor:GameObject?=null
        var sample:FlightFx?=null
    }
    // The acoustic centre is halfway along the rotated nose axis. Use the same
    // attachment transform on the first sample and as the whale pitches past us.
    private fun voiceOrigin(whale:GameObject):GameObject {
        brow.attach(whale,0f,0f,-.50f)
        return brow
    }
    private fun point(sample:FlightFx,level:Float,x:Float,y:Float,z:Float,duration:Float,
                      rate:Float=1f,priority:Int=2,anchor:GameObject?=null) {
        if(!running || muted || frozen)return
        val gain=min(1f,level*listener.level(x,y,z))
        val direction=listener.direction(x,y,z)
        val id=pool.play(sample,gain,gain,priority,rate,direction=direction)
        if(id==0)return
        val source=points[pointSlot]
        pointSlot=(pointSlot+1) and points.lastIndex
        source.id=id;source.x=x;source.y=y;source.z=z
        source.gain=gain;source.level=level;source.rate=rate
        source.direction=direction;source.anchor=anchor;source.sample=sample
        source.life=duration/rate+.12f
        trace?.play(pool.name(sample),gain,gain,rate)
    }
    private fun movePoints(g:Game,elapsed:Float) {
        for(p in points) {
            if(p.id==0)continue
            p.life-=elapsed
            if(p.life<=0f) {
                p.id=0;p.anchor=null
                continue
            }
            var live=p.anchor
            // If a render frame caught the snap just before the split, transfer
            // its two layers to the same halves as a frame spanning the split.
            if(live?.kind==GameKind.SHIP && !g.present(live)) {
                live=actor(g,if(p.sample==FlightFx.SNAP)GameKind.BOW else GameKind.STERN)
                p.anchor=live
            }
            if(live!=null && !live.expired) {
                val at=if(p.sample==FlightFx.WHALE)voiceOrigin(live) else live
                p.x=at.x;p.y=at.y;p.z=at.z
            }
            val direction=listener.direction(p.x,p.y,p.z)
            val gain=min(1f,p.level*listener.level(p.x,p.y,p.z))
            if(direction==p.direction && abs(gain-p.gain)<.001f)continue
            p.direction=direction;p.gain=gain
            pool.change(p.id,gain,gain,p.rate,direction)
        }
    }
    private fun play(note:LockMusic.Note,side:Float,source:GameObject?=null) {
        val sample=when(note.sound) {
            LockMusic.Sound.PRISM->FlightFx.PRISM
            LockMusic.Sound.FULL->FlightFx.LOCK
            LockMusic.Sound.FAN->FlightFx.FAN
            LockMusic.Sound.FLECK->takes.next(FlightFx.FLECK)
            LockMusic.Sound.BURST->takes.next(FlightFx.BURST)
            LockMusic.Sound.EMBER->takes.next(FlightFx.EMBER)
        }
        // The scripted hull boom already carries the full low-frequency blast.
        // Keep both halves audible as quieter, independently positioned fractures.
        val presence=1.65f
        val level=min(1f,presence*when(source?.kind) {
            GameKind.BOW,GameKind.STERN -> note.level*.62f
            else -> note.level
        })
        if(source==null)play(sample,level,side,note.rate,note.priority)
        else {
            val life=when(note.sound) {
                LockMusic.Sound.BURST->2.24f
                LockMusic.Sound.EMBER->.50f
                else->.152f
            }
            val half=if(source.kind==GameKind.BOW || source.kind==GameKind.STERN)source else null
            point(sample,level,source.x,source.y,source.z,life,note.rate,note.priority,half)
        }
    }
    private fun play(sample:FlightFx,level:Float,pan:Float=0f,rate:Float=1f,priority:Int=2) {
        if(!running||muted||frozen)return
        val x=pan.coerceIn(-1f,1f)*.8f
        val left=min(1f,level*sqrt(1-x))
        val right=min(1f,level*sqrt(1+x))
        val pitch=rate.coerceIn(.5f,2f)
        val id=pool.play(sample,left,right,priority,pitch)
        if(id!=0)trace?.play(pool.name(sample),left,right,pitch)
    }
    fun cue(cue:GameCue,g:Game) {
        val side=g.aimX
        when(cue) {
            GameCue.SHOT->{
                val mount=g.dragon
                point(FlightFx.SHOT,.78f,mount.x+side,mount.y,mount.z,.692f,.96f+.01f*shotFrame,3)
            }
            GameCue.VOLLEY->{
                val count=g.lockCount.coerceIn(2,8)
                play(locks.release(g.time,count),side)
                // Keep each physical launch on its 36 ms rail. Only the pitched layer follows the key.
                play(salvos[count-2],min(1f,.72f+.024f*count),side,priority=3)
            }
            GameCue.LOCK->play(locks.lock(g.time,g.lockCount),side*.38f)
            GameCue.HIT->if(mix.hit(g.time))play(locks.hit(),side,g.sounding)
            GameCue.BREAK->{
                val o=g.sounding
                when(o?.kind) {
                    GameKind.CORE -> {
                        point(FlightFx.BOOM,.96f,o.x,o.y,o.z,5.70f,priority=3)
                        point(takes.next(FlightFx.BURST),.86f,o.x,o.y,o.z,2.24f,priority=3)
                        mix.accent(.34f)
                    }
                    GameKind.COVER -> {
                        point(takes.next(FlightFx.BURST),.90f,o.x,o.y,o.z,2.24f,priority=3)
                        point(FlightFx.WINCH,.64f,o.x,o.y,o.z,2.32f,.92f,priority=3)
                        mix.accent(.24f)
                    }
                    else -> {
                        val note=locks.rupture(g.time)
                        if(note.sound==LockMusic.Sound.BURST) {
                            play(note,side,o)
                            mix.accent(.22f)
                        } else if(mix.crack(g.time))play(note,side,o)
                    }
                }
            }
            GameCue.SNAP->{
                val o=g.sounding
                if(o!=null) {
                    point(FlightFx.SNAP,.92f,o.x,o.y,o.z,1.16f,priority=3)
                    point(FlightFx.CHAIN,.80f,o.x,o.y,o.z,2.65f,.94f,priority=3)
                } else {
                    play(FlightFx.SNAP,.92f,side,priority=3)
                    play(FlightFx.CHAIN,.80f,side,.94f,priority=3)
                }
                mix.accent(.24f)
            }
            GameCue.HURT,GameCue.LOSE->{play(FlightFx.HURT,.86f,priority=3);mix.accent(.28f)}
            GameCue.WHALE,GameCue.ANSWER,GameCue.WIN->{
                val answer=cue==GameCue.ANSWER
                val rate=foley.voice(g.time,answer)
                if(rate>0f) {
                    mix.whaleCall()
                    val whale=adult(g)
                    if(answer)play(FlightFx.CALF,.78f,side,rate,priority=3)
                    else if(whale!=null) {
                        val at=voiceOrigin(whale)
                        point(FlightFx.WHALE,.94f,at.x,at.y,at.z,4.84f,rate,3,whale)
                    } else play(FlightFx.WHALE,.82f,-.22f,rate,priority=3)
                }
                if(answer)play(FlightFx.ECHO,.62f,side,priority=3)
            }
        }
    }

    fun finishPractice(time:Float) { trace?.finishTake(time) }

    /** Called for chapter selection, checkpoint retries, new games and title transitions. */
    fun reset() {
        trace?.finishTake()
        scoreEngine.restart()
        locks.reset()
        takes.reset()
        foley.reset()
        newSortie=true;lastArc=-10f;lastThunder=-30f;lastCannon=-1f;fired=-1
        resetEffects()
    }
    private fun score(g:Game):Float {
        val title=g.phase==GamePhase.TITLE
        val t=if(title)0f else g.time
        val track=starts.indexOfLast{it<=t}
        val entrance=if(track==0)1f else ((t-starts[track])/1.6f).coerceIn(0f,1f)
        val gain=if(muted)0f else (.56f*(1-mix.dip))*(if(g.phase==GamePhase.LOST).31f else 1f)
        scoreEngine.update(t,track,entrance,gain,title,!g.menu,trace)
        return gain
    }

    private fun actor(g:Game,kind:GameKind,slot:Int=0)=g.firstObject {
        it.kind==kind && it.slot==slot && it.age>=0f && !it.expired
    }

    private fun adult(g:Game)=actor(g,GameKind.WHALE)

    private fun scenery(g:Game,flap:Boolean) {
        val t=g.time
        if(newSortie){last=t-.002f;newSortie=false}
        fun at(moment:Float)=last<moment && t>=moment
        // RiderMotion: inspect the buckle, turn to the mount, tighten the reins.
        if(at(1.28f))play(FlightFx.SADDLE,.62f,-.12f)
        if(at(8.06f))play(FlightFx.NUZZLE,.72f,.24f)
        if(at(13.6f)) {
            val w=adult(g)
            if(w!=null)point(FlightFx.KUN_DRAW,.78f,w.x,w.y,w.z,5.76f,.96f,2,w)
        }
        if(at(17.2f))play(FlightFx.KUN_FIN,.68f,.25f,.94f)
        if(at(19.6f)||at(98.5f)||at(164f)||at(214f))play(FlightFx.CHAIN,.76f,-.22f,.95f)
        if(at(22.85f))play(FlightFx.SADDLE,.68f,.25f,.89f)
        if(at(23.50f))play(FlightFx.TAKEOFF,.88f,priority=3)
        if(flap) {
            // Dampen the membrane's airy transient as we cross the surface.
            val water=window(t,1198f,1202f,1546f,1552f)
            play(takes.next(FlightFx.WING),(.56f+.34f*g.flap)*(1f-.57f*water),
                .32f*g.turnIntent*(1f-.4f*water),
                foley.beat(t,g.flap,g.dive,g.turnIntent)*(1f-.22f*water))
        }
        val outside=foley.carve(t,g.turnIntent)
        if(outside!=0f && g.eyePass<.15f && !g.showReport) {
            val load=abs(outside)
            val gain=min(1f,(.34f+.36f*load)*(if(flap).82f else 1f))
            play(FlightFx.BANK,gain,sign(outside)*(.53f+.25f*load),.90f+.23f*load,priority=2)
        }
        val pass=foley.passage(last,t)
        val whale=if(pass==null)null else adult(g)
        if(pass!=null && whale!=null && whale.size>=.9f*GameKun.LENGTH) {
            val sample=when(pass.layer) {
                CreatureFoley.Layer.CHEST->FlightFx.KUN_CHEST
                CreatureFoley.Layer.DRAW->FlightFx.KUN_DRAW
                CreatureFoley.Layer.FIN->FlightFx.KUN_FIN
                CreatureFoley.Layer.SPRAY->FlightFx.KUN_SPRAY
            }
            // Keep the lateral fin sweep printed in stereo. Chest and breath
            // follow the body in the same frame as the animal's animation.
            if(pass.layer==CreatureFoley.Layer.FIN)play(sample,min(1f,pass.level*1.45f),pass.pan,pass.rate)
            else point(sample,min(1f,pass.level*1.55f),whale.x,whale.y,whale.z,5.84f,pass.rate,2,whale)
        }
        if(at(169f)||at(268f)||at(573.5f)||at(604.1f)||at(632f)||at(919f))play(FlightFx.BREATH,.88f,.37f)
        if(at(223f)||at(280f)||at(327f)||at(362f)||at(849f))play(FlightFx.WINCH,.82f,-.35f)
        if(at(1011f)||at(1107f)||at(1176f))play(FlightFx.ICE,.78f)
        if(at(1199.84f))play(FlightFx.DIVE,.88f)
        if(at(1549.79f)||at(1610.79f)||at(1724.79f))play(FlightFx.ERUPT,.84f)
        if(at(1887.83f)||at(1980.74f)||at(2020.89f))play(FlightFx.SUN,.82f)
        if(at(1002f)||at(1311f)||at(1873f)||at(1876f)||at(1879f)||at(2030f)||at(2080f))play(FlightFx.CHIME,.74f)
        if(at(1122f)||at(1194f)||at(1667f)||at(1762f)||at(2040f)||at(2081f))play(FlightFx.BREATH,.78f,-.24f)
        val impact=at(489.1f)
        if(at(157f)||impact) {
            val hull=actor(g,GameKind.SHIP,if(impact)1 else 0)
            point(FlightFx.BOOM,if(impact).98f else .95f,
                hull?.x ?: 0f,hull?.y ?: 6f,hull?.z ?: -27f,5.70f,priority=3)
            mix.accent(.32f)
        }
        if(at(489.48f)) {
            val hull=actor(g,GameKind.SHIP,1)
            val bow=hull ?: actor(g,GameKind.BOW)
            val stern=hull ?: actor(g,GameKind.STERN)
            if(bow!=null)point(FlightFx.SNAP,.88f,bow.x,bow.y,bow.z,1.16f,priority=3,anchor=bow)
            if(stern!=null)point(FlightFx.WINCH,.76f,stern.x,stern.y,stern.z,2.32f,.82f,3,stern)
        }
        if(g.storm>.69f && (t+1.35f)%9.63f in .47f..1.05f && t-lastThunder>4f) {
            val side=if((t/9.63f).toInt()%2==0)1f else -1f
            point(FlightFx.THUNDER,.84f,side*31f,26f,-8f,5.36f)
            lastThunder=t
        }
        val objects=g.objects
        for(i in objects.indices) {
            val o=objects[i]
            if(o.kind==GameKind.MISSILE)mix.observe(o)
            if(o.kind==GameKind.BEAM && o.trail>.19f && t-lastArc>.83f) {
                point(FlightFx.BEAM,.78f,o.x,o.y,o.z,1.61f,if(o.slot<16)1.13f else .9f)
                lastArc=t
            }
            if((o.kind==GameKind.MISSILE||o.kind==GameKind.FIREBALL) && o.age<.13f && o.id>fired) {
                if(t-lastCannon>.16f) {
                    point(FlightFx.CANNON,.82f,o.x,o.y,o.z,.99f,if(o.kind==GameKind.MISSILE).84f else 1.16f)
                    lastCannon=t
                }
                fired=o.id
            }
        }
        last=t
    }
    private fun resetEffects() {
        pool.reset() // The queue owns retries even after we forget the old IDs.
        mix.reset()
        clearVoiceIds()
    }
    private fun clearVoiceIds() {
        if(motor!=0)trace?.motor(motor,0f,0f,1f)
        for(p in points){p.id=0;p.anchor=null}
        elapsedPoints=0f
        harbour=0;wind=0;rain=0;bubbles=0;motor=0
        controlTime=1f
    }
    private fun atmosphere(id:Int,sample:FlightFx,gain:Float):Int {
        // Once launched, keep the phase of each weather bed across calm passages.
        if(id!=0) {
            pool.change(id,gain,gain)
            return id
        }
        return if(gain>0f)pool.play(sample,gain,gain,4,loop=true) else 0
    }
    private fun motor() {
        val l=mix.motorLeft
        val r=mix.motorRight
        val speed=mix.motorRate
        if(l==0f && r==0f) {
            if(motor!=0) {
                pool.stop(motor)
                trace?.motor(motor,0f,0f,speed)
                motor=0
            }
            return
        }
        val direction=listener.direction(mix.motorX,mix.motorY,mix.motorZ)
        val level=min(1f,1.65f*sqrt(.5f*(l*l+r*r))*listener.level(mix.motorX,mix.motorY,mix.motorZ))
        if(motor==0)motor=pool.play(FlightFx.MOTOR,level,level,4,speed,true,direction)
        else pool.change(motor,level,level,speed,direction)
        if(motor!=0)trace?.motor(motor,l,r,speed)
    }
    fun mix(g:Game,dt:Float,paused:Boolean,silent:Boolean,flap:Boolean=false) {
        if(!running || closed)return
        if(frozen!=paused || muted!=silent) {
            if(muted!=silent){resetEffects();scoreEngine.restart()}
            frozen=paused;muted=silent
            controlTime=1f
        }
        when(output.mix(frozen,muted)) {
            AudioOutput.Change.PAUSE -> pool.pause()
            AudioOutput.Change.WAKE -> {
                controlTime=1f
                pool.resume()
            }
            AudioOutput.Change.NONE -> Unit
        }
        if(pool.tick())clearVoiceIds()
        if(frozen)return
        // Original single-shot pitch cycle. All volley rails stay at native speed.
        shotFrame=(shotFrame+1)%9
        mix.beginPass()
        if(!g.menu)scenery(g,flap)
        val sea=if(g.menu)0f else window(g.time,1198f,1202f,1546f,1552f)
        pool.immersion=sea
        mix.step(dt,g.speed,g.dive,g.storm,sea,g.menu)
        elapsedPoints+=dt
        controlTime+=dt
        if(controlTime<1f/30f)return
        controlTime%=1f/30f
        movePoints(g,elapsedPoints)
        elapsedPoints=0f
        val gain=score(g)
        if(!muted) {
            val pier=mix.pier(g.time,g.phase)
            trace?.level(g,gain,mix.wind,mix.rain,mix.bubbles,pier)
            if(pier>0f)harbour=atmosphere(harbour,FlightFx.HARBOUR,min(.85f,pier*1.85f))
            else if(harbour!=0) {
                pool.stop(harbour)
                harbour=0
            }
            wind=atmosphere(wind,FlightFx.WIND,min(.85f,mix.wind*1.90f))
            rain=atmosphere(rain,FlightFx.RAIN,min(.88f,mix.rain*1.95f))
            bubbles=atmosphere(bubbles,FlightFx.BUBBLES,min(.85f,mix.bubbles*1.85f))
            motor()
        }
    }
    fun close() {
        if(closed)return
        closed=true
        closeAll(::reset,resources::close)
    }
}
