package com.archimede.drivenav

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.ZonedDateTime
import kotlin.math.*

/** Derived local-day transitions only; no coordinates in the retained schedule. */
internal data class SolarTransition(val at:Instant,val daylight:Boolean)
internal data class SolarDay(val date:LocalDate,val zone:ZoneId,val startsLight:Boolean,val transitions:List<SolarTransition>) {
 fun matches(now:ZonedDateTime)=date==now.toLocalDate() && zone==now.zone
 fun isLight(at:Instant)=transitions.lastOrNull{!it.at.isAfter(at)}?.daylight ?: startsLight
 val sunrise get()=transitions.firstOrNull{it.daylight}?.at
 val sunset get()=transitions.firstOrNull{!it.daylight}?.at
}
internal object SolarTheme {
 // NOAA approximate solar position: apparent sunrise/sunset at zenith 90.833 degrees.
 // UTC ephemeris; local-day bounds are actual zone instants, including DST changes.
 private fun daylight(at:Instant,lat:Double,lon:Double):Boolean {
  val utc=at.atZone(ZoneOffset.UTC)
  val hour=utc.hour+utc.minute/60.0+utc.second/3600.0
  val g=2*PI/utc.toLocalDate().lengthOfYear()*(utc.dayOfYear-1+(hour-12)/24.0)
  val eq=229.18*(0.000075+0.001868*cos(g)-0.032077*sin(g)-0.014615*cos(2*g)-0.040849*sin(2*g))
  val dec=0.006918-0.399912*cos(g)+0.070257*sin(g)-0.006758*cos(2*g)+0.000907*sin(2*g)-0.002697*cos(3*g)+0.00148*sin(3*g)
  val ha=Math.toRadians((hour*60+eq+4*lon)/4-180)
  val phi=Math.toRadians(lat)
  return sin(phi)*sin(dec)+cos(phi)*cos(dec)*cos(ha)>=cos(Math.toRadians(90.833))
 }
 fun calculate(now:ZonedDateTime,lat:Double,lon:Double):SolarDay? {
  if(!lat.isFinite() || !lon.isFinite() || lat !in -90.0..90.0 || lon !in -180.0..180.0)return null
  val date=now.toLocalDate()
  val start=date.atStartOfDay(now.zone).toInstant()
  val end=date.plusDays(1).atStartOfDay(now.zone).toInstant()
  if(!end.isAfter(start))return null
  var previous=start
  val first=daylight(start,lat,lon)
  var light=first
  val events=mutableListOf<SolarTransition>()
  // A one-minute scan catches short daylight intervals; refine crossings to one second.
  while(previous<end) {
   val next=minOf(previous.plusSeconds(60),end)
   val nextLight=daylight(next,lat,lon)
   if(nextLight!=light) {
    var lo=previous.epochSecond;var hi=next.epochSecond
    while(hi-lo>1) {
     val mid=lo+(hi-lo)/2
     if(daylight(Instant.ofEpochSecond(mid),lat,lon)==light)lo=mid else hi=mid
    }
    val crossing=Instant.ofEpochSecond(hi)
    if(crossing<end)events.add(SolarTransition(crossing,nextLight))
    light=nextLight
   }
   previous=next
  }
  return SolarDay(date,now.zone,first,events.toList())
 }
 fun dark(mode:String,now:ZonedDateTime,schedule:SolarDay?,systemDark:Boolean):Boolean=when(mode){
 "dark"->true;"light"->false;else->if(schedule?.matches(now)==true)!schedule.isLight(now.toInstant()) else systemDark
 }
}
