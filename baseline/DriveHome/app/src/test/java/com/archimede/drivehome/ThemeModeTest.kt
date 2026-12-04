package com.archimede.drivehome
import org.junit.Test
import org.junit.Assert.*
class ThemeModeTest {
 @Test fun automaticBoundaries() { assertTrue(darkAt(ThemeMode.AUTOMATIC,6)); assertFalse(darkAt(ThemeMode.AUTOMATIC,7)); assertFalse(darkAt(ThemeMode.AUTOMATIC,18)); assertTrue(darkAt(ThemeMode.AUTOMATIC,19)) }
 @Test fun manualOverrides() { assertTrue(darkAt(ThemeMode.DARK,12)); assertFalse(darkAt(ThemeMode.LIGHT,0)) }
}
