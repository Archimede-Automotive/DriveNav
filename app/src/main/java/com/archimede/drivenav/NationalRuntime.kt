package com.archimede.drivenav

import android.content.Context
import com.archimede.drivenav.localroad.*
import com.archimede.drivenav.localroad.android.AndroidRoadSqlConnection
import java.io.File
import java.io.Closeable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Only a reviewed, compiled-in catalog can enable the national runtime.
 * Current research data is intentionally NOT authorized. Never read a
 * download-supplied approval flag. All operations use the same process gate. */
internal object NationalRuntime {
 private val plans:List<NationalInstallPlan> = emptyList()
 private val approved=plans.associate{it.generation.id to it.generation}
 private val gate=NationalUseGate()
 private var cachedStore:NationalGenerationStore?=null
 private fun root(context:Context)=File(context.noBackupFilesDir,"national-generations")
 @Synchronized private fun store(context:Context):NationalGenerationStore=
  cachedStore?:NationalGenerationStore(root(context).toPath(),approved).also{cachedStore=it}
 fun installPlan():NationalInstallPlan?=plans.singleOrNull()
 fun available(context:Context):Boolean =
  approved.isNotEmpty()&&File(root(context),"national-active").isFile
 fun lease():Closeable=gate.acquire()

 /** Optional background warm verification. No change to active selection. */
 fun prepare(context:Context){
  if(approved.isEmpty())return
  lease().use{store(context).active()}
 }
 /** Caller holds a read lease until the acquired session is closed. */
 fun acquire(context:Context):NationalRoutingSession?{
  if(approved.isEmpty())return null
  return NationalRoutingSession.acquire(root(context).toPath(),store(context)){path,shard->
   val db=AndroidRoadSqlConnection.open(path)
   try{NationalShardLookup.Handle(RoadDatasetReader.openNational(db,shard),db)}
   catch(t:Throwable){db.close();throw t}
  }
 }
 /** Host must reserve the process-wide UI update state before calling;
  * active journeys are forbidden. Existing readers may finish staging but
  * pointer switch requires every read lease to be closed. */
 suspend fun update(context:Context,plan:NationalInstallPlan,progress:(Float)->Unit)=withContext(Dispatchers.IO){
  require(plan in plans)
  val s=store(context)
  NationalInstaller(context,s,root(context)).stage(plan,progress)
  currentCoroutineContext().ensureActive()
  gate.exclusive{s.activate(plan.generation.id,false)}
 }
 suspend fun rollback(context:Context)=withContext(Dispatchers.IO){
  require(approved.isNotEmpty())
  gate.exclusive{store(context).rollback(false)}
 }
}
