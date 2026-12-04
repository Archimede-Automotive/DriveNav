package com.archimede.drivenav
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.location.Location
import org.json.JSONObject
import org.json.JSONArray
import kotlin.math.*

internal fun pointGeoJson(lat:Double,lon:Double,direction:Double?=null):String =
 JSONObject().put("type","Feature").put("geometry",JSONObject().put("type","Point").put("coordinates",JSONArray().put(lon).put(lat))).put("properties",JSONObject().apply{if(direction!=null)put("bearing",(direction+360.0)%360.0)}).toString()

internal fun destinationBitmap():Bitmap {
 val bitmap=Bitmap.createBitmap(40,52,Bitmap.Config.ARGB_8888)
 bitmap.density=android.util.DisplayMetrics.DENSITY_DEFAULT
 val canvas=Canvas(bitmap)
 val path=Path().apply {moveTo(20f,50f);cubicTo(16f,39f,3f,29f,3f,19f);cubicTo(3f,-3f,37f,-3f,37f,19f);cubicTo(37f,29f,24f,39f,20f,50f);close()}
 val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {color=android.graphics.Color.rgb(211,46,62);style=Paint.Style.FILL}
 canvas.drawPath(path,paint)
 paint.color=android.graphics.Color.WHITE;paint.style=Paint.Style.STROKE;paint.strokeWidth=2f
 canvas.drawPath(path,paint)
 paint.style=Paint.Style.FILL
 canvas.drawCircle(20f,18f,6f,paint)
 return bitmap
}

internal fun accuracyGeoJson(location:Location?):String {
 if(location==null || !location.hasAccuracy())return "{\"type\":\"FeatureCollection\",\"features\":[]}"
 val radius=location.accuracy.toDouble()/6371000.0
 val latitude=Math.toRadians(location.latitude)
 val longitude=Math.toRadians(location.longitude)
 val ring=JSONArray()
 for(i in 0..48) {
  val theta=2*PI*(i%48)/48
  val lat=asin((sin(latitude)*cos(radius)+cos(latitude)*sin(radius)*cos(theta)).coerceIn(-1.0,1.0))
  val lon=longitude+atan2(sin(theta)*sin(radius)*cos(latitude),cos(radius)-sin(latitude)*sin(lat))
  ring.put(JSONArray().put(Math.toDegrees(lon)).put(Math.toDegrees(lat)))
 }
 return JSONObject().put("type","Feature").put("properties",JSONObject()).put("geometry",JSONObject().put("type","Polygon").put("coordinates",JSONArray().put(ring))).toString()
}

internal fun directionBitmap():Bitmap {
 val bitmap=Bitmap.createBitmap(48,48,Bitmap.Config.ARGB_8888)
 bitmap.density=android.util.DisplayMetrics.DENSITY_DEFAULT
 val canvas=Canvas(bitmap)
 val path=Path().apply {moveTo(24f,4f);lineTo(42f,42f);lineTo(24f,33f);lineTo(6f,42f);close()}
 val paint=Paint(Paint.ANTI_ALIAS_FLAG).apply {color=android.graphics.Color.rgb(36,121,219);style=Paint.Style.FILL}
 canvas.drawPath(path,paint)
 paint.color=android.graphics.Color.WHITE;paint.style=Paint.Style.STROKE;paint.strokeWidth=3f;paint.strokeJoin=Paint.Join.ROUND
 canvas.drawPath(path,paint)
 return bitmap
}


