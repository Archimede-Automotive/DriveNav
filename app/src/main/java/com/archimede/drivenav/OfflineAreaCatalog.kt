package com.archimede.drivenav

import java.text.Normalizer
import java.util.Locale

internal enum class OfflinePackKind(val label:String){
 MAP("Mappa e navigazione"),CAMERAS("Autovelox"),SIGNALS("Semafori")
}
internal data class OfflineArea(val id:String,val name:String){
 init{require(id.matches(Regex("[A-Z0-9-]{2,32}"))&&name.isNotBlank())}
}
internal data class OfflineCatalogPack(val area:OfflineArea,val kind:OfflinePackKind,val source:OfflineDownloadSpec,val attribution:String){
 init{require(attribution.isNotBlank())}
}
/** List of selectable geographic areas is not a claim of dataset availability.
 * Only reviewed, immutable download specifications appear in packs. */
internal object OfflineAreaCatalog{
 val world=OfflineArea("WORLD","Mondo")
 val northEast=OfflineArea("IT-NORD-EST","Nord-Est Italia")
 private val italianRegions=listOf(
  "IT-21" to "Piemonte","IT-23" to "Valle d'Aosta","IT-25" to "Lombardia",
  "IT-32" to "Trentino-Alto Adige","IT-34" to "Veneto","IT-36" to "Friuli-Venezia Giulia",
  "IT-42" to "Liguria","IT-45" to "Emilia-Romagna","IT-52" to "Toscana",
  "IT-55" to "Umbria","IT-57" to "Marche","IT-62" to "Lazio",
  "IT-65" to "Abruzzo","IT-67" to "Molise","IT-72" to "Campania",
  "IT-75" to "Puglia","IT-77" to "Basilicata","IT-78" to "Calabria",
  "IT-82" to "Sicilia","IT-88" to "Sardegna"
 ).map{OfflineArea(it.first,it.second)}
 val areas=listOf(world)+italianRegions+listOf(northEast)+
  Locale.getISOCountries().sorted().map{OfflineArea(it,Locale("",it).getDisplayCountry(Locale.ITALIAN).ifBlank{it})}
 val packs=listOf(
  OfflineCatalogPack(world,OfflinePackKind.CAMERAS,
   OfflineDownloadSpec(LocalCameraArchive.URL,LocalCameraArchive.BYTES,LocalCameraArchive.SHA),LocalCameraArchive.ATTRIBUTION),
  OfflineCatalogPack(northEast,OfflinePackKind.SIGNALS,
   OfflineDownloadSpec("https://drive.usercontent.google.com/download?id=1t9qd9QR5R2_HZW8iEDppm7anINI8gcFK&export=download",
    226134L,"42f3826bfab57658bf50338aedcb24cae7d8ded4f981068c177e8225dfa2a158"),
   "© OpenStreetMap contributors · ODbL 1.0 · Geofabrik Nord-Est 13/12/2026 · 6.844 punti cartografici, non stato in tempo reale. https://www.openstreetmap.org/copyright")
 )
 fun forArea(id:String)=packs.filter{it.area.id==id}
 private fun normalize(s:String)=Normalizer.normalize(s,Normalizer.Form.NFD).replace(Regex("\\p{M}+"),"").lowercase(Locale.ROOT).trim()
 fun search(query:String):List<OfflineArea>{
  val q=normalize(query)
  if(q.isEmpty())return listOf(world)+italianRegions
  return areas.filter{normalize(it.name).contains(q)||normalize(it.id)==q}
 }
}
