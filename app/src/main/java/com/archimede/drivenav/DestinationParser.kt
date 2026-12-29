package com.archimede.drivenav

import java.net.URI
import java.net.URLDecoder
import java.util.Locale

/** Explicit destinations only. A map viewport (@lat,lon,zoom) is never a pin. */
internal sealed class DestinationInput {
 data class Point(val lat:Double,val lon:Double,val label:String="Coordinate GPS"):DestinationInput() {
  fun result()=CityResult(label,"Coordinate: "+String.format(Locale.ROOT,"%.6f, %.6f",lat,lon),lat,lon,"COORDINATE")
 }
 data class Name(val text:String):DestinationInput()
 data class ShortLink(val url:String):DestinationInput()
 data object Unsupported:DestinationInput()
}
internal data class GooglePlaceReference(val url:String,val identity:String)
internal object DestinationParser {
 private val number="[+-]?(?:[0-9]+(?:\\.[0-9]+)?|\\.[0-9]+)"
 private val pair=Regex("^\\s*($number)\\s*,\\s*($number)\\s*$")
 private val dataPoint=Regex("!3d($number)!4d($number)(?![0-9.])")
 private val url=Regex("https?://[^\\s<>]+",RegexOption.IGNORE_CASE)
 private val longHosts=setOf("www.google.com","google.com","maps.google.com","www.google.it","google.it","maps.google.it")
 private fun decode(s:String)=runCatching{URLDecoder.decode(s,"UTF-8")}.getOrNull()
 private fun point(lat:String,lon:String,label:String="Coordinate GPS"):DestinationInput.Point?{
  val a=lat.toDoubleOrNull()?:return null;val b=lon.toDoubleOrNull()?:return null
  return if(a.isFinite()&&b.isFinite()&&a in -90.0..90.0&&b in -180.0..180.0) DestinationInput.Point(a,b,label.take(120)) else null
 }
 private fun coordinates(text:String,label:String="Coordinate GPS")=pair.matchEntire(text)?.let{point(it.groupValues[1],it.groupValues[2],label)}
 private fun safeUri(raw:String):URI?=runCatching{URI(raw)}.getOrNull()?.takeIf{
  it.scheme.equals("https",true)&&it.userInfo==null&&(it.port==-1||it.port==443)&&it.fragment==null&&it.host!=null
 }
 fun shortUrl(raw:String):String? {
  val uri=safeUri(raw)?:return null
  val host=uri.host.lowercase(Locale.ROOT)
  val path=uri.rawPath.orEmpty()
  if(host=="maps.app.goo.gl"&&path.matches(Regex("/[A-Za-z0-9_-]{1,128}/?")))return "https://$host$path"
  if(host=="goo.gl"&&path.matches(Regex("/maps/[A-Za-z0-9_-]{1,128}/?")))return "https://$host$path"
  return null
 }
 private fun params(uri:URI):Map<String,List<String>> = uri.rawQuery.orEmpty().split('&').mapNotNull{part->
  val bits=part.split('=',limit=2);if(bits.size!=2)null else decode(bits[0])?.let{k->decode(bits[1])?.let{v->k to v}}
 }.groupBy({it.first},{it.second})
 /** Decode only Google-owned link wrappers, without fetching their embedded URLs. */
 fun parseRedirect(raw:String,depth:Int=0):DestinationInput {
  if(depth>2||raw.length>4096)return DestinationInput.Unsupported
  val uri=safeUri(raw)?:return DestinationInput.Unsupported
  val host=uri.host.lowercase(Locale.ROOT)
  val path=uri.path.orEmpty()
  val keys=when{
   host=="maps.app.goo.gl"&&(path=="/"||path.isEmpty())->listOf("link")
   host in longHosts&&path=="/url"->listOf("url","q")
   else->return fromUrl(raw)
  }
  val values=keys.flatMap{params(uri)[it].orEmpty()}.filter{it.isNotBlank()}.distinct()
  return values.singleOrNull()?.let{parseRedirect(it,depth+1)}?:DestinationInput.Unsupported
 }
 /** A Google feature ID may identify a POI without revealing its coordinates. */
 private fun unwrapGoogle(raw:String,depth:Int=0):URI? {
  if(depth>2||raw.length>4096)return null
  val uri=safeUri(raw)?:return null
  val host=uri.host.lowercase(Locale.ROOT)
  val path=uri.path.orEmpty()
  val keys=when{
   host=="maps.app.goo.gl"&&(path=="/"||path.isEmpty())->listOf("link")
   host in longHosts&&path=="/url"->listOf("url","q")
   else->return uri
  }
  val values=keys.flatMap{params(uri)[it].orEmpty()}.filter{it.isNotBlank()}.distinct()
  return values.singleOrNull()?.let{unwrapGoogle(it,depth+1)}
 }
 private val featureId=Regex("0x[0-9a-fA-F]{1,16}:0x[0-9a-fA-F]{1,16}")
 private val decimalId=Regex("[0-9]{1,20}")
 private val placeId=Regex("[A-Za-z0-9_-]{8,200}")
 private fun cid(value:String):String?=runCatching{
  if(featureId.matches(value))java.lang.Long.toUnsignedString(java.lang.Long.parseUnsignedLong(value.substringAfter(":0x"),16))
  else if(decimalId.matches(value))java.lang.Long.toUnsignedString(java.lang.Long.parseUnsignedLong(value))
  else null
 }.getOrNull()
 fun placeReference(raw:String):GooglePlaceReference?{
  val uri=unwrapGoogle(raw)?:return null
  val host=uri.host.lowercase(Locale.ROOT);val path=uri.path.orEmpty()
  if(host !in longHosts||!(path=="/maps"||path.startsWith("/maps/place")||path.startsWith("/maps/search")||(host.startsWith("maps.google.")&&path=="/")))return null
  val q=params(uri)
  val payloads=listOf(path)+q["data"].orEmpty()
  val ids=mutableListOf<String>()
  val googleIds=mutableListOf<String>()
  for(value in q["cid"].orEmpty()+q["ftid"].orEmpty()+q["ludocid"].orEmpty()){
   val id=cid(value)?:return null
   ids.add(id)
  }
  for(payload in payloads)for(match in Regex("!1s(0x[0-9a-fA-F]{1,16}:0x[0-9a-fA-F]{1,16})(?=!|/|$)").findAll(payload)){
   ids.add(cid(match.groupValues[1])?:return null)
  }
  for(value in q["query_place_id"].orEmpty()+q["place_id"].orEmpty()){
   if(!placeId.matches(value))return null
   googleIds.add(value)
  }
  if(ids.distinct().size>1||googleIds.distinct().size>1)return null
  // Prefer one CID; do not infer equivalence of different Google identifier families.
  if(ids.isNotEmpty()){
   val id=ids.first()
   return GooglePlaceReference("https://www.google.com/maps?cid="+id,"cid:"+id)
  }
  val id=googleIds.firstOrNull()?:return null
  val name=(q["query"].orEmpty()+q["q"].orEmpty()).distinct().singleOrNull()?.takeIf{it.length in 2..120}?:return null
  val encoded=java.net.URLEncoder.encode(name,"UTF-8")
  return GooglePlaceReference("https://www.google.com/maps/search/?api=1&query="+encoded+"&query_place_id="+id,"place:"+id)
 }
 fun resolvedPlacePin(raw:String,expected:GooglePlaceReference):DestinationInput.Point?{
  if(placeReference(raw)?.identity!=expected.identity)return null
  return parseRedirect(raw) as? DestinationInput.Point
 }
 private val wazeHosts=setOf("waze.com","www.waze.com","ul.waze.com")
 /** Waze links carry the pin in ll=lat,lon (or to=ll.lat,lon), so no network is needed. */
 private fun fromWaze(uri:URI):DestinationInput{
  val q=params(uri)
  val values=(q["ll"].orEmpty()+q["to"].orEmpty().filter{it.startsWith("ll.")}.map{it.removePrefix("ll.")}).map{it.trim()}.distinct()
  return values.singleOrNull()?.let{coordinates(it,"Posizione da Waze")}?:DestinationInput.Unsupported
 }
 private fun fromUrl(raw:String):DestinationInput {
  shortUrl(raw)?.let{return DestinationInput.ShortLink(it)}
  val uri=safeUri(raw)?:return DestinationInput.Unsupported
  val host=uri.host.lowercase(Locale.ROOT);val path=uri.path.orEmpty()
  if(host in wazeHosts)return fromWaze(uri)
  if(host !in longHosts || !(path=="/maps"||path.startsWith("/maps/")||(host.startsWith("maps.google.")&&path=="/")))return DestinationInput.Unsupported
  if(path.startsWith("/maps/dir"))return DestinationInput.Unsupported
  val params=params(uri)
  // Exact pin tags in a place URL outrank a display name, but never a viewport.
  if(path.startsWith("/maps/place/")||path.startsWith("/maps/search/")||placeReference(raw)!=null){
   val label=path.substringAfter("/maps/place/","").substringBefore('/').replace('+',' ').trim().take(120)
   val pins=(listOf(path)+params["data"].orEmpty()).flatMap{payload->dataPoint.findAll(payload).mapNotNull{point(it.groupValues[1],it.groupValues[2],label.ifBlank{"Luogo condiviso"})}.toList()}.distinctBy{it.lat to it.lon}
   if(pins.size==1)return pins.single()
   if(pins.size>1)return DestinationInput.Unsupported
  }
  val values=(params["query"].orEmpty()+params["q"].orEmpty()).map{it.trim()}.filter{it.isNotBlank()}.distinct()
  if(values.size>1)return DestinationInput.Unsupported
  val value=values.singleOrNull()
  if(value!=null){
   coordinates(value)?.let{return it}
   if(pair.matches(value))return DestinationInput.Unsupported
   // Place IDs are opaque and cannot be resolved from offline data.
   if(params.containsKey("query_place_id")||params.containsKey("place_id")||value.startsWith("place_id:"))return DestinationInput.Unsupported
   if(value.length in 2..120)return DestinationInput.Name(value)
   return DestinationInput.Unsupported
  }
  if(path.startsWith("/maps/search/")){
   val label=path.removePrefix("/maps/search/").substringBefore('/').replace('+',' ').trim()
   val pins=dataPoint.findAll(path).mapNotNull{point(it.groupValues[1],it.groupValues[2],label.ifBlank{"Luogo condiviso"})}.distinctBy{it.lat to it.lon}.toList()
   if(pins.size==1)return pins.single()
   if(pins.size>1)return DestinationInput.Unsupported
   if(label.length in 2..120&&!label.startsWith("@")){
    coordinates(label)?.let{return it}
    if(pair.matches(label))return DestinationInput.Unsupported
    return DestinationInput.Name(label)
   }
  }
  if(path.startsWith("/maps/place/")){
   val label=path.removePrefix("/maps/place/").substringBefore('/').replace('+',' ').trim().take(120)
   val points=dataPoint.findAll(path).mapNotNull{point(it.groupValues[1],it.groupValues[2],label.ifBlank{"Luogo condiviso"})}.distinctBy{it.lat to it.lon}.toList()
   if(points.size==1)return points.single()
   if(points.size>1)return DestinationInput.Unsupported
   if(label.length in 2..120&&!label.startsWith("@")){
    coordinates(label)?.let{return it}
    if(pair.matches(label))return DestinationInput.Unsupported
    return DestinationInput.Name(label)
   }
  }
  return DestinationInput.Unsupported
 }
 fun parse(text:String):DestinationInput {
  val value=text.trim()
  if(value.isEmpty()||value.length>4096)return DestinationInput.Unsupported
  coordinates(value)?.let{return it}
  if(pair.matches(value))return DestinationInput.Unsupported
  if(value.startsWith("geo:",true)){
   val raw=value.substring(4);val center=raw.substringBefore('?')
   val q=raw.substringAfter("?q=","").takeIf{it.isNotEmpty()}?.let(::decode)
   if(q!=null){
    val label=q.substringAfter('(',"").substringBeforeLast(')').trim()
    coordinates(q.substringBefore('(').trim(),label.ifBlank{"Coordinate GPS"})?.let{return it}
    if(q.length in 2..120&&!pair.matches(q.substringBefore('(').trim()))return DestinationInput.Name(q)
    return DestinationInput.Unsupported
   }
   return coordinates(center)?:DestinationInput.Unsupported
  }
  val urls=url.findAll(value).map{it.value.trimEnd('.',',',')',']')}.distinct().toList()
  if(urls.isNotEmpty())return if(urls.size==1)parseRedirect(urls.single())else DestinationInput.Unsupported
  if(value.contains("://")||value.startsWith("www.",true))return DestinationInput.Unsupported
  return if(value.length<=120)DestinationInput.Name(value)else DestinationInput.Unsupported
 }
}
