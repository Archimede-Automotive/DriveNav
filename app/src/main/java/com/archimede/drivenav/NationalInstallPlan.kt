package com.archimede.drivenav

import com.archimede.drivenav.localroad.*

/** Exact reviewed release assets, each bound to its expanded payload.
 * No draft or artifact URLs, no mutable latest, no arbitrary import.
 * The current national research archive cannot be entered into this catalog. */
internal data class NationalDownload(val payload:NationalPayload,val spec:OfflineDownloadSpec,val gzip:Boolean){
 init{
  require(spec.url.startsWith(ReleaseRedirectPolicy.PREFIX))
  require(!spec.url.contains("/latest/")&&!spec.url.contains("/untagged-"))
  if(!gzip)require(spec.bytes==payload.bytes&&spec.sha256==payload.sha256)
  require(gzip==payload.path.startsWith("roads/"))
 }
}
internal class NationalInstallPlan(val generation:NationalGeneration,downloads:List<NationalDownload>){
 val downloads=downloads.toList()
 init{
  require(generation.activationAllowed)
  require(this.downloads.map{it.payload}.toSet()==generation.payloads.toSet())
  require(this.downloads.size==generation.payloads.size)
  require(this.downloads.map{it.spec.url}.distinct().size==this.downloads.size)
 }
 val expandedBytes=generation.payloads.sumOf{it.bytes}
 val transferBytes=this.downloads.sumOf{it.spec.bytes}
 val reserveBytes=expandedBytes+transferBytes+128L*1024*1024
}
