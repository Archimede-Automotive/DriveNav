package com.archimede.drivenav.localroad

import java.time.Instant
import kotlin.math.*

/** Host supplies a verified SQLite connection opened read-only. Rows are valid only
 * during the callback; adapters must close every cursor. No coordinates are logged.
 * A single worker owns this connection and reader. */
interface RoadSqlRow {
    fun long(column: Int): Long
    fun text(column: Int): String?
}
interface RoadSqlConnection {
    fun query(sql: String, args: List<Long>, visit: (RoadSqlRow) -> Unit)
}

enum class DatasetFormat { DRIVEHOME_V1, DRIVEROAD_V2_PILOT, DRIVEROAD_V2_NATIONAL }
data class DatasetInfo(val format: DatasetFormat, val region: String, val timestampMs: Long,
                       val country: String, val sourceSha256: String? = null) {
    fun isFresh(nowWallMs: Long): Boolean =
        timestampMs > 0 && nowWallMs >= timestampMs && nowWallMs - timestampMs <= 90L * 86400000L
}
data class SegmentCandidate(
    val dataset: DatasetInfo,
    val ay: Double, val ax: Double, val by: Double, val bx: Double,
    val forward: SpeedLimit, val backward: SpeedLimit,
    val wayId: Long? = null, val sequence: Int? = null,
    val fromNode: Long? = null, val toNode: Long? = null,
    val highway: String? = null, val name: String? = null, val ref: String? = null,
    val profileId: Long? = null
) {
    fun limit(direction: Direction) = if (direction == Direction.FORWARD) forward else backward
}
data class RoadAttributes(val wayTagsJson: String, val speedTagsJson: String)
enum class CandidateStatus { READY, NO_DATA, NO_CANDIDATES, STALE, OVERFLOW, INVALID_FIX, ERROR }
data class CandidateBatch(val status: CandidateStatus, val candidates: List<SegmentCandidate> = emptyList(),
                          val rawRows: Int = 0)

/** Searches only indexed bounding cells and bounding boxes. Matching is a separate
 * operation; READY means candidate geometry exists, not a confirmed road or limit. */
class RoadDatasetReader private constructor(private val sql: RoadSqlConnection, val info: DatasetInfo) {
    private val v1 = info.format == DatasetFormat.DRIVEHOME_V1
    private val scale = if (v1) 1_000_000L else 10_000_000L
    private val cell = scale / 200L

    private data class Bounds(val lowY: Long, val highY: Long, val lowX: Long, val highX: Long)
    private fun bounds(lat: Double, lon: Double, radiusM: Double): Bounds? {
        if (!lat.isFinite() || !lon.isFinite() || !radiusM.isFinite() ||
            lat !in -85.0..85.0 || lon !in -180.0..180.0 || radiusM !in 10.0..120.0) return null
        // Conservative WGS84 bounding rectangle; use the greatest absolute latitude
        // in the rectangle for longitude scaling. Dateline crossing is not supported.
        val dy = radiusM / 110000.0
        val dx = radiusM / (110000.0 * cos(Math.toRadians(abs(lat) + dy)))
        if (lon - dx < -180 || lon + dx > 180) return null
        return Bounds(floor((lat-dy)*scale).toLong(), ceil((lat+dy)*scale).toLong(),
            floor((lon-dx)*scale).toLong(), ceil((lon+dx)*scale).toLong())
    }

