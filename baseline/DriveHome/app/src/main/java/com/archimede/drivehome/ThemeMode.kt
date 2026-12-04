package com.archimede.drivehome
enum class ThemeMode { AUTOMATIC, LIGHT, DARK }
fun darkAt(mode: ThemeMode, hour: Int): Boolean = when(mode) {
 ThemeMode.LIGHT -> false
 ThemeMode.DARK -> true
 ThemeMode.AUTOMATIC -> hour < 7 || hour >= 19
}
