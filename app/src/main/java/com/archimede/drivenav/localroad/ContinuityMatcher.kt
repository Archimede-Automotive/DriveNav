package com.archimede.drivenav.localroad

import kotlin.math.*

/** Initial experimental matcher, not a calibrated probability or a routing engine.
 * Single worker, only two adjacent observation layers retained in memory. */
fun interface CandidateLookup {
    fun query(fix: GpsFix, radiusM: Double, nowWallMs: Long): CandidateBatch
}
/** A provider must have independently verified turn/access restrictions for this
 * snapshot and directed pair. Missing evidence is UNKNOWN, not permission. */
enum class TurnEvidence { ALLOWED, FORBIDDEN, UNKNOWN }
fun interface TurnEvidenceProvider {
    fun evaluate(from: SegmentCandidate, fromDirection: Direction,
                 to: SegmentCandidate, toDirection: Direction): TurnEvidence
}
enum class MatchStage {
    MATCHED, WARMING_UP, INVALID_FIX, STALE_FIX, LOW_ACCURACY, INSUFFICIENT_MOTION,
    NO_DATA, NO_CANDIDATES, DATA_ERROR, STALE_DATA, OVERFLOW, DISTANCE, DIRECTION,
    DISCONTINUITY, AMBIGUOUS
}
data class ContinuityResult(
    val stage: MatchStage,
    val rawRows: Int = 0,
    val spatialCandidates: Int = 0,
    val directedCandidates: Int = 0,
    val segment: SegmentCandidate? = null,
    val direction: Direction? = null,
    val limit: SpeedLimit? = null
)

/** Conservative directed local beam. No preference for known speed limits, no invented
 * way IDs for v1, no connections based on crossing geometry, no dead reckoning.
 * Thresholds are uncalibrated; this is not ready for a dashboard or navigation UI. */
