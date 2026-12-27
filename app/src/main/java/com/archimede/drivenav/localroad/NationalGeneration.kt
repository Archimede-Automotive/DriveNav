package com.archimede.drivenav.localroad

/** One generation for routing and road information. Trusted metadata must be
 * compiled into a reviewed catalog, never inferred from an arbitrary download.
 * Research manifests cannot authorize activation. */
internal data class NationalSource(val sha256:String,val timestamp:String){
 init{require(sha256.matches(Regex("[a-f0-9]{64}")));require(java.time.Instant.parse(timestamp).toEpochMilli()>0)}
}
internal data class NationalPayload(val path:String,val bytes:Long,val sha256:String){
 init{
  require(path.matches(Regex("routing/[EW][0-9]{1,3}_[NS][0-9]{1,2}\\.rd5|roads/[EW][0-9]{1,3}_[NS][0-9]{1,2}\\.sqlite")))
  require(bytes in 1L..8_000_000_000L&&sha256.matches(Regex("[a-f0-9]{64}")))
 }
}
internal data class NationalBounds(val south:Double,val west:Double,val north:Double,val east:Double){
 init{require(listOf(south,west,north,east).all{it.isFinite()});require(south in -90.0..90.0&&north in south..90.0&&west in -180.0..180.0&&east in west..180.0)}
 fun overlaps(other:NationalBounds)=south<=other.north&&north>=other.south&&west<=other.east&&east>=other.west
}
internal data class NationalShard(val payload:NationalPayload,val source:NationalSource,val bounds:NationalBounds){
 init{require(payload.path.startsWith("roads/"))}
}
internal data class NationalReview(val elevation:Boolean=false,val borders:Boolean=false,val directions:Boolean=false,
 val accessAndTurns:Boolean=false,val trust:Boolean=false,val reader:Boolean=false,val replay:Boolean=false){
 val complete get()=elevation&&borders&&directions&&accessAndTurns&&trust&&reader&&replay
}
internal class NationalGeneration(
 val id:String,val source:NationalSource,tiles:List<NationalPayload>,shards:List<NationalShard>,
 val review:NationalReview,val researchOnly:Boolean=true
){
 val tiles=tiles.toList()
 val shards=shards.toList()
 val payloads=this.tiles+this.shards.map{it.payload}
 init{
  require(id.matches(Regex("[a-f0-9]{64}")))
  require(this.tiles.isNotEmpty()&&this.tiles.size<=64&&this.tiles.all{it.path.startsWith("routing/")})
  require(this.shards.isNotEmpty()&&this.shards.size<=128&&this.shards.all{it.source==source})
  require(payloads.map{it.path}.distinct().size==payloads.size)
 }
 val activationAllowed get()=!researchOnly&&review.complete
 /** Use actual whole-way bounds, not the first-node cell name. If the set is
  * too large, fail closed rather than silently dropping competing roads. */
 fun select(bounds:NationalBounds,maxReaders:Int=16):List<NationalShard>?{
  require(maxReaders in 1..16)
  val selected=shards.filter{it.bounds.overlaps(bounds)}
  return selected.takeIf{it.size<=maxReaders}
 }
}
