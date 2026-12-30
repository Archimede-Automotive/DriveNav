package com.archimede.drivenav

internal data class SurfaceSpec(val width:Int,val height:Int,val dpi:Int)

/** Pure decisions of the DriveHome link, testable without Android. */
internal object HomeLinkPolicy{
 /** Caller identity: the uid must hold the DriveHome package, signed by exactly the pinned certificate. */
 fun authorized(packages:List<String>,signers:(String)->List<String>):Boolean=
  HomeLink.CLIENT_PACKAGE in packages && signers(HomeLink.CLIENT_PACKAGE)==listOf(HomeLink.CLIENT_CERT)
 /** Rejects sizes that are useless or would allocate far more than the head unit screen. */
 fun surface(width:Int,height:Int,dpi:Int):SurfaceSpec?=
  if(width !in 100..2048||height !in 100..2048||width.toLong()*height>2_500_000L||dpi !in 80..640)null else SurfaceSpec(width,height,dpi)
 fun navState(following:Boolean,progress:ProgressState,rerouting:Boolean,arrived:Boolean,hasFix:Boolean):String=when{
  arrived->"ARRIVED"
  !following->"IDLE"
  rerouting->"REROUTING"
  !hasFix->"WAITING_GPS"
  progress==ProgressState.OFF_ROUTE->"OFF_ROUTE"
  progress==ProgressState.ON_ROUTE->"NAVIGATING"
  else->"VERIFYING"
 }
 /** "day" or "night" from the client win; anything else follows DriveNav's own setting. */
 fun dark(requested:String,own:()->Boolean):Boolean=when(requested){"night"->true;"day"->false;else->own()}
}
