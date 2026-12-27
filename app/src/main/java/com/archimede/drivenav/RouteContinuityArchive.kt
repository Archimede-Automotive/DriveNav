package com.archimede.drivenav

import android.content.Context
import android.os.SystemClock
import btools.router.DriveNavHints
import btools.router.OsmTrack
import btools.router.VoiceHint
import com.archimede.drivenav.localroad.RoadDatasetReader
import com.archimede.drivenav.localroad.NationalRoutingSession
import com.archimede.drivenav.localroad.CandidateBatch
import com.archimede.drivenav.localroad.RegionalRoadReader
import com.archimede.drivenav.localroad.VerifiedDatasetStore
import com.archimede.drivenav.localroad.android.AndroidRoadSqlConnection
import java.io.Closeable
import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.atomic.AtomicBoolean

/** Reuse the already downloaded identity graph, not the speed limit itself.
 * Full hash verification is done off the routing worker. The private active
 * file is immutable and content-addressed; recheck pointer, size and metadata
 * before opening. If not ready, routing never waits or guesses. */
internal object RouteContinuityArchive {
 private data class Stamp(val spec:LocalRoadArchiveSpec,val file:File,val modified:Long,val pointerModified:Long)
 private val worker=Executors.newSingleThreadExecutor()
 private val preparing=AtomicBoolean(false)
 @Volatile private var ready:List<Stamp> = emptyList()
 private fun stamp(context:Context,spec:LocalRoadArchiveSpec):Stamp?=runCatching{
  val dir=LocalRoadLimits.directory(context,spec)
  val pointer=File(dir,"active")
  val file=File(dir,spec.expandedSha256+".sqlite")
  if(!pointer.isFile||pointer.length()!=64L||
     pointer.readText(Charsets.US_ASCII)!=spec.expandedSha256||
     !file.isFile||file.length()!=spec.expandedBytes)null
  else Stamp(spec,file,file.lastModified(),pointer.lastModified())
 }.getOrNull()
 fun prepare(context:Context){
  val app=context.applicationContext
  if(!preparing.compareAndSet(false,true))return
  worker.execute{
   try{
    val verified=mutableListOf<Stamp>()
    for(spec in LocalRoadArchiveCatalog.archives){
     val before=stamp(app,spec)?:continue
     if(before in ready){verified.add(before);continue}
     val valid=runCatching{
      val path=requireNotNull(VerifiedDatasetStore(before.file.parentFile!!.toPath()).active(spec.expandedSha256,spec.expandedBytes))
      AndroidRoadSqlConnection.open(path).use{sql->spec.verify(RoadDatasetReader.open(sql).info)}
      stamp(app,spec)==before
     }.getOrDefault(false)
     if(valid)verified.add(before)
    }
    ready=verified.toList()
   }finally{preparing.set(false)}
  }
 }
 /** Each handle belongs exclusively to the routing worker. No database/hash
  * preparation or network is performed synchronously on the routing path. */
 fun open(context:Context):Session?{
  val active=LocalRoadArchiveCatalog.archives.mapNotNull{stamp(context,it)}
  if(active.isEmpty()||!ready.containsAll(active))return null
  val connections=mutableListOf<AndroidRoadSqlConnection>()
  return try{
   val readers=active.map{s->
    val sql=AndroidRoadSqlConnection.open(s.file.toPath());connections.add(sql)
    RoadDatasetReader.open(sql).also{s.spec.verify(it.info)}
   }
   val regional=RegionalRoadReader(readers)
   Session(connections,regional::query)
  }catch(_:Exception){connections.asReversed().forEach{runCatching{it.close()}};null}
 }
 /** Borrow the same verified generation selected for routing. The router owns
  * and closes it. No independent selection or fallback to regional archives. */
 fun fromNational(national:NationalRoutingSession)=Session(emptyList(),national.roads::query)
 class Session(private val connections:List<Closeable>,private val query:(Double,Double,Double,Long,Int)->CandidateBatch):Closeable{
  private var queries=0
  private var lookupNanos=0L
  fun proven(track:OsmTrack,hint:VoiceHint):Boolean{
   val i=DriveNavHints.continuityIndex(hint)
   if(i<=0||i>=track.nodes.size-1||queries>=160||lookupNanos>=250_000_000L)return false
   fun point(n:Int)=track.nodes[n].let{RoutePoint(it.iLat/1e6-90.0,it.iLon/1e6-180.0)}
   val node=point(i)
   if(!node.valid())return false
   queries++
   val start=SystemClock.elapsedRealtimeNanos()
   return try{
    val wall=System.currentTimeMillis()
    val batch=query(node.lat,node.lon,12.0,wall,128)
    RouteContinuityPolicy.proven(point(i-1),node,point(i+1),batch,wall)
   }catch(_:Exception){false}
   finally{lookupNanos+=SystemClock.elapsedRealtimeNanos()-start}
  }
  override fun close(){
   android.util.Log.d("DriveNavContinuity","queries="+queries+" lookupMs="+lookupNanos/1_000_000L+" budgetReached="+(queries>=160||lookupNanos>=250_000_000L))
   connections.asReversed().forEach{runCatching{it.close()}}
  }
 }
}
