package com.archimede.drivenav

import android.content.Context
import android.net.Uri
import java.io.File
import java.io.InputStream
import java.security.MessageDigest
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.UUID
import java.util.zip.ZipInputStream
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Installs a complete verified snapshot. Never modifies the source or active library. */
internal class LibraryInstaller(private val context:Context,private val store:LibraryStore){
 private val reserve=128L*1024*1024
 private val limit=8L*1024*1024*1024
 private fun mapCache(e:DataEntry)=File(File(context.noBackupFilesDir,"offline-maps"),e.sha+".pmtiles")
 private fun cityCache(e:DataEntry)=File(File(context.cacheDir,"city-catalog"),e.sha+".sqlite")
 private fun reusable(e:DataEntry):File?=when{
  e.folder=="maps"&&e.name=="italy.pmtiles"->mapCache(e)
  e.folder=="cities"&&e.name=="IT.sqlite"->cityCache(e)
  else->null
 }?.takeIf{it.isFile&&it.length()==e.bytes}
 private fun hash(d:MessageDigest)=d.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
 private suspend fun write(input:InputStream,dest:File,max:Long,expected:DataEntry?=null,progress:(Long)->Unit={}):Pair<Long,String>{
  require(max in 1..limit);val d=MessageDigest.getInstance("SHA-256");var total=0L
  dest.parentFile!!.mkdirs()
  dest.outputStream().buffered().use{out->
   val b=ByteArray(256*1024)
   while(true){
    currentCoroutineContext().ensureActive()
    val n=input.read(b);if(n<0)break
    total+=n;require(total<=max){"File oltre il limite"}
    require(dest.parentFile!!.usableSpace>=reserve+n){"Spazio insufficiente"}
    out.write(b,0,n);d.update(b,0,n);progress(n.toLong())
   }
  }
  val sha=hash(d)
  if(expected!=null)require(total==expected.bytes && sha==expected.sha){"Checksum non corrispondente"}
  return total to sha
 }
 private suspend fun matches(file:File,e:DataEntry):Boolean{
  if(!file.isFile || file.length()!=e.bytes)return false
  val d=MessageDigest.getInstance("SHA-256")
  file.inputStream().use{input->
   val b=ByteArray(256*1024)
   while(true){currentCoroutineContext().ensureActive();val n=input.read(b);if(n<0)break;d.update(b,0,n)}
  }
  return hash(d)==e.sha
 }
 private fun complete(stage:File,entries:List<DataEntry>){
  val expected=entries.map{it.folder+"/"+it.name}.toSet()
  require((setOf("maps/italy.pmtiles","cities/IT.sqlite","cities/IT.zip","search/IT-NORTH.sqlite.gz","search/IT-NORTH.tsv.gz")+
   (5..15 step 5).flatMap{x->(35..45 step 5).map{y->"routing/E${x}_N${y}.rd5"}}).all{it in expected}){"Pacchetto Italia incompleto"}
  val actual=stage.walkTopDown().filter{it.isFile}.map{it.relativeTo(stage).invariantSeparatorsPath}.toSet()
  require(actual==expected+setOf("metadata/manifest-library.json") || actual==expected+setOf("metadata/manifest-library.json","README.md")){"File mancanti o non previsti"}
  PmtilesHeader.read(File(stage,"maps/italy.pmtiles"))
  android.database.sqlite.SQLiteDatabase.openDatabase(File(stage,"cities/IT.sqlite").path,null,android.database.sqlite.SQLiteDatabase.OPEN_READONLY or android.database.sqlite.SQLiteDatabase.NO_LOCALIZED_COLLATORS).use{db->
   require(db.version==3)
   db.rawQuery("PRAGMA quick_check",null).use{require(it.moveToFirst() && it.getString(0)=="ok")}
  }
 }
 private suspend fun install(build:suspend (File)->Unit):File{
  val root=store.packageRoot;check(root.mkdirs()||root.isDirectory)
  val id=UUID.randomUUID().toString()
  val stage=File(root,"stage-"+id);check(stage.mkdir())
  try{
   LibraryPolicy.folders.forEach{check(File(stage,it).mkdir())}
   build(stage)
   currentCoroutineContext().ensureActive()
   val dest=File(root,"pack-"+id)
   Files.move(stage.toPath(),dest.toPath(),StandardCopyOption.ATOMIC_MOVE)
   return dest
  }finally{if(stage.exists())stage.deleteRecursively()}
 }
 suspend fun fromFolder(tree:Uri,progress:(String,Float)->Unit):File=install{stage->
  val entries=DataVerifier(store,tree).entries()
  val total=entries.sumOf{it.bytes};require(total<=limit)
  val reusableFiles=entries.associateWith{reusable(it)}
  val needed=entries.filter{reusableFiles[it]==null}.sumOf{it.bytes}
  require(stage.usableSpace>=needed+reserve){"Spazio insufficiente per importare i file mancanti"}
  store.resolver.openInputStream(store.document(tree,"metadata","manifest-library.json"))!!.use{write(it,File(stage,"metadata/manifest-library.json"),1024*1024)}
  val installed=DataVerifier.parseManifest(File(stage,"metadata/manifest-library.json").readText())
  require(installed==entries){"Manifest modificato durante l'importazione"}
  var done=0L
  for(e in entries){
   currentCoroutineContext().ensureActive()
   val dest=File(stage,e.folder+"/"+e.name)
   val cached=reusableFiles[e]
   progress("Verifica "+e.name,(done.toDouble()/total).toFloat())
   val linked=if(cached!=null && matches(cached,e))runCatching{Files.createLink(dest.toPath(),cached.toPath());true}.getOrDefault(false) else false
   if(linked)done+=e.bytes else {
    require(stage.usableSpace>=e.bytes+reserve){"Spazio insufficiente per "+e.name}
    store.resolver.openInputStream(store.document(tree,e.folder,e.name))!!.use{input->
     write(input,dest,e.bytes,e){n->done+=n;progress("Importazione "+e.name,(done.toDouble()/total).toFloat())}
    }
   }
  }
  complete(stage,entries);progress("Libreria verificata",1f)
 }
 /** Download the exact published multipart snapshot. Each ZIP is a complete
  * independent container; extract all parts into ONE private staging tree.
  * The catalog manifest pins every payload before any extraction. */
 suspend fun fromPublishedItaly(progress:(String,Float)->Unit):File=install{stage->
  val catalog=ItalyLibraryCatalog
  val raw=VerifiedPackDownload.consume(stage.parentFile!!,catalog.manifest,reserve,{}){it.readBytes()}
  val entries=DataVerifier.parseManifest(raw.toString(Charsets.UTF_8))
  val expected=entries.associateBy{it.folder+"/"+it.name}
  val expanded=entries.sumOf{it.bytes};require(expanded<=limit)
  val largest=catalog.parts.maxOf{it.bytes}
  require(stage.usableSpace>=expanded+largest+reserve+2L*1024*1024){"Spazio insufficiente per mappe e installazione"}
  val seen=mutableSetOf<String>()
  var completed=0L
  var written=0L
  var count=0
  for((index,part) in catalog.parts.withIndex()){
   currentCoroutineContext().ensureActive()
   VerifiedPackDownload.consume(stage.parentFile!!,part,expanded-written+reserve+2L*1024*1024,{fraction->
    progress("Scaricamento Italia "+(index+1)+"/"+catalog.parts.size,((completed+part.bytes*fraction)/catalog.totalBytes).toFloat().coerceIn(0f,1f))
   }){file->
    progress("Verifica e installazione Italia "+(index+1)+"/"+catalog.parts.size,-1f)
    file.inputStream().buffered().use{source->
     ZipInputStream(source).use{zip->
      while(true){
       currentCoroutineContext().ensureActive()
       val entry=zip.nextEntry?:break
       require(++count<=2000){"Troppi elementi negli archivi"}
       val rawPath=entry.name
       require(rawPath.startsWith("DriveNav/")){"Struttura archivio non riconosciuta"}
       val path=rawPath.removePrefix("DriveNav/").trimEnd('/')
       if(entry.isDirectory){require(path.isEmpty()||path in LibraryPolicy.folders)}
       else{
        require(seen.add(path)){"File duplicato negli archivi"}
        when(path){
         "metadata/manifest-library.json"->{
          write(zip,File(stage,path),1024*1024)
          require(File(stage,path).readBytes().contentEquals(raw)){"Manifest diverso dal catalogo"}
         }
         "README.md"->{
          write(zip,File(stage,path),1024*1024)
         }
         else->{
          val e=requireNotNull(expected[path]){"File non previsto dal catalogo"}
          write(zip,File(stage,path),e.bytes,e){n->written+=n;require(written<=expanded)}
         }
        }
       }
       zip.closeEntry()
      }
     }
    }
   }
   completed+=part.bytes
  }
  require(written==expanded&&expected.keys.all{it in seen}&&"metadata/manifest-library.json" in seen){"Pacchetto Italia incompleto"}
  complete(stage,entries)
  progress("Mappe Italia verificate",1f)
 }
 suspend fun fromZip(uri:Uri,progress:(String,Float)->Unit):File=install{stage->
  val seen=mutableSetOf<String>();val hashes=mutableMapOf<String,Pair<Long,String>>()
  var total=0L
  store.resolver.openInputStream(uri)!!.buffered().use{source->
   ZipInputStream(source).use{zip->
    var count=0
    while(true){
     currentCoroutineContext().ensureActive()
     val entry=zip.nextEntry?:break
     require(++count<=1000){"Troppi elementi nello ZIP"}
     val raw=entry.name
     require(raw.startsWith("DriveNav/") || (entry.isDirectory && raw=="DriveNav")){"Struttura ZIP non riconosciuta"}
     val path=raw.removePrefix("DriveNav/").trimEnd('/')
     if(entry.isDirectory){require(path.isEmpty()||path=="DriveNav"||path in LibraryPolicy.folders)}
     else{
      require(path=="README.md" || ManifestPolicy.allowedPath(path)){"Percorso non consentito"}
      require(seen.add(path)){"File duplicato nello ZIP"}
      val max=if(path=="metadata/manifest-library.json"||path=="README.md")1024L*1024 else limit-total
      hashes[path]=write(zip,File(stage,path),max){n->total+=n;require(total<=limit);progress("Importazione "+path,-1f)}
     }
     zip.closeEntry()
    }
   }
  }
  val entries=DataVerifier.parseManifest(File(stage,"metadata/manifest-library.json").readText())
  require(entries.all{e->hashes[e.folder+"/"+e.name]==(e.bytes to e.sha)}){"Checksum non corrispondenti"}
  complete(stage,entries);progress("Libreria verificata",1f)
 }
}
