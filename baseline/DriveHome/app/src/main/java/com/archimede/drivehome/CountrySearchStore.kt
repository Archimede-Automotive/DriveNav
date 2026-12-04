package com.archimede.drivehome

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import java.io.File
import java.io.InputStream
import java.io.BufferedReader
import java.io.InputStreamReader
import java.util.zip.GZIPInputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlin.math.*

/** Text packs are indexed locally; prebuilt database imports are allowed only after exact APK-pinned digest verification. */
internal class CountrySearchStore(private val context:Context) {
 private val root=File(context.noBackupFilesDir,"country-search-v1")
 private val codes=listOf("IT","MA")
 private fun file(code:String)=File(root,"$code.sqlite")
 @Synchronized fun installed():List<String> = (codes+TrustedNorthPack.SCOPE).filter{file(it).isFile}
 private fun boundedLine(reader:BufferedReader,max:Int=4096):String? {
  val out=StringBuilder()
  while(true){
   val ch=reader.read()
   if(ch<0)return if(out.isEmpty())null else out.toString()
   if(ch==10)return out.toString()
   require(ch!=13 && out.length<max)
   out.append(ch.toChar())
  }
 }
 internal fun importPack(inputFile:File,cancel:()->Boolean,progress:(Int)->Unit):Boolean=runCatching {
  if(TrustedNorthPack.matches(inputFile))importNorth(inputFile,cancel,progress)
  else inputFile.inputStream().use{importStream(it,cancel,progress)}
 }.getOrDefault(false)
 internal fun discardPending(){
  listOf("incoming.sqlite","incoming.sqlite-journal","incoming.sqlite-wal","incoming.sqlite-shm","north-incoming.sqlite").forEach{File(root,it).delete()}
 }
 private fun importNorth(input:File,cancel:()->Boolean,progress:(Int)->Unit):Boolean{
  check(root.mkdirs()||root.isDirectory)
  val partial=File(root,"north-incoming.sqlite")
  require(root.usableSpace>= (TrustedNorthPack.DATABASE_BYTES-partial.length()).coerceAtLeast(0L)+128L*1024*1024)
  TrustedNorthPack.unpack(input,partial,cancel,progress)
  check(!cancel())
  SQLiteDatabase.openDatabase(partial.path,null,SQLiteDatabase.OPEN_READONLY).use{db->
   check(db.version==1)
   db.rawQuery("SELECT count(*) FROM place",null).use{check(it.moveToFirst()&&it.getInt(0)==TrustedNorthPack.RECORDS)}
   db.rawQuery("SELECT p.id FROM place_search JOIN place p ON p.id=place_search.docid WHERE place_search MATCH ? LIMIT 1",arrayOf("via")).use{check(it.moveToFirst())}
  }
  check(!cancel())
  Files.move(partial.toPath(),file(TrustedNorthPack.SCOPE).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
  progress(TrustedNorthPack.DATABASE_BYTES.toInt())
  return true
 }
 private fun importStream(input:InputStream,cancel:()->Boolean,progress:(Int)->Unit):Boolean=runCatching{
  check(root.mkdirs()||root.isDirectory)
  val tmp=File(root,"incoming.sqlite")
  try{
   val bounded=object:java.io.FilterInputStream(input){
    var bytes=0L
    private fun counted(n:Int):Int{
     if(n>0)bytes+=n
     check(bytes<=1024L*1024*1024&&!cancel())
     return n
    }
    override fun read():Int {val value=super.read();if(value>=0)counted(1);return value}
    override fun read(b:ByteArray,off:Int,len:Int):Int=counted(super.read(b,off,len))
   }
   GZIPInputStream(bounded.buffered(),65536).use{gz->
    BufferedReader(InputStreamReader(gz,Charsets.UTF_8),65536).use{reader->
     val header=boundedLine(reader)?.split('\t')?:error("Missing header")
     require(header.size==3&&header[0]=="DRIVEHOME-SEARCH-1"&&header[1] in codes&&header[2].matches(Regex("[0-9a-f]{64}")))
     val code=header[1]
     require(root.usableSpace>=128L*1024*1024)
     var count=0
     var decoded=0L
     var ended=false
     SQLiteDatabase.openOrCreateDatabase(tmp,null).use{db->
      db.rawQuery("PRAGMA journal_mode=DELETE",null).use{check(it.moveToFirst()&&it.getString(0).equals("delete",true))}
      db.execSQL("CREATE TABLE IF NOT EXISTS place(id INTEGER PRIMARY KEY, kind TEXT NOT NULL, name TEXT NOT NULL, context TEXT NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL)")
      db.execSQL("CREATE VIRTUAL TABLE IF NOT EXISTS place_search USING fts4(tokens, tokenize=unicode61)")
      db.execSQL("CREATE TABLE IF NOT EXISTS import_checkpoint(id INTEGER PRIMARY KEY CHECK(id=1), country TEXT NOT NULL, source TEXT NOT NULL, records INTEGER NOT NULL)")
      db.execSQL("INSERT OR IGNORE INTO import_checkpoint VALUES(1,?,?,0)",arrayOf(code,header[2]))
      val checkpoint=db.rawQuery("SELECT country,source,records FROM import_checkpoint WHERE id=1",null).use{c->
       check(c.moveToFirst()&&c.getString(0)==code&&c.getString(1)==header[2])
       c.getInt(2).also{require(it in 0..8_000_000)}
      }
      progress(checkpoint)
      // Gzip is sequential: replay committed prefix without reinserting its rows.
      while(count<checkpoint){
       check(!cancel())
       val line=boundedLine(reader)?:error("Truncated checkpoint")
       require(!line.startsWith("END\t"))
       decoded+=line.toByteArray(Charsets.UTF_8).size+1L
       require(decoded<=3L*1024*1024*1024)
       count++
      }
      db.compileStatement("INSERT INTO place VALUES(?,?,?,?,?,?)").use{row->
       db.compileStatement("INSERT INTO place_search(docid,tokens) VALUES(?,?)").use{fts->
        db.beginTransaction()
        try{
         while(true){
          check(!cancel())
          val line=boundedLine(reader)?:break
          decoded+=line.toByteArray(Charsets.UTF_8).size+1L
          require(decoded<=3L*1024*1024*1024)
          if(line.startsWith("END\t")){
           require(line=="END\t$count"&&boundedLine(reader)==null)
           ended=true;break
          }
          val f=line.split('\t')
          require(f.size==6&&CountrySearchPolicy.kindValid(f[0])&&f[1].isNotBlank()&&f[1].length<=240&&f[2].length<=500&&f[5].length<=1400)
          val lat=f[3].toDouble();val lon=f[4].toDouble()
          val point=RoutePoint(lat,lon)
          require(point.valid()&&(if(code=="IT")lat in 35.0..48.5&&lon in 5.0..20.0 else lat in 20.0..37.0&&lon in -18.0..0.0))
          val tokens=java.text.Normalizer.normalize(f[1]+" "+f[2]+" "+f[5],java.text.Normalizer.Form.NFKD).lowercase(java.util.Locale.ROOT).replace(Regex("\\p{M}+"),"").replace(Regex("[^\\p{L}\\p{N}]+")," ").trim()
          require(++count<=8_000_000)
          if(tokens.isNotBlank()){
          row.bindLong(1,count.toLong());row.bindString(2,f[0]);row.bindString(3,f[1]);row.bindString(4,f[2]);row.bindDouble(5,lat);row.bindDouble(6,lon);row.executeInsert()
          fts.bindLong(1,count.toLong());fts.bindString(2,tokens);fts.executeInsert()
          }
          if(count%10000==0){
           db.execSQL("UPDATE import_checkpoint SET records=? WHERE id=1",arrayOf(count))
           db.setTransactionSuccessful();db.endTransaction()
           check(root.usableSpace>=128L*1024*1024&&tmp.length()<=4L*1024*1024*1024)
           progress(count);db.beginTransaction()
          }
         }
         require(ended&&count>0&&!cancel())
         db.execSQL("UPDATE import_checkpoint SET records=? WHERE id=1",arrayOf(count))
         db.setTransactionSuccessful()
        }finally{if(db.inTransaction())db.endTransaction()}
       }
      }
      check(tmp.length()<=4L*1024*1024*1024&&root.usableSpace>=128L*1024*1024)
      db.version=1
      db.rawQuery("PRAGMA quick_check",null).use{check(it.moveToFirst()&&it.getString(0)=="ok")}
     }
     check(!cancel())
     Files.move(tmp.toPath(),file(code).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
     progress(count)
    }
   }
  }finally{ /* Keep committed batches until explicit cancellation or successful activation. */ }
  true
 }.getOrDefault(false)
 @Synchronized fun search(query:String,origin:RoutePoint?,filter:DestinationFilter=DestinationFilter.ALL):List<LocalPlace>{
  if(filter==DestinationFilter.CITIES)return emptyList()
  val kindClause=when(filter){DestinationFilter.ADDRESSES->" AND p.kind IN ('ADDRESS','STREET')";DestinationFilter.PLACES->" AND p.kind='POI'";else->""}
  val expression=CountrySearchPolicy.expression(query)
  val exact=CountrySearchPolicy.expression(query,false)
  if(expression.isBlank())return emptyList()
  val result=mutableListOf<LocalPlace>()
  val scopes=installed()
  for(scope in scopes.filterNot{it==TrustedNorthPack.SCOPE&&"IT" in scopes}){
   val code=if(scope==TrustedNorthPack.SCOPE)"IT" else scope
   SQLiteDatabase.openDatabase(file(scope).path,null,SQLiteDatabase.OPEN_READONLY).use{db->
    // The local projected distance orders candidates efficiently. Exact straight-line distances
    // are calculated for the returned candidates; this is not road distance.
    val useOrigin=origin?.takeIf{it.valid()}
    val order=if(useOrigin==null)"p.name,p.id" else "(p.lat-?)*(p.lat-?)+(p.lon-?)*(p.lon-?)*?,p.id"
    val seen=mutableSetOf<Long>()
    val alternatives=if(filter!=DestinationFilter.ADDRESSES&&code=="IT")CountrySearchPolicy.poiAlternatives(query)else emptyList()
    val terms=(listOf(Triple(0,exact,false))+alternatives.map{Triple(0,CountrySearchPolicy.expression(it,false),true)}+listOf(Triple(1,expression,false))).distinct()
    for((rank,match,poiOnly) in terms){
     val args=if(useOrigin==null)arrayOf(match) else arrayOf(match,useOrigin.lat.toString(),useOrigin.lat.toString(),useOrigin.lon.toString(),useOrigin.lon.toString(),cos(Math.toRadians(useOrigin.lat)).pow(2).toString())
     val extraClause=if(poiOnly)" AND p.kind='POI'" else ""
     db.rawQuery("SELECT p.id,p.kind,p.name,p.context,p.lat,p.lon FROM place_search JOIN place p ON p.id=place_search.docid WHERE place_search MATCH ?$kindClause$extraClause ORDER BY $order LIMIT 100",args).use{c->
      while(c.moveToNext()){
       val point=RoutePoint(c.getDouble(4),c.getDouble(5))
       val id=c.getLong(0)
       if(point.valid()&&seen.add(id))result.add(LocalPlace(c.getString(2),code,point,0,listOf(c.getString(3),code).filter{it.isNotBlank()}.joinToString(" · "),c.getString(1),id,"",useOrigin?.let{CountrySearchPolicy.distance(it,point)},rank))
      }
     }
    }
   }
  }
  return result
 }
}
