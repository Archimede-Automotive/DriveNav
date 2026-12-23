package com.archimede.drivenav

/** Reviewed edits to the pinned car-vario profile. Every anchor must match exactly
 * once, so an upstream profile change fails loudly instead of being ignored. */
internal object RouteProfileTuning {
 fun apply(profile:String,short:Boolean,avoidUnpaved:Boolean):String {
  fun swap(input:String,old:String,new:String):String{
   require(input.split(old).size==2){"Unexpected routing profile"}
   return input.replace(old,new)
  }
  var p=profile
  // Single A* pass: the second exhaustive pass cost 3-4x the time for near identical routes.
  p=swap(p,"assign pass1coefficient    = 1.3","assign pass1coefficient    = 1.3\nassign pass2coefficient    = -1")
  // Gravel/compacted roads were driven at 2 km/h, so they were practically never chosen.
  p=swap(p,"switch avoid_unpaved 1 2","switch avoid_unpaved 2 20")
  p=swap(p,"( switch avoid_unpaved 2 5 )","( switch avoid_unpaved 3 15 )")
  p=swap(p,"switch highway=track|road|path switch tracktype=grade1 30 5","switch highway=track|road|path switch tracktype=grade1 30 8")
  // Untagged and grade1/2 tracks become a last resort (8 km/h). Explicit access
  // restrictions still apply. Never for shortest routes, which ignore speed.
  val tracks=!short&&!avoidUnpaved
  p=swap(p,"switch and highway=track use_offroad        1",
   "switch and highway=track use_offroad        1\n                                   switch and highway=track and drivenav_tracks or tracktype= tracktype=grade1|grade2 1")
  return swap(p,"---context:way","assign drivenav_tracks = "+tracks+"\n\n---context:way")
 }
}
