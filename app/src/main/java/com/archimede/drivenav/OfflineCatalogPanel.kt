package com.archimede.drivenav

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp

/** Manual catalog selection, independent of GPS. Unpublished packages cannot be downloaded. */
@Composable internal fun OfflineCatalogPanel(cameraInstalled:Boolean){
 var query by remember{mutableStateOf("")}
 var selected by remember{mutableStateOf(OfflineAreaCatalog.world)}
 val results=remember(query){OfflineAreaCatalog.search(query).take(8)}
 Text("Catalogo geografico offline",style=MaterialTheme.typography.titleLarge)
 OutlinedTextField(value=query,onValueChange={query=it},label={Text("Cerca regione o Paese")},singleLine=true,modifier=Modifier.fillMaxWidth())
 if(query.isNotBlank()){
  if(results.isEmpty())Text("Nessuna area corrispondente")
  results.forEach{area->
   TextButton(onClick={selected=area;query=""},modifier=Modifier.fillMaxWidth().heightIn(min=48.dp)){Text(area.name)}
  }
 }
 Text(selected.name,style=MaterialTheme.typography.titleMedium)
 val packs=OfflineAreaCatalog.forArea(selected.id)
 OfflinePackKind.entries.forEach{kind->
  val pack=packs.firstOrNull{it.kind==kind}
  ListItem(headlineContent={Text(kind.label)},supportingContent={
   Text(if(pack==null)"Pacchetto non ancora disponibile" else if(kind==OfflinePackKind.CAMERAS&&cameraInstalled)"Archivio installato" else "Disponibile · usa Scarica autovelox nella sezione seguente")
  })
 }
 Text("La disponibilità dipende dagli archivi pubblicati. Il suggerimento automatico GPS sarà attivato dopo verifica dei confini offline.",style=MaterialTheme.typography.bodySmall)
}
