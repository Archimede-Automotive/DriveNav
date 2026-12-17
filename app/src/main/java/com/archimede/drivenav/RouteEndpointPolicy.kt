package com.archimede.drivenav

/** Never silently report a route whose matched endpoint is far from the request.
 * No claim about the legal cause of a distant match, and no automatic relocation. */
internal object RouteEndpointPolicy {
 const val MAX_SNAP_METRES=100.0
 data class Rejection(val start:Boolean=false,val destination:Boolean=false,val invalid:Boolean=false){
  val rejected:Boolean get()=start||destination||invalid
  fun combine(other:Rejection)=Rejection(start||other.start,destination||other.destination,invalid||other.invalid)
 }
 fun assess(from:RoutePoint,to:RoutePoint,first:RoutePoint,last:RoutePoint):Rejection {
  if(!listOf(from,to,first,last).all{it.valid()})return Rejection(invalid=true)
  return Rejection(RouteGeometry.distance(from,first)>MAX_SNAP_METRES,
    RouteGeometry.distance(to,last)>MAX_SNAP_METRES)
 }
 fun accepts(from:RoutePoint,to:RoutePoint,first:RoutePoint,last:RoutePoint)=!assess(from,to,first,last).rejected
 fun failureMessage(rejection:Rejection,hasChoices:Boolean):String? {
  if(hasChoices)return null
  return when {
   rejection.start&&rejection.destination -> "Partenza o destinazione troppo distante dalla strada raggiunta. Scegli punti accessibili in auto e riprova."
   rejection.destination -> "Il percorso trovato termina troppo lontano dalla destinazione. Scegli un punto di arrivo accessibile in auto e riprova."
   rejection.start -> "Il percorso trovato inizia troppo lontano dalla partenza. Verifica la posizione o scegli un punto accessibile in auto."
   else -> "Nessun itinerario disponibile con questi filtri. Controlla copertura e preferenze."
  }
 }
}
