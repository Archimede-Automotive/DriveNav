package com.archimede.drivenav

import java.net.HttpURLConnection
import java.net.URI
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal sealed class MapsResolution {
 data class Found(val destination:DestinationInput):MapsResolution()
 data class Failure(val reason:String):MapsResolution()
 data class NeedsPlacePage(val reference:GooglePlaceReference):MapsResolution()
}
internal data class MapsHttpReply(val status:Int,val location:String?)

/** Only user-confirmed allowlisted short URLs are requested.
 * No HTML bodies, arbitrary hosts, GPS, or app data. Diagnostics contain no URL.
 */
internal object MapsLinkResolver {
 private fun request(url:String):MapsHttpReply {
  val connection=URI(url).toURL().openConnection() as HttpURLConnection
  return try{
   connection.instanceFollowRedirects=false
   connection.connectTimeout=5000;connection.readTimeout=5000
   connection.useCaches=false
   connection.requestMethod="GET"
   connection.setRequestProperty("Accept","text/html,application/xhtml+xml,*/*;q=0.8")
   MapsHttpReply(connection.responseCode,connection.getHeaderField("Location"))
  }finally{connection.disconnect()}
 }
 suspend fun resolve(raw:String,transport:(String)->MapsHttpReply=::request):MapsResolution {
  var current=DestinationParser.shortUrl(raw)?:return MapsResolution.Failure("Formato del link breve non valido.")
  val seen=mutableSetOf<String>()
  repeat(5){
   currentCoroutineContext().ensureActive()
   if(!seen.add(current))return MapsResolution.Failure("Google ha restituito un ciclo di reindirizzamenti.")
   val response=transport(current)
   currentCoroutineContext().ensureActive()
   if(response.status !in setOf(301,302,303,307,308)){
    return MapsResolution.Failure(if(response.status==200)
     "Google ha restituito una pagina senza reindirizzamento. Apri il link nel browser e copia il collegamento completo."
     else "Google non ha risolto il link (HTTP "+response.status+").")
   }
   val location=response.location?.takeIf{it.length in 1..4096}
    ?:return MapsResolution.Failure("Reindirizzamento di Google incompleto.")
   val next=runCatching{URI(current).resolve(location).toString()}.getOrNull()
    ?:return MapsResolution.Failure("Reindirizzamento non valido.")
   val parsed=DestinationParser.parseRedirect(next)
   if(parsed is DestinationInput.Point)return MapsResolution.Found(parsed)
   DestinationParser.placeReference(next)?.let{return MapsResolution.NeedsPlacePage(it)}
   when(parsed){
    is DestinationInput.ShortLink->current=parsed.url
    is DestinationInput.Name->return MapsResolution.Found(parsed)
    else->return MapsResolution.Failure("Il link non contiene coordinate o un nome utilizzabile. Aprilo nel browser e copia le coordinate del luogo.")
   }
  }
  return MapsResolution.Failure("Troppi reindirizzamenti di Google.")
 }
}
