package com.archimede.drivenav
import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

/** Explicitly selected destinations, not GPS history. Stored locally; backup disabled. */
internal class DestinationShelf(context:Context){
 private val prefs=context.getSharedPreferences("destination_shelf",Context.MODE_PRIVATE)
 private fun encode(p:CityResult)=JSONObject().put("name",p.name.take(200)).put("context",p.context.take(240)).put("lat",p.lat).put("lon",p.lon).put("kind",p.kind.take(30))
 private fun decode(o:JSONObject):CityResult?=runCatching{
  val lat=o.getDouble("lat");val lon=o.getDouble("lon")
  require(lat.isFinite()&&lon.isFinite()&&lat in -90.0..90.0&&lon in -180.0..180.0)
  CityResult(o.getString("name").take(200),o.optString("context").take(240),lat,lon,o.optString("kind").take(30))
 }.getOrNull()
 fun saved(slot:String):CityResult?=runCatching{decode(JSONObject(prefs.getString(slot,"")!!))}.getOrNull()
 fun save(slot:String,p:CityResult){require(slot=="home"||slot=="work"||slot=="parking");prefs.edit().putString(slot,encode(p).toString()).apply()}
 fun remove(slot:String){require(slot=="home"||slot=="work");prefs.edit().remove(slot).apply()}
 fun enabled()=prefs.getBoolean("history_enabled",false)
 fun setEnabled(value:Boolean){val e=prefs.edit().putBoolean("history_enabled",value);if(!value)e.remove("recent");e.apply()}
 fun recent():List<CityResult> = if(!enabled())emptyList()else runCatching{
  val a=JSONArray(prefs.getString("recent","[]"));(0 until minOf(a.length(),12)).mapNotNull{a.optJSONObject(it)?.let(::decode)}
 }.getOrDefault(emptyList())
 fun remember(p:CityResult){if(enabled()){val a=JSONArray();(listOf(p)+recent().filterNot{it.lat==p.lat&&it.lon==p.lon}).take(12).forEach{a.put(encode(it))};prefs.edit().putString("recent",a.toString()).apply()}}
 fun clear(){prefs.edit().remove("recent").apply()}
}
