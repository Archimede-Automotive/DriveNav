package com.archimede.drivehome
import org.junit.Test
import org.junit.Assert.*
class NavigatorTest {
 @Test fun knownNavigators() { assertTrue(isNavigator("com.google.android.apps.maps")); assertTrue(isNavigator("com.waze")); assertTrue(isNavigator("net.osmand.plus")) }
 @Test fun unrelatedApps() { assertFalse(isNavigator("com.archimede.drivewave")); assertFalse(isNavigator("")) }
}
