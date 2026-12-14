package com.archimede.drivenav.localroad

import java.util.concurrent.atomic.AtomicReference

/**
 * Worker-owned matcher with a revocable, time-bounded limit publication.
 * Only observe/reset touch the matcher, on the constructing worker. The UI
 * may poll currentLimit or invalidate from any thread. It must not cache
 * the returned value: poll at render time and schedule expiry/clear on loss.
 * No location is stored by this publication layer. No wall-clock inference
 * of movement, dead reckoning, or background timer is performed here.
 */
class LiveRoadLimit(private val matcher:ContinuityMatcher) {
    private val worker=Thread.currentThread()
    private data class Lease(val limit:SpeedLimit.Known,val dataset:DatasetInfo,
        val fixElapsed:Long,val issuedElapsed:Long,val issuedWall:Long)
    private data class Publication(val epoch:Any,val lease:Lease?=null)
    private val published=AtomicReference(Publication(Any()))
    private var workerEpoch=published.get().epoch

    private fun checkWorker(){check(Thread.currentThread()===worker){"matcher requires owner worker"}}

    /** Clear immediately, including while a worker query is in flight.
     * The next worker observation must reacquire, even after a short gap.
     * Call on provider loss, disable, lifecycle stop or archive change. */
    fun invalidate(){published.set(Publication(Any()))}

    /** Latest known limit only, never stale geometry or a guessed value.
     * All clocks supplied by host, elapsed from the same monotonic clock
     * used for GpsFix. A backwards clock or expired dataset revokes the lease.
     * A value is a point-in-time read, not an irrevocable UI token. */
    fun currentLimit(nowElapsedMs:Long,nowWallMs:Long):SpeedLimit.Known?=
        currentSnapshot(nowElapsedMs,nowWallMs)?.limit

    /** Coordinate-free internal snapshot, intended for a future authenticated IPC boundary.
     * Consumers must clear on invalidation/death, re-read each observation and enforce expiry.
     * Not a guarantee of road truth or an independent permission to display indefinitely. */
    fun currentSnapshot(nowElapsedMs:Long,nowWallMs:Long):RoadLimitSnapshot?{
        val state=published.get()
        val lease=state.lease?:return null
        if(nowElapsedMs<lease.issuedElapsed || nowElapsedMs-lease.fixElapsed>3500L ||
            nowWallMs<lease.issuedWall || !lease.dataset.isFresh(nowWallMs)){
            published.compareAndSet(state,Publication(Any()))
            return null
        }
        // If a concurrent invalidation or new observation won, fail closed.
        return if(published.get()===state) RoadLimitSnapshot(lease.limit,lease.dataset.format,
            lease.dataset.region,lease.dataset.timestampMs,lease.fixElapsed,lease.issuedElapsed,
            lease.issuedWall) else null
    }

    /** Worker-only. Return diagnostics, not a persistent display value.
     * Clear the old publication before evaluating a new fix. Invalidation
     * during processing prevents publication even if the lookup succeeds. */
    fun observe(fix:GpsFix,nowElapsedMs:Long,nowWallMs:Long):ContinuityResult{
        checkWorker()
        val started=published.updateAndGet{Publication(it.epoch)}
        if(workerEpoch!==started.epoch){
            matcher.reset()
            workerEpoch=started.epoch
        }
        val result=matcher.observe(fix,nowElapsedMs,nowWallMs)
        val known=result.limit as? SpeedLimit.Known
        val dataset=result.segment?.dataset
        val lease=if(result.stage==MatchStage.MATCHED && known!=null && dataset!=null)
            Lease(known,dataset,fix.elapsedMs,nowElapsedMs,nowWallMs) else null
        if(!published.compareAndSet(started,Publication(started.epoch,lease))){
            matcher.reset()
            return ContinuityResult(MatchStage.STALE_FIX)
        }
        return result
    }

    /** Worker-only. Clear and discard all matcher evidence. */
    fun reset(){checkWorker();invalidate();matcher.reset()}
}