    private fun coordinate(value: Long, lat: Boolean): Double {
        val max = (if (lat) 90L else 180L) * scale
        require(value in -max..max)
        return value.toDouble() / scale
    }
    private fun legacyLimit(value: Long): SpeedLimit = when (value) {
        0L -> SpeedLimit.Unknown(UnknownReason.MISSING_TAG) // may also be prohibited; v1 cannot distinguish
        in 5L..150L -> SpeedLimit.Known(value.toInt(), SpeedOrigin.LEGACY_NUMERIC, "DriveHome v1")
        else -> throw IllegalArgumentException("invalid legacy speed")
    }
    private fun tokenLimit(token: String?, profile: Long): SpeedLimit {
        require(token != null && token.length <= 64)
        val fields = token.split(':', limit=2)
        require(fields.size == 2)
        if (fields[0] == "UNKNOWN") return SpeedLimit.Unknown(UnknownReason.valueOf(fields[1]))
        val origin = when (fields[0]) {
            "EXPLICIT_OSM" -> SpeedOrigin.EXPLICIT_OSM
            "ENCODED_IMPLICIT" -> SpeedOrigin.ENCODED_IMPLICIT
            else -> throw IllegalArgumentException("invalid speed origin")
        }
        val value = fields[1].toIntOrNull()
        require(value != null && value in 5..150)
        return SpeedLimit.Known(value, origin, "v2 profile=$profile; policy=${RoadSpeedPolicy.VERSION}")
    }
    private fun limitedText(s: String?, max: Int): String? {
        require(s == null || s.length <= max)
        return s
    }
    private fun decode(row: RoadSqlRow, fresh: Boolean): SegmentCandidate {
        val ay=coordinate(row.long(0),true); val ax=coordinate(row.long(1),false)
        val by=coordinate(row.long(2),true); val bx=coordinate(row.long(3),false)
        require(ay != by || ax != bx)
        fun current(limit: SpeedLimit) = if (fresh) limit else SpeedLimit.Unknown(UnknownReason.STALE)
        if (v1) return SegmentCandidate(info,ay,ax,by,bx,current(legacyLimit(row.long(4))),current(legacyLimit(row.long(5))))
        val way=row.long(6); val seq=row.long(7); val from=row.long(8); val to=row.long(9); val profile=row.long(10)
        require(way>0 && seq in 0..Int.MAX_VALUE.toLong() && from>0 && to>0 && profile>0)
        return SegmentCandidate(info,ay,ax,by,bx,
            current(tokenLimit(row.text(4),profile)),current(tokenLimit(row.text(5),profile)),
            way,seq.toInt(),from,to,limitedText(row.text(11),128),
            limitedText(row.text(12),1024),limitedText(row.text(13),1024),profile)
    }

    fun query(latitude: Double, longitude: Double, radiusM: Double, nowWallMs: Long,
              maxRows: Int = 4096): CandidateBatch {
        val box = bounds(latitude,longitude,radiusM)
        if (box == null || maxRows !in 1..4096 || nowWallMs <= 0) return CandidateBatch(CandidateStatus.INVALID_FIX)
        return try {
            val result=LinkedHashSet<SegmentCandidate>()
            var raw=0
            val fresh=info.isFresh(nowWallMs)
            val prefix=if (v1)
                "SELECT s.ay,s.ax,s.by,s.bx,s.forward,s.backward FROM segments s WHERE s.cy=? AND s.cx BETWEEN ? AND ?"
            else
                "SELECT s.ay,s.ax,s.by,s.bx,p.unknown_weather_forward,p.unknown_weather_backward,w.id,s.seq,s.from_node,s.to_node,p.id,w.highway,w.name,w.ref FROM grid g JOIN edge s ON s.id=g.edge_id JOIN way w ON w.id=s.way_id JOIN speed_profile p ON p.id=w.profile WHERE g.cy=? AND g.cx BETWEEN ? AND ?"
            // Filter before LIMIT. No sorting or full database scan is required.
            val query=prefix+" AND min(s.ay,s.by)<=? AND max(s.ay,s.by)>=? AND min(s.ax,s.bx)<=? AND max(s.ax,s.bx)>=? LIMIT ?"
            for (cy in Math.floorDiv(box.lowY,cell)..Math.floorDiv(box.highY,cell)) {
                sql.query(query,listOf(cy,Math.floorDiv(box.lowX,cell),Math.floorDiv(box.highX,cell),
                    box.highY,box.lowY,box.highX,box.lowX,(maxRows-raw+1).toLong())) { row ->
                    raw++
                    if (raw<=maxRows) result.add(decode(row,fresh))
                }
                if (raw>maxRows) return CandidateBatch(CandidateStatus.OVERFLOW,rawRows=raw)
            }
            CandidateBatch(if (result.isEmpty()) CandidateStatus.NO_CANDIDATES
                else if (fresh) CandidateStatus.READY else CandidateStatus.STALE,result.toList(),raw)
        } catch (_: Exception) {
            CandidateBatch(CandidateStatus.ERROR)
        }
    }

