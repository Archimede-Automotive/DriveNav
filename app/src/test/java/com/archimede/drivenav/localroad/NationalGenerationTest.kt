package com.archimede.drivenav.localroad

import org.junit.Assert.*
import org.junit.Test
import java.nio.file.Files
import java.security.MessageDigest

class NationalGenerationTest{
 private val source=NationalSource("a".repeat(64),"2026-12-13T21:20:59Z")
 private val bytes="verified".toByteArray()
 private val hash=MessageDigest.getInstance("SHA-256").digest(bytes).joinToString(""){"%02x".format(it.toInt() and 255)}
 private val tile=NationalPayload("routing/E10_N45.rd5",bytes.size.toLong(),hash)
 private val road=NationalPayload("roads/E10_N45.sqlite",bytes.size.toLong(),hash)
 private val bounds=NationalBounds(44.9,10.9,45.1,11.1)
 private val ready=NationalReview(true,true,true,true,true,true,true)
 private fun gen(c:Char,research:Boolean=false,review:NationalReview=ready)=NationalGeneration(c.toString().repeat(64),source,listOf(tile),listOf(NationalShard(road,source,bounds)),review,research)
 private fun reject(f:()->Unit){try{f();fail("Expected rejection")}catch(_:IllegalArgumentException){}}
 @Test fun wholeWayBoundsIncludeAdjacentCell(){
  val g=gen('b')
  assertEquals(1,g.select(NationalBounds(45.05,11.05,45.06,11.06))!!.size)
  assertTrue(g.select(NationalBounds(46.0,12.0,46.1,12.1))!!.isEmpty())
 }
 @Test fun mixedSourceRejected(){
  reject{NationalGeneration("b".repeat(64),source,listOf(tile),listOf(NationalShard(road,source.copy(sha256="c".repeat(64)),bounds)),ready)}
 }
 @Test fun researchAndIncompleteReviewNeverActivate(){
  assertFalse(gen('b',true).activationAllowed);assertFalse(gen('c',false,ready.copy(elevation=false)).activationAllowed)
 }
 @Test fun stageIsAtomicAndDoesNotActivate(){
  val root=Files.createTempDirectory("national-stage")
  try{
   val g=gen('b');val next=gen('c');val research=gen('d',true)
   val store=NationalGenerationStore(root,listOf(g,next,research).associateBy{it.id})
   fun input(p:NationalPayload)=bytes.inputStream()
   var validated=0
   store.stage(g.id,::input,{_,_->validated++})
   assertEquals(2,validated);assertNull(store.active())
   store.activate(g.id,false);assertEquals(g.id,store.active()!!.id)
   reject{store.stage(next.id,{p->if(p.path.startsWith("roads/"))"tampered".byteInputStream() else bytes.inputStream()},{_,_->})}
   assertFalse(Files.exists(root.resolve(next.id)))
   assertEquals(g.id,store.active()!!.id)
   reject{store.stage(research.id,::input,{_,_->})}
   reject{store.stage(next.id,::input,{_,p->require(!p.path.startsWith("roads/"))})}
   assertFalse(Files.exists(root.resolve(next.id)))
   store.stage(next.id,::input,{_,_->})
   assertEquals(g.id,store.active()!!.id)
   store.activate(next.id,false);assertEquals(next.id,store.active()!!.id)
   store.rollback(false);assertEquals(g.id,store.active()!!.id)
  }finally{root.toFile().deleteRecursively()}
 }
 @Test fun sessionUsesSingleVerifiedGenerationAndRejectsResearch(){
  val root=Files.createTempDirectory("national-session")
  try{
   val g=gen('b');val research=gen('c',true)
   for(a in listOf(g,research))for(p in a.payloads){
    val f=root.resolve(a.id).resolve(p.path);Files.createDirectories(f.parent);Files.write(f,bytes)
   }
   val store=NationalGenerationStore(root,listOf(g,research).associateBy{it.id})
   fun open():NationalRoutingSession?=NationalRoutingSession.acquire(root,store){_,_->error("No query requested")}
   assertNull(open())
   reject{store.activate(research.id,false)}
   store.activate(g.id,false)
   requireNotNull(open()).use{session->
    assertEquals(g.id,session.generation.id)
    assertEquals(root.resolve(g.id).resolve("routing"),session.segments)
   }
   Files.write(root.resolve(g.id).resolve(road.path),"bad".toByteArray())
   reject{open()}
  }finally{root.toFile().deleteRecursively()}
 }
 @Test fun initialRollbackReturnsToLegacyAndPreservesFiles(){
  val root=Files.createTempDirectory("national-legacy")
  try{
   val g=gen('b')
   val store=NationalGenerationStore(root,mapOf(g.id to g))
   store.stage(g.id,{bytes.inputStream()},{_,_->})
   store.activate(g.id,false);assertEquals(g.id,store.active()!!.id)
   reject{store.rollback(true)}
   store.rollback(false);assertNull(store.active())
   assertTrue(Files.exists(root.resolve(g.id).resolve(tile.path)))
   store.activate(g.id,false);assertEquals(g.id,store.active()!!.id)
   // Same-size tampering, even with original mtime restored, is detected
   // using change time or full hashing when reliable stamps are unavailable.
   val file=root.resolve(g.id).resolve(road.path)
   val original=Files.getLastModifiedTime(file)
   Files.write(file,"modified".toByteArray())
   Files.setLastModifiedTime(file,original)
   reject{store.active()}
  }finally{root.toFile().deleteRecursively()}
 }
 @Test fun pointerSwitchAndRollbackAndCorruption(){
  val root=Files.createTempDirectory("national-test")
  try{
   val a=gen('b');val b=gen('c');val c=gen('d',true)
   for(g in listOf(a,b,c))for(p in g.payloads){
    val f=root.resolve(g.id).resolve(p.path);Files.createDirectories(f.parent);Files.write(f,bytes)
   }
   val store=NationalGenerationStore(root,listOf(a,b,c).associateBy{it.id})
   assertNull(store.active());store.activate(a.id,false);assertEquals(a.id,store.active()!!.id)
   reject{store.activate(b.id,true)};reject{store.activate(c.id,false)}
   store.activate(b.id,false);assertEquals(b.id,store.active()!!.id)
   store.rollback(false);assertEquals(a.id,store.active()!!.id)
   Files.write(root.resolve(b.id).resolve(road.path),"tampered".toByteArray())
   reject{store.rollback(false)};assertEquals(a.id,store.active()!!.id)
  }finally{root.toFile().deleteRecursively()}
 }
}
