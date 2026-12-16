package com.archimede.drivenav

import android.content.Context
import btools.mapaccess.PhysicalFile
import com.archimede.drivenav.localroad.*
import com.archimede.drivenav.localroad.android.AndroidRoadSqlConnection
import java.io.File
import java.nio.file.Path
import java.util.zip.GZIPInputStream
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Downloads/stages one complete approved generation, leaving the active pointer
 * untouched. All assets use the existing pinned release downloader. Separate
 * activation remains a host operation only after all route/preview workers stop. */
internal class NationalInstaller(private val context:Context,private val store:NationalGenerationStore,
 private val privateRoot:File){
 suspend fun stage(plan:NationalInstallPlan,progress:(Float)->Unit={}):NationalGeneration=withContext(Dispatchers.IO){
  require(plan.generation.activationAllowed)
  check(privateRoot.mkdirs()||privateRoot.isDirectory)
  require(privateRoot.usableSpace>=plan.reserveBytes){"Spazio insufficiente per aggiornamento e rollback"}
  val temp=java.nio.file.Files.createTempDirectory(privateRoot.toPath(),".national-download-").toFile()
  val local=HashMap<NationalPayload,File>()
  val coroutine=currentCoroutineContext()
  var done=0L
  try{
   for((i,d) in plan.downloads.withIndex()){
    coroutine.ensureActive()
    val file=File(temp,"asset-"+i)
    // Keep a verified compressed file until all assets are staged.
    val remaining=plan.reserveBytes-done-d.spec.bytes
    VerifiedPackDownload.consume(temp,d.spec,remaining,{f->
     progress(((done+d.spec.bytes*f)/plan.transferBytes).toFloat().coerceIn(0f,1f)*.7f)
    }){verified->
     java.nio.file.Files.move(verified.toPath(),file.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE)
    }
    local[d.payload]=file;done+=d.spec.bytes
   }
   var validated=0
   val result=store.stage(plan.generation.id,{payload->
    val d=plan.downloads.single{it.payload==payload}
    val raw=requireNotNull(local[payload]).inputStream().buffered()
    if(d.gzip)try{GZIPInputStream(raw,65536)}catch(t:Throwable){raw.close();throw t}else raw
   },{path,payload->
    coroutine.ensureActive()
    if(payload.path.startsWith("routing/")){
     require(PhysicalFile.checkVersionIntegrity(path.toFile())==RoutingModels.LOOKUP_VERSION)
    }else{
     val shard=plan.generation.shards.single{it.payload==payload}
     AndroidRoadSqlConnection.open(path).use{sql->sql.checkIntegrity();RoadDatasetReader.openNational(sql,shard)}
    }
    validated++;progress(.7f+.3f*validated/plan.downloads.size)
   },{coroutine.ensureActive()})
   progress(1f)
   result
  }finally{temp.deleteRecursively()}
 }
}
