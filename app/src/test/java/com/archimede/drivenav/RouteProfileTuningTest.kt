package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class RouteProfileTuningTest{
 private val source=listOf("assign pass1coefficient    = 1.3","switch avoid_unpaved 1 2","( switch avoid_unpaved 2 5 )",
  "switch highway=track|road|path switch tracktype=grade1 30 5","switch and highway=track use_offroad        1","---context:way").joinToString("\n")
 @Test fun tracksOnlyForTimeRoutesThatAcceptUnpaved(){
  assertTrue("drivenav_tracks = true" in RouteProfileTuning.apply(source,false,false))
  assertTrue("drivenav_tracks = false" in RouteProfileTuning.apply(source,true,false))
  assertTrue("drivenav_tracks = false" in RouteProfileTuning.apply(source,false,true))
 }
 @Test(expected=IllegalArgumentException::class) fun changedProfileFailsClosed(){RouteProfileTuning.apply("other",false,false)}
}
