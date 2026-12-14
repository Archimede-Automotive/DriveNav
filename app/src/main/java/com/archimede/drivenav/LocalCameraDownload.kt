package com.archimede.drivenav

import android.content.Context
import java.io.File
import java.net.URL
import javax.net.ssl.HttpsURLConnection
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** User-initiated download of the previously audited immutable snapshot.
 * A changed upstream file must fail verification; never silently accept new data. */
internal object LocalCameraDownload {
 fun directory(context:Context)=File(context.noBackupFilesDir,"road-camera-local")
 suspend fun install(context:Context,progress:(Float)->Unit):LocalCameraArchive.Summary=withContext(Dispatchers.IO){
  val dir=directory(context)
  check(dir.mkdirs()||dir.isDirectory)
  require(dir.usableSpace>=128L*1024*1024){"Spazio insufficiente"}
  val stage=File.createTempFile("download-",".csv",dir)
  val connection=URL(LocalCameraArchive.URL).openConnection() as HttpsURLConnection
  try{
   connection.instanceFollowRedirects=false
   connection.connectTimeout=15000
   connection.readTimeout=20000
   connection.setRequestProperty("Accept-Encoding","identity")
   require(connection.responseCode==200){"Archivio non disponibile (HTTP "+connection.responseCode+")"}
   val declared=connection.contentLengthLong
   require(declared<0||declared==LocalCameraArchive.BYTES){"Versione archivio diversa da quella verificata"}
   var total=0L
   connection.inputStream.use{input->stage.outputStream().buffered().use{output->
    val buffer=ByteArray(65536)
    while(true){
     currentCoroutineContext().ensureActive()
     val n=input.read(buffer);if(n<0)break
     total+=n
     require(total<=LocalCameraArchive.BYTES){"Archivio oltre la dimensione verificata"}
     output.write(buffer,0,n)
     progress((total.toDouble()/LocalCameraArchive.BYTES).toFloat())
    }
   }}
   require(total==LocalCameraArchive.BYTES){"Archivio incompleto"}
   currentCoroutineContext().ensureActive()
   stage.inputStream().use{LocalCameraArchive.importVerified(dir,it)}
  }finally{connection.disconnect();stage.delete()}
 }
}
