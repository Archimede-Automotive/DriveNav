package com.archimede.roadshared

import android.content.*
import android.content.pm.PackageManager
import android.os.*
import java.security.MessageDigest

internal data class SharedRoadFix(val lat:Double,val lon:Double,val accuracy:Double,val elapsed:Long,val bearing:Double?,val speed:Double?)
internal data class SharedRoadStats(val known:Int=0,val unknown:Int=0,val agree:Int=0,val differ:Int=0,val reader:Int=0,val errors:Int=0,val reasons:Map<String,Int> = emptyMap()){
 fun add(road:Int?,legacy:Int?,readOnly:Boolean,error:Boolean)=when{
  error->copy(errors=errors+1)
  readOnly->copy(reader=reader+1)
  road==null->copy(unknown=unknown+1)
  else->copy(known=known+1,agree=agree+if(legacy==road)1 else 0,differ=differ+if(legacy!=null&&legacy!=road)1 else 0)
 }
 fun addReason(raw:String):SharedRoadStats{
  val code=if(raw in setOf("NO_RUNTIME","NO_OBSERVATION","WARMING_UP","INVALID_FIX","STALE_FIX","LOW_ACCURACY","INSUFFICIENT_MOTION","NO_DATA","NO_CANDIDATES","DATA_ERROR","STALE_DATA","OVERFLOW","DISTANCE","DIRECTION","DISCONTINUITY","AMBIGUOUS","MATCHED_UNKNOWN_LIMIT","MATCHED","CORRELATION_FAILED","STALE_SNAPSHOT","CLIENT_REJECTED","REQUEST_REJECTED","LEGACY_UNKNOWN","GPS_MISSING","GPS_INVALID_OR_STALE","GPS_STALE","GPS_ACCURACY","GPS_BEARING","GPS_BEARING_ACCURACY","GPS_SPEED"))raw else "OTHER"
  val count=(reasons[code]?:0).coerceAtMost(Int.MAX_VALUE-1)+1
  return copy(reasons=reasons+(code to count))
 }
 fun summary()="DriveRoad · noti $known · ignoti $unknown · uguali $agree · diversi $differ · letture $reader · errori $errors"
 fun reasonSummary()=reasons.entries.sortedByDescending{it.value}.joinToString(" · "){it.key+": "+it.value}
}
internal object SharedRoadPolicy {
 fun freshLimit(kmh:Int,fix:Long,issued:Long,wallIssued:Long,dataset:Long,now:Long,wall:Long,expected:Long?):Int? =
  kmh.takeIf{it in 5..150&&fix>0&&issued>=fix&&now>=issued&&now-fix in 0L..3500L&&wallIssued>0&&wall>=wallIssued&&dataset>0&&dataset<=wall&&wall-dataset<=90L*86400000L&&(expected==null||fix==expected)}
 fun valid(f:SharedRoadFix,now:Long)=f.lat.isFinite()&&f.lat in -90.0..90.0&&f.lon.isFinite()&&f.lon in -180.0..180.0&&f.accuracy.isFinite()&&f.accuracy>0&&f.accuracy<=25&&f.elapsed>0&&now-f.elapsed in 0L..1500L
}

/** Signed local provider. One producer, correlated read-only clients, one in-flight request.
 * Main looper only. Uncorrelated diagnostic snapshots never feed live display.
 */
