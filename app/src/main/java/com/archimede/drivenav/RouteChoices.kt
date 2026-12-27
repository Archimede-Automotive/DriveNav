package com.archimede.drivenav
import kotlin.math.*
internal data class RoutePrefs(val toll:Boolean=false,val motorway:Boolean=false,val ferry:Boolean=false,val unpaved:Boolean=false)
internal data class RouteCandidate(val preview:RoutePreview,val paid:Boolean,val tagsComplete:Boolean,val origin:String,val reference:RawRouteReference?=null,val generation:String?=null)
internal data class RouteChoice(val label:String,val route:RouteCandidate)
internal object RouteChoices {
 fun select(candidates:List<RouteCandidate>,partial:Boolean=false):List<RouteChoice>{
  val valid=candidates.filter{it.preview.metres>0 && it.preview.seconds>0 && it.preview.points.size>=2}
  val fast=valid.minWithOrNull(compareBy<RouteCandidate>{it.preview.seconds}.thenBy{it.preview.metres})?:return emptyList()
  val short=valid.minWithOrNull(compareBy<RouteCandidate>{it.preview.metres}.thenBy{it.preview.seconds})?:return emptyList()
  fun same(a:RouteCandidate,b:RouteCandidate)=sameItinerary(a,b)
  val out=mutableListOf(RouteChoice(if(same(fast,short)){if(partial)"Percorso disponibile" else "Ottimale"} else "Più veloce",fast))
  if(!same(fast,short))out.add(RouteChoice("Più breve",short))
  // Only calculate/offer a toll-free comparison when a natural winner uses a tagged toll.
  if(out.any{it.route.paid}){
   val free=valid.filter{!it.paid&&it.tagsComplete}.minWithOrNull(compareBy<RouteCandidate>{it.preview.seconds}.thenBy{it.preview.metres})
   if(free!=null && out.none{same(it.route,free)})out.add(RouteChoice("Senza pedaggi segnalati",free))
  }
  // Fill up to three distinct useful routes, including alternatives when the time
  // and distance winners coincide. Do not offer a slower, longer paid detour
  // when both winners are free. The fastest/shortest among all results stay first.
  for(candidate in valid.sortedWith(compareBy<RouteCandidate>{it.preview.seconds}.thenBy{it.preview.metres})){
   if(out.size>=3)break
   if(candidate.paid&&out.none{it.route.paid})continue
   if(out.none{same(it.route,candidate)})out.add(RouteChoice("Alternativa",candidate))
  }
  return out
 }
 /** Conservative dedup: remove only differences in vertex sampling of essentially
  * the same directed geometry. Do not merge parallel roads or conflicting toll evidence. */
 fun sameItinerary(a:RouteCandidate,b:RouteCandidate):Boolean{
  if(a.generation!=b.generation||a.paid!=b.paid||a.tagsComplete!=b.tagsComplete)return false
  val x=a.preview;val y=b.preview
  if(x.points==y.points)return true
  if(abs(x.metres.toLong()-y.metres.toLong())>max(2L,min(x.metres,y.metres).toLong()/1000L))return false
  if(x.points.size<2||y.points.size<2||x.points.size>200_000||y.points.size>200_000)return false
  val gx=RouteGeometry(x.points);val gy=RouteGeometry(y.points)
  if(gx.length<=0||gy.length<=0||abs(gx.length-gy.length)>0.75)return false
  if(RouteGeometry.distance(x.points.first(),y.points.first())>0.5||
     RouteGeometry.distance(x.points.last(),y.points.last())>0.5)return false
  // Check every vertex on both tracks at proportional progress, not sparse samples.
  // This retains short detours, U-turns and distinct parallel carriageways.
  fun aligned(points:List<RoutePoint>,g:RouteGeometry,other:RouteGeometry):Boolean =
   points.indices.all{i->
    val sample=other.sample(g.cumulative[i]/g.length*other.length)?:return@all false
    RouteGeometry.distance(points[i],sample.point)<=0.75
   }
  return aligned(x.points,gx,gy)&&aligned(y.points,gy,gx)
 }
 fun tollLabel(c:RouteCandidate)=when{c.paid->"Pedaggi presenti · prezzo non disponibile";c.tagsComplete->"Nessun pedaggio segnalato";else->"Pedaggi non verificati"}
}
