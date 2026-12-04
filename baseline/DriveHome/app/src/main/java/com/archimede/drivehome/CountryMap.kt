package com.archimede.drivehome
internal enum class CountryMap(val id:String,val title:Int,val url:String,val approximateSize:String) {
 ITALY("italy",R.string.country_italy,"https://data.bbbike.org/osm/pmtiles/region/europe/italy/italy.osm.pmtiles-shortbread.zip","1.4 GB"),
 MOROCCO("morocco",R.string.country_morocco,"https://data.bbbike.org/osm/pmtiles/region/africa/morocco/morocco.osm.pmtiles-shortbread.zip","179 MB")
}
