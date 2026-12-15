package com.archimede.drivenav
import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import java.util.zip.GZIPInputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlin.math.*

internal enum class SearchFilter(val label:String){ALL("Tutto"),CITIES("Città"),ADDRESSES("Vie"),PLACES("Luoghi")}
internal object SearchPolicy{
 fun normalize(q:String)=Normalizer.normalize(q.take(120),Normalizer.Form.NFKD).lowercase(Locale.ROOT).replace(Regex("\\p{M}+"),"").replace(Regex("[^\\p{L}\\p{N}]+")," ").trim()
 fun expression(q:String,prefix:Boolean=true)=normalize(q).split(" ").filter{it.isNotBlank()}.take(12).joinToString(" "){if(prefix&&!it.all{c->c.isDigit()})"\"$it*\"" else "\"$it\""}
 fun alternatives(q:String)=when(normalize(q)){
 "benzina","carburante","distributore","distributori"->listOf("fuel")
 "parcheggi","parcheggio"->listOf("parking")
 "supermercato","supermercati"->listOf("supermarket")
 "ristorante","ristoranti"->listOf("restaurant")
 "poste","posta","ufficio postale"->listOf("post office")
 else->emptyList()
 }
 fun merge(cities:List<CityResult>,details:List<CityResult>,q:String):List<CityResult>{
  val exact=cities.filter{normalize(it.name)==normalize(q)}
  return (exact+details+cities.filterNot{it in exact}).distinctBy{listOf(it.kind,it.name,it.context,it.lat,it.lon)}.take(40)
 }
}
internal class NorthSearchIndex(context:Context,private val store:LibraryStore,private val tree:Uri){
 companion object{
  // DriveNav data-IT-47306287174, not the archived DriveHome v2 snapshot.
  const val BYTES=979152896L
  const val RECORDS=5089049
  const val SHA="c2178a07445fcd465066985f3b45be91f31495a84bc48c3b67b787f0e0de2544"
  private val lock=Mutex()
 }
 private val dir=File(context.noBackupFilesDir,"search-index")
 private val file=File(dir, "IT-NORTH-"+SHA+".sqlite")
 fun ready()=file.isFile&&file.length()==BYTES
 private fun open(path:File)=SQLiteDatabase.openDatabase(path.path,null,SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
 suspend fun prepare(progress:(Float)->Unit)=lock.withLock{
  if(ready()){progress(1f);return@withLock}
  check(dir.mkdirs()||dir.isDirectory)
  require(dir.usableSpace>=BYTES+128L*1024*1024){"Spazio insufficiente: libera circa 1,1 GB."}
  val verifier=DataVerifier(store,tree)
  val e=verifier.entries().singleOrNull{it.folder=="search"&&it.name=="IT-NORTH.sqlite.gz"}?:error("Indice Nord Italia non presente nella libreria.")
  // Gzip container size may differ across compression settings. The exact
  // decompressed size and APK-pinned SHA-256 below authenticate the database.
  require(e.bytes in 1L..(BYTES+1024*1024)){"Indice compresso oltre il limite consentito."}
  verifier.check(e){progress((it.toDouble()/e.bytes*0.15).toFloat())}
  val temp=File.createTempFile("north-",".tmp",dir)
  try{
   val digest=MessageDigest.getInstance("SHA-256")
   var total=0L
   val src=store.resolver.openInputStream(store.document(tree,e.folder,e.name))?:error("Indice non leggibile.")
   GZIPInputStream(src.buffered(),65536).use{input->temp.outputStream().buffered().use{out->
    val buf=ByteArray(256*1024)
    while(true){currentCoroutineContext().ensureActive();val k=input.read(buf);if(k<0)break
     total+=k;require(total<=BYTES){"Indice decompresso oltre la dimensione prevista."};digest.update(buf,0,k);out.write(buf,0,k)
     progress((0.15+0.8*total.toDouble()/BYTES).toFloat())
    }
   }}
   require(total==BYTES&&digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}==SHA){"Indice non verificato: contenuto diverso dal pacchetto DriveNav Italia del 4 dicembre 2026."}
   open(temp).use{db->
    require(db.version==1){"Indice: schema SQLite non compatibile."}
    db.rawQuery("SELECT count(*) FROM place",null).use{require(it.moveToFirst()&&it.getInt(0)==RECORDS)}
    db.rawQuery("SELECT p.id FROM place_search JOIN place p ON p.id=place_search.docid WHERE place_search MATCH ? LIMIT 1",arrayOf("via")).use{require(it.moveToFirst())}
   }
   currentCoroutineContext().ensureActive()
   Files.move(temp.toPath(),file.toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
   progress(1f)
  }finally{temp.delete()}
 }
 suspend fun searchAddress(address:ItalianAddressQuery,anchor:RoutePoint?):List<CityResult>{
  if(!ready())return emptyList()
  val exact=mutableListOf<CityResult>()
  val streets=mutableListOf<CityResult>()
  // Scoped queries first. The unscoped fallback is allowed only with a unique
  // offline locality anchor and remains explicitly unverified when context is missing.
  for(civic in if(address.civic==null)listOf(false)else listOf(true,false)){
   val target=if(civic)exact else streets
   for(term in address.expressions(civic,allowUnscoped=anchor!=null)){
    currentCoroutineContext().ensureActive()
    val candidates=search(term,anchor,SearchFilter.ADDRESSES)
    candidates.mapNotNullTo(target){address.qualify(it,anchor,civic)}
    // A verified civic in the requested locality needs no wider search.
    if(civic&&exact.any{!it.context.contains("Località da verificare")})
     return exact.filterNot{it.context.contains("Località da verificare")}.distinctBy{it.id}.take(40)
   }
  }
  return (exact+streets).distinctBy{it.id}.sortedWith(compareBy<CityResult>{it.context.contains("Località da verificare")}.thenBy{if(it.kind=="STREET"&&address.civic==null)0 else 1}).take(40)
 }
 suspend fun search(q:String,origin:RoutePoint?,filter:SearchFilter):List<CityResult>{
  if(!ready()||filter==SearchFilter.CITIES||SearchPolicy.normalize(q).length<2)return emptyList()
  val kind=when(filter){SearchFilter.ADDRESSES->" AND p.kind IN ('ADDRESS','STREET')";SearchFilter.PLACES->" AND p.kind='POI'";else->" AND p.kind IN ('ADDRESS','STREET','POI')"}
  val near=origin?.takeIf{it.lat in -90.0..90.0&&it.lon in -180.0..180.0}
  val order=if(near==null)"p.name,p.id" else "(p.lat-?)*(p.lat-?)+(p.lon-?)*(p.lon-?)*?,p.id"
  val terms=(listOf(SearchPolicy.expression(q,false) to false)+(if(filter!=SearchFilter.ADDRESSES)SearchPolicy.alternatives(q).map{SearchPolicy.expression(it,false) to true} else emptyList())+listOf(SearchPolicy.expression(q) to false)).distinct()
  val result=mutableListOf<CityResult>();val seen=mutableSetOf<Long>()
  open(file).use{db->for((term,poiOnly) in terms){
   currentCoroutineContext().ensureActive()
   val args=if(near==null)arrayOf(term) else arrayOf(term,near.lat.toString(),near.lat.toString(),near.lon.toString(),near.lon.toString(),cos(Math.toRadians(near.lat)).pow(2).toString())
   val extra=if(poiOnly)" AND p.kind='POI'" else ""
   db.rawQuery("SELECT p.id,p.kind,p.name,p.context,p.lat,p.lon FROM place_search JOIN place p ON p.id=place_search.docid WHERE place_search MATCH ?"+kind+extra+" ORDER BY "+order+" LIMIT 50",args).use{c->
    while(c.moveToNext()){currentCoroutineContext().ensureActive();val lat=c.getDouble(4);val lon=c.getDouble(5);val id=c.getLong(0)
     if(lat in 35.0..48.5&&lon in 5.0..20.0&&seen.add(id))result.add(CityResult(c.getString(2),c.getString(3),lat,lon,c.getString(1),"",id))
    }
   }
  }}
  return result.take(40)
 }
}
