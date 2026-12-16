package com.archimede.drivenav.localroad

import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption
import java.nio.channels.FileChannel
import java.nio.file.StandardOpenOption

/** Research integration primitive. Not wired to the live LibraryStore until the
 * release gates are satisfied. Single owner; no deletion of previous generations.
 * One atomic pointer holds both generations, never independent routing/road pointers. */
internal class NationalGenerationStore(private val root:Path,private val trusted:Map<String,NationalGeneration>){
 init{Files.createDirectories(root);require(trusted.all{(id,g)->id==g.id})}
 private val pointer=root.resolve("national-active")
 private data class Selection(val current:String,val previous:String?)
 private fun selection():Selection?{
  if(!Files.exists(pointer))return null
  require(Files.size(pointer) in 65L..130L)
  val rows=Files.readAllLines(pointer,Charsets.US_ASCII)
  require(rows.size==2&&rows[0] in trusted&&(rows[1].isEmpty()||rows[1] in trusted))
  require(rows[1]!=rows[0])
  return Selection(rows[0],rows[1].ifEmpty{null})
 }
 private fun verify(id:String):NationalGeneration{
  val g=requireNotNull(trusted[id]);require(g.activationAllowed){"National generation not authorized"}
  val dir=root.resolve(id)
  require(Files.isDirectory(dir)&&!Files.isSymbolicLink(dir))
  val actual=Files.walk(dir).use{stream->stream.filter{Files.isRegularFile(it)||Files.isSymbolicLink(it)}
   .map{dir.relativize(it).toString().replace(java.io.File.separatorChar,'/')}.collect(java.util.stream.Collectors.toSet())}
  require(actual==g.payloads.map{it.path}.toSet())
  for(p in g.payloads){
   val f=dir.resolve(p.path)
   require(!Files.isSymbolicLink(f)&&f.toRealPath()==f.toAbsolutePath().normalize())
   require(Files.size(f)==p.bytes&&Files.newInputStream(f).use{Integrity.verify(it,p.sha256,p.bytes)})
  }
  return g
 }
 private fun write(s:Selection){
  val temp=Files.createTempFile(root,".national-",".tmp")
  try{
   Files.write(temp,(s.current+"\n"+(s.previous?:"")+"\n").toByteArray(Charsets.US_ASCII))
   FileChannel.open(temp,StandardOpenOption.WRITE).use{it.force(true)}
   Files.move(temp,pointer,StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
  }finally{Files.deleteIfExists(temp)}
 }
 @Synchronized fun activate(id:String,journeyActive:Boolean){
  require(!journeyActive){"Do not change data during navigation"}
  verify(id)
  val old=selection()
  if(old?.current==id)return
  write(Selection(id,old?.current))
 }
 @Synchronized fun rollback(journeyActive:Boolean){
  require(!journeyActive)
  val old=requireNotNull(selection())
  val previous=requireNotNull(old.previous)
  verify(previous)
  write(Selection(previous,old.current))
 }
 /** Full verification on session acquisition, never on every GPS fix. */
 @Synchronized fun active():NationalGeneration?=selection()?.let{verify(it.current)}
}
