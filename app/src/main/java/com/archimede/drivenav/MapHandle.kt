package com.archimede.drivenav

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.system.Os
import java.io.File
import java.io.RandomAccessFile
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import org.json.JSONObject

internal class MapAccessError(val code:String,val offerCopy:Boolean=false):Exception(code)

internal class MapHandle(val fd:ParcelFileDescriptor?,val header:PmtilesHeader,val archive:LocalMapArchive,val mode:String):java.io.Closeable {
 override fun close(){fd?.close()}
 companion object {
  private fun entry(store:LibraryStore,tree:Uri)=try {
   DataVerifier(store,tree).entries().single{it.folder=="maps" && it.name=="italy.pmtiles"}
  }catch(_:Exception){throw MapAccessError("M01 · Manifest mappa non leggibile")}
  private fun catalogInfo(h:PmtilesHeader,bytes:Long):MapInfo=try{
   val layers=JSONObject(h.metadata).getJSONArray("vector_layers")
   require(layers.length() in 1..128)
   val names=(0 until layers.length()).map{layers.getJSONObject(it).getString("id")}.toSet()
   require("streets" in names && "place_labels" in names)
   MapInfo(MapPosition(h.centerZoom,0,0),h.minZoom,h.maxZoom,"© OpenStreetMap contributors",layers=names,bytes=bytes,bounds=h.bounds)
  }catch(_:Exception){throw MapAccessError("M04 · Schema vettoriale non supportato")}
  private fun cached(context:Context,e:DataEntry)=File(File(context.noBackupFilesDir,"offline-maps"),e.sha+".pmtiles")
  fun open(context:Context,store:LibraryStore,tree:Uri):MapHandle {
   val e=entry(store,tree)
   val managed=store.managedRoot(tree)
   if(managed!=null){
    val file=File(managed,"maps/italy.pmtiles")
    require(file.isFile && file.length()==e.bytes)
    val h=PmtilesHeader.read(file)
    return MapHandle(null,h,LocalMapArchive("italy",file.absolutePath,catalogInfo(h,e.bytes)),"Libreria installata")
   }
   val copy=cached(context,e)
   if(copy.isFile && copy.length()==e.bytes){
    val h=try{PmtilesHeader.read(copy)}catch(_:Exception){throw MapAccessError("M08 · Copia locale non valida")}
    return MapHandle(null,h,LocalMapArchive("italy",copy.absolutePath,catalogInfo(h,e.bytes)),"Copia locale verificata")
   }
   val fd=try{store.resolver.openFileDescriptor(store.document(tree,"maps","italy.pmtiles"),"r")?:error("Missing descriptor")}
    catch(_:Exception){throw MapAccessError("M02 · Apertura SAF non riuscita",true)}
   try {
    val size=fd.statSize
    if(size>=0 && size!=e.bytes)throw MapAccessError("M03 · Dimensione mappa diversa dal manifest")
    val h=try{
     PmtilesHeader.read(e.bytes){offset,bytes->
      var pos=0
      while(pos<bytes.size){
       val count=Os.pread(fd.fileDescriptor,bytes,pos,bytes.size-pos,offset+pos)
       if(count<=0)throw java.io.EOFException()
       pos+=count
      }
     }
    }catch(_:android.system.ErrnoException){throw MapAccessError("M05 · Il provider SAF non consente lettura casuale",true)}
     catch(_:Exception){throw MapAccessError("M06 · Header PMTiles non compatibile")}
    val info=catalogInfo(h,e.bytes)
    val proc="/proc/self/fd/"+fd.fd
    // Native MapLibre requires a reopenable path, not a content URI.
    // Test the exact candidate by opening it and comparing the descriptor's inode and header.
    val actual=runCatching{Os.readlink(proc)}.getOrNull()?.takeIf{it.startsWith("/storage/") && !it.contains(Regex("[\\s%?#]"))}
    val stat=Os.fstat(fd.fileDescriptor)
    val path=listOfNotNull(proc,actual).firstOrNull{candidate->
     runCatching{
      ParcelFileDescriptor.open(File(candidate),ParcelFileDescriptor.MODE_READ_ONLY).use{other->
       val s=Os.fstat(other.fileDescriptor)
       require(s.st_dev==stat.st_dev && s.st_ino==stat.st_ino && s.st_size==e.bytes)
       val bytes=ByteArray(8)
       require(Os.pread(other.fileDescriptor,bytes,0,8,0L)==8 && String(bytes,0,7,Charsets.US_ASCII)=="PMTiles" && bytes[7].toInt()==3)
      }
      RandomAccessFile(candidate,"r").use{r->require(r.length()==e.bytes);require(r.read()==80)}
      true
     }.getOrDefault(false)
    }?:throw MapAccessError("M07 · Android impedisce a MapLibre di riaprire il file",true)
    return MapHandle(fd,h,LocalMapArchive("italy",path,info),"File esterno · accesso diretto")
   }catch(e:Exception){fd.close();throw e}
  }
  suspend fun prepareCopy(context:Context,store:LibraryStore,tree:Uri,progress:(Float)->Unit){
   val e=entry(store,tree);val dest=cached(context,e);val dir=dest.parentFile!!
   require(dir.mkdirs()||dir.isDirectory)
   require(dir.usableSpace>=e.bytes+128L*1024*1024){"Insufficient space"}
   val temp=File.createTempFile("map-", ".tmp",dir)
   try{
    val digest=MessageDigest.getInstance("SHA-256");var total=0L;var reported=0L
    store.resolver.openInputStream(store.document(tree,e.folder,e.name))!!.use{input->
     temp.outputStream().buffered().use{output->
      val b=ByteArray(256*1024)
      while(true){
       currentCoroutineContext().ensureActive()
       val k=input.read(b);if(k<0)break
       total+=k;require(total<=e.bytes)
       output.write(b,0,k);digest.update(b,0,k)
       if(total-reported>=4*1024*1024){progress((total.toDouble()/e.bytes).toFloat());reported=total}
      }
     }
    }
    require(total==e.bytes && digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}==e.sha)
    catalogInfo(PmtilesHeader.read(temp),e.bytes)
    currentCoroutineContext().ensureActive()
    java.nio.file.Files.move(temp.toPath(),dest.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING)
    progress(1f)
   }finally{temp.delete()}
  }
 }
}
