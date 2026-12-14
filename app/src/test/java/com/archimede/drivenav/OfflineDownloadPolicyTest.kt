package com.archimede.drivenav

import org.junit.Assert.*
import org.junit.Test
import java.io.ByteArrayOutputStream

class OfflineDownloadPolicyTest {
 private val data="abc".toByteArray()
 private val spec=OfflineDownloadSpec("https://example.org/pack",3,"ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad")
 @Test fun exactBytesAndProgress(){
  val out=ByteArrayOutputStream();var received=0L
  OfflineDownloadPolicy.copyVerified(spec,data.inputStream(),out,progress={received=it})
  assertArrayEquals(data,out.toByteArray());assertEquals(3L,received)
 }
 @Test fun invalidPayloadRejected(){
  for(bytes in listOf("ab","abcd","abd")){
   try{OfflineDownloadPolicy.copyVerified(spec,bytes.byteInputStream(),ByteArrayOutputStream());fail("Accepted "+bytes)}
   catch(_:IllegalArgumentException){}
  }
 }
 @Test fun unsafeSourceRejected(){
  for(url in listOf("http://example.org/pack","https://user:pass@example.org/pack","https://example.org:8080/pack")){
   try{spec.copy(url=url);fail("Accepted "+url)}catch(_:IllegalArgumentException){}
  }
 }
 @Test fun interruptionStopsVerification(){
  var calls=0
  try{OfflineDownloadPolicy.copyVerified(spec,data.inputStream(),ByteArrayOutputStream(),{if(++calls==2)throw IllegalStateException("cancelled")});fail("Accepted cancelled transfer")}
  catch(e:IllegalStateException){assertEquals("cancelled",e.message)}
 }
}
