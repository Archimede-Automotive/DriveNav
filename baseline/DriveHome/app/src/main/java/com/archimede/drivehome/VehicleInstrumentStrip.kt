package com.archimede.drivehome

import android.location.Location
import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.Surface
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/** The strip shares the existing foreground map fix. It never requests location itself.
 * The RPM cell is explicitly unavailable until a genuine read-only vehicle source exists.
 */
@Composable internal fun VehicleInstrumentStrip(
 fix:Location?,gpsEnabled:Boolean,showSpeed:Boolean,showRpm:Boolean,dark:Boolean,modifier:Modifier=Modifier
) {
 val speed=rememberGpsSpeed(fix,gpsEnabled && showSpeed)
 val muted=MaterialTheme.colorScheme.onSurfaceVariant
 val ink=MaterialTheme.colorScheme.onSurface
 val accent=MaterialTheme.colorScheme.primary
 val surface=if(dark)listOf(Color(0xFF25282D),Color(0xFF151619)) else listOf(Color(0xFFF2F3F5),Color(0xFFE5E7EB))
 Column(modifier.background(Brush.verticalGradient(surface),RoundedCornerShape(14.dp))
  .border(1.dp,accent.copy(alpha=if(dark)0.38f else 0.22f),RoundedCornerShape(14.dp))
  .padding(horizontal=10.dp,vertical=6.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
  Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
   if(showSpeed) Box(Modifier.weight(1f),contentAlignment=Alignment.Center) {
    Canvas(Modifier.matchParentSize()){
     val inset=2.dp.toPx()
     val edge=Path().apply{
      moveTo(size.width*0.22f,inset);lineTo(inset,size.height*0.5f);lineTo(size.width*0.22f,size.height-inset)
      moveTo(size.width*0.78f,inset);lineTo(size.width-inset,size.height*0.5f);lineTo(size.width*0.78f,size.height-inset)
     }
     drawPath(edge,accent.copy(alpha=if(dark)0.85f else 0.65f),style=Stroke(width=2.dp.toPx()))
    }
    Column(Modifier.padding(horizontal=12.dp),horizontalAlignment=Alignment.CenterHorizontally) {
     Text(speed?.toString()?:"—",color=ink,style=TextStyle(fontSize=44.sp,lineHeight=46.sp,fontWeight=FontWeight.Bold,fontFeatureSettings="tnum"),maxLines=1)
     Text("km/h",color=muted,style=MaterialTheme.typography.labelSmall)
     Text(stringResource(if(!gpsEnabled)R.string.gps_off else if(speed==null)R.string.speed_unavailable else R.string.speed_gps_estimate),color=if(speed==null)muted else accent,style=MaterialTheme.typography.labelSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
   }
   if(showSpeed&&showRpm)Box(Modifier.width(1.dp).height(48.dp).background(muted.copy(alpha=0.25f)))
   if(showRpm) Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(4.dp)) {
    Text(stringResource(R.string.instrument_rpm),color=muted,style=MaterialTheme.typography.labelSmall,maxLines=1)
    Row(verticalAlignment=Alignment.Bottom,horizontalArrangement=Arrangement.spacedBy(4.dp)) {
     Text("—",color=ink,style=TextStyle(fontSize=30.sp,lineHeight=32.sp,fontWeight=FontWeight.SemiBold,fontFeatureSettings="tnum"),maxLines=1)
     Text("rpm",color=muted,style=MaterialTheme.typography.labelSmall,modifier=Modifier.padding(bottom=4.dp))
    }
    Canvas(Modifier.fillMaxWidth().height(9.dp)){
     val count=24;val cell=size.width/count
     val w=(cell*0.60f).coerceAtLeast(0.1f)
     for(i in 0 until count){
      val x=i*cell
      val path=Path().apply{moveTo(x+cell*0.35f,0f);lineTo(x+cell*0.35f+w,0f);lineTo(x+w,size.height);lineTo(x,size.height);close()}
      drawPath(path,muted.copy(alpha=0.26f))
     }
    }
    Text(stringResource(R.string.rpm_unavailable),color=muted,style=MaterialTheme.typography.labelSmall,maxLines=1,overflow=TextOverflow.Ellipsis)
   }
  }
 }
}

/** Shared expiry and quality policy for both compact overlay and Home instrument. */
@Composable private fun rememberGpsSpeed(fix:Location?,enabled:Boolean):Int? {
 var expired by remember(fix,enabled){mutableStateOf(false)}
 LaunchedEffect(fix,enabled) {
  if(fix!=null && enabled){
   val age=(SystemClock.elapsedRealtimeNanos()-fix.elapsedRealtimeNanos)/1_000_000L
   delay((InstrumentPolicy.SPEED_MAX_AGE_MS-age).coerceIn(0L,InstrumentPolicy.SPEED_MAX_AGE_MS))
   expired=true
  }
 }
 return if(!expired && enabled && fix!=null && fix.hasSpeed())
  InstrumentPolicy.speedKmh(fix.speed,(SystemClock.elapsedRealtimeNanos()-fix.elapsedRealtimeNanos)/1_000_000L,if(fix.hasSpeedAccuracy())fix.speedAccuracyMetersPerSecond else null)
 else null

}
@Composable internal fun CompactGpsSpeed(fix:Location?,gpsEnabled:Boolean,modifier:Modifier=Modifier) {
 val speed=rememberGpsSpeed(fix,gpsEnabled)
 Surface(modifier=modifier,shape=RoundedCornerShape(14.dp),
  color=MaterialTheme.colorScheme.surface,
  border=androidx.compose.foundation.BorderStroke(1.dp,MaterialTheme.colorScheme.primary.copy(alpha=0.5f)),
  shadowElevation=3.dp) {
  Column(Modifier.widthIn(min=72.dp).padding(horizontal=10.dp,vertical=6.dp),horizontalAlignment=Alignment.CenterHorizontally) {
   Text(speed?.toString()?:"—",style=TextStyle(fontSize=32.sp,lineHeight=34.sp,fontWeight=FontWeight.Bold,fontFeatureSettings="tnum"),color=MaterialTheme.colorScheme.onSurface,maxLines=1)
   Text("km/h",style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
   Text(stringResource(R.string.speed_gps_short),style=MaterialTheme.typography.labelSmall,color=MaterialTheme.colorScheme.onSurfaceVariant)
  }
 }
}
