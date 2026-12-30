package com.archimede.drivenav

/** Wire contract with DriveHome, version 1. Documented in docs/DRIVEHOME_INTEGRATION.md.
 * Only add keys within a version; renaming or changing a meaning requires a new version. */
internal object HomeLink{
 const val VERSION=1
 const val ACTION="com.archimede.drivenav.HOME_LINK"
 const val CLIENT_PACKAGE="com.archimede.drivehome"
 const val CLIENT_CERT="a75e87839f49a5def15ae0b6ead62c6c631bba1b4be4d084d48e4422f887ab24"

 const val MSG_HELLO=1
 const val MSG_ATTACH_SURFACE=2
 const val MSG_DETACH_SURFACE=3
 const val MSG_SET_THEME=4
 const val MSG_SET_VISIBLE=5
 const val MSG_GESTURE=6
 const val MSG_BYE=7

 const val MSG_WELCOME=101
 const val MSG_STATE=102
 const val MSG_ERROR=103

 const val INTERVAL_MS=1000L
 const val STALE_MS=3000L
}
