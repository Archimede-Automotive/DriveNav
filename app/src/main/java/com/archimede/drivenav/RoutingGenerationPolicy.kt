package com.archimede.drivenav

/** A reroute may not change the cartographic generation of a running itinerary.
 * Null identifies legacy generation for existing routes and test constructors.
 * A new national candidate always has a non-null immutable ID, even without
 * a reusable raw track. */
internal object RoutingGenerationPolicy{
 fun compatible(reroute:Boolean,expected:String?,actual:String?):Boolean =
  !reroute||expected==actual
}
