package com.archimede.drivenav

import java.io.File
import java.net.URI
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Private staging; only reviewed GitHub release CDN redirects, no credentials.
 * Caller validates archive format before atomic activation. */
internal object VerifiedPackDownload{
 suspend fun <T> consume(dir:File,spec:OfflineDownloadSpec,reserve:Long,progress:(Float)->Unit,install:suspend (File)->T):T=withContext(Dispatchers.IO){
  require(reserve in 0L..16L*1024*1024*1024)
  check(dir.mkdirs()||dir.isDirectory)
  require(dir.usableSpace>=spec.bytes+reserve){"Spazio insufficiente"}
  val stage=File.createTempFile("download-",".part",dir)
  val coroutine=currentCoroutineContext()
  var uri=URI(spec.url)
  var redirects=0
  try{
   while(true){
    coroutine.ensureActive()
    val connection=uri.toURL().openConnection() as HttpsURLConnection
    try{
     connection.instanceFollowRedirects=false
     connection.connectTimeout=15000
     connection.readTimeout=20000
     connection.setRequestProperty("Accept-Encoding","identity")
     val status=connection.responseCode
     if(status in setOf(301,302,303,307,308)){
      uri=ReleaseRedirectPolicy.next(spec,uri,status,connection.getHeaderField("Location"),redirects++)
      continue
     }
     require(status==200){"Archivio non disponibile (HTTP "+status+")"}
     val declared=connection.contentLengthLong
     require(declared<0||declared==spec.bytes){"Dimensione archivio diversa dal catalogo"}
     connection.inputStream.use{input->stage.outputStream().buffered().use{output->
      OfflineDownloadPolicy.copyVerified(spec,input,output,{coroutine.ensureActive()}){n->progress((n.toDouble()/spec.bytes).toFloat())}
     }}
     break
    }finally{connection.disconnect()}
   }
   coroutine.ensureActive()
   install(stage)
  }finally{stage.delete()}
 }
}
