package com.archimede.drivenav
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

class MapsResolutionTest {
 private val sample="https://maps.app.goo.gl/SampleToken123456?g_st=ac"
 @Test fun shareSuffixAndCoordinatePath()=runBlocking {
  val r=MapsLinkResolver.resolve(sample){url->
   assertEquals("https://maps.app.goo.gl/SampleToken123456",url)
   MapsHttpReply(302,"https://www.google.com/maps/place/44.5,10.5")
  } as MapsResolution.Found
  val p=r.destination as DestinationInput.Point
  assertEquals(44.5,p.lat,0.0);assertEquals(10.5,p.lon,0.0)
 }
 @Test fun googleWrapperAndSearchPin()=runBlocking {
  val link="https://www.google.com/maps/search/Test/@44.1,10.1,15z/data=!3d44.5!4d10.5"
  val encoded=java.net.URLEncoder.encode(link,"UTF-8")
  val r=MapsLinkResolver.resolve(sample){MapsHttpReply(302,"https://maps.app.goo.gl/?link="+encoded)} as MapsResolution.Found
  assertEquals(44.5,(r.destination as DestinationInput.Point).lat,0.0)
 }
 @Test fun rejectUntrustedRedirect()=runBlocking {
  var calls=0
  val r=MapsLinkResolver.resolve(sample){calls++;MapsHttpReply(302,"https://evil.example/maps?q=44,10")}
  assertTrue(r is MapsResolution.Failure);assertEquals(1,calls)
 }
 @Test fun rejectViewportAndOpaqueId()=runBlocking {
  listOf("https://www.google.com/maps/@44,10,15z","https://www.google.com/maps?cid=123").forEach{url->
   assertTrue(MapsLinkResolver.resolve(sample){MapsHttpReply(302,url)} is MapsResolution.Failure)
  }
 }
 @Test fun diagnoseHttpStatusAndNoRedirect()=runBlocking {
  val r=MapsLinkResolver.resolve(sample){MapsHttpReply(404,null)} as MapsResolution.Failure
  assertTrue(r.reason.contains("404"))
  val page=MapsLinkResolver.resolve(sample){MapsHttpReply(200,null)} as MapsResolution.Failure
  assertTrue(page.reason.contains("senza reindirizzamento"))
 }
 @Test fun rejectInvalidCoordinatePlace(){
  assertEquals(DestinationInput.Unsupported,DestinationParser.parse("https://www.google.com/maps/place/91,10"))
 }
 @Test fun rejectWrapperToArbitraryHost(){
  assertEquals(DestinationInput.Unsupported,DestinationParser.parseRedirect("https://maps.app.goo.gl/?link=https%3A%2F%2Fevil.example%2Fmaps%3Fq%3D44%2C10"))
 }
}
