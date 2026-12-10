package com.archimede.roadreport

import android.content.ComponentName
import android.content.Context
import android.content.pm.PackageManager
import android.location.Location
import android.os.Build
import android.os.IBinder
import android.os.Looper
import android.os.Parcel
import android.os.SystemClock
import java.security.MessageDigest
import java.util.UUID

/** Candidate client building blocks only; no binding, microphone, or collection is initiated here. */
internal data class FrozenRoadPoint private constructor(
    val requestId:String, val activationElapsed:Long, val latitude:Double, val longitude:Double,
    val accuracy:Double, val fixElapsed:Long, val bearing:Double?, val speedMps:Double?
){
    companion object{
        @Suppress("DEPRECATION")
        fun capture(location:Location,activationElapsed:Long=SystemClock.elapsedRealtime()):FrozenRoadPoint?{
            val fix=location.elapsedRealtimeNanos/1_000_000L
            if(location.isFromMockProvider||!location.hasAccuracy()||!location.accuracy.isFinite()||
                location.accuracy<=0f||location.accuracy>25f||
                !location.latitude.isFinite()||location.latitude !in -90.0..90.0||
                !location.longitude.isFinite()||location.longitude !in -180.0..180.0||
                fix<=0||activationElapsed<fix||activationElapsed-fix>1500L)return null
            val bearing=location.bearing.toDouble().takeIf{location.hasBearing()&&
                location.hasBearingAccuracy()&&location.bearingAccuracyDegrees.isFinite()&&
                location.bearingAccuracyDegrees in 0f..30f&&it.isFinite()&&it>=0&&it<360}
            val speed=location.speed.toDouble().takeIf{location.hasSpeed()&&it.isFinite()&&it>=0}
            return FrozenRoadPoint(UUID.randomUUID().toString(),activationElapsed,location.latitude,
                location.longitude,location.accuracy.toDouble(),fix,bearing,speed)
        }
    }
}

internal object RoadReportWire{
    const val PROVIDER="com.archimede.driveroad"
    private const val SERVICE="com.archimede.driveroad.manager.RoadReportService"
    private const val DESCRIPTOR="com.archimede.driveroad.report.v1"
    private const val PIN="0f7daad9a95d79d39996d4b9764f83d43a06aea0ab29066c0314436041ca25b5"
    val component=ComponentName(PROVIDER,SERVICE)
    enum class Result{ SAVED, REJECTED, BUSY, UNAVAILABLE, UNCERTAIN }
    /** Must be checked before explicit binding and again on the worker before a report. */
    @Suppress("DEPRECATION")
    fun verifiedProvider(context:Context):Boolean=try{
        val pm=context.packageManager
        val p=pm.getPackageInfo(PROVIDER,if(Build.VERSION.SDK_INT>=28)
            PackageManager.GET_SIGNING_CERTIFICATES else PackageManager.GET_SIGNATURES)
        val uid=p.applicationInfo?.uid
        val signers=if(Build.VERSION.SDK_INT>=28)p.signingInfo?.apkContentsSigners else p.signatures
        val digests=signers?.map{
            MessageDigest.getInstance("SHA-256").digest(it.toByteArray()).joinToString(""){b->"%02x".format(b.toInt() and 255)}
        }
        val service=pm.getServiceInfo(component,0)
        uid!=null&&p.sharedUserId==null&&pm.getPackagesForUid(uid)?.toSet()==setOf(PROVIDER)&&
            digests==listOf(PIN)&&service.packageName==PROVIDER&&service.applicationInfo.uid==uid&&
            service.enabled&&service.exported
    }catch(_:Exception){false}

    /** The binder must be obtained by explicit bindService to component after verifiedProvider,
     * and connectedComponent must be the actual ServiceConnection callback identity.
     * Call once on a worker; never log point or raw speech. No automatic retry.
     */
    fun submit(context:Context,connectedComponent:ComponentName,binder:IBinder,
        point:FrozenRoadPoint,command:VoiceRoadCommand):Result{
        check(Looper.myLooper()!=Looper.getMainLooper())
        val now=SystemClock.elapsedRealtime()
        if(now<point.activationElapsed||now-point.activationElapsed>10000L)return Result.REJECTED
        if(connectedComponent!=component||!verifiedProvider(context))return Result.UNAVAILABLE
        val data=Parcel.obtain();val reply=Parcel.obtain()
        return try{
            if(binder.interfaceDescriptor!=DESCRIPTOR)return Result.UNAVAILABLE
            data.writeInterfaceToken(DESCRIPTOR)
            data.writeInt(1);data.writeString(point.requestId);data.writeInt(command.kind.wire)
            data.writeInt(command.limitKmh?:-1);data.writeLong(point.activationElapsed)
            data.writeDouble(point.latitude);data.writeDouble(point.longitude);data.writeDouble(point.accuracy)
            data.writeLong(point.fixElapsed);data.writeDouble(point.bearing?:Double.NaN)
            data.writeDouble(point.speedMps?:Double.NaN)
            if(!binder.transact(IBinder.FIRST_CALL_TRANSACTION,data,reply,0))return Result.UNCERTAIN
            reply.readException()
            when(reply.readInt()){
                1->Result.SAVED
                0->Result.REJECTED
                2->Result.BUSY
                else->Result.UNCERTAIN
            }
        }catch(_:Exception){Result.UNCERTAIN}finally{data.recycle();reply.recycle()}
    }
}
