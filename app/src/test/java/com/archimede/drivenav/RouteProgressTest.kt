package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class RouteProgressTest{
 private val route=RoutePreview(listOf(RoutePoint(44.0,11.0),RoutePoint(44.001,11.0),RoutePoint(44.002,11.0)),222,100,listOf(0f,80f,100f))
 private fun fix(lat:Double,lon:Double=11.0,t:Long=1_000_000_000L,accuracy:Float=5f)=GpsFix(lat,lon,accuracy,10f,0.5f,t,0f,5f)
 @Test fun remainingDistanceAndEngineTime(){val tracker=RouteProgressTracker(route);val p=tracker.match(fix(44.001),null)!!;assertEquals(111.0,p.metres.toDouble(),2.0);assertEquals(20,p.seconds);assertEquals(RoutePoint(44.002,11.0),route.remainingPoints(p).last());assertTrue(route.remainingPoints(p).first().lat>=44.00099)}
 @Test fun offRouteAndPoorAccuracy(){val tracker=RouteProgressTracker(route);assertNull(tracker.match(fix(44.001,11.002),null));assertNull(tracker.match(fix(44.001,accuracy=40f),null))}
 @Test fun doesNotRestoreTravelledLine(){val t=RouteProgressTracker(route);val p=t.match(fix(44.001),null)!!;val q=t.match(fix(44.0009,t=2_000_000_000L),p)!!;assertEquals(p.along,q.along,0.01)}
 @Test fun rejectsOppositeHeading(){assertNull(RouteProgressTracker(route).match(fix(44.001).copy(bearing=180f),null))}
 @Test fun invalidCoordinatesAndRepeatedFixDoNotProduceMatch(){
  val tracker=RouteProgressTracker(route)
  val first=tracker.match(fix(44.001),null)!!
  assertNull(tracker.match(fix(44.001),first))
  assertNull(tracker.match(fix(Double.NaN),null))
  assertNull(tracker.match(fix(44.001,lon=181.0),null))
 }
 @Test fun roundedZeroDoesNotEraseLastPart(){
  val point=RoutePoint(44.001999,11.0)
  val p=RouteProgress(1,.999,221.9,point,0,0,1L)
  assertEquals(listOf(point,route.points.last()),route.remainingPoints(p))
  assertTrue(route.remainingPoints(p.copy(fraction=1.0,point=route.points.last())).isEmpty())
 }
 @Test fun staleFixNotReused(){val old=fix(44.0);assertFalse(GpsPolicy.accept(null,old,12_000_000_000L));assertFalse(GpsPolicy.accept(old,old,2_000_000_000L));assertTrue(GpsPolicy.accept(null,old,2_000_000_000L))}
}
