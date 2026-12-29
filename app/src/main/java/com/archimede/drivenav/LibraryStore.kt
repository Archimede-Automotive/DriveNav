package com.archimede.drivenav

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.content.Intent
import java.io.File

internal data class FolderStatus(val name:String, val present:Boolean, val files:Int, val limited:Boolean=false)
internal data class LibraryStatus(val label:String, val folders:List<FolderStatus>, val error:String?=null)
internal class LibraryStore(context: Context) {
 internal val resolver=context.contentResolver
 internal val packageRoot=File(context.noBackupFilesDir,"library-packages")
 private val prefs=context.getSharedPreferences("library",Context.MODE_PRIVATE)
 fun selected():Uri?=prefs.getString("tree",null)?.let(Uri::parse)
 fun managedRoot(uri:Uri):File? {
  if(uri.scheme!="file")return null
  val file=File(uri.path ?: return null).canonicalFile
  require(file.parentFile==packageRoot.canonicalFile && file.name.matches(Regex("pack-[a-f0-9-]{36}")))
  return file
 }
 fun isManaged(uri:Uri?)=uri!=null && uri.scheme=="file"
 fun activateManaged(root:File):Uri {
  val uri=Uri.fromFile(root)
  require(managedRoot(uri)?.isDirectory==true)
  check(prefs.edit().putString("tree",uri.toString()).commit())
  return uri
 }
 fun routePrefs()=RoutePrefs(prefs.getBoolean("avoidToll",false),prefs.getBoolean("avoidMotorway",false),prefs.getBoolean("avoidFerry",false),prefs.getBoolean("avoidUnpaved",false))
 fun setRoutePrefs(p:RoutePrefs){prefs.edit().putBoolean("avoidToll",p.toll).putBoolean("avoidMotorway",p.motorway).putBoolean("avoidFerry",p.ferry).putBoolean("avoidUnpaved",p.unpaved).apply()}
 fun signalMapPoints()=prefs.getBoolean("signalMapPoints",true)
 fun setSignalMapPoints(value:Boolean){prefs.edit().putBoolean("signalMapPoints",value).apply()}
 fun cameraMapPoints()=prefs.getBoolean("cameraMapPoints",true)
 fun setCameraMapPoints(value:Boolean){prefs.edit().putBoolean("cameraMapPoints",value).apply()}
 fun navSound()=runCatching{NavSound.valueOf(prefs.getString("navSound",NavSound.ALL.name)!!)}.getOrDefault(NavSound.ALL)
 fun setNavSound(value:NavSound){prefs.edit().putString("navSound",value.name).apply()}
 fun freeDriveLimits()=prefs.getBoolean("freeDriveLimits",true)
 fun setFreeDriveLimits(value:Boolean){prefs.edit().putBoolean("freeDriveLimits",value).apply()}
 // Standalone migration: legacy central provider is no longer the default, even on updates.
 fun centralRoadLimits()=prefs.getBoolean("legacyCentralRoadLimitsOptIn",false)
 fun setCentralRoadLimits(value:Boolean){prefs.edit().putBoolean("legacyCentralRoadLimitsOptIn",value).apply()}
 fun sharedRoadTest()=prefs.getBoolean("sharedRoadTest",false)
 fun setSharedRoadTest(value:Boolean){prefs.edit().putBoolean("sharedRoadTest",value).apply()}
 fun visualSpeedWarning()=prefs.getBoolean("visualSpeedWarning",true)
 fun setVisualSpeedWarning(value:Boolean){prefs.edit().putBoolean("visualSpeedWarning",value).apply()}
 fun approximateSpeedWarning()=prefs.getBoolean("approximateSpeedWarning",false)
 fun setApproximateSpeedWarning(value:Boolean){prefs.edit().putBoolean("approximateSpeedWarning",value).apply()}
 fun speedAlertMode()=SpeedAlertPolicy.mode(prefs.getString("speedAlertMode",null),if(prefs.contains("speedWarning"))prefs.getBoolean("speedWarning",false)else null)
 fun setSpeedAlertMode(value:SpeedAlertMode){prefs.edit().putString("speedAlertMode",value.name).apply()}
 fun speedAlertVolume()=prefs.getFloat("speedAlertVolume",0.9f).takeIf{it.isFinite()}?.coerceIn(0f,1f)?:0.9f
 fun setSpeedAlertVolume(value:Float){if(value.isFinite())prefs.edit().putFloat("speedAlertVolume",value.coerceIn(0f,1f)).apply()}
 fun speedWarning()=speedAlertMode()!=SpeedAlertMode.OFF
 fun voiceEnabled()=prefs.getBoolean("voiceGuidance",true)
 fun setVoiceEnabled(value:Boolean){prefs.edit().putBoolean("voiceGuidance",value).apply()}
 fun voiceVolume()=prefs.getFloat("voiceVolume",0.85f).coerceIn(0f,1f)
 fun setVoiceVolume(value:Float){prefs.edit().putFloat("voiceVolume",value.coerceIn(0f,1f)).apply()}
 fun miniCockpit()=prefs.getBoolean("miniCockpit",true)
 fun setMiniCockpit(value:Boolean){prefs.edit().putBoolean("miniCockpit",value).apply()}
 fun reminder()=prefs.getBoolean("departureReminder",true)
 fun setReminder(value:Boolean){prefs.edit().putBoolean("departureReminder",value).apply()}
 fun gpsEnabled(default:Boolean)=prefs.getBoolean("gpsEnabled",default)
 fun setGpsEnabled(value:Boolean){prefs.edit().putBoolean("gpsEnabled",value).apply()}
 fun headingUp()=prefs.getBoolean("headingUp",true)
 fun setHeadingUp(value:Boolean){prefs.edit().putBoolean("headingUp",value).apply()}
 fun zoomButtons()=prefs.getBoolean("zoomButtons",false)
 fun setZoomButtons(value:Boolean){prefs.edit().putBoolean("zoomButtons",value).apply()}
 fun autoZoom()=prefs.getBoolean("autoZoom",true)
 fun setAutoZoom(value:Boolean){prefs.edit().putBoolean("autoZoom",value).apply()}
 fun perspective()=prefs.getBoolean("perspective",false)
 fun setPerspective(value:Boolean){prefs.edit().putBoolean("perspective",value).apply()}
 fun theme():String=prefs.getString("theme","auto") ?: "auto"
 fun setTheme(value:String){ prefs.edit().putString("theme",value).apply() }
 fun select(uri:Uri) {
  require(DocumentsContract.isTreeUri(uri))
  val old=selected()
  resolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
  check(prefs.edit().putString("tree",uri.toString()).commit())
  if(old!=null && old!=uri && !isManaged(old)) runCatching { resolver.releasePersistableUriPermission(old,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
 }
 internal data class Entry(val id:String,val name:String,val directory:Boolean)
 internal fun children(uri:Uri,id:String):Pair<List<Entry>,Boolean>{
  val children=DocumentsContract.buildChildDocumentsUriUsingTree(uri,id)
  val result=mutableListOf<Entry>()
  val columns=arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID,DocumentsContract.Document.COLUMN_DISPLAY_NAME,DocumentsContract.Document.COLUMN_MIME_TYPE)
  var limited=false
  resolver.query(children,columns,null,null,null)?.use { c ->
   while(c.moveToNext()){
    if(result.size>=5000){limited=true;break}
    result.add(Entry(c.getString(0),c.getString(1) ?: "",c.getString(2)==DocumentsContract.Document.MIME_TYPE_DIR))
   }
  } ?: error("Cartella non leggibile")
  return result to limited
 }
 fun document(uri:Uri,folder:String,name:String):Uri {
  require(folder in LibraryPolicy.folders && name.isNotBlank() && '/' !in name && '\\' !in name)
  managedRoot(uri)?.let{root->
   val file=File(File(root,folder),name)
   check(file.isFile && file.canonicalFile==file.absoluteFile)
   return Uri.fromFile(file)
  }
  val (top,limited)=children(uri,DocumentsContract.getTreeDocumentId(uri))
  check(!limited)
  val dir=top.single{it.directory && it.name==folder}
  val (files,more)=children(uri,dir.id)
  check(!more)
  return DocumentsContract.buildDocumentUriUsingTree(uri,files.single{!it.directory && it.name==name}.id)
 }
 fun readablePath(uri:Uri):String {
  if(isManaged(uri))return "Memoria privata DriveNav"
  val id=DocumentsContract.getTreeDocumentId(uri)
  return if(uri.authority=="com.android.externalstorage.documents" && id.startsWith("primary:")) id.removePrefix("primary:").ifBlank{"Memoria interna"} else "Cartella selezionata tramite Android"
 }
 fun scan(uri:Uri):LibraryStatus=try {
  val managed=managedRoot(uri)
  if(managed!=null){
   check(managed.isDirectory && File(managed,"metadata/manifest-library.json").isFile)
   LibraryStatus("Italia · libreria installata",LibraryPolicy.folders.map{folder->
    val dir=File(managed,folder);FolderStatus(folder,dir.isDirectory,dir.listFiles()?.count{it.isFile&&LibraryPolicy.candidate(folder,it.name)}?:0)
   })
  }else{
  check(resolver.persistedUriPermissions.any{it.uri==uri && it.isReadPermission})
  val root=DocumentsContract.getTreeDocumentId(uri)
  val doc=DocumentsContract.buildDocumentUriUsingTree(uri,root)
  val label=resolver.query(doc,arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null} ?: "Libreria selezionata"
  val (top,rootLimited)=children(uri,root)
  val statuses=LibraryPolicy.folders.map { folder ->
   val item=top.firstOrNull{it.directory && it.name==folder}
   if(item==null) FolderStatus(folder,false,0,rootLimited) else {
    val (items,limited)=children(uri,item.id)
    FolderStatus(folder,true,items.count{!it.directory && LibraryPolicy.candidate(folder,it.name)},limited)
   }
  }
  LibraryStatus(label,statuses)
  }
 } catch(e:Exception) {
  LibraryStatus("Cartella non accessibile",emptyList(),"Seleziona nuovamente la libreria. Nessun dato è stato eliminato.")
 }
}
