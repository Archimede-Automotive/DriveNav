package com.archimede.drivenav

import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Only a user-confirmed Google Maps short link may cause a network request.
 * Never follow arbitrary hosts or fetch HTML, never send GPS or app data.
 */
internal object MapsLinkResolver {
 suspend fun resolve(raw:String):DestinationInput {
  var current=DestinationParser.shortUrl(raw)?:return DestinationInput.Unsupported
  val seen=mutableSetOf<String>()
  repeat(5){
   currentCoroutineContext().ensureActive()
   if(!seen.add(current))return DestinationInput.Unsupported
   val connection=URI(current).toURL().openConnection() as HttpURLConnection
   val next=try{
    connection.instanceFollowRedirects=false
    connection.connectTimeout=5000;connection.readTimeout=5000
    connection.useCaches=false
    connection.requestMethod="GET"
    connection.setRequestProperty("Accept","text/plain")
    if(connection.responseCode !in setOf(301,302,303,307,308))return DestinationInput.Unsupported
    val location=connection.getHeaderField("Location")?:return DestinationInput.Unsupported
    if(location.length>4096)return DestinationInput.Unsupported
    URI(current).resolve(location).toString()
   }finally{connection.disconnect()}
   if(!next.startsWith("https://",ignoreCase=true))return DestinationInput.Unsupported
   when(val parsed=DestinationParser.parse(next)){
    is DestinationInput.ShortLink->current=parsed.url
    is DestinationInput.Point->return parsed
    is DestinationInput.Name->return parsed
    DestinationInput.Unsupported->return parsed
   }
  }
  return DestinationInput.Unsupported
 }
}
