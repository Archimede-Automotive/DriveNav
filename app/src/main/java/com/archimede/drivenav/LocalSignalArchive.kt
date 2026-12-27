package com.archimede.drivenav

import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.time.Instant

/** Local cartographic layer only. Metadata is declared by the imported file, not a
 * verified signature. It may never activate camera enforcement or indicate signal state. */
internal object LocalSignalArchive{
    private const val MAX_BYTES=24L*1024*1024
    private const val MAX_ROWS=1_000_000
    data class Point(val id:Long,val lat:Double,val lon:Double)
    fun file(dir:File)=File(dir,"traffic-signals-v1.sqlite")
    fun importCsv(dir:File,input:InputStream):Int{
        val csv=File.createTempFile("signal-",".csv",dir)
        val stage=File.createTempFile("signal-",".sqlite",dir)
        try{
            csv.outputStream().use{out->
                var total=0L
                val buf=ByteArray(65536)
                while(true){
                    val n=input.read(buf)
                    if(n<0)break
                    require(n>0)
                    total+=n;require(total<=MAX_BYTES)
                    out.write(buf,0,n)
                }
            }
            var count=0
            SQLiteDatabase.openOrCreateDatabase(stage,null).use{db->
                db.execSQL("CREATE TABLE metadata(key TEXT PRIMARY KEY,value TEXT NOT NULL)")
                db.execSQL("CREATE TABLE signal(id INTEGER PRIMARY KEY,lat REAL NOT NULL,lon REAL NOT NULL)")
                db.beginTransaction()
                try{
                    csv.bufferedReader(Charsets.UTF_8).use{r->
                        val meta=requireNotNull(r.readLine()).split(',')
                        require(meta.size==3&&meta[0]=="DRIVE_SIGNAL_V1"&&meta[1].matches(Regex("[a-f0-9]{64}"))&&meta[2].length<=40)
                        val stamp=Instant.parse(meta[2])
                        require(!stamp.isBefore(Instant.parse("2004-01-01T00:00:00Z"))&&!stamp.isAfter(Instant.now()))
                        require(r.readLine()=="id,latitude,longitude")
                        val insert=db.compileStatement("INSERT INTO signal VALUES(?,?,?)")
                        insert.use{
                            r.forEachLine{line->
                                require(line.length<=96&&++count<=MAX_ROWS)
                                val f=line.split(',');require(f.size==3)
                                val id=f[0].toLong();val lat=f[1].toDouble();val lon=f[2].toDouble()
                                require(id>0&&lat.isFinite()&&lat in -85.0..85.0&&lon.isFinite()&&lon in -180.0..180.0)
                                it.bindLong(1,id);it.bindDouble(2,lat);it.bindDouble(3,lon);it.executeInsert()
                            }
                        }
                        require(count>0)
                        db.execSQL("INSERT INTO metadata VALUES('source_sha256',?)",arrayOf(meta[1]))
                        db.execSQL("INSERT INTO metadata VALUES('source_timestamp',?)",arrayOf(stamp.toString()))
                        db.execSQL("INSERT INTO metadata VALUES('status','cartographic-only')")
                        db.execSQL("CREATE INDEX signal_lat_lon ON signal(lat,lon)")
                    }
                    db.setTransactionSuccessful()
                }finally{db.endTransaction()}
                db.rawQuery("PRAGMA integrity_check",null).use{require(it.moveToFirst()&&it.getString(0)=="ok"&&!it.moveToNext())}
            }
            Files.move(stage.toPath(),file(dir).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            return count
        }finally{csv.delete();SQLiteDatabase.deleteDatabase(stage)}
    }
    private fun <T> read(dir:File,block:(SQLiteDatabase)->T):T?{
        val f=file(dir);if(!f.isFile)return null
        return SQLiteDatabase.openDatabase(f.absolutePath,null,SQLiteDatabase.OPEN_READONLY).use(block)
    }
    fun count(dir:File)=read(dir){db->db.rawQuery("SELECT count(*) FROM signal",null).use{require(it.moveToFirst());it.getInt(0)}}?:0
    fun nearby(dir:File,lat:Double,lon:Double):List<Point> = read(dir){db->
        require(lat.isFinite()&&lat in -85.0..85.0&&lon.isFinite()&&lon in -180.0..180.0)
        val dy=600.0/110000.0
        val scale=110000.0*kotlin.math.cos(Math.toRadians(kotlin.math.abs(lat)+dy))
        val dx=600.0/scale
        if(lon-dx< -180.0||lon+dx>180.0)return@read emptyList()
        val out=ArrayList<Pair<Double,Point>>()
        db.query("signal",arrayOf("id","lat","lon"),
            "lat BETWEEN ? AND ? AND lon BETWEEN ? AND ?",
            arrayOf((lat-dy).toString(),(lat+dy).toString(),(lon-dx).toString(),(lon+dx).toString()),
            null,null,"id","2049").use{c->
            var rows=0
            while(c.moveToNext()){
                if(++rows>2048)return@read emptyList()
                val y=c.getDouble(1);val x=c.getDouble(2)
                val d=kotlin.math.hypot((y-lat)*111195.0,(x-lon)*111195.0*kotlin.math.cos(Math.toRadians(lat)))
                if(d<=600.0)out.add(d to Point(c.getLong(0),y,x))
            }
        }
        out.sortedBy{it.first}.take(64).map{it.second}
    }?:emptyList()
    fun viewport(dir:File,south:Double,west:Double,north:Double,east:Double):List<Point> = read(dir){db->
        require(south.isFinite()&&north.isFinite()&&west.isFinite()&&east.isFinite()&&south in -85.0..85.0&&north in -85.0..85.0&&west in -180.0..180.0&&east in -180.0..180.0&&north>south&&east>west&&north-south<=2.0&&east-west<=2.0)
        db.query("signal",arrayOf("id","lat","lon"),"lat BETWEEN ? AND ? AND lon BETWEEN ? AND ?",
            arrayOf(south.toString(),north.toString(),west.toString(),east.toString()),null,null,"lat,lon,id","257").use{c->
            val result=ArrayList<Point>()
            while(c.moveToNext())result.add(Point(c.getLong(0),c.getDouble(1),c.getDouble(2)))
            result
        }
    }?:emptyList()
}
