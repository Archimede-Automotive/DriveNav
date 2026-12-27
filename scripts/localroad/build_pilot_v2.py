#!/usr/bin/env python3
"""Build a research-only v2 regional SQLite archive; no Android installation support.
Canonical policy is the Kotlin CLI; input is public OSM, never device fixes."""
import argparse
import base64
import collections
import functools
import gzip
import hashlib
import json
import math
import pathlib
import shutil
import sqlite3
import subprocess
import tempfile
from audit_osm import eligible, directions, metres
from legacy_v1 import limits

APP_ID = 0x44525244  # DRRD, distinct from DriveHome
SCHEMA = 2
SCALE = 10_000_000  # OSM native coordinate precision
CELL = 50_000
MAX_DB = 1_800_000_000
RULE = "it-art142-2026-12-06-v1"
SNAPSHOT = "https://download.geofabrik.de/europe/italy/nord-est/nord-est-261213.osm.pbf"
SOURCE_HASH = "ae9e9a4739f9089d4499d49e14351409cf8be234b9661c42c2fe5b0e39e70c37"
STAMP = "2026-12-13T21:20:59Z"

SQL = """
CREATE TABLE metadata(key TEXT PRIMARY KEY, value TEXT NOT NULL) WITHOUT ROWID;
CREATE TABLE speed_profile(id INTEGER PRIMARY KEY, tags_json TEXT NOT NULL UNIQUE,
    dry_forward TEXT NOT NULL, dry_backward TEXT NOT NULL,
    unknown_weather_forward TEXT NOT NULL, unknown_weather_backward TEXT NOT NULL);
CREATE TABLE way(id INTEGER PRIMARY KEY, profile INTEGER NOT NULL REFERENCES speed_profile(id),
    highway TEXT NOT NULL, name TEXT, ref TEXT, tags_json TEXT NOT NULL);
CREATE TABLE edge(id INTEGER PRIMARY KEY, way_id INTEGER NOT NULL REFERENCES way(id),
    seq INTEGER NOT NULL, from_node INTEGER NOT NULL, to_node INTEGER NOT NULL,
    ay INTEGER NOT NULL, ax INTEGER NOT NULL, by INTEGER NOT NULL, bx INTEGER NOT NULL);
CREATE TABLE grid(cy INTEGER NOT NULL, cx INTEGER NOT NULL, edge_id INTEGER NOT NULL REFERENCES edge(id),
    PRIMARY KEY(cy,cx,edge_id)) WITHOUT ROWID;
"""
POLICY_BASE = {"highway","junction","oneway","access","vehicle","motor_vehicle","motorcar",
               "maxspeed","source:maxspeed","zone:maxspeed","zone:traffic"}
POLICY_PREFIX = ("maxspeed:","source:maxspeed:","oneway:","access:","vehicle:",
                 "motor_vehicle:","motorcar:","zone:maxspeed:")
WAY_KEYS = {"layer","bridge","tunnel","lanes","junction","surface","service","motorroad",
            "destination","destination:ref","access","vehicle","motor_vehicle","motorcar","oneway"}
WAY_PREFIX = ("lanes:","turn:lanes","destination:","access:","vehicle:","motor_vehicle:",
              "motorcar:","oneway:","restriction:","change:lanes")

def canonical(tags):
    return json.dumps(tags,ensure_ascii=False,sort_keys=True,separators=(",",":"))

def policy_tags(tags):
    return {k:v for k,v in tags.items() if k in POLICY_BASE or k.startswith(POLICY_PREFIX)}

def road_tags(tags):
    return {k:v for k,v in tags.items() if k in WAY_KEYS or k.startswith(WAY_PREFIX)}

def digest(path):
    h = hashlib.sha256()
    with path.open("rb") as f:
        for chunk in iter(lambda:f.read(1024*1024),b""): h.update(chunk)
    return h.hexdigest()

