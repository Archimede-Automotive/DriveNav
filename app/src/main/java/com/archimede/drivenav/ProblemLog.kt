package com.archimede.drivenav

import java.time.Instant

/** Opt-in, in-memory trace of the last minutes of a journey. Nothing is written to
 * storage or sent: the user saves it to a file of their choice from Settings. */
internal object ProblemLog{
 const val MAX_AGE_MS=15*60_000L
 const val MAX_LINES=3000
 private val lines=ArrayDeque<Pair<Long,String>>()
 @Volatile var enabled=false
  private set
 @Synchronized fun setEnabled(value:Boolean){enabled=value;if(!value)lines.clear()}
 @Synchronized fun add(text:String,now:Long=System.currentTimeMillis()){
  if(!enabled)return
  lines.addLast(now to text)
  while(lines.size>MAX_LINES||(lines.isNotEmpty()&&now-lines.first().first>MAX_AGE_MS))lines.removeFirst()
 }
 fun fix(f:GpsFix)=add("fix,"+f.lat+","+f.lon+",acc="+f.accuracy+",speed="+f.speed+",bearing="+MotionPolicy.measuredBearing(f))
 @Synchronized fun size():Int=lines.size
 @Synchronized fun export(header:String):String=buildString{
  appendLine(header)
  lines.forEach{(time,text)->appendLine(Instant.ofEpochMilli(time).toString()+","+text)}
 }
}
