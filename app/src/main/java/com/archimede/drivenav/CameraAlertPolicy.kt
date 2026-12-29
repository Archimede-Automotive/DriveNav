package com.archimede.drivenav

import kotlin.math.*

/** What may be heard while navigating, chosen from the on-map menu. */
internal enum class NavSound(val label:String){
 ALL("Tutto"),CAMERAS("Solo autovelox"),MUTE("Silenzioso");
 val guidance get()=this==ALL
 val cameras get()=this!=MUTE
}
internal data class CameraAhead(val id:Long,val kind:CameraCandidateKind,val metres:Int)

/** Downloaded points carry no direction: only those lying on the route ahead are
 * announced. A point for the opposite carriageway can still be reported. */
internal object CameraAlertPolicy {
 private const val MAX_OFFSET=30.0
 fun radius(speed:Float?):Double=((speed?.takeIf{it.isFinite()&&it>0f}?:0f)*15.0).coerceIn(300.0,600.0)
 fun ahead(route:List<RoutePoint>,along:Double,cameras:List<CameraCandidate>,maxMetres:Double,skip:Set<Long> = emptySet()):CameraAhead?{
  if(route.size<2||!along.isFinite()||cameras.isEmpty())return null
  val pending=cameras.filter{it.kind!=CameraCandidateKind.SIGNAL&&it.id !in skip}
  if(pending.isEmpty())return null
  var best:CameraAhead?=null
  var start=0.0
  for(i in 0 until route.size-1){
   val a=route[i];val b=route[i+1]
   val kx=111195.0*cos(Math.toRadians(a.lat));val ky=111195.0
   val bx=(b.lon-a.lon)*kx;val by=(b.lat-a.lat)*ky
   val length=hypot(bx,by)
   if(start>along+maxMetres)break
   if(length>0&&start+length>along){
    for(c in pending){
     val px=(c.lon-a.lon)*kx;val py=(c.lat-a.lat)*ky
     val t=((px*bx+py*by)/(length*length)).coerceIn(0.0,1.0)
     if(hypot(px-t*bx,py-t*by)>MAX_OFFSET)continue
     val metres=start+t*length-along
     if(metres in 0.0..maxMetres&&(best==null||metres<best.metres))best=CameraAhead(c.id,c.kind,metres.roundToInt())
    }
   }
   start+=length
  }
  return best
 }
 /** Without a route: only points straight ahead of a moving car. */
 fun aheadByHeading(at:RoutePoint,bearing:Float,speed:Float?,cameras:List<CameraCandidate>,skip:Set<Long> = emptySet()):CameraAhead?{
  if(!bearing.isFinite()||speed==null||!speed.isFinite()||speed<3f)return null
  val reach=radius(speed);val angle=Math.toRadians(bearing.toDouble())
  val end=RoutePoint(at.lat+reach*cos(angle)/111195.0,at.lon+reach*sin(angle)/(111195.0*cos(Math.toRadians(at.lat))))
  return ahead(listOf(at,end),0.0,cameras,reach,skip)
 }
 fun rounded(metres:Int)=((metres+25)/50*50).coerceAtLeast(50)
 fun label(kind:CameraCandidateKind)=when(kind){
  CameraCandidateKind.AVERAGE->"Possibile controllo della velocità media"
  CameraCandidateKind.RED_LIGHT->"Possibile telecamera al semaforo"
  else->"Possibile autovelox"
 }
 fun phrase(c:CameraAhead)=label(c.kind)+" tra "+rounded(c.metres)+" metri."
}
