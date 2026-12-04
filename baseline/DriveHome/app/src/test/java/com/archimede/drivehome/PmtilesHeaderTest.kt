package com.archimede.drivehome
import org.junit.Assert.*
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.io.File
class PmtilesHeaderTest {
 private fun sample():ByteArray {
  val json="""{"vector_layers":[{"id":"roads"},{"id":"places"}]}""".toByteArray()
  val a=ByteArray(129+json.size);val b=ByteBuffer.wrap(a).order(ByteOrder.LITTLE_ENDIAN)
  "PMTiles".toByteArray().copyInto(a);a[7]=3
  b.putLong(8,127);b.putLong(16,1);b.putLong(24,128);b.putLong(32,json.size.toLong());b.putLong(56,(128+json.size).toLong());b.putLong(64,1)
  a[97]=1;a[98]=1;a[99]=1;a[100]=0;a[101]=15;a[118]=10
  b.putInt(119,110000000);b.putInt(123,440000000)
  json.copyInto(a,128);return a
 }
 private fun <T> withFile(bytes:ByteArray,run:(File)->T):T {
  val f=File.createTempFile("map-test",".pmtiles");return try{f.writeBytes(bytes);run(f)}finally{f.delete()}
 }
 @Test fun readsHeader(){withFile(sample()){f->assertTrue(PmtilesHeader.hasMagic(f));val h=PmtilesHeader.read(f);assertEquals(15,h.maxZoom);assertEquals(11.0,h.centerLon,0.0);assertTrue(h.metadata.contains("roads"))}}
 @Test fun rejectsBadVersion(){withFile(sample().apply{this[7]=2}){assertTrue(runCatching{PmtilesHeader.read(it)}.isFailure)}}
 @Test fun rejectsTruncatedFile(){withFile(sample().copyOf(127)){assertTrue(runCatching{PmtilesHeader.read(it)}.isFailure)}}
 @Test fun rejectsOversizeMetadata(){withFile(sample().apply{ByteBuffer.wrap(this).order(ByteOrder.LITTLE_ENDIAN).putLong(32,Long.MAX_VALUE)}){assertTrue(runCatching{PmtilesHeader.read(it)}.isFailure)}}
}