class PolicyProcess:
    def __init__(self, jar):
        self.p = subprocess.Popen(["java","-jar",str(jar),"IT"],stdin=subprocess.PIPE,
            stdout=subprocess.PIPE,text=True,encoding="utf-8",bufsize=1)
    def __enter__(self): return self
    def __exit__(self,typ,val,tb):
        if self.p.stdin: self.p.stdin.close()
        if self.p.stdout: self.p.stdout.close()
        if self.p.wait(timeout=30)!=0 and typ is None:
            raise RuntimeError("Kotlin policy failed")
    @functools.lru_cache(maxsize=8192)
    def resolve(self,raw):
        def enc(s): return base64.b64encode(s.encode("utf-8")).decode("ascii")
        line="\t".join(enc(k)+":"+enc(v) for k,v in json.loads(raw).items())
        self.p.stdin.write(line+"\n")
        self.p.stdin.flush()
        result=tuple(self.p.stdout.readline().rstrip("\n").split("\t"))
        if len(result)!=4: raise RuntimeError("invalid policy response")
        for r in result:
            kind,sep,value=r.partition(":")
            if not sep or kind not in ("UNKNOWN","EXPLICIT_OSM","ENCODED_IMPLICIT"):
                raise RuntimeError("invalid policy token")
            if kind!="UNKNOWN" and (not value.isdigit() or not 5<=int(value)<=150):
                raise RuntimeError("invalid speed")
        return result

def known(result):
    return not result.startswith("UNKNOWN:")

