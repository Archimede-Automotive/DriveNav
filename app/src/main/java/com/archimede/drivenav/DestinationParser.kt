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
 private fun fromUrl(raw:String):DestinationInput {
  shortUrl(raw)?.let{return DestinationInput.ShortLink(it)}
  val uri=safeUri(raw)?:return DestinationInput.Unsupported
  val host=uri.host.lowercase(Locale.ROOT);val path=uri.path.orEmpty()
  if(host !in longHosts || !(path=="/maps"||path.startsWith("/maps/")||(host.startsWith("maps.google.")&&path=="/")))return DestinationInput.Unsupported
  if(path.startsWith("/maps/dir"))return DestinationInput.Unsupported
  val params=params(uri)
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
