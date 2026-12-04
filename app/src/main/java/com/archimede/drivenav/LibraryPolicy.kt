package com.archimede.drivenav

import java.util.Locale

internal object LibraryPolicy {
 val folders = listOf("maps","routing","cities","search","voices","metadata")
 fun candidate(folder: String, name: String): Boolean {
  val n = name.lowercase(Locale.ROOT)
  return when(folder) {
   "maps" -> n.endsWith(".pmtiles") || n.endsWith(".mbtiles")
   "routing" -> Regex("^[ew][0-9]{1,3}_[ns][0-9]{1,2}\\.rd5$").matches(n)
   "cities" -> Regex("^[a-z]{2}\\.(zip|txt|sqlite)$").matches(n)
   "search" -> n.endsWith(".sqlite.gz") || n.endsWith(".sqlite") || n.endsWith(".tsv.gz")
   "metadata" -> n.endsWith(".json") || n.endsWith(".sha256") || n.endsWith(".txt") || n.endsWith(".tsv")
   else -> false
  }
 }
}
