package com.archimede.drivenav

import android.net.Uri
import org.json.JSONObject
import java.security.MessageDigest
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal data class DataEntry(val folder:String,val name:String,val bytes:Long,val sha:String)
internal object ManifestPolicy {
 fun allowedPath(path:String):Boolean {
  val p=path.split('/')
  return p.size==2 && p[0] in LibraryPolicy.folders && p[1].length in 1..160 &&
   p[1]!="." && p[1]!=".." && p[1].none{it=='\\' || it.code<32}
 }
}
internal class DataVerifier(private val store:LibraryStore,private val tree:Uri) {
 fun entries():List<DataEntry> {
  val uri=store.document(tree,"metadata","manifest-library.json")
  val data=store.resolver.openInputStream(uri)!!.use { input ->
   val b=java.io.ByteArrayOutputStream(); val buf=ByteArray(8192)
   while(true){val k=input.read(buf);if(k<0)break;require(b.size()+k<=1024*1024);b.write(buf,0,k)}
   b.toString("UTF-8")
  }
  return parseManifest(data)
 }
 companion object {
 fun parseManifest(data:String):List<DataEntry>{
  val json=JSONObject(data);require(json.getString("scope")=="IT")
  val arr=json.getJSONArray("files");require(arr.length() in 1..1000)
  val result=(0 until arr.length()).mapNotNull{ i ->
   val e=arr.getJSONObject(i);val path=e.getString("path")
   if(path=="README.md")null else {
    require(ManifestPolicy.allowedPath(path));val parts=path.split('/')
    val bytes=e.getLong("bytes");val sha=e.getString("sha256")
    require(bytes in 1L..8L*1024*1024*1024 && sha.matches(Regex("[0-9a-f]{64}")))
    DataEntry(parts[0],parts[1],bytes,sha)
   }
  }
  require(result.map{it.folder+"/"+it.name}.distinct().size==result.size)
  require(result.any{it.folder=="maps" && it.name=="italy.pmtiles"} && result.any{it.folder=="cities" && it.name=="IT.sqlite"})
  return result
 }
 }
 suspend fun check(e:DataEntry,progress:(Long)->Unit={}) {
  val digest=MessageDigest.getInstance("SHA-256");var total=0L
  store.resolver.openInputStream(store.document(tree,e.folder,e.name))!!.use{input->
   val b=ByteArray(256*1024)
   while(true){currentCoroutineContext().ensureActive();val k=input.read(b);if(k<0)break
    total+=k;require(total<=e.bytes);digest.update(b,0,k);progress(total)}
  }
  require(total==e.bytes && digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}==e.sha)
 }
}
