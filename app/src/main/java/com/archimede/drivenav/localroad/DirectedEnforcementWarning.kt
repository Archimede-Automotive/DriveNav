package com.archimede.drivenav.localroad

/** Input to a future verified archive adapter; never construct from proximity alone.
 * The archive must bind each directed edge to the same reviewed OSM snapshot. */
enum class EnforcementKind { FIXED_SPEED, RED_LIGHT, AVERAGE_SPEED }
data class EnforcementCorridor(val id:Long,val kind:EnforcementKind,
    val datasetSha256:String,val timestampMs:Long,val edges:List<EdgeId>){
    init{
        require(id>0&&datasetSha256.matches(Regex("[a-f0-9]{64}"))&&timestampMs>0)
        require(edges.isNotEmpty()&&edges.size<=4096&&edges.distinct().size==edges.size)
    }
}
data class DirectedObservation(val edge:EdgeId,val datasetSha256:String,val elapsedMs:Long,
    val accuracyM:Double,val forwardProgressMetres:Double)
data class EnforcementNotice(val corridorId:Long,val kind:EnforcementKind)

/** Route-independent, bounded, in-memory confirmation for a known directed approach.
 * Exact edge identity, snapshot and two consistent fresh observations are required.
 * Unverified candidate point CSVs cannot supply this contract. No claim a camera is operating.
 * Once notified, no repeat for the same corridor in this session. */
class DirectedEnforcementWarning{
    private var previous:DirectedObservation?=null
    private var pending:Long?=null
    private val emitted=linkedSetOf<Long>()
    fun resetEvidence(){previous=null;pending=null}
    fun close(){resetEvidence();emitted.clear()}
    fun observe(corridor:EnforcementCorridor?,sample:DirectedObservation?,
                elapsedNow:Long,wallNow:Long):EnforcementNotice?{
        val s=sample
        if(corridor==null||s==null||s.datasetSha256!=corridor.datasetSha256||
            wallNow<corridor.timestampMs||wallNow-corridor.timestampMs>90L*86400000L||
            s.elapsedMs<=0||elapsedNow-s.elapsedMs !in 0L..1500L||
            !s.accuracyM.isFinite()||s.accuracyM !in 0.1..12.0||
            !s.forwardProgressMetres.isFinite()||s.forwardProgressMetres<0.0||
            s.edge !in corridor.edges){
            resetEvidence();return null
        }
        val old=previous
        if(old!=null&&s.elapsedMs<=old.elapsedMs)return null
        val oldIndex=if(old==null)-1 else corridor.edges.indexOf(old.edge)
        val index=corridor.edges.indexOf(s.edge)
        val delta=if(old==null)0 else s.elapsedMs-old.elapsedMs
        val confirmed=pending==corridor.id&&old!=null&&old.datasetSha256==s.datasetSha256&&
            delta in 300L..2500L&&oldIndex>=0&&index-oldIndex in 0..1&&
            (if(index==oldIndex)s.forwardProgressMetres-old.forwardProgressMetres in 0.5..(70.0*delta/1000+12.0)
             else s.forwardProgressMetres<=70.0*delta/1000+12.0)
        previous=s;pending=corridor.id
        if(!confirmed||corridor.id in emitted||emitted.size>=1024)return null
        emitted.add(corridor.id)
        return EnforcementNotice(corridor.id,corridor.kind)
    }
}
