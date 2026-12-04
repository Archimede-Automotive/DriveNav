package com.archimede.drivehome

internal object LocationPolicy {
 fun usable(ageMs:Long,accuracy:Float,cached:Boolean):Boolean =
  ageMs in 0L..30_000L && accuracy.isFinite() && accuracy>0f && accuracy<=(if(cached)100f else 500f)
 fun shouldMove(distanceMetres:Float,elapsedMs:Long):Boolean =
  distanceMetres>=12f && elapsedMs>=1500L
}
