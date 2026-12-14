#!/usr/bin/env python3
"""Aggregate OSM PBF coverage; never uses device coordinates. Legacy scope, not legal driveability."""
import argparse
import collections
import hashlib
import json
import math
from pathlib import Path
from legacy_v1 import MOTOR_ROADS, SUPPORTED, limits, cells, numeric

def eligible(t):
    return t.get("highway") in MOTOR_ROADS or bool(t.get("highway") and any(
        t.get(k) in ("yes", "designated", "permissive") for k in ("motorcar", "motor_vehicle")))

def directions(t):
    v = t.get("oneway", "yes" if t.get("junction") in ("roundabout", "circular") or t.get("highway") == "motorway" else "no")
    if v in ("yes", "1", "true"): return (True, False)
    if v == "-1": return (False, True)
    if v in ("no", "0", "false"): return (True, True)
    return (False, False)

def evidence(t):
    return any(k == "maxspeed" or k == "source:maxspeed" or
               (k.startswith("maxspeed:") and k != "maxspeed:advisory") for k in t)

def flags(t):
    out = set()
    if not evidence(t): out.add("no_speed_evidence")
    if any(k.startswith("maxspeed:") and k not in SUPPORTED for k in t): out.add("unsupported_maxspeed_variant")
    if any(k.startswith("oneway:") or k in ("access:conditional","vehicle:conditional","motor_vehicle:conditional","motorcar:conditional") for k in t): out.add("conditional_access_or_oneway")
    if any(t.get(k) in ("no","private","destination","customers","permit") for k in ("access","vehicle","motor_vehicle","motorcar")): out.add("restricted_access")
    if t.get("highway") not in MOTOR_ROADS: out.add("outside_parser_whitelist")
    if any(k in t and numeric(t[k]) == 0 for k in ("maxspeed","maxspeed:forward","maxspeed:backward","maxspeed:motorcar","maxspeed:motorcar:forward","maxspeed:motorcar:backward","maxspeed:forward:motorcar","maxspeed:backward:motorcar")): out.add("non_numeric_or_out_of_range")
    if any(k in t for k in ("source:maxspeed","maxspeed:type","maxspeed:source")): out.add("source_or_type_tag")
    if any("maxspeed:motorcar" in t and "maxspeed:"+d in t or
           ("maxspeed:motorcar:"+d in t and "maxspeed:"+d+":motorcar" in t and t["maxspeed:motorcar:"+d] != t["maxspeed:"+d+":motorcar"]) for d in ("forward","backward")): out.add("potential_vehicle_direction_conflict")
    if not any(directions(t)): out.add("unknown_oneway")
    return out

def metres(a, b):
    y1,x1,y2,x2 = map(math.radians, (*a,*b))
    h = math.sin((y2-y1)/2)**2 + math.cos(y1)*math.cos(y2)*math.sin((x2-x1)/2)**2
    return 6371008.8 * 2 * math.asin(math.sqrt(max(0,min(1,h))))

class Audit:
    def __init__(self):
        self.totals=collections.Counter()
        self.outcomes=collections.defaultdict(collections.Counter)
        self.flags=collections.defaultdict(collections.Counter)
        self.tags=collections.Counter()
        self.classes=collections.defaultdict(collections.Counter)
    def way(self,t,points):
        if not eligible(t): return
        a,b=limits(t)
        da,db=directions(t)
        n=sum((da,db))
        known=sum((bool(a) and da,bool(b) and db))
        length=0.0
        rows=0
        prev=None
        for p in points:
            if prev is not None:
                length+=metres(prev,p)
                ints=tuple(round(x*1e6) for x in (*prev,*p))
                rows+=sum(1 for _ in cells(*ints,a,b))
            prev=p
        if length<=0:
            self.totals["zero_length_ways"]+=1
            return
        outcome=("all_eligible_known" if n and known==n else "partially_known" if known else
                 "evidence_not_usable" if evidence(t) else "no_evidence")
        values={"ways":1,"metres":length,"eligible_direction_metres":length*n,
                "known_direction_metres":length*known,"any_known_metres":length*bool(a or b),
                "any_known_ways":int(bool(a or b)),"rows":rows,"known_rows":rows*bool(a or b)}
        self.totals.update(values)
        self.outcomes[outcome].update(values)
        self.classes[t.get("highway","")].update(values)
        for flag in flags(t): self.flags[flag].update(values)
        for key in t:
            if key=="maxspeed" or key.startswith("maxspeed:") or key=="source:maxspeed":
                self.tags[key]+=1
    def report(self):
        t=self.totals
        def pct(k,d): return 100*t[k]/t[d] if t[d] else None
        return {"totals":dict(t),"coverage_percent":{"ways_any":pct("any_known_ways","ways"),
                "km_any":pct("any_known_metres","metres"),"direction_km":pct("known_direction_metres","eligible_direction_metres"),
                "legacy_rows":pct("known_rows","rows")},
                "exclusive_outcomes":{k:dict(v) for k,v in self.outcomes.items()},
                "overlapping_flags":{k:dict(v) for k,v in self.flags.items()},
                "tag_way_counts":dict(self.tags),"by_highway":{k:dict(v) for k,v in self.classes.items()}}

def main():
    import osmium
    p=argparse.ArgumentParser()
    p.add_argument("pbf",type=Path)
    p.add_argument("--source-url",default=None)
    args=p.parse_args()
    digest=hashlib.sha256()
    with args.pbf.open("rb") as f:
        for chunk in iter(lambda:f.read(1024*1024),b""): digest.update(chunk)
    reader=osmium.io.Reader(str(args.pbf))
    try: stamp=reader.header().get("osmosis_replication_timestamp")
    finally: reader.close()
    if not stamp: raise ValueError("missing PBF replication timestamp")
    audit=Audit()
    class Handler(osmium.SimpleHandler):
        def way(self,w):
            t=dict(w.tags)
            if not eligible(t): return
            def points():
                for node in w.nodes:
                    if not node.location.valid(): raise ValueError("missing road geometry")
                    yield node.lat,node.lon
            audit.way(t,points())
    Handler().apply_file(str(args.pbf),locations=True,idx="flex_mem")
    result=audit.report()
    if not result["totals"].get("ways"): raise ValueError("empty road scope")
    result.update(source_url=args.source_url,source_timestamp=stamp,source_sha256=digest.hexdigest(),
                  source_bytes=args.pbf.stat().st_size,scope="legacy v1 geometry; includes restricted ways",
                  attribution="© OpenStreetMap contributors",license="ODbL-1.0")
    print(json.dumps(result,indent=2,sort_keys=True,allow_nan=False))

if __name__=="__main__": main()