def grid_cells(a,b):
    # Bounding box covers the complete segment; no interpolation/splitting/geometry duplication.
    ay,ax=a; by,bx=b
    if not (-900_000_000<=ay<=900_000_000 and -900_000_000<=by<=900_000_000 and
            -1_800_000_000<=ax<=1_800_000_000 and -1_800_000_000<=bx<=1_800_000_000):
        raise ValueError("invalid coordinates")
    if abs(bx-ax)>1_800_000_000: raise ValueError("antimeridian not supported in IT pilot")
    y0,y1=sorted((ay//CELL,by//CELL)); x0,x1=sorted((ax//CELL,bx//CELL))
    if (y1-y0+1)*(x1-x0+1)>4096: raise ValueError("oversized segment grid")
    for cy in range(y0,y1+1):
        for cx in range(x0,x1+1): yield cy,cx

class Builder:
    def __init__(self,db,resolve):
        self.db=db
        self.resolve=resolve
        db.executescript(f"PRAGMA application_id={APP_ID}; PRAGMA user_version={SCHEMA};"+SQL)
        self.t=collections.Counter()
        self.by_class=collections.defaultdict(collections.Counter)
        self.edge_id=0
        self.edge_batch=[]
        self.grid_batch=[]
    @functools.lru_cache(maxsize=8192)
    def profile(self,raw):
        row=self.db.execute("SELECT id,dry_forward,dry_backward,unknown_weather_forward,unknown_weather_backward FROM speed_profile WHERE tags_json=?",(raw,)).fetchone()
        if row: return row[0],tuple(row[1:])
        result=self.resolve(raw)
        cur=self.db.execute("INSERT INTO speed_profile(tags_json,dry_forward,dry_backward,unknown_weather_forward,unknown_weather_backward) VALUES(?,?,?,?,?)",(raw,*result))
        return cur.lastrowid,result
    def flush(self):
        if self.edge_batch:
            self.db.executemany("INSERT INTO edge VALUES(?,?,?,?,?,?,?,?,?)",self.edge_batch)
            self.db.executemany("INSERT INTO grid VALUES(?,?,?)",self.grid_batch)
            self.edge_batch.clear(); self.grid_batch.clear()
    def way(self,wid,t,points):
        if not eligible(t): return
        profile,results=self.profile(canonical(policy_tags(t)))
        length=0.0; prev=None; count=0; row_inserted=False
        for seq,current in enumerate(points):
            if prev is not None:
                n1,lat1,lon1=prev; n2,lat2,lon2=current
                length+=metres((lat1,lon1),(lat2,lon2))
                a=(round(lat1*SCALE),round(lon1*SCALE)); b=(round(lat2*SCALE),round(lon2*SCALE))
                if a!=b:
                    if not row_inserted:
                        self.db.execute("INSERT INTO way VALUES(?,?,?,?,?,?)",(wid,profile,t["highway"],t.get("name"),t.get("ref"),canonical(road_tags(t))))
                        row_inserted=True
                    self.edge_id+=1; count+=1
                    self.edge_batch.append((self.edge_id,wid,seq-1,n1,n2,*a,*b))
                    for cy,cx in grid_cells(a,b):
                        self.grid_batch.append((cy,cx,self.edge_id))
                    if len(self.edge_batch)>=10000 or len(self.grid_batch)>=50000: self.flush()
            prev=current
        if length<=0: return
        if not row_inserted: raise ValueError("nonzero source geometry vanished")
        old=limits(t); da,db=directions(t)
        mask=(da,db)
        dry=results[:2]; current=results[2:]
        def count_known(res): return sum(d and known(r) for d,r in zip(mask,res))
        def any_kind(res,kind): return any(d and r.startswith(kind+":") for d,r in zip(mask,res))
        values={"ways":1,"metres":length,"edges":count,"direction_metres":length*sum(mask),
            "legacy_any_metres":length*bool(old[0] or old[1]),
            "legacy_any_ways":int(bool(old[0] or old[1])),
            "dry_any_metres":length*bool(count_known(dry)),
            "dry_any_ways":int(bool(count_known(dry))),
            "dry_direction_metres":length*count_known(dry),
            "unknown_weather_any_metres":length*bool(count_known(current)),
            "unknown_weather_direction_metres":length*count_known(current),
            "dry_explicit_metres":length*any_kind(dry,"EXPLICIT_OSM"),
            "dry_implicit_metres":length*any_kind(dry,"ENCODED_IMPLICIT"),
            "new_any_metres":length*(bool(count_known(dry)) and not any(old)),
            "lost_any_metres":length*(not count_known(dry) and any(old))}
        self.t.update(values); self.by_class[t["highway"]].update(values)
        if self.t["ways"]%5000==0:
            self.flush(); self.db.commit()
    def finish(self,metadata):
        self.flush()
        self.db.executemany("INSERT INTO metadata VALUES(?,?)",metadata.items())
        self.db.execute("CREATE UNIQUE INDEX edge_way_seq ON edge(way_id,seq)")
        self.db.commit()
        if self.db.execute("PRAGMA quick_check(1)").fetchone()!=("ok",):
            raise ValueError("database integrity failed")
        if self.db.execute("PRAGMA foreign_key_check").fetchone() is not None:
            raise ValueError("database reference integrity failed")
        t=self.t
        stored=self.db.execute("SELECT count(*) FROM edge").fetchone()[0]
        if stored!=t["edges"] or self.db.execute("SELECT count(*) FROM way").fetchone()[0]!=t["ways"]:
            raise ValueError("row counter mismatch")
        if not t["ways"]: raise ValueError("empty road scope")
        coverage={k:100*t[k]/t["metres"] for k in ("legacy_any_metres","dry_any_metres","unknown_weather_any_metres",
                    "dry_explicit_metres","dry_implicit_metres","new_any_metres","lost_any_metres")}
        coverage["dry_direction_metres"]=100*t["dry_direction_metres"]/t["direction_metres"] if t["direction_metres"] else None
        return {"totals":dict(t),"coverage_percent":coverage,"by_highway":{k:dict(v) for k,v in self.by_class.items()},
                "grid_rows":self.db.execute("SELECT count(*) FROM grid").fetchone()[0],
                "profiles":self.db.execute("SELECT count(*) FROM speed_profile").fetchone()[0]}

def main():
    import osmium
    p=argparse.ArgumentParser()
    p.add_argument("pbf",type=pathlib.Path)
    p.add_argument("policy_jar",type=pathlib.Path)
    p.add_argument("output_directory",type=pathlib.Path)
    a=p.parse_args()
    if digest(a.pbf)!=SOURCE_HASH: raise ValueError("not the exact audited Nord-Est snapshot")
    reader=osmium.io.Reader(str(a.pbf))
    try: stamp=reader.header().get("osmosis_replication_timestamp")
    finally: reader.close()
    if stamp!=STAMP: raise ValueError("unexpected replication timestamp")
    a.output_directory.mkdir(parents=True,exist_ok=False)
    metadata={"schema":str(SCHEMA),"country":"IT","region":"nord-est","source_url":SNAPSHOT,
              "source_sha256":SOURCE_HASH,"source_timestamp":STAMP,"policy":RULE,
              "license":"ODbL-1.0","attribution":"© OpenStreetMap contributors","status":"research-pilot"}
    with tempfile.TemporaryDirectory(dir=a.output_directory) as tmp:
        raw=pathlib.Path(tmp)/"roads.sqlite"
        with sqlite3.connect(raw) as db, PolicyProcess(a.policy_jar) as policy:
            db.execute("PRAGMA foreign_keys=ON")
            db.execute("PRAGMA journal_mode=OFF")
            db.execute("PRAGMA synchronous=OFF")
            db.execute("PRAGMA temp_store=FILE")
            db.execute("PRAGMA cache_size=-32768")
            builder=Builder(db,policy.resolve)
            class Handler(osmium.SimpleHandler):
                def way(self,w):
                    tags=dict(w.tags)
                    if not eligible(tags): return
                    def nodes():
                        for n in w.nodes:
                            if not n.location.valid(): raise ValueError("missing geometry")
                            yield n.ref,n.lat,n.lon
                    builder.way(w.id,tags,nodes())
            Handler().apply_file(str(a.pbf),locations=True,idx="flex_mem")
            report=builder.finish(metadata)
        db.close()
        report.update(metadata,sqlite_bytes=raw.stat().st_size)
        # New pinned source date: record its own denominator; no historical coverage comparison.
        totals=report["totals"]
        if not (0 < totals["ways"] <= totals["edges"] and totals["metres"] > 0 and 0 <= totals["legacy_any_metres"] <= totals["metres"]):
            raise ValueError("invalid geometry totals")
        (a.output_directory/"pilot-report.json").write_text(json.dumps(report,indent=2,sort_keys=True,allow_nan=False)+"\n",encoding="utf-8")
        print(json.dumps({"totals":report["totals"],"coverage_percent":report["coverage_percent"],"sqlite_bytes":report["sqlite_bytes"]},indent=2))
        if raw.stat().st_size>MAX_DB: raise ValueError("pilot exceeds expanded 1.8 GB budget")
        compressed=pathlib.Path(tmp)/"roads.sqlite.gz"
        with raw.open("rb") as src, compressed.open("wb") as file:
            with gzip.GzipFile(filename="",fileobj=file,mode="wb",compresslevel=5,mtime=0) as dst:
                shutil.copyfileobj(src,dst,1024*1024)
        manifest=dict(metadata,sqlite_bytes=raw.stat().st_size,sqlite_sha256=digest(raw),
                      gzip_bytes=compressed.stat().st_size,gzip_sha256=digest(compressed),
                      grid_cell_e7=CELL,coordinate_scale=SCALE)
        (a.output_directory/"manifest.json").write_text(json.dumps(manifest,indent=2,sort_keys=True)+"\n",encoding="utf-8")
        compressed.replace(a.output_directory/"DriveRoad-nord-est-v2-pilot.sqlite.gz")

if __name__=="__main__": main()
