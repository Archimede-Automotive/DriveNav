"""Expanded public POI-only OSM index. Does not change the installed address/street pack.
All coordinates are source representative points, not verified entrances.
"""
import argparse
import collections
import gzip
import hashlib
import json
import math
import pathlib
import sqlite3
import osmium
from build_country_search import CATEGORIES, clean, records as old_records
from preindex_country_search import normalized, digest

CATEGORIES_V2 = {
    **CATEGORIES,
    "post_office": "ufficio postale uffici postali poste post office",
    "post_depot": "centro postale deposito postale post depot",
    "company": "azienda imprese societa ufficio company",
    "industrial": "azienda industria stabilimento fabbrica industrial",
    "works": "azienda fabbrica stabilimento produzione works",
    "warehouse": "magazzino logistica warehouse",
    "commercial": "attivita commerciale commercial",
    "bank": "banca banche bank",
    "atm": "bancomat atm",
    "car_wash": "autolavaggio car wash",
    "charging_station": "ricarica colonnina charging station",
    "toilets": "bagni servizi igienici toilets",
    "clinic": "clinica ambulatorio clinic",
    "doctors": "medico ambulatorio doctors",
}
# Unnamed services are meaningful. Do not invent names or operators for factories,
# companies or generic industrial land.
UNNAMED = set(CATEGORIES) | {"post_office","bank","atm","car_wash","charging_station","toilets","clinic","doctors"}
NAMES = ("name","brand","operator","official_name","alt_name","short_name","loc_name","name:it","name:en","brand:it","operator:it","post_office:brand","post_office:operator")
PRIMARY = ("shop","amenity","office","tourism","leisure","healthcare","craft")

def category(tags):
    if tags.get("amenity")=="post_office":
        return "post_office"
    for key in PRIMARY:
        value=tags.get(key)
        if value and value not in {"no","vacant","disused","abandoned","construction","proposed","yes"}:
            return value
    if tags.get("post_office") in {"yes","post_partner"}:
        return "post_office"
    if tags.get("man_made")=="works":
        return "works"
    if tags.get("industrial") not in (None,"","no") or tags.get("landuse")=="industrial" or tags.get("building")=="industrial":
        return "industrial"
    if tags.get("building") in {"commercial","warehouse"}:
        return tags.get("building")
    return None

def poi(tags):
    cat=category(tags)
    if not cat or tags.get("access") in {"private","no"}:
        return None
    if any(tags.get(k)=="yes" for k in ("disused","abandoned","demolished","construction","proposed")):
        return None
    names=list(dict.fromkeys(clean(tags.get(k),240) for k in NAMES if clean(tags.get(k),240)))
    if not names and cat not in UNNAMED:
        return None
    aliases=CATEGORIES_V2.get(cat,cat.replace("_"," "))
    default={"post_office":"Ufficio postale","charging_station":"Stazione di ricarica","car_wash":"Autolavaggio"}
    title=names[0] if names else default.get(cat,aliases.split()[0].capitalize())
    street=clean(tags.get("addr:street") or tags.get("addr:place"),180)
    house=clean(tags.get("addr:housenumber"),60)
    town=clean(tags.get("addr:city") or tags.get("addr:town") or tags.get("addr:village") or tags.get("is_in:city"),150)
    province=clean(tags.get("addr:province"),70)
    postcode=clean(tags.get("addr:postcode"),40)
    address=clean(" ".join(filter(None,[street,house])),240)
    # Store canonical category in final context field for localized display in the app.
    context=clean(", ".join(dict.fromkeys(filter(None,[address,town,province,postcode,cat.replace("_"," ")]))),500)
    tokens=normalized(" ".join([title,*names,aliases,address,town,province,postcode]))
    if not tokens:
        return None
    return title,context,tokens,cat

