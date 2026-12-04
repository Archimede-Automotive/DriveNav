"""Fetch pinned SIL OFL glyph assets at build time, never in the app."""
from pathlib import Path
from urllib.request import urlopen
import hashlib

REV="028c18f713baecad011301ff7a69acc39bcc2ae7"
ROOT=f"https://raw.githubusercontent.com/protomaps/basemaps-assets/{REV}/fonts/"
OUT=Path("app/src/main/assets/offline-glyphs")
ASSETS={
 "Noto Sans Regular/0-255.pbf":"7f65901599b368dc8c1d70d5fed9642148db9836",
 "Noto Sans Regular/256-511.pbf":"f0302889321b2fb9f83e13b5df1a9a6b0b10e6f3",
 "Noto Sans Regular/512-767.pbf":"5cde89d339b3cf0be2039f376fe20cadc75e533e",
 "Noto Sans Regular/768-1023.pbf":"a1d0bd9140db88a231ba88991e3d3e2191387448",
 "Noto Sans Regular/8192-8447.pbf":"9d7bcf0e89f0d1605c5b5cc75960f6deac70d18e",
 "Noto Sans Regular/1536-1791.pbf":"49ab28abcdccf2cb0be4dbc3d06ef052dc502696",
 "Noto Sans Regular/1792-2047.pbf":"0db3589c68277a99bc2979fd333104423ed7bda3",
 "Noto Sans Regular/2048-2303.pbf":"d4f9358187231c362f57e40598ce3bf9d1d5fdfa",
 "Noto Sans Regular/64256-64511.pbf":"bb0fcdf4929400f12077114d3ad79e02895b359b",
 "Noto Sans Regular/64512-64767.pbf":"f35d21ea1334a3d510b412bb4e5be8507146e4c1",
 "Noto Sans Regular/64768-65023.pbf":"57cfcf77696dfedf52be5cc3cc9dc32e7f699e38",
 "Noto Sans Regular/65024-65279.pbf":"ea81d7943d70235a5e62cf33b32ce7a9a5d6f49c",
 "OFL.txt":"0c037d104dabb21d9da0cc1af681dcb3e775f7dc",
}
for path, expected in ASSETS.items():
 with urlopen(ROOT+path.replace(" ","%20"),timeout=45) as response:
  data=response.read(1024*1024+1)
 assert len(data)<=1024*1024, "Oversized font asset"
 assert hashlib.sha1(f"blob {len(data)}\0".encode()+data).hexdigest()==expected, "Glyph integrity mismatch"
 dest=OUT/path
 dest.parent.mkdir(parents=True,exist_ok=True)
 dest.write_bytes(data)
