package com.archimede.drivenav.localroad

import java.io.Closeable
import java.nio.file.Path
import java.nio.file.Files

/** Runtime-facing session over one immutable data generation. There is deliberately
 * no public research activation path. The app host must supply a reviewed catalog
 * and use the generation store to acquire the selected data off the main thread.
 * Existing journeys must retain their session until stopped. */
internal class NationalRoutingSession private constructor(
 val generation:NationalGeneration,val segments:Path,val roads:NationalShardLookup
):Closeable{
 companion object{
  /** Production acquisition verifies the full authorized generation once. */
  fun acquire(root:Path,store:NationalGenerationStore,
              open:(Path,NationalShard)->NationalShardLookup.Handle):NationalRoutingSession?{
   val g=store.active()?:return null
   val base=root.resolve(g.id)
   require(Files.isDirectory(base.resolve("routing")))
   return NationalRoutingSession(g,base.resolve("routing"),NationalShardLookup(g,{shard->
    open(base.resolve(shard.payload.path),shard)
   }))
  }
 }
 override fun close()=roads.close()
}
