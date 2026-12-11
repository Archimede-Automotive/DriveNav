package com.archimede.drivenav
internal data class RoutePrefs(val toll:Boolean=false,val motorway:Boolean=false,val ferry:Boolean=false,val unpaved:Boolean=false)
internal data class RouteCandidate(val preview:RoutePreview,val paid:Boolean,val tagsComplete:Boolean,val origin:String,val reference:RawRouteReference?=null)
internal data class RouteChoice(val label:String,val route:RouteCandidate)
internal object RouteChoices {
 fun select(candidates:List<RouteCandidate>,partial:Boolean=false):List<RouteChoice>{
  val valid=candidates.filter{it.preview.metres>0 && it.preview.seconds>0 && it.preview.points.size>=2}
  val fast=valid.minWithOrNull(compareBy<RouteCandidate>{it.preview.seconds}.thenBy{it.preview.metres})?:return emptyList()
  val short=valid.minWithOrNull(compareBy<RouteCandidate>{it.preview.metres}.thenBy{it.preview.seconds})?:return emptyList()
  fun same(a:RouteCandidate,b:RouteCandidate)=a.preview.points==b.preview.points
  val out=mutableListOf(RouteChoice(if(same(fast,short)){if(partial)"Percorso disponibile" else "Ottimale"} else "Più veloce",fast))
  if(!same(fast,short))out.add(RouteChoice("Più breve",short))
  // Only calculate/offer a toll-free comparison when a natural winner uses a tagged toll.
  if(out.any{it.route.paid}){
   val free=valid.filter{!it.paid&&it.tagsComplete}.minWithOrNull(compareBy<RouteCandidate>{it.preview.seconds}.thenBy{it.preview.metres})
   if(free!=null && out.none{same(it.route,free)})out.add(RouteChoice("Senza pedaggi segnalati",free))
  }
  return out
 }
 fun tollLabel(c:RouteCandidate)=when{c.paid->"Pedaggi presenti · prezzo non disponibile";c.tagsComplete->"Nessun pedaggio segnalato";else->"Pedaggi non verificati"}
}
