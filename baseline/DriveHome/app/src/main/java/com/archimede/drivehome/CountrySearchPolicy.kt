package com.archimede.drivehome

import kotlin.math.*

internal enum class DestinationFilter {
 ALL, CITIES, ADDRESSES, PLACES;
 fun accepts(kind:String):Boolean=when(this){
  ALL->true
  CITIES->kind !in setOf("ADDRESS","STREET","POI")
  ADDRESSES->kind in setOf("ADDRESS","STREET")
  PLACES->kind=="POI"
 }
 fun includesCities()=this==ALL||this==CITIES
}

internal object CountrySearchPolicy {
 fun expression(query:String,prefix:Boolean=true):String=ItalianSearchIndex.normalize(query).split(" ")
  .filter{it.isNotBlank()}.take(12).joinToString(" "){token->
   // Never prefix-match a numeric civic number or postal code.
   if(!prefix||token.all{it.isDigit()}) "\"$token\"" else "\"$token*\""
  }
 fun distance(a:RoutePoint,b:RoutePoint):Int {
  val dLat=Math.toRadians(b.lat-a.lat)
  val dLon=Math.toRadians(b.lon-a.lon)
  val x=sin(dLat/2).pow(2)+cos(Math.toRadians(a.lat))*cos(Math.toRadians(b.lat))*sin(dLon/2).pow(2)
  return (6371008.8*2*asin(sqrt(x.coerceIn(0.0,1.0)))).roundToInt()
 }
 fun poiAlternatives(query:String):List<String> = when(ItalianSearchIndex.normalize(query)){
  "poste","posta","ufficio postale","uffici postali","poste italiane"->listOf("post office","ufficio postale")
  "coop","ipercoop"->listOf("ipercoop")
  "benzina","carburante","distributore"->listOf("fuel")
  "parcheggi","parcheggio"->listOf("parking")
  "supermercato","supermercati"->listOf("supermarket")
  else->emptyList()
 }
 fun kindValid(kind:String)=kind in setOf("ADDRESS","STREET","POI")
 fun merge(cities:List<LocalPlace>,details:List<LocalPlace>,query:String,origin:RoutePoint?):List<LocalPlace>{
  val q=ItalianSearchIndex.normalize(query)
  val cityResults=cities.map{p->p.copy(distanceMetres=origin?.let{distance(it,p.point)})}
  val exact=cityResults.filter{ItalianSearchIndex.normalize(it.name)==q}
  val nearby=details.sortedWith(compareBy<LocalPlace>{it.searchRank}.thenBy{it.distanceMetres?:Int.MAX_VALUE}
   .thenBy{it.name}.thenBy{it.context})
  // For a known city retain the tested city ranking. Otherwise show relevant detail results first.
  val poi=nearby.filter{it.kind=="POI"}
  val ordered=if(poiAlternatives(query).isNotEmpty()&&poi.isNotEmpty())poi+nearby.filter{it.kind!="POI"}+cityResults else exact+nearby+cityResults.filterNot{it in exact}
  return ordered.distinctBy{listOf(it.country,it.kind,it.name,it.context,it.point)}.take(40)
 }
}
