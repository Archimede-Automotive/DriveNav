package com.archimede.roadshared

import android.content.*
import android.content.pm.PackageManager
import android.os.*
import java.security.MessageDigest
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull

/** Explicit foreground diagnostic. No GPS, no producer claim, no stored positions. */
internal object RoadConnectionDiagnostics {
 private const val pkg="com.archimede.driveroad"
 private const val pin="0f7daad9a95d79d39996d4b9764f83d43a06aea0ab29066c0314436041ca25b5"
 private data class Reply(val text:String,val data:Bundle?=null)
 @Suppress("DEPRECATION")
 private fun verifiedUid(context:Context,component:ComponentName):Int?=runCatching{
  val pm=context.packageManager
  val p=pm.getPackageInfo(pkg,if(Build.VERSION.SDK_INT>=28)PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)
  val uid=p.applicationInfo?.uid?:return null
  val certs=if(Build.VERSION.SDK_INT>=28)p.signingInfo?.apkContentsSigners else p.signatures
  val digests=certs?.map{MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString(""){b->"%02x".format(b.toInt() and 255)}}
  val info=pm.getServiceInfo(component,PackageManager.MATCH_DISABLED_COMPONENTS)
  uid.takeIf{p.sharedUserId==null&&pm.getPackagesForUid(uid)?.toSet()==setOf(pkg)&&digests==listOf(pin)&&info.exported&&info.applicationInfo.uid==uid}
 }.getOrNull()
 private suspend fun query(context:Context,name:String,op:Int):Reply=withContext(Dispatchers.Main.immediate){
  val app=context.applicationContext
  val component=ComponentName(pkg,"com.archimede.driveroad.manager."+name)
  val uid=verifiedUid(app,component)?:return@withContext Reply("App o firma non verificata")
  val enabled=runCatching{app.packageManager.getComponentEnabledSetting(component)==PackageManager.COMPONENT_ENABLED_STATE_ENABLED}.getOrDefault(false)
  if(!enabled)return@withContext Reply("Servizio disattivato")
  val done=CompletableDeferred<Reply>()
  val receiver=Messenger(Handler(Looper.getMainLooper()){m->
   val d=m.data
   val valid=m.sendingUid==uid&&m.what==100&&m.arg1==1&&
    (if(op==6)m.arg2==op&&d.getInt("requestId",-1)==1 else m.arg2==1)
   if(valid){if(d.getBoolean("ok"))done.complete(Reply("Connesso · protocollo 1",d))else done.complete(Reply("Servizio raggiunto · richiesta rifiutata o dati non disponibili"))}
   true
  })
  val connection=object:ServiceConnection{
   override fun onServiceConnected(n:ComponentName,b:IBinder){
    if(n!=component||verifiedUid(app,component)!=uid){done.complete(Reply("Identità servizio non valida"));return}
    runCatching{Messenger(b).send(Message.obtain(null,op,1,1).apply{data=Bundle();replyTo=receiver})}
     .onFailure{done.complete(Reply("Invio non riuscito"))}
   }
   override fun onServiceDisconnected(n:ComponentName){done.complete(Reply("Servizio disconnesso"))}
   override fun onBindingDied(n:ComponentName){done.complete(Reply("Connessione interrotta"))}
   override fun onNullBinding(n:ComponentName){done.complete(Reply("Servizio non disponibile"))}
  }
  val bound=runCatching{app.bindService(Intent().setComponent(component),connection,Context.BIND_AUTO_CREATE)}.getOrDefault(false)
  if(!bound)return@withContext Reply("Connessione non riuscita")
  try{withTimeoutOrNull(5000L){done.await()}?:Reply("Nessuna risposta · verifica versione e servizio")}
  finally{runCatching{app.unbindService(connection)}}
 }
 suspend fun run(context:Context,points:Boolean=true):List<String>{
  val limit=query(context,"RoadProviderService",6)
  val out=mutableListOf("Limiti: "+limit.text)
  limit.data?.let{d->
   val regions=d.getStringArray("activeRegions")?.take(5)?.filter{it in setOf("nord-ovest","nord-est","centro","sud","isole")}.orEmpty()
   out.add("Archivi selezionati: "+(regions.joinToString(", ").ifEmpty{"nessuno"}))
   out.add("Motore: "+if(d.getBoolean("runtimeOpen"))"aperto" else "non in uso")
   if(d.containsKey("producerActive"))out.add("Produttore GPS: "+if(d.getBoolean("producerActive"))"attivo" else "non attivo")
   out.add("Ultimo esito: "+(d.getString("matchStage")?.take(40)?:"non disponibile"))
  }
  if(points){
   val p=query(context,"CameraCandidateService",4)
   out.add("Punti mappa: "+p.text)
   p.data?.let{d->
    fun archive(label:String,present:String,count:String):String=when{
     !d.containsKey(present)||!d.containsKey(count)->"$label: stato non disponibile"
     !d.getBoolean(present)->"$label: archivio assente"
     d.getInt(count)<0->"$label: conteggio non valido"
     else->"$label: archivio presente · "+d.getInt(count)
    }
    out.add(archive("Autovelox","cameraArchivePresent","cameraCount"))
    out.add(archive("Semafori","signalArchivePresent","signalCount"))
   }
  }
  return out
 }
}
