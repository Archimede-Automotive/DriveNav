package com.archimede.drivenav

import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Download to a private staging file; consumer is called only after exact size/hash verification.
 * No redirects or credentials. The caller must validate archive format and activate atomically. */
internal object VerifiedPackDownload{
 suspend fun <T> consume(dir:File,spec:OfflineDownloadSpec,reserve:Long,progress:(Float)->Unit,install:(File)->T):T=withContext(Dispatchers.IO){
  require(reserve in 0L..16L*1024*1024*1024)
  check(dir.mkdirs()||dir.isDirectory)
  require(dir.usableSpace>=spec.bytes+reserve){"Spazio insufficiente"}
  val stage=File.createTempFile("download-",".part",dir)
  val connection=URL(spec.url).openConnection() as HttpsURLConnection
  try{
   connection.instanceFollowRedirects=false
   connection.connectTimeout=15000
   connection.readTimeout=20000
   connection.setRequestProperty("Accept-Encoding","identity")
   require(connection.responseCode==200){"Archivio non disponibile (HTTP "+connection.responseCode+")"}
   val declared=connection.contentLengthLong
   require(declared<0||declared==spec.bytes){"Dimensione archivio diversa dal catalogo"}
   val coroutine=currentCoroutineContext()
   connection.inputStream.use{input->stage.outputStream().buffered().use{output->
    OfflineDownloadPolicy.copyVerified(spec,input,output,{coroutine.ensureActive()}){n->progress((n.toDouble()/spec.bytes).toFloat())}
   }}
   coroutine.ensureActive()
   install(stage)
  }finally{connection.disconnect();stage.delete()}
 }
}
