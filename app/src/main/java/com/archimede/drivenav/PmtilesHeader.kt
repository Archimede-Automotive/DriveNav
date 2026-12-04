package com.archimede.drivenav

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.zip.GZIPInputStream

/** Bounded v3 header and JSON metadata validation. Tile decoding remains in MapLibre. */
internal data class PmtilesHeader(val minZoom:Int,val maxZoom:Int,val centerZoom:Int,val centerLon:Double,val centerLat:Double,val metadata:String,val bounds:MapBounds?=null) {
 companion object {
  private const val HEADER=127
  private const val MAX_METADATA=2*1024*1024
  fun hasMagic(file:File):Boolean=runCatching{
   RandomAccessFile(file,"r").use{r->val magic=ByteArray(7);r.readFully(magic);String(magic,Charsets.US_ASCII)=="PMTiles"}
  }.getOrDefault(false)
  fun read(file:File):PmtilesHeader=RandomAccessFile(file,"r").use{r->
   read(r.length()){offset,bytes->r.seek(offset);r.readFully(bytes)}
  }
  fun read(size:Long,readAt:(Long,ByteArray)->Unit):PmtilesHeader {
   return parse(size,readAt)
  }
  private fun parse(size:Long,readAt:(Long,ByteArray)->Unit):PmtilesHeader {
   require(size>=HEADER)
   val data=ByteArray(HEADER);readAt(0L,data)
   require(String(data,0,7,Charsets.US_ASCII)=="PMTiles" && data[7].toInt()==3)
   val b=ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN)
   fun u(offset:Int)=data[offset].toInt() and 255
   fun range(offset:Int,allowEmpty:Boolean=false):Pair<Long,Long>{
    val start=b.getLong(offset);val length=b.getLong(offset+8)
    require(start>=0 && length>=0 && (allowEmpty || length>0))
    require(length<=size && start<=size-length)
    require(length==0L || start>=HEADER)
    return start to length
   }
   val root=range(8);require(root.first+root.second<=16384)
   val meta=range(24);require(meta.second<=MAX_METADATA)
   range(40,true);range(56)
   val compression=u(97);require(compression in 1..2)
   require(u(98) in 1..2 && u(99)==1) // MVT, none/gzip only
   val min=u(100);val max=u(101);val center=u(118)
   require(min in 0..20 && max in min..20 && center in min..max)
   val lon=b.getInt(119)/1e7;val lat=b.getInt(123)/1e7
   require(lon in -180.0..180.0 && lat in -85.051129..85.051129)
   val raw=ByteArray(meta.second.toInt());readAt(meta.first,raw)
   val input=if(compression==2)GZIPInputStream(ByteArrayInputStream(raw)) else ByteArrayInputStream(raw)
   val json=input.use{
    val out=ByteArrayOutputStream();val buf=ByteArray(8192)
    while(true){val n=it.read(buf);if(n<0)break;require(out.size()+n<=MAX_METADATA);out.write(buf,0,n)}
    out.toString("UTF-8")
   }
   val bounds=MapBounds.checked(b.getInt(102)/1e7,b.getInt(106)/1e7,b.getInt(110)/1e7,b.getInt(114)/1e7)
   return PmtilesHeader(min,max,center,lon,lat,json,bounds)
  }
 }
}