internal class SharedRoadProbe(context:Context,private val report:(Int?,Int?,Boolean,Boolean)->Unit):AutoCloseable {
 private val app=context.applicationContext
 private val handler=Handler(Looper.getMainLooper())
 private val component=ComponentName("com.archimede.driveroad","com.archimede.driveroad.manager.RoadProviderService")
 private val pin="0f7daad9a95d79d39996d4b9764f83d43a06aea0ab29066c0314436041ca25b5"
 private var peerUid=-1
 private var service:Messenger?=null
 private var connection:ServiceConnection?=null
 private var reply:Messenger?=null
 private var owned=false
 private var claimedAt=0L
 private var nextClaim=0L
 private var nextBind=0L
 private var pending=0
 private var serial=0
 private var expectedFix:Long?=null
 var onOwnLimit:((Int?,Long?,String?)->Unit)?=null
 var onUnknownReason:((String)->Unit)?=null
 private var expectedLegacy:Int?=null
 private var lastFix=0L
 private var closed=false
 private val timeout=Runnable{report(null,null,false,true);disconnect()}
 @Suppress("DEPRECATION")
 private fun verifiedUid():Int?=try{
  val pm=app.packageManager
  val p=pm.getPackageInfo(component.packageName,if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)
  val uid=p.applicationInfo?.uid
  val signatures=if(Build.VERSION.SDK_INT>=28)p.signingInfo?.apkContentsSigners else p.signatures
  val digests=signatures?.map{MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString(""){b->"%02x".format(b.toInt() and 255)}}
  val info=pm.getServiceInfo(component,PackageManager.MATCH_DISABLED_COMPONENTS)
  if(uid!=null&&p.sharedUserId==null&&pm.getPackagesForUid(uid)?.toSet()==setOf(component.packageName)&&digests==listOf(pin)&&info.exported&&info.applicationInfo.uid==uid&&pm.getComponentEnabledSetting(component)==PackageManager.COMPONENT_ENABLED_STATE_ENABLED)uid else null
 }catch(_:Exception){null}
 private fun connect(now:Long){
  if(connection!=null||now<nextBind||closed)return
  nextBind=now+10000
  val uid=verifiedUid()?:run{report(null,null,false,true);return}
  peerUid=uid
  val callback=object:ServiceConnection{
   override fun onServiceConnected(name:ComponentName,binder:IBinder){
    if(connection!==this||closed)return
    if(name!=component||verifiedUid()!=uid){disconnect();return}
    service=Messenger(binder);handler.removeCallbacks(timeout)
   }
   override fun onServiceDisconnected(name:ComponentName){if(connection===this)disconnect()}
   override fun onBindingDied(name:ComponentName){if(connection===this)disconnect()}
   override fun onNullBinding(name:ComponentName){if(connection===this)disconnect()}
  }
  connection=callback
  reply=Messenger(Handler(Looper.getMainLooper()){m->if(connection===callback&&!closed)receive(m);true})
  try{
   if(!app.bindService(Intent().setComponent(component),callback,Context.BIND_AUTO_CREATE)){connection=null;reply=null;report(null,null,false,true)}
   else handler.postDelayed(timeout,10000)
  }catch(_:Exception){connection=null;reply=null;report(null,null,false,true)}
 }
 private fun send(op:Int,data:Bundle=Bundle(),wait:Long=4000){
  val remote=service?:return
  val back=reply?:return
  pending=op
  val seq=++serial
  try{
   remote.send(Message.obtain(null,op,1,seq).apply{this.data=data;replyTo=back})
   handler.removeCallbacks(timeout);handler.postDelayed(timeout,wait)
  }catch(_:Exception){report(null,null,false,true);disconnect()}
 }
 private fun receive(m:Message){
  if(m.sendingUid!=peerUid||m.what!=100||m.arg1!=1||m.arg2!=pending||m.data.getInt("requestId",-1)!=serial||pending==0)return
  handler.removeCallbacks(timeout)
  val op=pending;pending=0
  val ok=m.data.getBoolean("ok")
  val now=SystemClock.elapsedRealtime()
  when(op){
   1->{owned=ok;claimedAt=now;nextClaim=now+5000;if(!ok)onOwnLimit?.invoke(null,null,null)}
   2->{if(ok)send(3) else {onOwnLimit?.invoke(null,null,null);owned=false;expectedFix=null;expectedLegacy=null;nextClaim=now+3000;report(null,null,false,true)}}
   3,5->{
    val readOnly=!owned
    val road=if(ok&&m.data.containsKey("kmh"))SharedRoadPolicy.freshLimit(m.data.getInt("kmh"),m.data.getLong("fixElapsed"),m.data.getLong("issuedElapsed"),m.data.getLong("issuedWall"),m.data.getLong("datasetTimestamp"),now,System.currentTimeMillis(),expectedFix)else null
    report(road,expectedLegacy,readOnly,!ok)
    if(road==null)onUnknownReason?.invoke(when{!ok->"REQUEST_REJECTED";m.data.containsKey("kmh")->"CLIENT_REJECTED";else->m.data.getString("matchStage")?:"LEGACY_UNKNOWN"})
    val origin=m.data.getString("origin")
    val producerFix=m.data.getLong("producerFixElapsed",-1L)
    val correlated=op==5&&expectedFix?.let{it>0&&producerFix>0&&kotlin.math.abs(it-producerFix)<=500L&&now-producerFix in 0L..1500L}==true
    if((owned&&op==3||correlated)&&expectedFix!=null&&road!=null&&origin in setOf("EXPLICIT_OSM","ENCODED_IMPLICIT","LEGACY_NUMERIC"))
     onOwnLimit?.invoke(road,expectedFix,origin)
    else onOwnLimit?.invoke(null,null,null)
    expectedFix=null;expectedLegacy=null
   }
  }
 }
 fun offer(f:SharedRoadFix?,legacy:Int?){
  if(closed)return
  val now=SystemClock.elapsedRealtime()
  if(f==null||!SharedRoadPolicy.valid(f,now)){if(connection!=null)disconnect();return}
  if(service==null){connect(now);return}
  if(pending!=0||f.elapsed<=lastFix)return
  lastFix=f.elapsed
  if(!owned){
   if(now>=nextClaim){send(1,wait=30000);return}
   expectedFix=f.elapsed;expectedLegacy=legacy
   send(5,fixData(f));return
  }
  if(f.elapsed<claimedAt)return
  expectedFix=f.elapsed;expectedLegacy=legacy
  send(2,fixData(f))
 }
 private fun fixData(f:SharedRoadFix)=Bundle().apply{
   putDouble("lat",f.lat);putDouble("lon",f.lon);putDouble("accuracy",f.accuracy)
   putLong("fixElapsed",f.elapsed);putDouble("bearing",f.bearing?:Double.NaN);putDouble("speed",f.speed?:Double.NaN)
 }
 fun disconnect(){
  onOwnLimit?.invoke(null,null,null)
  handler.removeCallbacks(timeout)
  val remote=service;val back=reply
  if(remote!=null&&back!=null&&owned)runCatching{remote.send(Message.obtain(null,4,1,++serial).apply{replyTo=back})}
  connection?.let{runCatching{app.unbindService(it)}}
  connection=null;service=null;reply=null;peerUid=-1;pending=0;owned=false;expectedFix=null;expectedLegacy=null;lastFix=0;nextBind=SystemClock.elapsedRealtime()+3000
 }
 override fun close(){closed=true;disconnect()}
}
