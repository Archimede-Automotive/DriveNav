package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
class GpsLeaseTest{
 @Test fun serviceTakesOverWithoutActivityReleaseStoppingIt(){val lease=GpsLease();val ui=Any();val service=Any();assertTrue(lease.claim(ui,false));assertTrue(lease.claim(service,true));assertFalse(lease.release(ui));assertFalse(lease.idle());assertFalse(lease.claim(ui,false));assertTrue(lease.release(service));assertTrue(lease.idle())}
 @Test fun uiCanReclaimAfterJourneyEnds(){val lease=GpsLease();val ui=Any();val service=Any();lease.claim(service,true);lease.release(service);assertTrue(lease.claim(ui,false));assertTrue(lease.release(ui))}
 @Test fun obsoleteOwnerCannotStopNewOwner(){val lease=GpsLease();val old=Any();val fresh=Any();lease.claim(old,false);lease.claim(fresh,false);assertFalse(lease.release(old));assertTrue(lease.release(fresh))}
}
