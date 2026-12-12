package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class FreeDriveLimitPolicyTest{
 private val fix=GpsFix(44.0,11.0,5f,10f,0.5f,10_000_000_000L,0f,5f)
 private val sample=FreeDriveLimitSample(fix,RoadLimit(50,false))
 @Test fun ownFreshSameDirection(){
  assertEquals(sample,FreeDriveLimitPolicy.current(sample,fix,10_200_000_000L))
  assertEquals(sample,FreeDriveLimitPolicy.current(sample,fix.copy(lat=44.00005,elapsedNanos=10_500_000_000L),10_600_000_000L))
 }
 @Test fun rejectsStaleTurnJumpAndBadGps(){
  assertNull(FreeDriveLimitPolicy.current(sample,fix,12_000_000_000L))
  assertNull(FreeDriveLimitPolicy.current(sample,fix.copy(bearing=90f),10_100_000_000L))
  assertNull(FreeDriveLimitPolicy.current(sample,fix.copy(lat=44.01),10_100_000_000L))
  assertNull(FreeDriveLimitPolicy.current(sample,fix.copy(accuracy=20f),10_100_000_000L))
  assertNull(FreeDriveLimitPolicy.current(sample,null,10_100_000_000L))
  assertNull(FreeDriveLimitPolicy.current(sample,fix.copy(speed=0f),10_100_000_000L))
 }
 @Test fun preIpcRejectionsKeepExistingSafetyGates(){
  val now=10_200_000_000L
  assertNull(FreeDriveLimitPolicy.rejectionReason(fix,now))
  assertEquals("GPS_MISSING",FreeDriveLimitPolicy.rejectionReason(null,now))
  assertEquals("GPS_INVALID_OR_STALE",FreeDriveLimitPolicy.rejectionReason(fix.copy(lat=Double.NaN),now))
  assertEquals("GPS_STALE",FreeDriveLimitPolicy.rejectionReason(fix,12_000_000_000L))
  assertEquals("GPS_ACCURACY",FreeDriveLimitPolicy.rejectionReason(fix.copy(accuracy=13f),now))
  assertEquals("GPS_BEARING",FreeDriveLimitPolicy.rejectionReason(fix.copy(bearing=null),now))
  assertEquals("GPS_BEARING_ACCURACY",FreeDriveLimitPolicy.rejectionReason(fix.copy(bearingAccuracy=null),now))
  assertEquals("GPS_SPEED",FreeDriveLimitPolicy.rejectionReason(fix.copy(speed=2.9f),now))
  val boundary=fix.copy(accuracy=12f,bearingAccuracy=25f,speed=3f)
  assertEquals(boundary,FreeDriveLimitPolicy.eligible(boundary,11_500_000_000L))
  assertNull(FreeDriveLimitPolicy.eligible(boundary,11_500_000_001L))
 }
 @Test fun provenance(){
  assertEquals(RoadLimit(50,false),FreeDriveLimitPolicy.fromOrigin(50,"EXPLICIT_OSM"))
  assertEquals(RoadLimit(50,true),FreeDriveLimitPolicy.fromOrigin(50,"LEGACY_NUMERIC"))
  assertEquals(RoadLimit(50,true),FreeDriveLimitPolicy.fromOrigin(50,"ENCODED_IMPLICIT"))
  assertNull(FreeDriveLimitPolicy.fromOrigin(50,"UNKNOWN"))
 }
}
