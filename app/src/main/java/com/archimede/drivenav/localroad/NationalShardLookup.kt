package com.archimede.drivenav.localroad

import java.io.Closeable
import kotlin.math.*

/** A single worker owns this bounded cache. The caller supplies verified immutable
 * shard files for exactly one generation. No partial result on missing or bad shard. */
internal class NationalShardLookup(
 private val generation:NationalGeneration,
 private val open:(NationalShard)->Handle,
 private val maxReaders:Int=16
):Closeable{
 internal class Handle(val reader:RoadDatasetReader,val resource:Closeable):Closeable{
  override fun close()=resource.close()
 }
 init{require(maxReaders in 1..16)}
 private val cache=LinkedHashMap<String,Handle>(16,.75f,true)
 private var closed=false
 private val expected=DatasetInfo(DatasetFormat.DRIVEROAD_V2_NATIONAL,"italy",
  java.time.Instant.parse(generation.source.timestamp).toEpochMilli(),"IT",generation.source.sha256)
 fun query(lat:Double,lon:Double,radius:Double,wall:Long,maxRows:Int=4096):CandidateBatch{
  check(!closed)
  if(!lat.isFinite()||lat !in -85.0..85.0||!lon.isFinite()||lon !in -180.0..180.0||
     !radius.isFinite()||radius !in 10.0..120.0||wall<=0||maxRows !in 1..4096)return CandidateBatch(CandidateStatus.INVALID_FIX)
  // Same conservative bbox as RoadDatasetReader, including full way bounds
  // outside its first-node cell. No center-cell-only shortcuts.
  val dy=radius/110000.0
  val dx=radius/(110000.0*cos(Math.toRadians(abs(lat)+dy)))
  if(lon-dx< -180||lon+dx>180)return CandidateBatch(CandidateStatus.INVALID_FIX)
  val selected=generation.select(NationalBounds(lat-dy,lon-dx,lat+dy,lon+dx),maxReaders)
   ?:return CandidateBatch(CandidateStatus.OVERFLOW)
  if(selected.isEmpty())return CandidateBatch(CandidateStatus.NO_CANDIDATES)
  var raw=0
  val all=ArrayList<SegmentCandidate>()
  val ids=HashMap<Pair<Long,Int>,NationalShard>()
  return try{
   for(shard in selected){
    val key=shard.payload.path
    val handle=cache[key]?:run{
     while(cache.size>=maxReaders){
      val entry=cache.entries.iterator();val oldest=entry.next();entry.remove();oldest.value.close()
     }
     val h=open(shard)
     if(h.reader.info!=expected){h.close();error("Shard identity mismatch")}
     cache[key]=h;h
    }
    val batch=handle.reader.query(lat,lon,radius,wall,maxOf(1,maxRows-raw))
    raw+=batch.rawRows
    if(raw>maxRows||batch.status==CandidateStatus.OVERFLOW)return CandidateBatch(CandidateStatus.OVERFLOW,rawRows=raw)
    if(batch.status !in setOf(CandidateStatus.READY,CandidateStatus.STALE,CandidateStatus.NO_CANDIDATES))
     return CandidateBatch(batch.status)
    for(c in batch.candidates){
     val id=(c.wayId?:error("Missing way")) to (c.sequence?:error("Missing sequence"))
     val previous=ids.put(id,shard)
     if(previous!=null&&previous!=shard)return CandidateBatch(CandidateStatus.ERROR)
     all.add(c)
    }
   }
   CandidateBatch(if(all.isEmpty())CandidateStatus.NO_CANDIDATES else if(expected.isFresh(wall))CandidateStatus.READY else CandidateStatus.STALE,all,raw)
  }catch(_:Exception){CandidateBatch(CandidateStatus.ERROR)}
 }
 override fun close(){
  if(closed)return
  closed=true
  cache.values.toList().asReversed().forEach{runCatching{it.close()}}
  cache.clear()
 }
}
