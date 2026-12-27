package com.archimede.drivenav

import kotlin.math.*

internal enum class ManeuverKind(val instruction:String){
 STRAIGHT("Prosegui dritto"),LEFT("Svolta a sinistra"),RIGHT("Svolta a destra"),
 SLIGHT_LEFT("Svolta a sinistra"),SLIGHT_RIGHT("Svolta a destra"),
 SHARP_LEFT("Svolta a gomito a sinistra"),SHARP_RIGHT("Svolta a gomito a destra"),
 KEEP_LEFT("Mantieni la sinistra"),KEEP_RIGHT("Mantieni la destra"),
 EXIT_LEFT("Prendi l'uscita a sinistra"),EXIT_RIGHT("Prendi l'uscita a destra"),
 UTURN("Fai inversione di marcia"),ROUNDABOUT("Rotatoria")
}
internal data class RouteManeuver(val index:Int,val endIndex:Int,val kind:ManeuverKind,val exit:Int=0,val clockwise:Boolean=false,val exitAngle:Float=Float.NaN,val motorwayExit:Boolean=false,val highway:HighwayExit?=null)
internal data class ManeuverAhead(val hint:RouteManeuver,val metres:Int,val extent:Int,val inside:Boolean,val next:RouteManeuver?=null){
 val instruction:String get()=if(hint.kind==ManeuverKind.ROUNDABOUT){if(hint.exit>0)"Prendi la "+hint.exit+"ª uscita" else "Segui la rotatoria"} else hint.highway?.let{if(it.ref!=null)"Prendi l'uscita "+it.ref else "Prendi l'uscita"} ?: hint.kind.instruction
}
internal object ManeuverPolicy {
 fun next(hints:List<RouteManeuver>,cumulative:DoubleArray,along:Double):ManeuverAhead?{
  if(!along.isFinite()||cumulative.size<2)return null
  // Straight-through hints are not maneuvers: skip them for both UI and voice,
  // including the compound "then" instruction and adaptive zoom.
  val valid=hints.filter{it.kind!=ManeuverKind.STRAIGHT && it.index in 0 until cumulative.lastIndex && it.endIndex in it.index..cumulative.lastIndex && (it.kind!=ManeuverKind.ROUNDABOUT||it.exit in 0..30)}.sortedBy{it.index}
  val i=valid.indexOfFirst{cumulative[it.endIndex]+8>=along}
  if(i<0)return null
  val h=valid[i]
  val start=cumulative[h.index];val end=cumulative[h.endIndex]
  val next=valid.getOrNull(i+1)?.takeIf{cumulative[it.index]-end in 0.0..120.0}
  return ManeuverAhead(h,(start-along).coerceAtLeast(0.0).roundToInt(),(end-start).roundToInt(),along>=start && along<=end+8,next)
 }
 fun zoom(base:Double,ahead:ManeuverAhead?,speed:Float?):Double{
  if(ahead==null || ahead.hint.kind==ManeuverKind.STRAIGHT)return base
  val mps=speed?.takeIf{it.isFinite()&&it>=0}?.toDouble()?:0.0
  val lead=(mps*12+100).coerceIn(120.0,400.0)
  val amount=(1-ahead.metres/lead).coerceIn(0.0,1.0)
  val target=if(ahead.hint.kind==ManeuverKind.ROUNDABOUT)(18.0-log2((ahead.extent/100.0).coerceAtLeast(1.0))).coerceIn(15.5,18.0) else 17.5
  return base+(max(base,target)-base)*amount*amount
 }
}
