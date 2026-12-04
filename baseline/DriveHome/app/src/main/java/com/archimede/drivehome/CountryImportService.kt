package com.archimede.drivehome

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.net.Uri
import android.os.IBinder
import android.os.PowerManager
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.concurrent.atomic.AtomicBoolean

/** Single explicit local import; no GPS, network, boot receiver or exported entry point. */
class CountryImportService : Service() {
 private val stop=AtomicBoolean(false)
 @Volatile private var cancelRequested=false
 private val prefs by lazy { getSharedPreferences(PREFS,MODE_PRIVATE) }
 private val staging by lazy { File(noBackupFilesDir,"search-import") }
 private val manager by lazy { getSystemService(NotificationManager::class.java) }
 private var worker:Thread?=null
 override fun onBind(intent:Intent?):IBinder?=null

 override fun onStartCommand(intent:Intent?,flags:Int,startId:Int):Int{
  when(intent?.action){
   PAUSE->{stop.set(true);if(worker==null)stopSelf();return START_NOT_STICKY}
   CANCEL->{cancelRequested=true;stop.set(true);if(worker==null)stopSelf();return START_NOT_STICKY}
  }
  if(worker!=null)return START_NOT_STICKY
  val uriString=prefs.getString("uri",null)
  if(uriString==null){stopSelf();return START_NOT_STICKY}
  if(!active.compareAndSet(false,true)){stopSelf();return START_NOT_STICKY}
  stop.set(false);cancelRequested=false
  manager.createNotificationChannel(NotificationChannel(CHANNEL,getString(R.string.country_import_notification),NotificationManager.IMPORTANCE_LOW))
  try{startForeground(NOTIFICATION,notice())}
  catch(_:Exception){active.set(false);prefs.edit().putString("status","paused").commit();stopSelf();return START_NOT_STICKY}
  prefs.edit().putString("status","running").commit()
  worker=Thread({
   val uri=Uri.parse(uriString)
   val store=CountrySearchStore(applicationContext)
   var wake:PowerManager.WakeLock?=null
   var result=false
   try{
    wake=getSystemService(PowerManager::class.java).newWakeLock(PowerManager.PARTIAL_WAKE_LOCK,"DriveHome:countryImport")
    wake.acquire(6L*60*60*1000)
    check(staging.mkdirs()||staging.isDirectory)
    val staged=File(staging,"pack.gz")
    val partial=File(staging,"copy.tmp")
    if(!staged.isFile){
     partial.delete()
     store.discardPending()
     prefs.edit().putInt("rows",0).putInt("total",0).commit()
     val input=contentResolver.openInputStream(uri)?:error("Input unavailable")
     input.use{source->partial.outputStream().use{out->
      val buffer=ByteArray(65536)
      var count=0L
      while(true){
       check(!stop.get())
       val n=source.read(buffer)
       if(n<0)break
       count+=n
       require(count<=1024L*1024*1024&&staging.usableSpace>128L*1024*1024)
       out.write(buffer,0,n)
      }
      require(count>0&&!stop.get())
      out.fd.sync()
     }}
     Files.move(partial.toPath(),staged.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
    }
    // Approximate progress for the known releases; unknown packs stay indeterminate.
    val isNorth=TrustedNorthPack.matches(staged)
    val total=when(staged.length()){TrustedNorthPack.COMPRESSED_BYTES->TrustedNorthPack.DATABASE_BYTES.toInt();142591546L->7972381;3150615L->129519;else->0}
    prefs.edit().putInt("total",total).putBoolean("bytes",isNorth).commit()
    result=store.importPack(staged,{stop.get()}){rows->
     prefs.edit().putInt("rows",rows).apply()
    }
   }catch(_:Exception){result=false}
   finally{
    if(wake?.isHeld==true)wake.release()
    val cancelled=cancelRequested&&!result
    val status=when{result->"done";cancelled->"cancelled";stop.get()->"paused";else->"error"}
    if(result||cancelled){
     store.discardPending()
     File(staging,"pack.gz").delete();File(staging,"copy.tmp").delete()
     runCatching{contentResolver.releasePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)}
     prefs.edit().remove("uri").putString("status",status).commit()
    }else{
     File(staging,"copy.tmp").delete()
     prefs.edit().putString("status",status).commit()
    }
    // Serialize the worker handoff with service lifecycle on the main thread.
    android.os.Handler(mainLooper).post{
     worker=null
     stopForeground(STOP_FOREGROUND_REMOVE)
     stopSelf()
     active.set(false)
    }
   }
  },"DriveHome-country-import").apply{start()}
  return START_NOT_STICKY
 }
 override fun onDestroy(){stop.set(true);super.onDestroy()}
 override fun onTimeout(startId:Int,fgiType:Int){stop.set(true);stopForeground(STOP_FOREGROUND_REMOVE);stopSelf()}
 private fun notice():Notification{
  val open=PendingIntent.getActivity(this,0,Intent(this,MainActivity::class.java),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  val pause=PendingIntent.getService(this,1,Intent(this,CountryImportService::class.java).setAction(PAUSE),PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT)
  return Notification.Builder(this,CHANNEL).setSmallIcon(R.drawable.ic_drivehome)
   .setContentTitle(getString(R.string.country_import_notification))
   .setContentText(getString(R.string.country_import_background))
   .setProgress(0,0,true)
   .setOnlyAlertOnce(true).setOngoing(true).setContentIntent(open)
   .addAction(Notification.Action.Builder(android.R.drawable.ic_media_pause,getString(R.string.country_import_pause),pause).build()).build()
 }
 companion object{
  const val PREFS="country-import-v1"
  private const val CHANNEL="country-import"
  private const val NOTIFICATION=402
  const val PAUSE="com.archimede.drivehome.PAUSE_IMPORT"
  const val CANCEL="com.archimede.drivehome.CANCEL_IMPORT"
  val active=AtomicBoolean(false)
  fun start(context:Context){context.startForegroundService(Intent(context,CountryImportService::class.java))}
  fun command(context:Context,action:String){context.startService(Intent(context,CountryImportService::class.java).setAction(action))}
  // Only from UI and while no import worker is running.
  fun discard(context:Context){
   if(!active.compareAndSet(false,true))return
   try{
    val p=context.getSharedPreferences(PREFS,Context.MODE_PRIVATE)
    p.getString("uri",null)?.let{runCatching{context.contentResolver.releasePersistableUriPermission(Uri.parse(it),Intent.FLAG_GRANT_READ_URI_PERMISSION)}}
    CountrySearchStore(context).discardPending()
    File(context.noBackupFilesDir,"search-import").deleteRecursively()
    p.edit().clear().putString("status","cancelled").commit()
   }finally{active.set(false)}
  }
 }
}
