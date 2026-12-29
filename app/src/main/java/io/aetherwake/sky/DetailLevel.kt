package io.aetherwake.sky

import io.aetherwake.sky.GameKind.*
import kotlin.math.sqrt

/** Apply once in the common flight frame, so both eyes see the same geometry.
 * Only distant silhouettes have a lighter mesh. Keep an overlap in angle and
 * range to avoid swapping each time a formation banks at the cut distance. */
internal object DetailLevel {
    // A straight spoke is one segment. Only a released remnant can use
    // the seven-link mesh, even if an intact line has short segments.
    fun chain(o:GameObject):String {
        val dx=o.x2-o.x; val dy=o.y2-o.y; val dz=o.z2-o.z
        val length=sqrt(dx*dx+dy*dy+dz*dz)
        return chainAsset(length,length,o.progress,o.fastenedTo!=null)
    }

    fun chainAsset(segLen:Float,totalLen:Float,progress:Float,fastened:Boolean):String=when {
        totalLen<14f && progress>.1f && !fastened -> "chain_loose"
        segLen>34f -> "chain"
        else -> "chain_haul"
    }

    fun chainSpan(asset:String,size:Float,length:Float):Float=chainSpan(asset,length,size>=.5f)

    // Gauge is already baked into each mesh. Both weights keep the same
    // link proportions as the segment stretches between its sockets.
    @Suppress("UNUSED_PARAMETER")
    fun chainSpan(asset:String,length:Float,heavy:Boolean):Float=when(asset) {
        "chain"->1.18f*length
        "chain_loose"->length
        else->1.14f*length
    }

    fun distant(o:GameObject,wasFar:Boolean):Boolean {
        when(o.kind) {
            JELLY -> return o.slot>=20
            ICE,CINDER,RUIN -> if(o.slot>=16)return true
            ISLAND -> Unit
            SHIP -> if(o.slot<3)return false
            else -> return false
        }
        val distance=sqrt(o.x*o.x+o.y*o.y+o.z*o.z)
        if(o.kind==SHIP)return distance>=70f && o.size<=.22f*distance
        return if(wasFar)distance>=36f && o.size<=.30f*distance
               else distance>=44f && o.size<=.24f*distance
    }
}
