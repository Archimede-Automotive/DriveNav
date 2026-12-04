package com.archimede.drivehome

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.Rect
import android.net.Uri
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.*

data class MapPosition(val zoom:Int,val x:Int,val y:Int)
data class MapInfo(val initial:MapPosition,val minZoom:Int,val maxZoom:Int,val attribution:String,val format:String="png",val archive:String="mbtiles",val schema:String="openmaptiles",val layers:Set<String> = emptySet(),val name:String="",val bytes:Long=0L,val bounds:MapBounds?=null)
fun tmsRow(zoom:Int,y:Int):Int = (1 shl zoom)-1-y
fun mapPosition(lon:Double,lat:Double,zoom:Int):MapPosition {
 val n=1 shl zoom
 val a=Math.toRadians(lat.coerceIn(-85.05112878,85.05112878))
 return MapPosition(zoom, floor((lon.coerceIn(-180.0,180.0)+180)/360*n).toInt().coerceIn(0,n-1),floor((1-ln(tan(a)+1/cos(a))/PI)/2*n).toInt().coerceIn(0,n-1))
}
fun moveMap(p:MapPosition,dx:Int,dy:Int):MapPosition {
 val n=1 shl p.zoom
 return p.copy(x=(p.x+dx).coerceIn(0,n-1),y=(p.y+dy).coerceIn(0,n-1))
}
fun zoomMap(p:MapPosition,target:Int):MapPosition {
 val n=1 shl target
 val old=1 shl p.zoom
 return MapPosition(target,((p.x+.5)*n/old).toInt().coerceIn(0,n-1),((p.y+.5)*n/old).toInt().coerceIn(0,n-1))
}
class OfflineMapStore(private val context:Context,val slot:String="custom") {
 init { require(slot in setOf("custom","italy","morocco")) }
 private val legacy=File(context.filesDir,if(slot=="custom")"offline-map.mbtiles" else "offline-$slot.legacy")
 private val archive=File(context.filesDir,if(slot=="custom")"offline-map.archive" else "offline-$slot.archive")
 val file:File get()=if(archive.isFile)archive else legacy
 private fun db(f:File)=SQLiteDatabase.openDatabase(f.path,null,SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
 @Synchronized fun importFile(uri:Uri):Boolean=runCatching {
  context.contentResolver.openInputStream(uri)?.use { install(it,-1L,{false},{_,_->}) } ?: false
 }.getOrDefault(false)
 @Synchronized internal fun download(region:CountryMap,cancelled:()->Boolean,progress:(Long,Long)->Unit):Boolean {
  require(slot==region.id)
  return runCatching {
   val connection=(java.net.URL(region.url).openConnection() as javax.net.ssl.HttpsURLConnection).apply {
    instanceFollowRedirects=false;connectTimeout=20_000;readTimeout=20_000
    setRequestProperty("Accept-Encoding","identity");setRequestProperty("User-Agent","DriveHome/0.4.11 (manual map download)")
    useCaches=false
   }
   try {
    require(!cancelled() && connection.responseCode==200)
    val size=connection.contentLengthLong
    require(size==-1L || size in 1L..MAX_BYTES)
    connection.inputStream.use { install(it,size,cancelled,progress) }
   } finally { connection.disconnect() }
  }.getOrDefault(false)
 }
 private fun install(input:java.io.InputStream,expected:Long,cancelled:()->Boolean,progress:(Long,Long)->Unit):Boolean {
  val temp=File(context.filesDir,"offline-$slot-import.tmp")
  val unpack=File(context.filesDir,"offline-$slot-unpack.tmp")
  return try {
   copyBounded(input,temp,expected,cancelled,progress)
   require(!cancelled())
   val candidate=if(isZip(temp)){
    progress(-1L,-1L)
    java.util.zip.ZipFile(temp).use { zip ->
     val entries=zip.entries().asSequence().take(129).toList()
     require(entries.size<=128)
     val maps=entries.filter{ !it.isDirectory && it.size in 127L..MAX_BYTES &&
      zip.getInputStream(it).use{stream->val head=ByteArray(7);var n=0;while(n<head.size){val k=stream.read(head,n,head.size-n);if(k<0)break;n+=k};n==7 && String(head,Charsets.US_ASCII)=="PMTiles"} }
     require(maps.size==1)
     val entry=maps.single()
     val crc=java.util.zip.CRC32()
     zip.getInputStream(entry).use{ raw -> java.util.zip.CheckedInputStream(raw,crc).use{ copyBounded(it,unpack,entry.size,cancelled,{_,_->}) } }
     require(entry.crc==crc.value)
    }
    unpack
   } else temp
   val info=readInfo(candidate) ?: error("Invalid archive")
   if(slot!="custom")require(info.format=="pbf")
   require(!cancelled())
   Files.move(candidate.toPath(),archive.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
   legacy.delete()
   true
  } catch(_:Exception){false} finally {temp.delete();unpack.delete()}
 }
 private fun copyBounded(input:java.io.InputStream,target:File,expected:Long,cancelled:()->Boolean,progress:(Long,Long)->Unit){
  require(expected<0 || (expected<=MAX_BYTES && expected<=context.filesDir.usableSpace-RESERVE))
  target.outputStream().buffered().use { out ->
   val buffer=ByteArray(65536);var total=0L;var reported=0L
   while(true){
    require(!cancelled())
    val n=input.read(buffer);if(n<0)break
    total+=n;require(total<=MAX_BYTES && context.filesDir.usableSpace>=RESERVE+n)
    out.write(buffer,0,n)
    if(total-reported>=1024*1024){progress(total,expected);reported=total}
   }
   require(total>0 && (expected<0 || total==expected))
   progress(total,expected)
  }
 }
 private fun isZip(f:File):Boolean=f.inputStream().use{it.read()==80 && it.read()==75 && it.read()==3 && it.read()==4}
 private companion object { const val MAX_BYTES=8L*1024*1024*1024;const val RESERVE=64L*1024*1024 }
 @Synchronized fun remove(){legacy.delete();archive.delete()}
 @Synchronized fun info():MapInfo?=readInfo(file)
 private fun readInfo(f:File):MapInfo?=runCatching {
  if(!f.isFile)return null
  if(PmtilesHeader.hasMagic(f))return readPmtilesInfo(f)
  db(f).use { d ->
   fun meta(key:String):String?=d.rawQuery("SELECT value FROM metadata WHERE name=? LIMIT 1",arrayOf(key)).use{if(it.moveToFirst())it.getString(0) else null}
   val format=meta("format")?.lowercase() ?: error("Missing format")
   require(format in setOf("png","jpg","jpeg","webp","pbf"))
   val layers=if(format=="pbf") vectorLayers(org.json.JSONObject(meta("json") ?: "{}")) else emptySet()
   val schema=if(format=="pbf") vectorSchema(layers) else "raster"
   val z=d.rawQuery("SELECT MIN(zoom_level), MAX(zoom_level) FROM tiles",null).use{require(it.moveToFirst()&&!it.isNull(0));it.getInt(0) to it.getInt(1)}
   require(z.first in 0..20 && z.second in z.first..20)
   val center=meta("center")?.split(",")?.mapNotNull{it.toDoubleOrNull()}
   val initial=if(center?.size==3 && center.all{it.isFinite()}) mapPosition(center[0],center[1],center[2].toInt().coerceIn(z.first,z.second))
   else d.rawQuery("SELECT MIN(tile_column),MAX(tile_column),MIN(tile_row),MAX(tile_row) FROM tiles WHERE zoom_level=?",arrayOf(z.first.toString())).use {
    require(it.moveToFirst());val n=(1 shl z.first)-1
    val x=((it.getLong(0)+it.getLong(1))/2).coerceIn(0L,n.toLong()).toInt()
    val y=tmsRow(z.first,((it.getLong(2)+it.getLong(3))/2).coerceIn(0L,n.toLong()).toInt())
    MapPosition(z.first,x,y)
   }
   MapInfo(initial,z.first,z.second,cleanAttribution(meta("attribution").orEmpty()),format,"mbtiles",schema,layers,meta("name").orEmpty().take(80),f.length(),MapBounds.parse(meta("bounds")))
  }
 }.getOrNull()
 @Synchronized fun render(p:MapPosition,background:Int):Bitmap?=runCatching {
  if(!file.isFile || PmtilesHeader.hasMagic(file))return null
  val out=Bitmap.createBitmap(768,768,Bitmap.Config.ARGB_8888)
  val canvas=Canvas(out);canvas.drawColor(background)
  var count=0
  db(file).use { d ->
   val n=1 shl p.zoom
   for(dy in -1..1)for(dx in -1..1) {
    val x=p.x+dx;val y=p.y+dy
    if(x !in 0 until n || y !in 0 until n)continue
    val blob=d.rawQuery("SELECT tile_data FROM tiles WHERE zoom_level=? AND tile_column=? AND tile_row=? AND length(tile_data)<=2000000 LIMIT 1",arrayOf(p.zoom.toString(),x.toString(),tmsRow(p.zoom,y).toString())).use{if(it.moveToFirst())it.getBlob(0) else null} ?: continue
    val bounds=BitmapFactory.Options().apply{inJustDecodeBounds=true}
    BitmapFactory.decodeByteArray(blob,0,blob.size,bounds)
    if(bounds.outWidth !in 1..1024 || bounds.outHeight !in 1..1024)continue
    val tile=BitmapFactory.decodeByteArray(blob,0,blob.size) ?: continue
    canvas.drawBitmap(tile,null,Rect((dx+1)*256,(dy+1)*256,(dx+2)*256,(dy+2)*256),null)
    tile.recycle();count++
   }
  }
  if(count==0){out.recycle();null}else out
 }.getOrNull()
}

private fun cleanAttribution(value:String)=value.replace(Regex("<[^>]*>"),"").take(250)
private fun vectorLayers(meta:org.json.JSONObject):Set<String> {
 val layers=meta.optJSONArray("vector_layers") ?: error("Missing vector schema")
 require(layers.length() in 1..128)
 return (0 until layers.length()).mapNotNull{layers.optJSONObject(it)?.optString("id")?.takeIf{v->v.isNotBlank()}}.toSet()
}
private fun vectorSchema(layers:Set<String>):String=when{
 "streets" in layers && "place_labels" in layers -> "shortbread"
 "roads" in layers && "places" in layers -> "protomaps"
 "transportation" in layers -> "openmaptiles"
 else -> error("Unsupported vector schema")
}
private fun readPmtilesInfo(f:File):MapInfo{
 val h=PmtilesHeader.read(f)
 val meta=org.json.JSONObject(h.metadata)
 val layers=vectorLayers(meta)
 val schema=vectorSchema(layers)
 return MapInfo(mapPosition(h.centerLon,h.centerLat,h.centerZoom),h.minZoom,h.maxZoom,cleanAttribution(meta.optString("attribution")),"pbf","pmtiles",schema,layers,meta.optString("name").take(80),f.length(),h.bounds)
}
