package com.archimede.drivenav

import android.content.ContentResolver
import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.content.Intent

internal data class FolderStatus(val name:String, val present:Boolean, val files:Int, val limited:Boolean=false)
internal data class LibraryStatus(val label:String, val folders:List<FolderStatus>, val error:String?=null)
internal class LibraryStore(context: Context) {
 internal val resolver=context.contentResolver
 private val prefs=context.getSharedPreferences("library",Context.MODE_PRIVATE)
 fun selected():Uri?=prefs.getString("tree",null)?.let(Uri::parse)
 fun theme():String=prefs.getString("theme","auto") ?: "auto"
 fun setTheme(value:String){ prefs.edit().putString("theme",value).apply() }
 fun select(uri:Uri) {
  require(DocumentsContract.isTreeUri(uri))
  val old=selected()
  resolver.takePersistableUriPermission(uri,Intent.FLAG_GRANT_READ_URI_PERMISSION)
  check(prefs.edit().putString("tree",uri.toString()).commit())
  if(old!=null && old!=uri) runCatching { resolver.releasePersistableUriPermission(old,Intent.FLAG_GRANT_READ_URI_PERMISSION) }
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
  val (top,limited)=children(uri,DocumentsContract.getTreeDocumentId(uri))
  check(!limited)
  val dir=top.single{it.directory && it.name==folder}
  val (files,more)=children(uri,dir.id)
  check(!more)
  return DocumentsContract.buildDocumentUriUsingTree(uri,files.single{!it.directory && it.name==name}.id)
 }
 fun readablePath(uri:Uri):String {
  val id=DocumentsContract.getTreeDocumentId(uri)
  return if(uri.authority=="com.android.externalstorage.documents" && id.startsWith("primary:")) id.removePrefix("primary:").ifBlank{"Memoria interna"} else "Cartella selezionata tramite Android"
 }
 fun scan(uri:Uri):LibraryStatus=try {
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
 } catch(e:Exception) {
  LibraryStatus("Cartella non accessibile",emptyList(),"Seleziona nuovamente la libreria. Nessun dato è stato eliminato.")
 }
}
