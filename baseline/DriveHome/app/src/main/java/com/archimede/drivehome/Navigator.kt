package com.archimede.drivehome

private val supportedNavigators = setOf("com.google.android.apps.maps","com.waze","com.tomtom.gplay.navapp","com.tomtom.gplay.navapp.nds","com.tomtom.speedcams.android.map","com.here.app.maps","net.osmand","net.osmand.plus","com.sygic.aura","app.organicmaps","app.organicmaps.web")
fun isNavigator(packageName:String):Boolean = packageName in supportedNavigators
