package com.archimede.drivenav

/** After repeated failed attachments a computed route is shown anyway, without
 * claiming the car is on it: normal matching takes over when the driver reaches it. */
internal object RouteAdoptionPolicy{
 const val MESSAGE="Raggiungi il percorso evidenziato"
 const val MIN_FAILURES=2
 const val MAX_START_METRES=150.0
 const val RETRY_DELAY_MS=15_000L
 fun adopt(failures:Int,fix:RoutePoint?,start:RoutePoint?):Boolean=
  failures>=MIN_FAILURES&&fix!=null&&start!=null&&RouteGeometry.distance(fix,start)<=MAX_START_METRES
}
