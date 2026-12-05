package com.archimede.drivenav
import org.junit.Assert.*
import org.junit.Test
import java.time.ZonedDateTime
class SolarAndSearchTest{
 @Test fun solarWinterSummerAndManual(){
  val w=ZonedDateTime.parse("2026-12-03T17:20:00+01:00[Europe/Rome]")
  val s=ZonedDateTime.parse("2026-06-21T19:00:00+02:00[Europe/Rome]")
  assertTrue(SolarTheme.dark("auto",w,SolarTheme.calculate(w,41.9028,12.4964),false))
  assertFalse(SolarTheme.dark("auto",s,SolarTheme.calculate(s,41.9028,12.4964),true))
  assertTrue(SolarTheme.dark("dark",s,null,false));assertFalse(SolarTheme.dark("light",w,null,true))
  assertTrue(SolarTheme.dark("auto",w,null,true))
 }
 @Test fun numericCivicNeverPrefix(){assertEquals("\"via*\" \"roma*\" \"12\"",SearchPolicy.expression("Via Roma 12"));assertEquals("citta",SearchPolicy.normalize("Città"))}
 @Test fun cityExactFirst(){val c=CityResult("Modena","Emilia-Romagna",44.0,11.0,id=1);val d=CityResult("Via Modena","Italia",44.1,11.0,"STREET",id=2);assertEquals(listOf(c,d),SearchPolicy.merge(listOf(c),listOf(d),"Modena"))}
}
