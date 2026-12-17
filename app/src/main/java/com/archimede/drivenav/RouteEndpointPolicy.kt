package com.archimede.drivenav

/** Never silently report a route whose matched endpoint is far from the request.
 * A destination off the road may need an explicitly chosen accessible arrival point. */
internal object RouteEndpointPolicy {
 const val MAX_SNAP_METRES=100.0
 fun accepts(from:RoutePoint,to:RoutePoint,first:RoutePoint,last:RoutePoint):Boolean {
  if(!listOf(from,to,first,last).all{it.valid()})return false
  return RouteGeometry.distance(from,first)<=MAX_SNAP_METRES &&
    RouteGeometry.distance(to,last)<=MAX_SNAP_METRES
 }
}
