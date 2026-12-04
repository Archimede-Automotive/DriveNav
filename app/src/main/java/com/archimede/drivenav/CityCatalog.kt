package com.archimede.drivenav

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import java.io.File
import java.security.MessageDigest
import java.text.Normalizer
import java.util.Locale
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

internal class CityCatalog(private val context:Context,private val store:LibraryStore,private val tree:Uri){
 // Only the small catalog is staged in private cache; PMTiles and RD5 remain external.
 suspend fun search(query:String):List<CityResult> {
  val n=Normalizer.normalize(query.take(120),Normalizer.Form.NFKD).lowercase(Locale.ROOT).replace(Regex("\\p{M}+"),"").replace(Regex("[^\\p{L}\\p{N}]+")," ").trim()
  if(n.length<2)return emptyList()
  val e=DataVerifier(store,tree).entries().single{it.folder=="cities" && it.name=="IT.sqlite"}
  require(e.bytes<=96L*1024*1024)
  val dir=File(context.cacheDir,"city-catalog");check(dir.mkdirs()||dir.isDirectory)
  val target=store.managedRoot(tree)?.let{File(it,"cities/IT.sqlite")} ?: File(dir,e.sha+".sqlite")
  if(store.isManaged(tree))require(target.isFile && target.length()==e.bytes)
  if(!target.isFile || target.length()!=e.bytes){
   val temp=File.createTempFile("city-",".tmp",dir)
   try {
    val digest=MessageDigest.getInstance("SHA-256");var total=0L
    store.resolver.openInputStream(store.document(tree,e.folder,e.name))!!.use{input->temp.outputStream().use{out->
     val b=ByteArray(65536)
     while(true){currentCoroutineContext().ensureActive();val k=input.read(b);if(k<0)break
      total+=k;require(total<=e.bytes);digest.update(b,0,k);out.write(b,0,k)}
    }}
    require(total==e.bytes && digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}==e.sha)
    SQLiteDatabase.openDatabase(temp.path,null,SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use{db->
     require(db.version==3)
     db.rawQuery("PRAGMA quick_check",null).use{require(it.moveToFirst() && it.getString(0)=="ok")}
     db.rawQuery("SELECT count(*) FROM place",null).use{require(it.moveToFirst() && it.getLong(0) in 1000..500000)}
    }
    java.nio.file.Files.move(temp.toPath(),target.toPath(),java.nio.file.StandardCopyOption.ATOMIC_MOVE,java.nio.file.StandardCopyOption.REPLACE_EXISTING)
   }finally{temp.delete()}
  }
  val expression=n.split(" ").filter{it.isNotBlank()}.take(8).joinToString(" "){it+"*"}
  return SQLiteDatabase.openDatabase(target.path,null,SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS).use{db->
   db.rawQuery("""
    SELECT p.name,p.context,p.lat,p.lon,p.kind,p.admin_key,p.id FROM alias_search s JOIN alias a ON a.id=s.docid JOIN place p ON p.id=a.place_id
    WHERE alias_search MATCH ? GROUP BY p.id
    ORDER BY MIN(CASE WHEN a.normalized=? THEN 0 WHEN substr(a.normalized,1,length(?))=? THEN 1 ELSE 2 END),p.priority,p.population DESC,p.name,p.id LIMIT 60
   """.trimIndent(),arrayOf(expression,n,n,n)).use{c->buildList{
    while(c.moveToNext()){val lat=c.getDouble(2);val lon=c.getDouble(3);if(lat in 35.0..48.0 && lon in 6.0..19.0)add(CityResult(c.getString(0),c.getString(1),lat,lon,c.getString(4),c.getString(5),c.getLong(6)))}
   }}
  }.let{CityDedup.distinct(it).take(30)}
 }
}