class ContinuityMatcher(private val lookup: CandidateLookup,
                        private val turns: TurnEvidenceProvider? = null,
                        private val curveAware: Boolean = false) {
    constructor(reader: RegionalRoadReader, turns: TurnEvidenceProvider? = null,
                curveAware: Boolean = false): this(CandidateLookup { fix,radius,wall ->
        reader.query(fix.latitude,fix.longitude,radius,wall)
    }, turns, curveAware)
    private data class XY(val x:Double,val y:Double) {
        operator fun minus(b:XY)=XY(x-b.x,y-b.y)
        operator fun plus(b:XY)=XY(x+b.x,y+b.y)
        operator fun times(t:Double)=XY(x*t,y*t)
        fun norm()=hypot(x,y)
        fun dot(b:XY)=x*b.x+y*b.y
    }
    private data class Hypothesis(val segment:SegmentCandidate,val direction:Direction,
        val fraction:Double,val length:Double,val emission:Double,
        val distanceM:Double=Double.POSITIVE_INFINITY)
    private data class State(val h:Hypothesis,val cost:Double,val streak:Int)
    private var previous: GpsFix?=null
    private var anchor: GpsFix?=null
    private var beam:List<State> = emptyList()
    fun reset() { previous=null; anchor=null; beam=emptyList() }

    private fun xy(origin:GpsFix,lat:Double,lon:Double)=XY(
        (lon-origin.longitude)*111195.0*cos(Math.toRadians(origin.latitude)),
        (lat-origin.latitude)*111195.0)
    private fun validSegment(s:SegmentCandidate):Boolean =
        s.ay.isFinite() && s.ax.isFinite() && s.by.isFinite() && s.bx.isFinite() &&
        s.ay in -90.0..90.0 && s.by in -90.0..90.0 &&
        s.ax in -180.0..180.0 && s.bx in -180.0..180.0 &&
        abs(s.ax-s.bx)<180 && (s.ay!=s.by || s.ax!=s.bx)
    private fun sameEdge(a:SegmentCandidate,b:SegmentCandidate):Boolean =
        a.dataset==b.dataset && a.wayId==b.wayId && a.sequence==b.sequence &&
        a.ay==b.ay && a.ax==b.ax && a.by==b.by && a.bx==b.bx
    private fun start(h:Hypothesis)=if(h.direction==Direction.FORWARD) h.segment.fromNode else h.segment.toNode
    private fun end(h:Hypothesis)=if(h.direction==Direction.FORWARD) h.segment.toNode else h.segment.fromNode
    private fun startPoint(h:Hypothesis)=if(h.direction==Direction.FORWARD)
        Pair(h.segment.ay,h.segment.ax) else Pair(h.segment.by,h.segment.bx)
    private fun endPoint(h:Hypothesis)=if(h.direction==Direction.FORWARD)
        Pair(h.segment.by,h.segment.bx) else Pair(h.segment.ay,h.segment.ax)

    private data class SegmentKey(val dataset:DatasetInfo,val way:Long,val seq:Int)
    private fun key(s:SegmentCandidate):SegmentKey? {
        val way=s.wayId ?: return null
        val seq=s.sequence ?: return null
        return SegmentKey(s.dataset,way,seq)
    }
    private fun skipCount(a:Hypothesis,b:Hypothesis):Int? {
        val x=key(a.segment) ?: return null
        val y=key(b.segment) ?: return null
        if(x.dataset!=y.dataset || x.way!=y.way || a.direction!=b.direction) return null
        val n=(y.seq.toLong()-x.seq.toLong())*if(a.direction==Direction.FORWARD) 1 else -1
        return if(n in 2L..9L) n.toInt()-1 else null
    }
    private fun connector(s:SegmentCandidate,dir:Direction,fix:GpsFix,wall:Long):Hypothesis? {
        if(!s.dataset.isFresh(wall) || !validSegment(s) || s.fromNode==null || s.toNode==null) return null
        val speed=s.limit(dir)
        // Missing speed is not an obstacle to geometry; unresolved access or speed
        // conditions are treated conservatively until access is stored separately.
        if(speed is SpeedLimit.Unknown && speed.reason!=UnknownReason.MISSING_TAG) return null
        val length=(xy(fix,s.by,s.bx)-xy(fix,s.ay,s.ax)).norm()
        if(length<0.01) return null
        return Hypothesis(s,dir,0.0,length,0.0)
    }
    private fun linked(a:Hypothesis,b:Hypothesis):Boolean =
        a.segment.dataset==b.segment.dataset && end(a)!=null && end(a)==start(b) && endPoint(a)==startPoint(b)

    private data class NodeKey(val dataset:DatasetInfo,val node:Long,val point:Pair<Double,Double>)
    private fun startKey(h:Hypothesis)=start(h)?.let{NodeKey(h.segment.dataset,it,startPoint(h))}
    private fun endKey(h:Hypothesis)=end(h)?.let{NodeKey(h.segment.dataset,it,endPoint(h))}
    private fun sequential(a:Hypothesis,b:Hypothesis):Boolean {
        val x=key(a.segment) ?: return false
        val y=key(b.segment) ?: return false
        return x.dataset==y.dataset && x.way==y.way && a.direction==b.direction &&
            y.seq.toLong()-x.seq.toLong()==(if(a.direction==Direction.FORWARD) 1L else -1L)
    }
    private fun permitted(a:Hypothesis,b:Hypothesis):Boolean {
        if(!linked(a,b) || sameEdge(a.segment,b.segment)) return false
        if(sequential(a,b)) return true
        // No real restriction provider exists for the research archive yet.
        return turns?.evaluate(a.segment,a.direction,b.segment,b.direction)==TurnEvidence.ALLOWED
    }
    private class SearchBudget {
        var remaining=4096
        var exhausted=false
        fun spend():Boolean {
            if(remaining<=0){exhausted=true;return false}
            remaining--;return true
        }
    }
    private fun graphEligible(a:Hypothesis,b:Hypothesis):Boolean =
        turns!=null && a.segment.dataset==b.segment.dataset &&
            key(a.segment)!=null && key(b.segment)!=null &&
            !sameEdge(a.segment,b.segment) && !linked(a,b) && skipCount(a,b)==null

    /** Explore only verified directed edges in the bounded local corridor.
     * At most 8 intermediate segments, no repeated segment or U-turn on an edge.
     * Compare total observed distance; if exploration is incomplete, suppress the
     * entire observation instead of treating a truncated search as certainty. */
    private fun networkDistance(a:Hypothesis,b:Hypothesis,base:Double,travel:Double,tolerance:Double,
                                adjacency:Map<NodeKey,List<Hypothesis>>,budget:SearchBudget):Double? {
        if(!graphEligible(a,b)) return null
        val visited=HashSet<SegmentKey>()
        visited.add(requireNotNull(key(a.segment))); visited.add(requireNotNull(key(b.segment)))
        var best:Double?=null
        fun walk(last:Hypothesis,distance:Double,depth:Int) {
            if(distance>travel+tolerance || budget.exhausted) return
            if(!budget.spend()) return
            if(permitted(last,b)) {
                if(abs(distance-travel)<=tolerance &&
                    (best==null || abs(distance-travel)<abs(requireNotNull(best)-travel))) best=distance
                return
            }
            if(depth>=8) return
            for(next in adjacency[endKey(last)].orEmpty()) {
                if(!budget.spend()) return
                val id=key(next.segment) ?: continue
                if(id in visited || !permitted(last,next)) continue
                visited.add(id)
                walk(next,distance+next.length,depth+1)
                visited.remove(id)
                if(budget.exhausted) return
            }
        }
        walk(a,base,0)
        return best
    }

    /** Same directed edge, verified sequential segments, or a bounded local path
     * whose non-sequential turns have explicit external permission evidence. */
    private fun transition(a:Hypothesis,b:Hypothesis,travel:Double,tolerance:Double,
                           graph:Map<SegmentKey,List<SegmentCandidate>>,fix:GpsFix,wall:Long,
                           adjacency:Map<NodeKey,List<Hypothesis>>,budget:SearchBudget):Double? {
        val advance=if(sameEdge(a.segment,b.segment) && a.direction==b.direction) {
            (b.fraction-a.fraction)*b.length
        } else {
            var distance=(1-a.fraction)*a.length+b.fraction*b.length
            val skip=skipCount(a,b)
            if(skip!=null) {
                val k=key(a.segment) ?: return null
                val step=if(a.direction==Direction.FORWARD) 1 else -1
                var last=a
                for(i in 1..skip) {
                    val item=graph[k.copy(seq=k.seq+i*step)]?.singleOrNull() ?: return null
                    val h=connector(item,a.direction,fix,wall) ?: return null
                    if(!permitted(last,h)) return null
                    distance+=h.length
                    if(distance>travel+tolerance) return null
                    last=h
                }
                if(!permitted(last,b)) return null
            } else if(!permitted(a,b)) {
                distance=networkDistance(a,b,distance,travel,tolerance,adjacency,budget) ?: return null
            }
            distance
        }
        if(advance < -tolerance/2 || abs(advance-travel)>tolerance) return null
        return (abs(advance-travel)/tolerance).pow(2)
    }

    fun observe(fix:GpsFix,nowElapsedMs:Long,nowWallMs:Long):ContinuityResult {
        fun fail(stage:MatchStage):ContinuityResult { reset(); return ContinuityResult(stage) }
        if(!fix.isValid() || abs(fix.latitude)>85 || nowWallMs<=0) return fail(MatchStage.INVALID_FIX)
        if(nowElapsedMs<fix.elapsedMs || nowElapsedMs-fix.elapsedMs>3500) return fail(MatchStage.STALE_FIX)
        if(fix.accuracyM>25) return fail(MatchStage.LOW_ACCURACY)
        val last=previous
        if(last!=null && fix.elapsedMs<=last.elapsedMs) return fail(MatchStage.STALE_FIX)
        previous=fix
        if(last==null || fix.elapsedMs-last.elapsedMs>3500) {
            anchor=fix; beam=emptyList(); return ContinuityResult(MatchStage.WARMING_UP)
        }
        val before=anchor ?: last
        if(fix.elapsedMs-before.elapsedMs>8000) {
            anchor=fix; beam=emptyList(); return ContinuityResult(MatchStage.WARMING_UP)
        }
        if(abs(fix.longitude-last.longitude)>180 || abs(fix.longitude-before.longitude)>180) return fail(MatchStage.INVALID_FIX)
        val step=xy(last,fix.latitude,fix.longitude).norm()
        if(step>70*((fix.elapsedMs-last.elapsedMs)/1000.0)+last.accuracyM+fix.accuracyM)
            return fail(MatchStage.DISCONTINUITY)
        val motion=xy(before,fix.latitude,fix.longitude)
        val travel=motion.norm()
        val dt=(fix.elapsedMs-before.elapsedMs)/1000.0
        if(travel>70*dt+before.accuracyM+fix.accuracyM) return fail(MatchStage.DISCONTINUITY)
        if(travel<max(8.0,before.accuracyM+fix.accuracyM)) {
            if(step<2.0) { anchor=fix; beam=emptyList() }
            return ContinuityResult(MatchStage.INSUFFICIENT_MOTION)
        }
        anchor=fix
        val gate=max(12.0,1.5*fix.accuracyM)
        val batch=try { lookup.query(fix,max(25.0,gate+10),nowWallMs) }
            catch(_:Exception) { return fail(MatchStage.DATA_ERROR) }
        fun stop(stage:MatchStage,spatial:Int=0,directed:Int=0):ContinuityResult {
            beam=emptyList()
            return ContinuityResult(stage,batch.rawRows,spatial,directed)
        }
        when(batch.status) {
            CandidateStatus.NO_DATA -> return stop(MatchStage.NO_DATA)
            CandidateStatus.NO_CANDIDATES -> return stop(MatchStage.NO_CANDIDATES)
            CandidateStatus.ERROR -> return stop(MatchStage.DATA_ERROR)
            CandidateStatus.INVALID_FIX -> return stop(MatchStage.INVALID_FIX)
            CandidateStatus.OVERFLOW -> return stop(MatchStage.OVERFLOW)
            CandidateStatus.STALE -> return stop(MatchStage.STALE_DATA)
            CandidateStatus.READY -> Unit
        }
        if(batch.rawRows>4096 || batch.candidates.size>4096) return stop(MatchStage.OVERFLOW)
        if(batch.candidates.isEmpty() || batch.candidates.any{!validSegment(it)}) return stop(MatchStage.DATA_ERROR)
        val hypotheses=ArrayList<Hypothesis>(32)
        var spatial=0
        for(s in batch.candidates) {
            val a=xy(fix,s.ay,s.ax); val b=xy(fix,s.by,s.bx)
            val delta=b-a; val length=delta.norm()
            if(length<0.01) continue
            val fraction=(-a.dot(delta)/(length*length)).coerceIn(0.0,1.0)
            val distance=(a+delta*fraction).norm()
            if(distance>gate) continue
            spatial++
            for(dir in Direction.entries) {
                val limit=s.limit(dir)
                // A stale direction is not known to be allowed. Retain it as a rival,
                // but never expose its old limit.
                if(s.dataset.isFresh(nowWallMs) && s.dataset.format==DatasetFormat.DRIVEROAD_V2_PILOT &&
                    limit==SpeedLimit.Unknown(UnknownReason.DIRECTION)) continue
                val sign=if(dir==Direction.FORWARD) 1.0 else -1.0
                val chordAngle=acos((sign*motion.dot(delta)/(travel*length)).coerceIn(-1.0,1.0))
                val directedFraction=if(dir==Direction.FORWARD) fraction else 1-fraction
                var angle=chordAngle
                // The chord through a tight bend may disagree with the current tangent.
                // Opt-in shadow only: require a verified directed connection from an
                // existing hypothesis, current bearing/speed evidence, and proximity
                // to the shared node. Never infer connectivity from nearby geometry.
                if(angle>Math.toRadians(75.0) && curveAware &&
                    directedFraction*length<=min(10.0,fix.accuracyM+4.0) &&
                    (fix.speedMps?:0.0)>=3.0 && fix.bearingDeg!=null &&
                    s.dataset.isFresh(nowWallMs) && s.dataset.format==DatasetFormat.DRIVEROAD_V2_PILOT) {
                    val bearing=Math.toRadians(fix.bearingDeg)
                    val course=XY(sin(bearing),cos(bearing))
                    val tangent=acos((sign*course.dot(delta)/length).coerceIn(-1.0,1.0))
                    val h=Hypothesis(s,dir,directedFraction,length,0.0,distance)
                    if(tangent<=Math.toRadians(30.0) && beam.any { old ->
                        old.h.segment.dataset.isFresh(nowWallMs) &&
                            (1-old.h.fraction)*old.h.length<=travel+before.accuracyM+fix.accuracyM &&
                            permitted(old.h,h)
                    }) angle=tangent+Math.toRadians(20.0)
                }
                if(angle>Math.toRadians(75.0)) continue
                val cost=(distance/max(4.0,fix.accuracyM)).pow(2)+(angle/Math.toRadians(45.0)).pow(2)
                hypotheses.add(Hypothesis(s,dir,directedFraction,length,cost,distance))
                if(hypotheses.size>32) return stop(MatchStage.OVERFLOW,spatial,hypotheses.size)
            }
        }
        if(spatial==0) return stop(MatchStage.DISTANCE)
        if(hypotheses.isEmpty()) return stop(MatchStage.DIRECTION,spatial)
        val old=beam
        val tolerance=max(15.0,2*(before.accuracyM+fix.accuracyM)+0.3*travel)
        // Only one extra local corridor per observation, never load the whole graph.
        var graph:Map<SegmentKey,List<SegmentCandidate>> = emptyMap()
        if(old.any { s -> hypotheses.any { h -> skipCount(s.h,h)!=null || graphEligible(s.h,h) } }) {
            val radius=travel/2+gate+10
            if(radius<=120) {
                val mid=fix.copy(latitude=(before.latitude+fix.latitude)/2,
                    longitude=(before.longitude+fix.longitude)/2)
                val corridor=try { lookup.query(mid,max(25.0,radius),nowWallMs) }
                    catch(_:Exception) { return stop(MatchStage.DATA_ERROR,spatial,hypotheses.size) }
                if(corridor.status==CandidateStatus.OVERFLOW || corridor.rawRows>4096 ||
                    corridor.candidates.size>256 || corridor.rawRows+batch.rawRows>4096)
                    return stop(MatchStage.OVERFLOW,spatial,hypotheses.size)
                if(corridor.status==CandidateStatus.ERROR || corridor.status==CandidateStatus.INVALID_FIX ||
                    corridor.status==CandidateStatus.NO_DATA)
                    return stop(MatchStage.DATA_ERROR,spatial,hypotheses.size)
                if(corridor.status==CandidateStatus.READY) {
                    if(corridor.candidates.any{!validSegment(it)}) return stop(MatchStage.DATA_ERROR,spatial,hypotheses.size)
                    graph=corridor.candidates.distinct().filter{key(it)!=null}.groupBy{requireNotNull(key(it))}
                }
            }
        }
        val adjacency=if(turns==null) emptyMap() else graph.values.mapNotNull{it.singleOrNull()}
            .flatMap{s->Direction.entries.mapNotNull{connector(s,it,fix,nowWallMs)}}
            .groupBy{requireNotNull(startKey(it))}
        val budget=SearchBudget()
        val next=try { hypotheses.map { h ->
            var best:State?=null
            for(s in old) {
                val t=transition(s.h,h,travel,tolerance,graph,fix,nowWallMs,adjacency,budget) ?: continue
                val current=State(h,h.emission+0.65*s.cost+t,min(8,s.streak+1))
                if(best==null || current.cost<best.cost) best=current
            }
            // Unconnected rivals must still compete. Never drop a new parallel road
            // merely because the previous hypothesis cannot reach it.
            best ?: State(h,h.emission+1.0,1)
        }.sortedBy{it.cost} } catch(_:Exception) {
            return stop(MatchStage.DATA_ERROR,spatial,hypotheses.size)
        }
        if(budget.exhausted) return stop(MatchStage.OVERFLOW,spatial,hypotheses.size)
        beam=next
        val first=next.first()
        fun result(stage:MatchStage)=ContinuityResult(stage,batch.rawRows,spatial,next.size)
        if(first.streak<2) return result(if(old.isEmpty()) MatchStage.WARMING_UP else MatchStage.DISCONTINUITY)
        if(next.drop(1).any{it.cost-first.cost<1.5}) return result(MatchStage.AMBIGUOUS)
        val h=first.h
        if(!h.segment.dataset.isFresh(nowWallMs)) return result(MatchStage.STALE_DATA)
        // Repeated biased GPS fixes are not independent evidence. A rival road
        // inside the reported accuracy radius remains plausible regardless of
        // the accumulated cost margin. Keep the beam but expose no road/limit.
        if(next.drop(1).any{rival ->
            val other=rival.h
            val a=h.segment; val b=other.segment
            val distinct=other.direction!=h.direction || a.dataset!=b.dataset ||
                (if(a.wayId!=null && b.wayId!=null) a.wayId!=b.wayId else !sameEdge(a,b))
            distinct && other.distanceM<=fix.accuracyM
        }) return result(MatchStage.AMBIGUOUS)
        return ContinuityResult(MatchStage.MATCHED,batch.rawRows,spatial,next.size,
            h.segment,h.direction,h.segment.limit(h.direction))
    }
}
