package com.archimede.drivenav
data class MapPosition(val zoom:Int,val x:Int,val y:Int)
data class MapInfo(val initial:MapPosition,val minZoom:Int,val maxZoom:Int,val attribution:String,val format:String="pbf",val archive:String="pmtiles",val schema:String="shortbread",val layers:Set<String> = emptySet(),val name:String="",val bytes:Long=0L,val bounds:MapBounds?=null)
