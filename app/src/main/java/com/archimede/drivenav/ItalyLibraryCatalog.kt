package com.archimede.drivenav

/** Immutable published data snapshot, not an APK or a live map service. */
internal object ItalyLibraryCatalog{
 private const val BASE=ReleaseRedirectPolicy.PREFIX+"data-IT-47306287174/"
 val manifest=OfflineDownloadSpec(BASE+"manifest-library.json",3820L,"74177b5b59267f525ba3c05854ea91bc981d3b57b3bd7a2b085a3f22621b7101")
 val parts=listOf(
  OfflineDownloadSpec(BASE+"DriveNav-Italia-01-di-02.zip",2128223366L,"ba2a09cadccdd874cbba87175c28b6ee6268d7c3a74df219418bd8479397a420"),
  OfflineDownloadSpec(BASE+"DriveNav-Italia-02-di-02.zip",570542117L,"e9d4d380cd96aa4eeee7e797a7fce6aeace080f35c24caa22068dba1658cd54a"))
 val totalBytes=parts.sumOf{it.bytes}+manifest.bytes
}
