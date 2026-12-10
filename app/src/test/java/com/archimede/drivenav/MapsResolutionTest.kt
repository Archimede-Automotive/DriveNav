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
  assertTrue(MapsLinkResolver.resolve(sample){MapsHttpReply(302,"https://www.google.com/maps/@44,10,15z")} is MapsResolution.Failure)
  val opaque=MapsLinkResolver.resolve(sample){MapsHttpReply(302,"https://www.google.com/maps?cid=123")} as MapsResolution.NeedsPlacePage
  assertEquals("cid:123",opaque.reference.identity)
 }
 @Test fun poiIdRequiresMatchingPin()=runBlocking {
  val partial="https://www.google.com/maps/place//data=!4m2!3m1!1s0x123:0x7b"
  val r=MapsLinkResolver.resolve(sample){MapsHttpReply(302,partial)} as MapsResolution.NeedsPlacePage
  assertEquals("cid:123",r.reference.identity)
  val expanded="https://www.google.com/maps/place/Test/@44.1,10.1,15z/data=!1s0x123:0x7b!8m2!3d44.5!4d10.5"
  assertEquals(44.5,DestinationParser.resolvedPlacePin(expanded,r.reference)!!.lat,0.0)
  assertNull(DestinationParser.resolvedPlacePin(expanded.replace("0x7b","0x7c"),r.reference))
  assertNull(DestinationParser.resolvedPlacePin(partial,r.reference))
 }
 @Test fun explicitPinInQueryData(){
  val p=DestinationParser.parse("https://www.google.com/maps/place/Test?data=!1s0x123:0x7b!3d44.5!4d10.5") as DestinationInput.Point
  assertEquals(44.5,p.lat,0.0)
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
