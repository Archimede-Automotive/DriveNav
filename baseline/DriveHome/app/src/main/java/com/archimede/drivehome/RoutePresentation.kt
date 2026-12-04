package com.archimede.drivehome

import kotlin.math.*

internal data class RouteBounds(val south:Double,val west:Double,val north:Double,val east:Double)

internal object RoutePresentation {
 fun bounds(points:List<RoutePoint>):RouteBounds? {
  if(points.size<2||points.any{!it.valid()})return null
  val south=points.minOf{it.lat};val north=points.maxOf{it.lat}
  val west=points.minOf{it.lon};val east=points.maxOf{it.lon}
  // Current national packages do not span the antimeridian. Avoid misleading world-wide fit.
  if(east-west>180)return null
  val latPad=max(0.0,(0.0004-(north-south))/2)
  val lonPad=max(0.0,(0.0004-(east-west))/2)
  return RouteBounds((south-latPad).coerceAtLeast(-85.0),(west-lonPad).coerceAtLeast(-180.0),
    (north+latPad).coerceAtMost(85.0),(east+lonPad).coerceAtMost(179.999999))
 }

 // Administrative seat and municipality may be distinct GeoNames records for the same place.
 // Only suppress the municipality if exact normalized name and full admin codes agree.
 fun distinctPlaces(items:List<LocalPlace>):List<LocalPlace> {
  val seats=items.filter{it.adminKey.isNotBlank()&&it.kind in setOf("PPLC","PPLA","PPLA2","PPLA3","PPLA4")}
  return items.filterNot{item->
   item.kind=="ADM3"&&item.adminKey.isNotBlank()&&seats.any{seat->
    seat.country==item.country&&seat.adminKey==item.adminKey&&RoutingModels.normalized(seat.name)==RoutingModels.normalized(item.name)
   }
  }
 }

 fun freshPoint(point:RoutePoint?,ageMillis:Long,accuracy:Float,enabled:Boolean):RoutePoint? =
  point?.takeIf{enabled&&it.valid()&&ageMillis in 0..10_000&&accuracy.isFinite()&&accuracy>0f&&accuracy<=100f}
}
