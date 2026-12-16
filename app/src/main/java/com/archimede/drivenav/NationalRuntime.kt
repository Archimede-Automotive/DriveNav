package com.archimede.drivenav

import android.content.Context
import com.archimede.drivenav.localroad.*
import com.archimede.drivenav.localroad.android.AndroidRoadSqlConnection
import java.io.File

/** Only a reviewed, compiled-in catalog can enable the national runtime.
 * The current research archive is intentionally NOT authorized. Never read a
 * download-supplied approval flag. No network or public activation path here. */
internal object NationalRuntime {
 private val approved:Map<String,NationalGeneration> = emptyMap()
 private fun root(context:Context)=File(context.noBackupFilesDir,"national-generations")
 fun available(context:Context):Boolean =
  approved.isNotEmpty()&&File(root(context),"national-active").isFile

 /** Run off Main. If a selected national generation cannot be verified, throw:
  * callers must not silently mix legacy roads or tiles with it. When no approved
  * catalog exists, legacy behavior is exactly unchanged. */
 fun acquire(context:Context):NationalRoutingSession?{
  if(approved.isEmpty())return null
  val root=root(context).toPath()
  val store=NationalGenerationStore(root,approved)
  return NationalRoutingSession.acquire(root,store){path,shard->
   val db=AndroidRoadSqlConnection.open(path)
   try{NationalShardLookup.Handle(RoadDatasetReader.openNational(db,shard),db)}
   catch(t:Throwable){db.close();throw t}
  }
 }
}
