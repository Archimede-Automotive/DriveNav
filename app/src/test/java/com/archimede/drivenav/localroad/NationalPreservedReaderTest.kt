package com.archimede.drivenav.localroad

import org.junit.Assert.*
import org.junit.Test
import java.io.Closeable
import java.nio.file.Files
import java.nio.file.Paths
import java.sql.DriverManager
import java.sql.ResultSet
import java.util.Properties

/** Executes the production schema decoder and query implementation against
 * real preserved SQLite files on a JVM. No Android device or driver GPS used. */
class NationalPreservedReaderTest{
 private class Sql(path:java.nio.file.Path):RoadSqlConnection,Closeable{
  private val connection=DriverManager.getConnection("jdbc:sqlite:"+path.toAbsolutePath())
  override fun query(sql:String,args:List<Long>,visit:(RoadSqlRow)->Unit){
   connection.prepareStatement(sql).use{p->
    args.forEachIndexed{i,v->p.setLong(i+1,v)}
    p.executeQuery().use{r->while(r.next())visit(object:RoadSqlRow{
     override fun long(column:Int)=r.getLong(column+1)
     override fun text(column:Int)=r.getString(column+1)
    })}
   }
  }
  override fun close()=connection.close()
 }
 @Test fun preservedBoundaryLookup(){
  val root=System.getenv("NATIONAL_REAL_FIXTURE") ?: run{
   assertFalse("Required national fixture missing",System.getenv("REQUIRE_NATIONAL_REAL_FIXTURE")=="1")
   return
  }
  val dir=Paths.get(root)
  val props=Properties().apply{Files.newInputStream(dir.resolve("query.properties")).use{load(it)}}
  val source=NationalSource(props.getProperty("source"),props.getProperty("timestamp"))
  val shards=Files.readAllLines(dir.resolve("shards.tsv")).map{line->
   val a=line.split('\t')
   NationalShard(NationalPayload("roads/"+a[0]+".sqlite",a[1].toLong(),a[2]),source,
    NationalBounds(a[3].toDouble(),a[4].toDouble(),a[5].toDouble(),a[6].toDouble()))
  }
  val tile=NationalPayload("routing/E10_N45.rd5",1,"a".repeat(64))
  val generation=NationalGeneration("b".repeat(64),source,listOf(tile),shards,NationalReview(),true)
  val lat=props.getProperty("lat").toDouble();val lon=props.getProperty("lon").toDouble()
  val wall=java.time.Instant.parse(source.timestamp).toEpochMilli()+86400000
  val expected=props.getProperty("ways").split(',').map{it.toLong()}.toSet()
  var opens=0
  fun handle(s:NationalShard):NationalShardLookup.Handle{
   val path=dir.resolve(s.payload.path.substringAfter('/'))
   require(Files.size(path)==s.payload.bytes&&Files.newInputStream(path).use{Integrity.verify(it,s.payload.sha256,s.payload.bytes)})
   val db=Sql(path)
   return try{opens++;NationalShardLookup.Handle(RoadDatasetReader.openNational(db,s),db)}
   catch(t:Throwable){db.close();throw t}
  }
  NationalShardLookup(generation,::handle).use{lookup->
   val batch=lookup.query(lat,lon,30.0,wall)
   assertEquals(CandidateStatus.READY,batch.status)
   assertTrue(batch.candidates.mapNotNull{it.wayId}.containsAll(expected))
   assertEquals(1,batch.candidates.map{it.dataset}.distinct().size)
   assertTrue(opens>=2)
   val count=opens
   assertEquals(batch,lookup.query(lat,lon,30.0,wall));assertEquals(count,opens)
   assertEquals(CandidateStatus.OVERFLOW,lookup.query(lat,lon,30.0,wall,1).status)
  }
  NationalShardLookup(generation,{throw IllegalStateException("missing shard")}).use{
   assertEquals(CandidateStatus.ERROR,it.query(lat,lon,30.0,wall).status)
  }
  val selected=shards.first()
  Sql(dir.resolve(selected.payload.path.substringAfter('/'))).use{db->
   try{RoadDatasetReader.open(db);fail("Legacy entry point accepted research shard")}catch(_:IllegalArgumentException){}
   try{RoadDatasetReader.openNational(db,selected.copy(source=source.copy(sha256="c".repeat(64))));fail("Wrong snapshot accepted")}catch(_:IllegalArgumentException){}
  }
  assertFalse(generation.activationAllowed)
  println("NATIONAL_RUNTIME_REAL_FIXTURE_PASS expectedWays="+expected.size+" shardsOpened="+opens)
 }
}
