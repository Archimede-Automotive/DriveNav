package com.archimede.drivenav

internal enum class CameraCandidateKind(val label:String){
 FIXED("VEL?"),AVERAGE("MEDIA?"),RED_LIGHT("CAM?"),SIGNAL("SEM")
}
internal data class CameraCandidate(val id:Long,val lat:Double,val lon:Double,val kind:CameraCandidateKind)
internal data class MapViewport(val south:Double,val west:Double,val north:Double,val east:Double){
 fun valid()=listOf(south,west,north,east).all{it.isFinite()}&&south in -85.0..85.0&&north in -85.0..85.0&&west in -180.0..180.0&&east in -180.0..180.0&&north>south&&east>west&&north-south<=2.0&&east-west<=2.0
 fun contains(p:CameraCandidate)=p.lat in south..north&&p.lon in west..east
 /** Keep static points while the moving viewport is still covered by the query. */
 fun covers(other:MapViewport?)=valid()&&other!=null&&other.valid()&&other.south>=south&&other.north<=north&&other.west>=west&&other.east<=east
 /** Bounded 25% margin, no crossing the supported latitude/longitude boundaries. */
 fun expanded():MapViewport{
  if(!valid())return this
  val dy=minOf((north-south)*0.25,((1.999-(north-south))/2).coerceAtLeast(0.0))
  val dx=minOf((east-west)*0.25,((1.999-(east-west))/2).coerceAtLeast(0.0))
  return MapViewport((south-dy).coerceAtLeast(-85.0),(west-dx).coerceAtLeast(-180.0),(north+dy).coerceAtMost(85.0),(east+dx).coerceAtMost(180.0)).takeIf{it.valid()}?:this
 }
}
internal object CameraCandidatePolicy{
 fun visible(points:List<CameraCandidate>,cameras:Boolean,signals:Boolean):List<CameraCandidate> =
  points.filter{if(it.kind==CameraCandidateKind.SIGNAL)signals else cameras}
 fun decode(ids:LongArray?,lats:DoubleArray?,lons:DoubleArray?,types:Array<String>?,maxPoints:Int=128):List<CameraCandidate>{
  if(ids==null||lats==null||lons==null||types==null||ids.size>maxPoints.coerceIn(1,512)||lats.size!=ids.size||lons.size!=ids.size||types.size!=ids.size||ids.distinct().size!=ids.size)return emptyList()
  val out=ArrayList<CameraCandidate>()
  for(i in ids.indices){
   if(ids[i]==0L||ids[i]==Long.MIN_VALUE||!lats[i].isFinite()||lats[i] !in -85.0..85.0||!lons[i].isFinite()||lons[i] !in -180.0..180.0)return emptyList()
   val kind=when(types[i]){"fixed"->CameraCandidateKind.FIXED;"average"->CameraCandidateKind.AVERAGE;"red_light"->CameraCandidateKind.RED_LIGHT;"signal"->CameraCandidateKind.SIGNAL;else->return emptyList()}
   if((ids[i]<0)!=(kind==CameraCandidateKind.SIGNAL))return emptyList()
   out.add(CameraCandidate(ids[i],lats[i],lons[i],kind))
  }
  return out
 }
 fun freshFix(fix:GpsFix?,now:Long)=GpsPolicy.fresh(fix,now)?.takeIf{it.accuracy<=25f&&now-it.elapsedNanos<=1_500_000_000L}
 fun retain(query:GpsFix?,latest:GpsFix?,now:Long):Boolean{
  val q=query?:return false
  val f=freshFix(latest,now)?:return false
  return now-q.elapsedNanos in 0L..4_500_000_000L&&f.elapsedNanos>=q.elapsedNanos&&
   RouteGeometry.distance(RoutePoint(q.lat,q.lon),RoutePoint(f.lat,f.lon))<=200.0
 }
}
