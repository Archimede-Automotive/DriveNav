package com.archimede.drivenav
import androidx.compose.runtime.*
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import java.time.ZonedDateTime
import java.time.format.DateTimeFormatter
import kotlin.math.roundToInt
internal data class SolarSchedule(val now:ZonedDateTime,val day:SolarDay?){
 fun description():String{
  if(day?.matches(now)!=true)return "Auto: tema Android finché non è disponibile la posizione GPS."
  val fmt=DateTimeFormatter.ofPattern("HH:mm")
  val rise=day.sunrise?.atZone(day.zone)?.format(fmt)
  val set=day.sunset?.atZone(day.zone)?.format(fmt)
  return if(rise!=null&&set!=null)"Auto solare · Alba $rise · Tramonto $set (stimati)" else "Auto solare · "+if(day.isLight(now.toInstant()))"Giorno" else "Notte"
 }
}
@Composable internal fun rememberSolarSchedule(fix:GpsFix?,enabled:Boolean):SolarSchedule{
 var now by remember{mutableStateOf(ZonedDateTime.now())}
 var schedule by remember{mutableStateOf<SolarDay?>(null)}
 LaunchedEffect(Unit){while(true){now=ZonedDateTime.now();delay(1000)}}
 val cell=fix?.let{(it.lat*10).roundToInt() to (it.lon*10).roundToInt()}
 LaunchedEffect(cell,now.toLocalDate(),now.zone,enabled){
  if(!enabled){schedule=null;return@LaunchedEffect}
  if(cell!=null)schedule=withContext(Dispatchers.Default){SolarTheme.calculate(now,cell.first/10.0,cell.second/10.0)}
 }
 return SolarSchedule(now,schedule)
}
