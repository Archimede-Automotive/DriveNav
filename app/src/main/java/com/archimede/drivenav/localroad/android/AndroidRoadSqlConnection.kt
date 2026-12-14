package com.archimede.drivenav.localroad.android

import android.database.Cursor
import android.database.sqlite.SQLiteCursor
import android.database.sqlite.SQLiteDatabase
import android.os.Looper
import com.archimede.drivenav.localroad.RoadSqlConnection
import com.archimede.drivenav.localroad.RoadSqlRow
import java.io.Closeable
import java.nio.file.Path

/** One background worker owns each connection, including opening and closing.
 * No writable connection, location permission, or runtime network. */
class AndroidRoadSqlConnection private constructor(
    private val db:SQLiteDatabase, private val owner:Thread
):RoadSqlConnection,Closeable {
    private var closed=false
    private var querying=false
    private fun checkOwner(){
        check(Thread.currentThread()===owner && Looper.myLooper()!=Looper.getMainLooper()){
            "DriveRoad SQLite must run on its owning background worker"
        }
        check(!closed){"connection closed"}
    }
    override fun query(sql:String,args:List<Long>,visit:(RoadSqlRow)->Unit){
        checkOwner()
        check(!querying){"nested cursor query"}
        querying=true
        try {
            // Android rawQuery(String, String[]) binds TEXT. Scalar min/max
            // expressions have no column affinity, so numeric bbox comparisons
            // require actual INTEGER parameters, not string representations.
            val factory=SQLiteDatabase.CursorFactory{_,driver,table,query->
                args.forEachIndexed{i,v->query.bindLong(i+1,v)}
                SQLiteCursor(driver,table,query)
            }
            // API 35 annotates editTable non-null; empty means no editable table.
            db.rawQueryWithFactory(factory,sql,null,"").use{cursor->
                while(cursor.moveToNext()){
                    val row=CursorRow(cursor)
                    try{visit(row)}finally{row.invalidate()}
                }
            }
        }finally{querying=false}
    }
    private class CursorRow(private val cursor:Cursor):RoadSqlRow {
        private var valid=true
        fun invalidate(){valid=false}
        private fun checkColumn(column:Int){
            check(valid){"row no longer valid"}
            require(column in 0 until cursor.columnCount)
        }
        override fun long(column:Int):Long{
            checkColumn(column)
            require(cursor.getType(column)==Cursor.FIELD_TYPE_INTEGER){"expected integer"}
            return cursor.getLong(column)
        }
        override fun text(column:Int):String?{
            checkColumn(column)
            if(cursor.isNull(column))return null
            require(cursor.getType(column)==Cursor.FIELD_TYPE_STRING){"expected text"}
            return cursor.getString(column)
        }
    }
    /** Expensive check for trusted staged archive validation, not each GPS fix. */
    fun checkIntegrity(){
        var count=0
        query("PRAGMA quick_check(1)",emptyList()){row->
            count++
            require(count==1 && row.text(0)=="ok"){"SQLite integrity check failed"}
        }
        require(count==1)
    }
    override fun close(){
        check(Thread.currentThread()===owner){"wrong worker"}
        if(closed)return
        check(!querying){"cursor active"}
        db.close();closed=true
    }
    companion object{
        fun open(path:Path):AndroidRoadSqlConnection{
            check(Looper.myLooper()!=Looper.getMainLooper()){"open off main thread"}
            val db=SQLiteDatabase.openDatabase(path.toFile().absolutePath,null,
                SQLiteDatabase.OPEN_READONLY or SQLiteDatabase.NO_LOCALIZED_COLLATORS)
            try{
                require(db.isReadOnly)
                return AndroidRoadSqlConnection(db,Thread.currentThread())
            }catch(t:Throwable){db.close();throw t}
        }
    }
}
