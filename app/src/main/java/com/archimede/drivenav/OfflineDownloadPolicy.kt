package com.archimede.drivenav

import java.net.URI
import java.security.MessageDigest
import java.io.InputStream
import java.io.OutputStream

/** A trusted catalog entry describes immutable bytes, never credentials. */
internal data class OfflineDownloadSpec(val url:String,val bytes:Long,val sha256:String){
 init{
  val u=URI(url)
  require(u.scheme=="https"&&u.host!=null&&u.userInfo==null&&u.fragment==null&&u.port in setOf(-1,443))
  require(bytes in 1L..8L*1024*1024*1024)
  require(sha256.matches(Regex("[a-f0-9]{64}")))
 }
}
internal object OfflineDownloadPolicy{
 fun copyVerified(spec:OfflineDownloadSpec,input:InputStream,output:OutputStream,checkActive:()->Unit={},progress:(Long)->Unit={}){
  val digest=MessageDigest.getInstance("SHA-256")
  val buffer=ByteArray(65536)
  var total=0L
  while(true){
   checkActive()
   val n=input.read(buffer);if(n<0)break
   require(n>0&&n.toLong()<=spec.bytes-total){"Dimensione archivio non corrispondente"}
   output.write(buffer,0,n);digest.update(buffer,0,n);total+=n
   progress(total)
  }
  checkActive()
  require(total==spec.bytes){"Archivio incompleto"}
  val hash=digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
  require(hash==spec.sha256){"Checksum archivio non corrispondente"}
 }
}