    /** Fetch raw provenance only for a shortlisted v2 way, not for thousands of candidates.
     * The unknown-weather profile is deliberately the default; dry values never assumed. */
    fun attributes(wayId: Long): RoadAttributes? {
        if (v1 || wayId<=0) return null
        var result: RoadAttributes? = null
        sql.query("SELECT w.tags_json,p.tags_json FROM way w JOIN speed_profile p ON p.id=w.profile WHERE w.id=?",
            listOf(wayId)) { row ->
            require(result==null)
            result=RoadAttributes(requireNotNull(limitedText(row.text(0),65536)),
                requireNotNull(limitedText(row.text(1),65536)))
        }
        return result
    }

    companion object {
        const val V1_ID=1145588813L
        const val V2_ID=0x44525244L
        private val regions=setOf("nord-ovest","nord-est","centro","sud","isole","italy")
        private fun scalar(sql: RoadSqlConnection, statement: String): Long {
            var value: Long?=null
            sql.query(statement,emptyList()) { row -> require(value==null); value=row.long(0) }
            return requireNotNull(value)
        }
        private fun schema(sql: RoadSqlConnection, expected: Map<String,List<String>>, index: String) {
            val tables=linkedSetOf<String>()
            val indexes=linkedSetOf<String>()
            sql.query("SELECT type,name FROM sqlite_master WHERE name NOT LIKE 'sqlite_%'",emptyList()) { row ->
                val name=requireNotNull(row.text(1))
                when(row.text(0)) {
                    "table" -> tables.add(name)
                    "index" -> indexes.add(name)
                    else -> throw IllegalArgumentException("unexpected database object")
                }
            }
            require(tables==expected.keys && index in indexes)
            for ((table,columns) in expected) {
                val actual=mutableListOf<String>()
                sql.query("PRAGMA table_info("+table+")",emptyList()) { row -> actual.add(requireNotNull(row.text(1))) }
                require(actual==columns)
            }
        }
        /** Schema and provenance validation; host must verify trusted digest, open read-only,
         * and validate integrity before calling. No expensive table counts on each GPS fix. */
        fun open(sql: RoadSqlConnection): RoadDatasetReader = openVerified(sql,null)
        /** Caller must bind this shard to a hash-verified generation. The ordinary
         * regional entry point remains unable to activate national research data. */
        internal fun openNational(sql:RoadSqlConnection,shard:NationalShard):RoadDatasetReader =
            openVerified(sql,shard)
        private fun openVerified(sql:RoadSqlConnection,shard:NationalShard?):RoadDatasetReader {
            val id=scalar(sql,"PRAGMA application_id")
            val version=scalar(sql,"PRAGMA user_version")
            val info=when {
                id==V1_ID && version==1L -> {
                    schema(sql,mapOf("metadata" to listOf("id","region","timestamp","rows"),
                        "segments" to listOf("cy","cx","ay","ax","by","bx","forward","backward")),"segments_cell")
                    var meta: DatasetInfo?=null
                    sql.query("SELECT region,timestamp,rows FROM metadata WHERE id=1",emptyList()) { row ->
                        require(meta==null)
                        val region=requireNotNull(row.text(0)); val stamp=row.long(1)
                        require(region in regions && stamp>0 && row.long(2) in 1L..100_000_000L)
                        meta=DatasetInfo(DatasetFormat.DRIVEHOME_V1,region,stamp,"IT")
                    }
                    requireNotNull(meta)
                }
                id==V2_ID && version==2L -> {
                    schema(sql,mapOf("metadata" to listOf("key","value"),
                        "speed_profile" to listOf("id","tags_json","dry_forward","dry_backward","unknown_weather_forward","unknown_weather_backward"),
                        "way" to listOf("id","profile","highway","name","ref","tags_json"),
                        "edge" to listOf("id","way_id","seq","from_node","to_node","ay","ax","by","bx"),
                        "grid" to listOf("cy","cx","edge_id")),"edge_way_seq")
                    val meta=linkedMapOf<String,String>()
                    sql.query("SELECT key,value FROM metadata LIMIT 33",emptyList()) { row ->
                        val k=requireNotNull(row.text(0)); val v=requireNotNull(row.text(1))
                        require(k.length<=128 && v.length<=4096 && meta.size<32 && meta.put(k,v)==null)
                    }
                    require(meta["schema"]=="2" && meta["country"]=="IT" &&
                        meta["policy"]==RoadSpeedPolicy.VERSION && meta["license"]=="ODbL-1.0")
                    if(shard==null)require(meta["region"]=="nord-est" && meta["status"]=="research-pilot")
                    else{
                        val key=shard.payload.path.removePrefix("roads/").removeSuffix(".sqlite")
                        require(meta["region"]==key && meta["status"]=="research-national-shard" &&
                            meta["source_sha256"]==shard.source.sha256 && meta["source_timestamp"]==shard.source.timestamp)
                    }
                    val hash=requireNotNull(meta["source_sha256"])
                    require(hash.matches(Regex("[0-9a-f]{64}")))
                    val stamp=Instant.parse(requireNotNull(meta["source_timestamp"])).toEpochMilli()
                    require(stamp>0)
                    if(shard==null)DatasetInfo(DatasetFormat.DRIVEROAD_V2_PILOT,"nord-est",stamp,"IT",hash)
                    else DatasetInfo(DatasetFormat.DRIVEROAD_V2_NATIONAL,"italy",stamp,"IT",hash)
                }
                else -> throw IllegalArgumentException("unsupported road database")
            }
            require(shard==null || info.format==DatasetFormat.DRIVEROAD_V2_NATIONAL)
            return RoadDatasetReader(sql,info)
        }
    }
}

