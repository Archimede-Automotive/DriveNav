package com.archimede.drivenav

import kotlin.math.roundToInt

internal object FastReroutePolicy{
 /** Extra engine cost (40 units = 1 s) for starting against the measured travel direction.
  * The upstream 40 s limit made a U-turn win over going on along small roads. */
 const val WRONG_WAY_PENALTY=12_000
 /** Fast path still needs three independent fixes and geometry separation.
  * At urban speeds require stronger accuracy and stay conservative at crossings. */
 fun clearSeparation(kmh:Int?,accuracy:Float,heading:Boolean):Double?{
  if(kmh==null||!heading||!accuracy.isFinite()||accuracy<=0)return null
  return when{
   kmh>=70&&accuracy<=12f->55.0
   kmh>=20&&accuracy<=8f->35.0
   else->null
  }
 }
 fun heading(fix:GpsFix):Int?=MotionPolicy.measuredBearing(fix)?.takeIf{fix.accuracy<=12f&&GpsPolicy.kmh(fix)?.let{it>=15}==true}?.roundToInt()?.mod(360)
}
internal data class RerouteTiming(val detectionMs:Long,val gpsAgeMs:Long,val routing:RoutingTiming,val validationMs:Long,val rerouteMs:Long,val accepted:Boolean){
 fun summary()="deviazione "+detectionMs+" ms · GPS "+gpsAgeMs+" ms · coda "+routing.queueMs+" ms · preparazione "+routing.setupMs+" ms · motore "+routing.engineMs+" ms · aggancio "+validationMs+" ms · totale "+(detectionMs+rerouteMs)+" ms · "+(if(routing.reused)"parziale" else "completo")+(if(routing.fallback)" / fallback" else "")+" · "+(if(accepted)"agganciato" else routing.failure?.name?:"non agganciato")
}
