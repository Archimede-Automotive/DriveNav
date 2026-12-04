package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class GpsPolicyTest {
 private val sample=GpsFix(44.88,11.06,5f,20f,0.5f,1_000_000_000L)
 @Test fun recentFixAndSpeed(){assertEquals(sample,GpsPolicy.fresh(sample,2_000_000_000L));assertEquals(72,GpsPolicy.kmh(sample))}
 @Test fun staleOrInvalidFix(){assertNull(GpsPolicy.fresh(sample,12_000_000_000L));assertNull(GpsPolicy.fresh(sample.copy(accuracy=101f),2_000_000_000L));assertNull(GpsPolicy.fresh(sample.copy(lat=Double.NaN),2_000_000_000L));assertNull(GpsPolicy.fresh(sample,0L))}
 @Test fun unavailableSpeed(){assertNull(GpsPolicy.kmh(sample.copy(speed=null)));assertNull(GpsPolicy.kmh(sample.copy(speedAccuracy=null)));assertNull(GpsPolicy.kmh(sample.copy(speedAccuracy=4f)));assertNull(GpsPolicy.kmh(sample.copy(speed=Float.NaN)));assertEquals(0,GpsPolicy.kmh(sample.copy(speed=0f)))}
}
