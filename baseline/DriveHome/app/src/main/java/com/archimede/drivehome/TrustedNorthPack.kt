package com.archimede.drivehome

import java.io.File
import java.security.MessageDigest
import java.util.zip.GZIPInputStream
import java.io.RandomAccessFile
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/** Release-specific trust anchor embedded in the signed APK. No external database opens before hash validation. */
internal object TrustedNorthPack {
 const val SCOPE="IT-NORTH"
 const val COMPRESSED_BYTES=289459957L
 const val DATABASE_BYTES=979062784L
 const val RECORDS=5088036
 const val SHA256="56935341af2184f21e77d1d3325c80ee5b20c2ac239af982ea7da26cdc0868c9"
 const val DOWNLOAD="https://github.com/archimede-projects/DriveHome/releases/download/search-v2-IT-NORTH-47201934747/DriveHome-search-IT-NORTH-v2.sqlite.gz"
 fun matches(file:File)=file.length()==COMPRESSED_BYTES
 fun unpack(source:File,partial:File,cancel:()->Boolean,progress:(Int)->Unit){
  require(matches(source))
  val existing=partial.length().takeIf{it in 0..DATABASE_BYTES}?:0L
  RandomAccessFile(partial,"rw").use{out->
   out.setLength(existing)
   out.seek(existing)
   GZIPInputStream(source.inputStream().buffered(),65536).use{input->
    val buffer=ByteArray(65536)
    var total=0L
    var lastReport=0L
    while(true){
     check(!cancel())
     val n=input.read(buffer)
     if(n<0)break
     require(total+n<=DATABASE_BYTES)
     val skip=(existing-total).coerceIn(0L,n.toLong()).toInt()
     if(skip<n)out.write(buffer,skip,n-skip)
     total+=n
     if(total-lastReport>=4L*1024*1024){
      check(partial.parentFile!!.usableSpace>=128L*1024*1024)
      out.fd.sync()
      progress(total.toInt());lastReport=total
     }
    }
    require(total==DATABASE_BYTES&&out.length()==DATABASE_BYTES&&!cancel())
    out.fd.sync()
   }
  }
  // Hash the actual candidate, including the prefix from a resumed installation.
  val digest=MessageDigest.getInstance("SHA-256")
  partial.inputStream().buffered().use{input->
   val buffer=ByteArray(65536)
   while(true){check(!cancel());val n=input.read(buffer);if(n<0)break;digest.update(buffer,0,n)}
  }
  val verified=digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}==SHA256
  if(!verified){partial.delete();error("Pack integrity check failed")}
 }
}
