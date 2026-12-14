package com.archimede.drivenav

import android.content.Context
import java.io.File

/** The installer requires a reviewed catalog entry, not a URL supplied by the UI. */
internal object LocalSignalDownload{
 fun directory(context:Context,area:OfflineArea)=File(File(context.noBackupFilesDir,"road-signals-local"),area.id)
 suspend fun install(context:Context,pack:OfflineCatalogPack,progress:(Float)->Unit):Int{
  require(pack.kind==OfflinePackKind.SIGNALS&&pack in OfflineAreaCatalog.packs)
  require(pack.source.bytes<=24L*1024*1024)
  val dir=directory(context,pack.area)
  return VerifiedPackDownload.consume(dir,pack.source,128L*1024*1024,progress){stage->
   stage.inputStream().use{LocalSignalArchive.importCsv(dir,it)}
  }
 }
 fun viewport(context:Context,area:MapViewport):List<CameraCandidate>{
  if(!area.valid())return emptyList()
  val points=linkedMapOf<Long,CameraCandidate>()
  for(pack in OfflineAreaCatalog.packs.filter{it.kind==OfflinePackKind.SIGNALS}){
   val dir=directory(context,pack.area)
   for(row in LocalSignalArchive.viewport(dir,area.south,area.west,area.north,area.east)){
    points.putIfAbsent(row.id,CameraCandidate(-row.id,row.lat,row.lon,CameraCandidateKind.SIGNAL))
    if(points.size>=256)return points.values.toList()
   }
  }
  return points.values.toList()
 }
}
