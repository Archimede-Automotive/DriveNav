package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class DestinationParserTest {
 @Test fun explicitCoordinates(){val p=DestinationParser.parse("44.123, 10.321") as DestinationInput.Point;assertEquals(44.123,p.lat,0.0);assertEquals(10.321,p.lon,0.0)}
 @Test fun invalidCoordinatesRejected(){assertEquals(DestinationInput.Unsupported,DestinationParser.parse("91, 10"))}
 @Test fun geoPin(){val p=DestinationParser.parse("geo:0,0?q=44.5,10.5(Test)") as DestinationInput.Point;assertEquals("Test",p.label)}
 @Test fun mapsQuery(){assertTrue(DestinationParser.parse("https://www.google.com/maps/search/?api=1&query=44.5%2C10.5") is DestinationInput.Point)}
 @Test fun mapsPlaceNotViewport(){val p=DestinationParser.parse("https://www.google.com/maps/place/Test/@44.1,10.1,15z/data=!3d44.5!4d10.5") as DestinationInput.Point;assertEquals(44.5,p.lat,0.0)}
 @Test fun noViewportAsPin(){assertEquals(DestinationInput.Unsupported,DestinationParser.parse("https://www.google.com/maps/@44.1,10.1,15z"))}
 @Test fun shortLinkOnlyAllowlisted(){assertEquals(DestinationInput.ShortLink("https://maps.app.goo.gl/Qv4AzTBqVt7ckfFy7"),DestinationParser.parse("Luogo\nhttps://maps.app.goo.gl/Qv4AzTBqVt7ckfFy7?g_st=ac"))}
 @Test fun rejectUntrusted(){listOf("https://maps.app.goo.gl.evil.com/x","https://maps.app.goo.gl@evil.com/x","http://maps.app.goo.gl/x","https://maps.app.goo.gl:444/x","https://evil.com/maps?q=44,10","file:///etc/passwd").forEach{assertEquals(it,DestinationInput.Unsupported,DestinationParser.parse(it))}}
 @Test fun ambiguousQuery(){assertEquals(DestinationInput.Unsupported,DestinationParser.parse("https://www.google.com/maps?q=44,10&query=45,11"))}
 @Test fun nameIsSearchNotPin(){assertEquals(DestinationInput.Name("Modena"),DestinationParser.parse("https://www.google.com/maps/search/?api=1&query=Modena"))}
 @Test fun placeIdNotCoordinate(){assertEquals(DestinationInput.Unsupported,DestinationParser.parse("https://www.google.com/maps/search/?api=1&query=Modena&query_place_id=opaque"))}
}
