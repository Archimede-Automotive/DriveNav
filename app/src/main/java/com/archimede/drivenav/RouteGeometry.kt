package com.archimede.drivenav
import kotlin.math.*
/** Distance-based visual samples; never extrapolate beyond route geometry. */
internal class RouteGeometry(private val points:List<RoutePoint>){
 val cumulative=DoubleArray(points.size)
 init{for(i in 1 until points.size)cumulative[i]=cumulative[i-1]+distance(points[i-1],points[i])}
 val length:Double get()=cumulative.lastOrNull()?:0.0
 data class Sample(val segment:Int,val point:RoutePoint,val along:Double)
 fun sample(along:Double):Sample?{
  if(points.size<2||length<=0||!along.isFinite())return null
  val d=along.coerceIn(0.0,length);var lo=0;var hi=points.lastIndex
  while(lo+1<hi){val mid=(lo+hi)/2;if(cumulative[mid]<=d)lo=mid else hi=mid}
  while(lo>0&&cumulative[lo+1]-cumulative[lo]<0.001)lo--
  val a=points[lo];val z=points[lo+1];val len=cumulative[lo+1]-cumulative[lo]
  val q=if(len>0)((d-cumulative[lo])/len).coerceIn(0.0,1.0)else 0.0
  return Sample(lo,RoutePoint(a.lat+(z.lat-a.lat)*q,MotionPolicy.interpolateAngle(a.lon,z.lon,q)),d)
 }
 fun bearingAt(d:Double):Double?{
  val a=sample(d-3)?.point?:return null;val z=sample(d+3)?.point?:return null
  return if(distance(a,z)>.1)bearing(a,z)else null
 }
 companion object{
  fun distance(a:RoutePoint,z:RoutePoint)=hypot((z.lat-a.lat)*111195.0,MotionPolicy.interpolateAngle(0.0,z.lon-a.lon,1.0)*111195.0*cos(Math.toRadians((a.lat+z.lat)/2)))
  fun bearing(a:RoutePoint,z:RoutePoint)=(Math.toDegrees(atan2(MotionPolicy.interpolateAngle(0.0,z.lon-a.lon,1.0)*cos(Math.toRadians((a.lat+z.lat)/2)),z.lat-a.lat))+360)%360
 }
}
