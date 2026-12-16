package com.archimede.drivenav

import android.content.Context
import com.archimede.drivenav.localroad.*
import com.archimede.drivenav.localroad.GpsFix as RoadFix
import com.archimede.drivenav.localroad.android.AndroidRoadSqlConnection
import java.io.Closeable
import java.io.File
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Trusted immutable regional archive; split transfers permit one-click installation even for large archives. */
internal data class LocalRoadArchiveSpec(
 val region:String,val sourceSha256:String,val expandedSha256:String,val expandedBytes:Long,
 val compressedSha256:String,val compressedBytes:Long,val parts:List<OfflineDownloadSpec>
){
 init{
  require(region.matches(Regex("[a-z-]{1,32}")))
  require(listOf(sourceSha256,expandedSha256,compressedSha256).all{it.matches(Regex("[a-f0-9]{64}"))})
  require(expandedBytes in 1L..1_800_000_000L&&compressedBytes in 1L..1_800_000_000L)
  require(parts.size in 1..128&&parts.sumOf{it.bytes}==compressedBytes&&parts.map{it.url}.distinct().size==parts.size)
 }
 fun verify(info:DatasetInfo){
  require(info.format==DatasetFormat.DRIVEROAD_V2_PILOT&&info.region==region&&info.sourceSha256==sourceSha256)
 }
}
internal object LocalRoadArchiveCatalog{
 // Add entries only after the actual source, archive and anonymous downloads have been verified.
 val archives:List<LocalRoadArchiveSpec> = listOf(
  LocalRoadArchiveSpec(
   region="nord-est",
   sourceSha256="ae9e9a4739f9089d4499d49e14351409cf8be234b9661c42c2fe5b0e39e70c37",
   expandedSha256="cb85a1a2680ee1600b85023d3edf4f2d802e4f9903ec6db1def32843d38348a9",
   expandedBytes=957931520L,
   compressedSha256="079765f292fed73cdedc593cc3741557b50c908436858b4fc9616e95e5e2bc3e",
   compressedBytes=362628232L,
   parts=listOf(OfflineDownloadSpec(
    ReleaseRedirectPolicy.PREFIX+"data-limits-it-nord-est-20261213/DriveRoad-nord-est-v2-pilot.sqlite.gz",
    362628232L,"079765f292fed73cdedc593cc3741557b50c908436858b4fc9616e95e5e2bc3e"
   ))
  )
 )
}
internal object LocalRoadLimits{
 fun directory(context:Context,spec:LocalRoadArchiveSpec)=File(File(context.noBackupFilesDir,"road-limits-local"),spec.region)
 fun hasArchive(context:Context)=NationalRuntime.available(context)||LocalRoadArchiveCatalog.archives.any{File(directory(context,it),"active").isFile}
 private fun validate(path:java.nio.file.Path,spec:LocalRoadArchiveSpec){
  AndroidRoadSqlConnection.open(path).use{sql->sql.checkIntegrity();spec.verify(RoadDatasetReader.open(sql).info)}
 }
 /** No activation until the complete compressed/expanded hashes and read-only schema have passed. */
 suspend fun install(context:Context,spec:LocalRoadArchiveSpec,progress:(Float)->Unit)=withContext(Dispatchers.IO){
  require(spec in LocalRoadArchiveCatalog.archives)
  val dir=directory(context,spec)
  require(dir.mkdirs()||dir.isDirectory)
  val reserve=spec.expandedBytes+2*spec.compressedBytes+128L*1024*1024
  require(dir.usableSpace>=reserve){"Spazio insufficiente per archivio limiti"}
  val assembled=File.createTempFile("limits-",".gz",dir)
  try{
   var completed=0L
   for(part in spec.parts){
    currentCoroutineContext().ensureActive()
    VerifiedPackDownload.consume(dir,part,reserve-completed,{p->
     progress(((completed+part.bytes*p)/spec.compressedBytes).toFloat().coerceIn(0f,1f))
    }){stage->stage.inputStream().use{input->assembled.outputStreamAppend(input)}}
    completed+=part.bytes
   }
   require(assembled.length()==spec.compressedBytes)
   currentCoroutineContext().ensureActive()
   val store=VerifiedDatasetStore(dir.toPath())
   assembled.inputStream().use{store.installGzip(it,spec.compressedSha256,spec.compressedBytes,spec.expandedSha256,spec.expandedBytes){path->validate(path,spec)}}
   currentCoroutineContext().ensureActive()
   store.activate(spec.expandedSha256,spec.expandedBytes){path->validate(path,spec)}
  }finally{assembled.delete()}
 }
 private fun File.outputStreamAppend(input:java.io.InputStream){
  java.io.FileOutputStream(this,true).buffered().use{out->input.copyTo(out,65536)}
 }
 /** Each session belongs to one worker. Never infer a missing limit. */
 fun open(context:Context):Session?{
  val lease=NationalRuntime.lease()
  try{return openLeased(context,lease)}catch(t:Throwable){lease.close();throw t}
 }
 private fun openLeased(context:Context,lease:Closeable):Session?{
  val national=NationalRuntime.acquire(context)
  if(national!=null){
   try{
    val matcher=ContinuityMatcher(CandidateLookup{fix,radius,wall->
     national.roads.query(fix.latitude,fix.longitude,radius,wall)
    },curveAware=true)
    return Session(listOf(lease,national),matcher)
   }catch(t:Throwable){national.close();throw t}
  }
  val specs=LocalRoadArchiveCatalog.archives.filter{File(directory(context,it),"active").isFile}
  if(specs.isEmpty()){lease.close();return null}
  val connections=mutableListOf<AndroidRoadSqlConnection>()
  try{
   val readers=specs.map{spec->
    val path=requireNotNull(VerifiedDatasetStore(directory(context,spec).toPath()).active(spec.expandedSha256,spec.expandedBytes))
    val sql=AndroidRoadSqlConnection.open(path)
    connections.add(sql)
    RoadDatasetReader.open(sql).also{spec.verify(it.info)}
   }
   return Session(listOf(lease)+connections,ContinuityMatcher(RegionalRoadReader(readers),curveAware=true))
  }catch(e:Exception){connections.asReversed().forEach{runCatching{it.close()}};throw e}
 }
 class Session(private val connections:List<Closeable>,matcher:ContinuityMatcher):Closeable{
  private val live=LiveRoadLimit(matcher)
  fun observe(fix:GpsFix,nowElapsedMs:Long,nowWallMs:Long):RoadLimit?{
   val result=live.observe(RoadFix(fix.lat,fix.lon,fix.accuracy.toDouble(),fix.elapsedNanos/1_000_000L,
    fix.bearing?.toDouble(),fix.speed?.toDouble()),nowElapsedMs,nowWallMs)
   if(result.stage!=MatchStage.MATCHED)return null
   val known=live.currentLimit(nowElapsedMs,nowWallMs)?:return null
   return FreeDriveLimitPolicy.fromOrigin(known.kmh,known.origin.name)
  }
  fun reset(){live.reset()}
  override fun close(){try{live.reset()}finally{connections.asReversed().forEach{runCatching{it.close()}}}}
 }
}
