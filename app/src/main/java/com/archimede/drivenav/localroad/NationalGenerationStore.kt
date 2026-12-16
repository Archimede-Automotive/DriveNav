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
  verifyFiles(root.resolve(id),g)
  return g
 }
 private fun verifyFiles(dir:Path,g:NationalGeneration){
  require(Files.isDirectory(dir)&&!Files.isSymbolicLink(dir))
  val actual=Files.walk(dir).use{stream->stream.filter{Files.isRegularFile(it)||Files.isSymbolicLink(it)}
   .map{dir.relativize(it).toString().replace(java.io.File.separatorChar,'/')}.collect(java.util.stream.Collectors.toSet())}
  require(actual==g.payloads.map{it.path}.toSet())
  for(p in g.payloads){
   val f=dir.resolve(p.path)
   require(!Files.isSymbolicLink(f)&&f.toRealPath()==f.toAbsolutePath().normalize())
   require(Files.size(f)==p.bytes&&Files.newInputStream(f).use{Integrity.verify(it,p.sha256,p.bytes)})
  }
 }
 /** Stage all expanded payloads on the same filesystem; verify schema/version
  * via the host callback before atomically making the generation available.
  * The current pointer is NOT changed. Inputs are exact trusted catalog paths.
  * Single owner; cancellation and errors leave the old generation intact. */
 @Synchronized fun stage(id:String,read:(NationalPayload)->java.io.InputStream,
    validate:(Path,NationalPayload)->Unit,checkActive:()->Unit={}):NationalGeneration{
  val g=requireNotNull(trusted[id]);require(g.activationAllowed){"National generation not authorized"}
  val target=root.resolve(id)
  if(Files.exists(target)){
   verifyFiles(target,g)
   for(p in g.payloads){checkActive();validate(target.resolve(p.path),p)}
   verifyFiles(target,g)
   return g
  }
  val temp=Files.createTempDirectory(root,".national-stage-")
  try{
   for(p in g.payloads){
    checkActive()
    val f=temp.resolve(p.path)
    Files.createDirectories(f.parent)
    val digest=java.security.MessageDigest.getInstance("SHA-256")
    var count=0L
    read(p).use{input->
     Files.newOutputStream(f).use{output->
      val buffer=ByteArray(256*1024)
      while(true){
       checkActive()
       val n=input.read(buffer);if(n<0)break
       require(n>0&&n.toLong()<=p.bytes-count)
       output.write(buffer,0,n);digest.update(buffer,0,n);count+=n
      }
     }
    }
    require(count==p.bytes&&digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}==p.sha256)
    FileChannel.open(f,StandardOpenOption.WRITE).use{it.force(true)}
    validate(f,p)
   }
   checkActive()
   verifyFiles(temp,g)
   Files.move(temp,target,StandardCopyOption.ATOMIC_MOVE)
   return g
  }finally{if(Files.exists(temp))temp.toFile().deleteRecursively()}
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
