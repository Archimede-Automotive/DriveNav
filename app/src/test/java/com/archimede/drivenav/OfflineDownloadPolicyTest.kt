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
 @Test fun publicReleaseRedirectsAreRestricted(){
  val release=spec.copy(url=ReleaseRedirectPolicy.PREFIX+"data-test/pack.gz")
  val current=java.net.URI(release.url)
  val cdn="https://release-assets.githubusercontent.com/asset?signature=temporary"
  assertEquals(cdn,ReleaseRedirectPolicy.next(release,current,302,cdn,0).toString())
  for(bad in listOf("http://release-assets.githubusercontent.com/asset","https://evil.example/asset","https://release-assets.githubusercontent.com.evil.example/asset","https://user@release-assets.githubusercontent.com/asset","https://release-assets.githubusercontent.com:8443/asset","https://release-assets.githubusercontent.com/asset#fragment","/relative")){
   try{ReleaseRedirectPolicy.next(release,current,302,bad,0);fail("Unsafe redirect accepted")}catch(_:IllegalArgumentException){}
  }
  try{ReleaseRedirectPolicy.next(spec,java.net.URI(spec.url),302,cdn,0);fail("Non-release redirect accepted")}catch(_:IllegalArgumentException){}
  try{ReleaseRedirectPolicy.next(release,current,302,cdn,3);fail("Excessive redirect accepted")}catch(_:IllegalArgumentException){}
 }
 @Test fun pinnedLocalLimitsCatalog(){
  val archive=LocalRoadArchiveCatalog.archives.single()
  assertEquals("nord-est",archive.region)
  assertEquals(362628232L,archive.compressedBytes)
  assertEquals(957931520L,archive.expandedBytes)
  assertEquals(archive.compressedSha256,archive.parts.single().sha256)
  assertTrue(archive.parts.single().url.startsWith(ReleaseRedirectPolicy.PREFIX))
 }
 @Test fun interruptionStopsVerification(){
  var calls=0
  try{OfflineDownloadPolicy.copyVerified(spec,data.inputStream(),ByteArrayOutputStream(),{if(++calls==2)throw IllegalStateException("cancelled")});fail("Accepted cancelled transfer")}
  catch(e:IllegalStateException){assertEquals("cancelled",e.message)}
 }
}
