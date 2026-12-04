package com.archimede.drivehome
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime
import java.time.ZoneId
class SolarThemeTest {
 @Test fun winterAndSummerRome(){
  val winter=ZonedDateTime.parse("2026-12-03T17:20:00+01:00[Europe/Rome]")
  val w=SolarTheme.calculate(winter,41.9028,12.4964)!!
  assertTrue(SolarTheme.dark(ThemeMode.AUTOMATIC,winter,w))
  assertTrue(w.sunrise!!.atZone(w.zone).hour in 7..8)
  assertTrue(w.sunset!!.atZone(w.zone).hour in 16..17)
  val summer=ZonedDateTime.parse("2026-06-21T19:00:00+02:00[Europe/Rome]")
  val s=SolarTheme.calculate(summer,41.9028,12.4964)!!
  assertFalse(SolarTheme.dark(ThemeMode.AUTOMATIC,summer,s))
  assertTrue(s.sunset!!.atZone(s.zone).hour in 20..21)
  assertTrue(SolarTheme.dark(ThemeMode.DARK,summer,s))
  assertFalse(SolarTheme.dark(ThemeMode.LIGHT,winter,w))
 }
 @Test fun polarAndFallback(){
  val now=ZonedDateTime.parse("2026-12-21T12:00:00+01:00[Europe/Oslo]")
  val polar=SolarTheme.calculate(now,78.0,15.0)!!
  assertTrue(polar.transitions.isEmpty())
  assertTrue(SolarTheme.dark(ThemeMode.AUTOMATIC,now,polar))
  assertFalse(SolarTheme.dark(ThemeMode.AUTOMATIC,now,null))
  assertFalse(SolarTheme.dark(ThemeMode.AUTOMATIC,now.plusDays(1),polar))
  assertFalse(SolarTheme.dark(ThemeMode.AUTOMATIC,now.withZoneSameInstant(ZoneId.of("UTC")),polar))
  assertNull(SolarTheme.calculate(now,Double.NaN,0.0))
 }
 @Test fun transitionBoundaryAndDst(){
  val now=ZonedDateTime.parse("2026-03-29T12:00:00+02:00[Europe/Rome]")
  val s=SolarTheme.calculate(now,41.9028,12.4964)!!
  val rise=s.sunrise!!;val set=s.sunset!!
  assertFalse(s.isLight(rise.minusSeconds(1)))
  assertTrue(s.isLight(rise))
  assertTrue(s.isLight(set.minusSeconds(1)))
  assertFalse(s.isLight(set))
  assertEquals(7200,rise.atZone(s.zone).offset.totalSeconds)
 }
}
