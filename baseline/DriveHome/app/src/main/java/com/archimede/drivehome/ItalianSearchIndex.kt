package com.archimede.drivehome

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import java.io.File
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import java.text.Normalizer
import java.util.Locale

/** Bundled, read-only national catalog. No network, GPS history or user queries in the database. */
internal class ItalianSearchIndex(private val context: Context) {
    private val dir = File(context.noBackupFilesDir, "place-catalog")
    private val file = File(dir, "IT-${BuildConfig.VERSION_CODE}.sqlite")

    @Synchronized private fun prepare(): File {
        if (file.isFile) return file
        check(dir.mkdirs() || dir.isDirectory)
        val temp = File(dir, "catalog.tmp")
        try {
            context.assets.open("geonames/IT-search.sqlite").use { input ->
                temp.outputStream().use { output ->
                    val buffer = ByteArray(65536)
                    var size = 0L
                    while (true) {
                        val count = input.read(buffer)
                        if (count < 0) break
                        size += count
                        require(size <= 96L * 1024 * 1024)
                        output.write(buffer, 0, count)
                    }
                }
            }
            SQLiteDatabase.openDatabase(temp.path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
                check(db.version == 3)
                db.rawQuery("SELECT count(*) FROM place", null).use {
                    check(it.moveToFirst() && it.getInt(0) >= 1000)
                }
            }
            Files.move(temp.toPath(), file.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
            dir.listFiles()?.filter { it != file && it.name.matches(Regex("IT-[0-9]+\\.sqlite")) }?.forEach { it.delete() }
            return file
        } finally { temp.delete() }
    }

    fun ready(): Boolean = runCatching { prepare().isFile }.getOrDefault(false)

    fun search(query: String): List<LocalPlace> {
        val normalized = normalize(query)
        if (normalized.length < 2) return emptyList()
        val expression = normalized.split(" ").filter { it.isNotBlank() }.take(8).joinToString(" ") { "${it}*" }
        val results=SQLiteDatabase.openDatabase(prepare().path, null, SQLiteDatabase.OPEN_READONLY).use { db ->
            db.rawQuery("""
                SELECT p.id,p.name,p.context,p.kind,p.lat,p.lon,p.population,p.admin_key
                FROM alias_search s JOIN alias a ON a.id=s.docid JOIN place p ON p.id=a.place_id
                WHERE alias_search MATCH ?
                GROUP BY p.id
                ORDER BY MIN(CASE WHEN a.normalized=? THEN 0
                                  WHEN substr(a.normalized,1,length(?))=? THEN 1 ELSE 2 END),
                         p.priority, p.population DESC, p.name, p.id
                LIMIT 30
            """.trimIndent(), arrayOf(expression,normalized,normalized,normalized)).use { cursor ->
                buildList {
                    while (cursor.moveToNext()) {
                        val point = RoutePoint(cursor.getDouble(4),cursor.getDouble(5))
                        if (point.valid()) add(LocalPlace(cursor.getString(1),"IT",point,cursor.getLong(6),
                            cursor.getString(2),cursor.getString(3),cursor.getLong(0),cursor.getString(7)))
                    }
                }
            }
        }
        return RoutePresentation.distinctPlaces(results)
    }

    companion object {
        fun normalize(value: String): String = Normalizer.normalize(value.take(120), Normalizer.Form.NFKD)
            .lowercase(Locale.ROOT).replace(Regex("\\p{M}+"), "")
            .replace(Regex("[^\\p{L}\\p{N}]+"), " ").trim()
    }
}
