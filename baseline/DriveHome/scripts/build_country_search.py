"""ODbL national search pack, data only; input is a Geofabrik OSM extract.
Node and way tags only. No relation/address interpolation, no inferred house numbers.
Street points and way locations are representative points, not verified entrances.
"""
import argparse
import gzip
import hashlib
import pathlib
import re
import collections
import math
import osmium

CATEGORIES = {
    "supermarket": "supermercato supermercati spesa supermarket",
    "convenience": "alimentari spesa convenience",
    "fuel": "distributore carburante benzina diesel fuel",
    "pharmacy": "farmacia farmacie pharmacy",
    "parking": "parcheggio parcheggi parking",
    "restaurant": "ristorante ristoranti restaurant",
    "cafe": "bar caffe cafe",
    "hotel": "hotel albergo alberghi",
    "car_repair": "officina meccanico car repair",
    "hospital": "ospedale hospital",
}
def clean(value, maxlen):
    return re.sub(r"[\x00-\x1f\x7f]+", " ", value or "").strip()[:maxlen]

def records(tags):
    street = clean(tags.get("addr:street") or tags.get("addr:place"), 180)
    house = clean(tags.get("addr:housenumber"), 60)
    town = clean(tags.get("addr:city") or tags.get("addr:town") or tags.get("addr:village"), 150)
    postcode = clean(tags.get("addr:postcode"), 40)
    address = clean(" ".join(filter(None,[street,house])),240)
    context = clean(", ".join(filter(None,[town,postcode])),500)
    name = clean(tags.get("name") or tags.get("brand"),240)
    category = next((tags.get(key) for key in ("shop","amenity","office","tourism","leisure","healthcare","craft") if tags.get(key)), None)
    if street and house:
        yield ("ADDRESS",address,context,clean(" ".join([street,house,town,postcode]),1400))
    if tags.get("highway") and name and tags.get("highway") not in {"proposed","construction","abandoned","raceway","steps"}:
        yield ("STREET",name,context,clean(" ".join([name,town,postcode]),1400))
    if category and tags.get("access") not in {"private","no"} and (name or category in CATEGORIES):
        aliases = CATEGORIES.get(category,category.replace("_"," "))
        title = name or aliases.split(" ")[0].capitalize()
        info = clean(", ".join(filter(None,[address,town,postcode,category.replace("_"," ")])),500)
        search = clean(" ".join(filter(None,[title,tags.get("brand"),tags.get("name:it"),tags.get("name:fr"),tags.get("name:ar"),aliases,address,town,postcode])),1400)
        yield ("POI",title,info,search)

class Handler(osmium.SimpleHandler):
    def __init__(self,out,code):
        super().__init__()
        self.out=out
        self.code=code
        self.count=0
        self.kinds=collections.Counter()
    def emit(self,tags,lat,lon):
        if not (math.isfinite(lat) and math.isfinite(lon)):
            return
        inside=(35<=lat<=48.5 and 5<=lon<=20) if self.code=="IT" else (20<=lat<=37 and -18<=lon<=0)
        if not inside:
            return
        for kind,name,context,search in records(tags):
            self.out.write(f"{kind}\t{name}\t{context}\t{lat:.6f}\t{lon:.6f}\t{search}\n")
            self.count+=1
            self.kinds[kind]+=1
            if self.count>8000000:
                raise ValueError("Too many rows")
    def node(self,n):
        if n.location.valid():
            self.emit(n.tags,n.location.lat,n.location.lon)
    def way(self,w):
        if not any(w.tags.get(k) for k in ("highway","addr:housenumber","shop","amenity","office","tourism","leisure","healthcare","craft")):
            return
        points=[n.location for n in w.nodes if n.location.valid()]
        if points:
            location=points[len(points)//2]
            self.emit(w.tags,location.lat,location.lon)

def main():
    parser=argparse.ArgumentParser()
    parser.add_argument("country",choices=["IT","MA"])
    parser.add_argument("input",type=pathlib.Path)
    parser.add_argument("output",type=pathlib.Path)
    parser.add_argument("--source-sha",required=True)
    parser.add_argument("--fixture",action="store_true")
    args=parser.parse_args()
    if not re.fullmatch("[0-9a-f]{64}",args.source_sha):
        raise ValueError("Invalid source digest")
    with gzip.open(args.output,"wt",encoding="utf-8",compresslevel=5,newline="\n") as out:
        out.write(f"DRIVEHOME-SEARCH-1\t{args.country}\t{args.source_sha}\n")
        h=Handler(out,args.country)
        h.apply_file(str(args.input),locations=True,idx="flex_mem")
        if not args.fixture and (h.count<10000 or any(h.kinds[k]<100 for k in ("ADDRESS","STREET","POI"))):
            raise ValueError(f"Incomplete extract: {h.kinds}")
        if args.fixture and any(h.kinds[k]<1 for k in ("ADDRESS","STREET","POI")):
            raise ValueError(f"Fixture missing result: {h.kinds}")
        out.write(f"END\t{h.count}\n")
    print(f"{args.country}: {h.count} records; {dict(h.kinds)}")
if __name__=="__main__":
    main()
