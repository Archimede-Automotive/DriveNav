package com.archimede.drivenav

import com.archimede.drivenav.localroad.*
import org.junit.Assert.*
import org.junit.Test

class NationalInstallPlanTest{
 private val source=NationalSource("a".repeat(64),"2026-12-13T21:20:59Z")
 private val rd=NationalPayload("routing/E10_N45.rd5",123,"b".repeat(64))
 private val db=NationalPayload("roads/E10_N45.sqlite",456,"c".repeat(64))
 private val g=NationalGeneration("d".repeat(64),source,listOf(rd),
  listOf(NationalShard(db,source,NationalBounds(44.0,10.0,45.0,11.0))),
  NationalReview(true,true,true,true,true,true,true),false)
 private val first=NationalDownload(rd,OfflineDownloadSpec(ReleaseRedirectPolicy.PREFIX+"data-reviewed/rd5",123,rd.sha256),false)
 private val second=NationalDownload(db,OfflineDownloadSpec(ReleaseRedirectPolicy.PREFIX+"data-reviewed/db.gz",200,"e".repeat(64)),true)
 private fun reject(f:()->Unit){try{f();fail("Expected rejection")}catch(_:IllegalArgumentException){}}
 @Test fun exactCoverageAndSpaceBudget(){
  val plan=NationalInstallPlan(g,listOf(first,second))
  assertEquals(579L,plan.expandedBytes);assertEquals(323L,plan.transferBytes)
  assertEquals(902L+128L*1024*1024,plan.reserveBytes)
  reject{NationalInstallPlan(g,listOf(first))}
  reject{NationalInstallPlan(g,listOf(first,first,second))}
 }
 @Test fun rejectsResearchAndUntrustedAsset(){
  val research=NationalGeneration(g.id,source,g.tiles,g.shards,g.review,true)
  reject{NationalInstallPlan(research,listOf(first,second))}
  reject{NationalDownload(rd,OfflineDownloadSpec("https://example.org/map.rd5",123,rd.sha256),false)}
  reject{NationalDownload(rd,OfflineDownloadSpec(ReleaseRedirectPolicy.PREFIX+"data-reviewed/rd5",123,"f".repeat(64)),false)}
 }
}