/** All installed regions compete, including stale geometry. One selected archive per
 * region; replacing a region is a host decision. Conflicting overlapping data is
 * never silently deduplicated. A partial lookup must not produce a confident result. */
class RegionalRoadReader(readers: List<RoadDatasetReader>) {
    private val readers=readers.toList()
    init { require(this.readers.size<=16 && this.readers.map{it.info.region}.distinct().size==this.readers.size) }
    fun query(latitude: Double, longitude: Double, radiusM: Double, nowWallMs: Long,
              maxRows: Int=4096): CandidateBatch {
        if (maxRows !in 1..4096) return CandidateBatch(CandidateStatus.INVALID_FIX)
        if (readers.isEmpty()) return CandidateBatch(CandidateStatus.NO_DATA)
        var raw=0
        val candidates=ArrayList<SegmentCandidate>()
        var fresh=false
        for (reader in readers) {
            // If at the cap, query with one row and treat any additional row as overflow.
            val batch=reader.query(latitude,longitude,radiusM,nowWallMs,maxOf(1,maxRows-raw))
            raw+=batch.rawRows
            if (raw>maxRows || batch.status==CandidateStatus.OVERFLOW) return CandidateBatch(CandidateStatus.OVERFLOW,rawRows=raw)
            if (batch.status==CandidateStatus.ERROR || batch.status==CandidateStatus.INVALID_FIX)
                return CandidateBatch(batch.status)
            fresh=fresh || batch.status==CandidateStatus.READY
            candidates.addAll(batch.candidates)
        }
        return CandidateBatch(if (candidates.isEmpty()) CandidateStatus.NO_CANDIDATES
            else if (fresh) CandidateStatus.READY else CandidateStatus.STALE,candidates,raw)
    }
}
