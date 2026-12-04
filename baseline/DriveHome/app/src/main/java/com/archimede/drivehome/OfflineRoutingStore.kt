package com.archimede.drivehome

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import btools.mapaccess.PhysicalFile
import btools.router.RoutingContext
import btools.router.RoutingEngine
import btools.router.RoutingParamCollector
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.util.zip.ZipInputStream

/** No remote requests, no coordinate history. Import only user-selected official files. */
internal class OfflineRoutingStore(private val context:Context) {
 private val root=File(context.filesDir,"routing")
 private val segments=File(root,"segments4")
 private val profiles=File(root,"profiles2")
 private val places=File(root,"places")
 private val italianSearch=ItalianSearchIndex(context)
 internal val savedPlaces=SavedDestinationStore(context)
 internal val countrySearch=CountrySearchStore(context)
 @Synchronized fun segmentCount()=segments.listFiles()?.count{it.isFile&&RoutingModels.segmentName(it.name)}?:0
 @Synchronized fun compatibleCount()=segments.listFiles()?.count{it.isFile&&RoutingModels.segmentName(it.name)&&PhysicalFile.checkVersionIntegrity(it)==RoutingModels.LOOKUP_VERSION}?:0
 @Synchronized fun ensureItalianIndex():Boolean {
  if(File(places,"IT.tsv").isFile)return italianSearch.ready()
  return runCatching { context.assets.open("geonames/IT.zip").use{installPlaces(it,"IT",true)};italianSearch.ready() }.getOrDefault(false)
 }
 @Synchronized fun placeCountries()=listOf("IT","MA").filter{File(places,"$it.tsv").isFile}
 private fun name(uri:Uri):String?=context.contentResolver.query(uri,arrayOf(OpenableColumns.DISPLAY_NAME),null,null,null)?.use{if(it.moveToFirst())it.getString(0) else null}
 private fun copy(input:InputStream,out:File,limit:Long){
  var total=0L
  out.outputStream().buffered().use{output->
   val buf=ByteArray(65536)
   while(true){val n=input.read(buf);if(n<0)break;total+=n;require(total<=limit&&root.usableSpace>=64L*1024*1024+n);output.write(buf,0,n)}
  }
  require(total>0)
 }
 @Synchronized fun importSegment(uri:Uri):Boolean=runCatching{
  val filename=name(uri)?:error("Missing file name")
  require(RoutingModels.segmentName(filename))
  segments.mkdirs()
  val tmp=File(segments,"import.tmp")
  try {
   context.contentResolver.openInputStream(uri)?.use{copy(it,tmp,1024L*1024*1024)}?:error("No file")
   require(tmp.length()>1024 && PhysicalFile.checkVersionIntegrity(tmp)==RoutingModels.LOOKUP_VERSION)
   // The engine checks its binary format when opening the segment. Never mark a route as successful from import alone.
   Files.move(tmp.toPath(),File(segments,filename).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
  } finally {tmp.delete()}
  true
 }.getOrDefault(false)
 @Synchronized fun importPlaces(uri:Uri):Boolean=runCatching{
  val filename=name(uri)?:error("Missing name")
  val country=filename.substringBefore('.').uppercase(java.util.Locale.ROOT)
  require(country in listOf("IT","MA")&&filename.lowercase(java.util.Locale.ROOT) in listOf(country.lowercase(java.util.Locale.ROOT)+".zip",country.lowercase(java.util.Locale.ROOT)+".txt"))
  context.contentResolver.openInputStream(uri)?.use{installPlaces(it,country,filename.endsWith(".zip",true))}?:error("No file")
  true
 }.getOrDefault(false)
 private fun installPlaces(input:InputStream,country:String,zipped:Boolean){
  places.mkdirs()
  val raw=File(places,"import.raw")
  val tmp=File(places,"import.tsv")
  try{
   if(zipped){
     ZipInputStream(input).use{zip->
      var found=false;var entries=0
      while(true){
       val e=zip.nextEntry?:break
       require(++entries<=8)
       // Official country ZIPs contain one named data entry plus optional readme.
       if(!e.isDirectory&&e.name=="$country.txt"){copy(zip,raw,128L*1024*1024);found=true;break}
       // Avoid unbounded decompression of arbitrary entries.
       var total=0L;val b=ByteArray(8192)
       while(true){val n=zip.read(b);if(n<0)break;total+=n;require(total<=1024*1024)}
       zip.closeEntry()
      }
      require(found)
     }
   }else copy(input,raw,128L*1024*1024)
   var count=0
   tmp.bufferedWriter().use{out->raw.useLines{lines->lines.forEach{line->
    require(line.length<=65536)
    RoutingModels.parsePlace(line,country)?.let{place->
     out.appendLine(listOf(place.name,place.country,place.point.lat,place.point.lon,place.population).joinToString("\t"))
     require(++count<=500_000)
    }
   }}}
   require(count>0)
   Files.move(tmp.toPath(),File(places,"$country.tsv").toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
  }finally{raw.delete();tmp.delete()}
 }
 @Synchronized fun search(query:String,origin:RoutePoint?=null,filter:DestinationFilter=DestinationFilter.ALL):List<LocalPlace>{
  val q=RoutingModels.normalized(query.take(120))
  if(q.length<2)return emptyList()
  val matches=mutableListOf<LocalPlace>()
  if(filter.includesCities())for(country in placeCountries().filter{it!="IT"}){
   File(places,"$country.tsv").useLines{lines->lines.forEach{line->
    val f=line.split('\t');if(f.size==5&&RoutingModels.normalized(f[0]).contains(q)){
     val lat=f[2].toDoubleOrNull();val lon=f[3].toDoubleOrNull()
     if(lat!=null&&lon!=null)matches.add(LocalPlace(f[0],country,RoutePoint(lat,lon),f[4].toLongOrNull()?:0))
    }
   }}
  }
  val italian=if(filter.includesCities())italianSearch.search(query)else emptyList()
  val cities=(italian + matches.sortedWith(compareByDescending<LocalPlace>{RoutingModels.normalized(it.name)==q}.thenByDescending{RoutingModels.normalized(it.name).startsWith(q)}.thenByDescending{it.population})).take(30)
  return CountrySearchPolicy.merge(cities,countrySearch.search(query,origin,filter),query,origin)
 }
 @Synchronized fun route(from:RoutePoint,to:RoutePoint):RouteResult {
  if(!from.valid()||!to.valid()||from==to)return RouteResult(failure=RouteFailure.INVALID_POINTS)
  for(point in listOf(from,to)){
   val file=File(segments,RoutingModels.segment(point))
   if(!file.isFile)return RouteResult(failure=RouteFailure.MISSING_SEGMENT)
   val version=PhysicalFile.checkVersionIntegrity(file)
   if(version<0)return RouteResult(failure=RouteFailure.CORRUPT_SEGMENT)
   if(version!=RoutingModels.LOOKUP_VERSION)return RouteResult(failure=RouteFailure.INCOMPATIBLE_SEGMENT)
  }
  return try {
  profiles.mkdirs()
  // Overwrite only the two trusted bundled profile files, never run user-supplied profiles.
  for(n in listOf("car-vario.brf","lookups.dat")){
   context.assets.open("brouter/$n").use{input->File(profiles,n).outputStream().use{input.copyTo(it)}}
  }
  val rc=RoutingContext().apply{localFunction=File(profiles,"car-vario.brf").absolutePath;memoryclass=64}
  val waypoints=RoutingParamCollector().readPositions(doubleArrayOf(from.lon,to.lon),doubleArrayOf(from.lat,to.lat))
  val engine=RoutingEngine(null,null,segments,waypoints,rc)
  engine.quite=true
  engine.doRun(30_000L)
  if(engine.errorMessage!=null)return RouteResult(failure=RoutingModels.classify(engine.errorMessage))
  val track=engine.foundTrack?:return RouteResult(failure=RouteFailure.NO_ROUTE)
  if(track.nodes.size !in 2..200_000 || track.distance<=0)return RouteResult(failure=RouteFailure.NO_ROUTE)
  val points=track.nodes.map{RoutePoint(it.iLat/1e6-90.0,it.iLon/1e6-180.0)}
  if(points.any{!it.valid()})return RouteResult(failure=RouteFailure.ENGINE)
  RouteResult(preview=RoutePreview(points,track.distance,track.totalSeconds.coerceAtLeast(0)))
  }catch(e:Exception){RouteResult(failure=RoutingModels.classify(e.message))}
  catch(_:OutOfMemoryError){RouteResult(failure=RouteFailure.MEMORY)}
  catch(_:LinkageError){RouteResult(failure=RouteFailure.ENGINE)}
 }
}