class Builder(osmium.SimpleHandler):
    def __init__(self,db):
        super().__init__()
        self.db=db
        self.count=0
        self.rows=[]
        self.fts=[]
        self.stats=collections.Counter()
        self.cats=collections.Counter()
        self.seen=set()
    def flush(self):
        self.db.executemany("INSERT INTO place VALUES(?,?,?,?,?,?)",self.rows)
        self.db.executemany("INSERT INTO place_search(docid,tokens) VALUES(?,?)",self.fts)
        self.db.commit()
        self.rows.clear()
        self.fts.clear()
    def emit(self,tags,lat,lon,source):
        if not (math.isfinite(lat) and math.isfinite(lon) and 35<=lat<=48.5 and 5<=lon<=20):
            return
        old=any(x[0]=="POI" for x in old_records(tags)) if source!="relation" else False
        if old:
            self.stats["old_generator_candidates"]+=1
        data=poi(tags)
        if data is None:
            if old:
                self.stats["old_candidates_excluded"]+=1
            return
        title,context,tokens,cat=data
        lat,lon=round(lat,6),round(lon,6)
        # Exact semantic duplicate only; never merge different addresses or nearby branches.
        key=(title,context,tokens,lat,lon)
        if key in self.seen:
            self.stats["duplicates"]+=1
            return
        self.seen.add(key)
        self.count+=1
        if self.count>3_000_000:
            raise ValueError("POI limit")
        self.stats["accepted"]+=1
        self.stats["accepted_"+source]+=1
        if not old:
            self.stats["new_generator_candidates"]+=1
        if any(tags.get(k) for k in ("operator","official_name","alt_name","short_name","loc_name")):
            self.stats["extra_name_tags"]+=1
        self.cats[cat]+=1
        self.rows.append((self.count,"POI",title,context,lat,lon))
        self.fts.append((self.count,tokens))
        if len(self.rows)>=10000:
            self.flush()
    def node(self,n):
        if n.location.valid():
            self.emit(n.tags,n.location.lat,n.location.lon,"node")
    def way(self,w):
        if not category(w.tags):
            return
        points=[n.location for n in w.nodes if n.location.valid()]
        if points:
            p=points[len(points)//2]
            self.emit(w.tags,p.lat,p.lon,"way")
    def area(self,a):
        # Ways were already handled above. Only relation multipolygons here.
        if a.from_way() or not category(a.tags):
            return
        best=[]
        for ring in a.outer_rings():
            points=[n.location for n in ring if n.location.valid()]
            if len(points)>len(best):
                best=points
        if best:
            p=best[len(best)//2]
            self.emit(a.tags,p.lat,p.lon,"relation")

def build(source,target,manifest,source_manifest):
    if target.exists():
        raise ValueError("Target exists")
    db=sqlite3.connect(target)
    try:
        db.executescript("""
        PRAGMA journal_mode=DELETE;
        CREATE TABLE place(id INTEGER PRIMARY KEY, kind TEXT NOT NULL, name TEXT NOT NULL,
          context TEXT NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL);
        CREATE VIRTUAL TABLE place_search USING fts4(tokens, tokenize=unicode61);
        PRAGMA user_version=1;
        """)
        h=Builder(db)
        h.apply_file(str(source),locations=True,idx="flex_mem")
        h.flush()
        if h.count<10000 or h.cats["post_office"]<100 or h.cats["industrial"]+h.cats["works"]<100:
            raise ValueError("Incomplete regional POI data")
        db.execute("INSERT INTO place_search(place_search) VALUES('optimize')")
        db.commit()
        if db.execute("PRAGMA quick_check").fetchone()[0]!="ok":
            raise ValueError("Integrity check failed")
        if db.execute("SELECT COUNT(*) FROM place").fetchone()[0]!=h.count or db.execute("SELECT COUNT(*) FROM place_search").fetchone()[0]!=h.count:
            raise ValueError("Count mismatch")
        if db.execute("SELECT 1 FROM place_search WHERE place_search MATCH ? LIMIT 1",('"ufficio" "postale"',)).fetchone() is None:
            raise ValueError("Missing postal aliases")
    finally:
        db.close()
    if target.stat().st_size>1024**3:
        raise ValueError("POI index exceeds size bound")
    info={"schema":1,"scope":"IT-NORTH-POI","experimental":True,"records":h.count,
          "counts":dict(h.stats),"categories":dict(h.cats.most_common(100)),
          "sqlite_bytes":target.stat().st_size,"sqlite_sha256":digest(target),
          "source_manifest_sha256":digest(source_manifest)}
    manifest.write_text(json.dumps(info,ensure_ascii=False,indent=2)+"\n",encoding="utf-8")
    print(json.dumps({k:v for k,v in info.items() if k!="categories"},ensure_ascii=False))

if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("source",type=pathlib.Path)
    p.add_argument("target",type=pathlib.Path)
    p.add_argument("manifest",type=pathlib.Path)
    p.add_argument("source_manifest",type=pathlib.Path)
    a=p.parse_args()
    build(a.source,a.target,a.manifest,a.source_manifest)
