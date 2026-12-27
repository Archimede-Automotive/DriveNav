package com.archimede.drivenav

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Manual catalog selection, independent of GPS. Unpublished packages cannot be downloaded. */
@Composable internal fun OfflineCatalogPanel(cameraInstalled:Boolean,signalsInstalled:Set<String>,busy:Boolean,allowed:Boolean,onDownload:(OfflineCatalogPack)->Unit,onDelete:(OfflineCatalogPack)->Unit,roadInstalled:Boolean,onRoadDownload:(LocalRoadArchiveSpec)->Unit,startNorthEast:Boolean=false){
 var query by remember{mutableStateOf("")}
 var selected by remember{mutableStateOf(if(startNorthEast)OfflineAreaCatalog.northEast else OfflineAreaCatalog.world)}
 val results=remember(query){OfflineAreaCatalog.search(query).take(8)}
 Text("Catalogo geografico offline",style=MaterialTheme.typography.titleLarge)
 OutlinedTextField(value=query,onValueChange={query=it},label={Text("Cerca regione o Paese")},singleLine=true,modifier=Modifier.fillMaxWidth())
 val choices=if(query.isBlank())OfflineAreaCatalog.packs.map{it.area}.distinct() else results
 if(query.isNotBlank()&&choices.isEmpty())Text("Nessuna area corrispondente")
 choices.forEach{area->
  TextButton(onClick={selected=area;query=""},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(area.name)}
 }
 Text(selected.name,style=MaterialTheme.typography.titleMedium)
 val packs=OfflineAreaCatalog.forArea(selected.id)
 OfflinePackKind.entries.filter{it!=OfflinePackKind.MAP}.forEach{kind->
  val pack=packs.firstOrNull{it.kind==kind}
  val installed=when(kind){
   OfflinePackKind.CAMERAS->selected==OfflineAreaCatalog.world&&cameraInstalled
   OfflinePackKind.SIGNALS->selected.id in signalsInstalled
   else->false
  }
  ListItem(headlineContent={Text(kind.label)},supportingContent={
   Text(if(pack==null)"Pacchetto non ancora disponibile" else if(installed)"Archivio installato" else "Disponibile · "+java.lang.String.format(java.util.Locale.ITALIAN,"%.2f MB",pack.source.bytes/1_000_000.0))
  })
  if(pack!=null&&kind!=OfflinePackKind.MAP){
   Text(pack.attribution,style=MaterialTheme.typography.bodySmall)
   Button(enabled=allowed&&!busy,onClick={onDownload(pack)},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(if(installed)"Riscarica "+kind.label.lowercase() else "Scarica "+kind.label.lowercase())}
   if(installed)OutlinedButton(enabled=allowed&&!busy,onClick={onDelete(pack)},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text("Elimina archivio")}
  }
 }
 if(selected==OfflineAreaCatalog.northEast){
  val limits=LocalRoadArchiveCatalog.archives.firstOrNull{it.region=="nord-est"}
  ListItem(headlineContent={Text("Limiti di velocità offline")},supportingContent={
   Text(if(limits==null)"Archivio in preparazione" else if(roadInstalled)"Archivio locale presente" else "Disponibile · "+java.lang.String.format(java.util.Locale.ITALIAN,"%.1f MB",limits.compressedBytes/1_000_000.0))
  })
  if(limits!=null){
   Text("© OpenStreetMap contributors · ODbL 1.0. I limiti cartografici non sostituiscono la segnaletica.",style=MaterialTheme.typography.bodySmall)
   Button(enabled=allowed&&!busy,onClick={onRoadDownload(limits)},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(if(roadInstalled)"Riscarica limiti" else "Scarica limiti")}
  }
 }
 Text("Le mappe Italia si scaricano nella scheda sopra. Le altre mappe regionali e internazionali non sono ancora disponibili. Gli archivi stradali dipendono dalla copertura pubblicata.",style=MaterialTheme.typography.bodySmall)
}
