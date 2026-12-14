package com.archimede.drivenav

import android.content.ContentValues
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.io.InputStream
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.security.MessageDigest

/** Reviewed snapshot only. Import does not enable alerts or infer direction. */
internal object LocalCameraArchive {
    const val URL="https://speedcams.world/downloads/world/world-all.csv"
    const val SHA="1b7299e157f7c4d9b492f467fd8417142636eb5a6434a896330e9f4c6b4af105"
    const val BYTES=9554246L
    const val COUNT=76647
    const val ATTRIBUTION="© OpenStreetMap contributors · ODbL 1.0 · via SpeedCams.world"
    private val header=listOf("id","latitude","longitude","name","type","maxspeed","unit","country_code","source")
    data class Summary(val total:Int,val italy:Int,val morocco:Int,val countries:Int)
    data class Entry(val id:Long,val label:String,val type:String,val speed:String?,val unit:String?,val country:String,val lat:Double,val lon:Double)
    fun file(dir:File)=File(dir,"camera-candidates-v1.sqlite")
    /** RFC-style quoted cells; audited snapshot has no embedded newlines. Reject malformed input. */
    fun cells(line:String):List<String>{
        require(line.length<=16384)
        val fields=ArrayList<String>()
        val b=StringBuilder()
        var quoted=false;var ended=false;var i=0
        while(i<line.length){
            val c=line[i++]
            if(quoted){
                if(c=='"'){
                    if(i<line.length&&line[i]=='"'){b.append('"');i++}
                    else{quoted=false;ended=true}
                }else b.append(c)
            }else if(c==','){
                fields.add(b.toString());b.setLength(0);ended=false
                require(fields.size<9)
            }else if(c=='"'&&b.isEmpty()&&!ended){quoted=true}
            else{require(!ended&&c!='"');b.append(c)}
            require(b.length<=4096)
        }
        require(!quoted)
        fields.add(b.toString())
        return fields
    }
    fun importVerified(dir:File,input:InputStream):Summary=importSnapshot(dir,input,SHA,BYTES,COUNT)
    /** Test seam uses synthetic data; production callers only use the pinned snapshot above. */
    internal fun importSnapshot(dir:File,input:InputStream,sha:String,bytes:Long,count:Int):Summary{
        require(bytes in 1..33554432L&&count in 1..250000&&sha.matches(Regex("[0-9a-f]{64}")))
        val csv=File.createTempFile("cameras-",".csv",dir)
        val staged=File.createTempFile("cameras-",".sqlite",dir)
        try{
            val digest=MessageDigest.getInstance("SHA-256")
            var n=0L
            csv.outputStream().use{out->
                val buf=ByteArray(65536)
                while(true){
                    val k=input.read(buf)
                    if(k<0)break
                    require(k>0);n+=k;require(n<=bytes)
                    digest.update(buf,0,k);out.write(buf,0,k)
                }
            }
            val actual=digest.digest().joinToString(""){"%02x".format(it.toInt() and 255)}
            require(n==bytes&&actual==sha){"Snapshot hash mismatch"}
            SQLiteDatabase.openOrCreateDatabase(staged,null).use{db->
                db.execSQL("CREATE TABLE metadata(key TEXT PRIMARY KEY,value TEXT NOT NULL)")
                db.execSQL("CREATE TABLE camera(id INTEGER PRIMARY KEY,lat REAL NOT NULL,lon REAL NOT NULL,label TEXT NOT NULL,type TEXT NOT NULL,speed TEXT,unit TEXT,country TEXT NOT NULL,source TEXT NOT NULL)")
                db.beginTransaction()
                try{
                    csv.bufferedReader(Charsets.UTF_8).use{reader->
                        require(cells(requireNotNull(reader.readLine()).removePrefix("\uFEFF"))==header)
                        var rows=0
                        reader.forEachLine{line->
                            require(++rows<=count)
                            val f=cells(line);require(f.size==9)
                            val id=f[0].toLong();val lat=f[1].toDouble();val lon=f[2].toDouble()
                            require(id>0&&lat.isFinite()&&lat in -90.0..90.0&&lon.isFinite()&&lon in -180.0..180.0)
                            require(f[3].isNotEmpty()&&f[3].length<=1024&&f[4].matches(Regex("[A-Za-z0-9_-]{1,48}")))
                            require(f[5].length<=32&&f[6].length<=32&&f[7].matches(Regex("[A-Z]{2}")))
                            require(f[8].length<=1024&&"OpenStreetMap" in f[8]&&"ODbL" in f[8])
                            require(f.drop(3).none{v->v.any{it.code<32}})
                            db.insertOrThrow("camera",null,ContentValues().apply{
                                put("id",id);put("lat",lat);put("lon",lon);put("label",f[3]);put("type",f[4])
                                put("speed",f[5].ifEmpty{null});put("unit",f[6].ifEmpty{null});put("country",f[7]);put("source",f[8])
                            })
                        }
                        require(rows==count)
                    }
                    db.execSQL("CREATE INDEX camera_country_idx ON camera(country,id)")
                    db.execSQL("CREATE INDEX camera_lat_lon_idx ON camera(lat,lon)")
                    db.execSQL("INSERT INTO metadata VALUES('source_sha256',?)",arrayOf(sha))
                    db.execSQL("INSERT INTO metadata VALUES('source_snapshot_date','UNKNOWN')")
                    db.execSQL("INSERT INTO metadata VALUES('live_alerts','DISABLED')")
                    db.setTransactionSuccessful()
                }finally{db.endTransaction()}
                db.rawQuery("PRAGMA integrity_check",null).use{require(it.moveToFirst()&&it.getString(0)=="ok"&&!it.moveToNext())}
            }
            // Exact source is verified before replacement; a failed import keeps the old archive.
            Files.move(staged.toPath(),file(dir).toPath(),StandardCopyOption.ATOMIC_MOVE,StandardCopyOption.REPLACE_EXISTING)
            return requireNotNull(summary(dir,sha))
        }finally{
            csv.delete();SQLiteDatabase.deleteDatabase(staged)
        }
    }
    private fun <T> read(dir:File,sha:String=SHA,block:(SQLiteDatabase)->T):T?{
        val f=file(dir);if(!f.isFile)return null
        return SQLiteDatabase.openDatabase(f.absolutePath,null,SQLiteDatabase.OPEN_READONLY).use{db->
            db.rawQuery("SELECT value FROM metadata WHERE key='source_sha256'",null).use{
                require(it.moveToFirst()&&it.getString(0)==sha)
            }
            block(db)
        }
    }
    /** Nearby cartographic candidates only. Snapshot date and direction are unknown.
     * Bounded, fail-closed lookup; never use these points for acoustic warnings. */
    fun nearby(dir:File,lat:Double,lon:Double,sha:String=SHA):List<Entry> = read(dir,sha){db->
        require(lat.isFinite()&&lat in -85.0..85.0&&lon.isFinite()&&lon in -180.0..180.0)
        val dy=600.0/110000.0
        val scale=110000.0*kotlin.math.cos(Math.toRadians(kotlin.math.abs(lat)+dy))
        val dx=600.0/scale
        if(lon-dx< -180.0||lon+dx>180.0)return@read emptyList()
        val out=ArrayList<Entry>()
        db.query("camera",arrayOf("id","label","type","speed","unit","country","lat","lon"),
            "lat BETWEEN ? AND ? AND lon BETWEEN ? AND ? AND type IN ('fixed','average','red_light')",
            arrayOf((lat-dy).toString(),(lat+dy).toString(),(lon-dx).toString(),(lon+dx).toString()),
            null,null,"id","65").use{c->
            while(c.moveToNext()){
                if(out.size==64)return@read emptyList()
                val y=c.getDouble(6);val x=c.getDouble(7)
                if(kotlin.math.hypot((y-lat)*111195.0,(x-lon)*111195.0*kotlin.math.cos(Math.toRadians(lat)))<=600.0)
                    out.add(Entry(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5),y,x))
            }
        }
        out
    }?:emptyList()
    fun summary(dir:File,sha:String=SHA):Summary?=read(dir,sha){db->
        db.rawQuery("SELECT count(*),sum(country='IT'),sum(country='MA'),count(DISTINCT country) FROM camera",null).use{
            require(it.moveToFirst());Summary(it.getInt(0),it.getInt(1),it.getInt(2),it.getInt(3))
        }
    }
    fun page(dir:File,country:String,after:Long,sha:String=SHA):List<Entry> = read(dir,sha){db->
        require(country=="WORLD"||country.matches(Regex("[A-Z]{2}")));require(after>=0)
        val args=if(country=="WORLD")arrayOf(after.toString()) else arrayOf(after.toString(),country)
        val condition=if(country=="WORLD")"id>?" else "id>? AND country=?"
        db.query("camera",arrayOf("id","label","type","speed","unit","country","lat","lon"),condition,args,null,null,"id","40").use{c->
            val result=ArrayList<Entry>()
            while(c.moveToNext())result.add(Entry(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5),c.getDouble(6),c.getDouble(7)))
            result
        }
    }?:emptyList()
    fun viewport(dir:File,south:Double,west:Double,north:Double,east:Double,sha:String=SHA):List<Entry> = read(dir,sha){db->
        require(south.isFinite()&&north.isFinite()&&west.isFinite()&&east.isFinite()&&south in -85.0..85.0&&north in -85.0..85.0&&west in -180.0..180.0&&east in -180.0..180.0&&north>south&&east>west&&north-south<=2.0&&east-west<=2.0)
        db.query("camera",arrayOf("id","label","type","speed","unit","country","lat","lon"),
            "lat BETWEEN ? AND ? AND lon BETWEEN ? AND ? AND type IN ('fixed','average','red_light')",
            arrayOf(south.toString(),north.toString(),west.toString(),east.toString()),null,null,"lat,lon,id","257").use{c->
            val result=ArrayList<Entry>()
            while(c.moveToNext())result.add(Entry(c.getLong(0),c.getString(1),c.getString(2),c.getString(3),c.getString(4),c.getString(5),c.getDouble(6),c.getDouble(7)))
            result
        }
    }?:emptyList()
}
