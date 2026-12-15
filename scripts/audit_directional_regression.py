"""Diagnostic only: select explicit one-way and two-way control fixtures from pinned public graph."""
import sys, sqlite3, json, pathlib, math
dbpath,output=map(pathlib.Path,sys.argv[1:])
groups={"yes":[], "-1":[], "no":[]}
with sqlite3.connect(dbpath.as_uri()+"?mode=ro",uri=True) as db:
    db.row_factory=sqlite3.Row
    # Public roads near Cortile, in a single RD5 tile. No user GPS or private data.
    rows=db.execute("""SELECT w.id,w.tags_json,e.seq,e.ay,e.ax,e.by,e.bx
        FROM way w JOIN edge e ON e.way_id=w.id
        WHERE w.highway IN ('residential','tertiary','secondary','unclassified')
          AND w.name IS NOT NULL AND e.ay BETWEEN 446500000 AND 449500000
          AND e.by BETWEEN 446500000 AND 449500000
          AND e.ax BETWEEN 108000000 AND 111000000
          AND e.bx BETWEEN 108000000 AND 111000000
        ORDER BY w.id,e.seq""")
    seen=set()
    for r in rows:
        if r["id"] in seen: continue
        t=json.loads(r["tags_json"])
        direction=t.get("oneway")
        direction={"true":"yes","1":"yes","false":"no","0":"no"}.get(direction,direction)
        if direction not in groups or len(groups[direction])>=2: continue
        if t.get("junction") or any(k.startswith(("oneway:","access:","vehicle:","motor_vehicle:","motorcar:","restriction:")) for k in t): continue
        if any(t.get(k,"yes") not in ("yes","designated","permissive") for k in ("access","vehicle","motor_vehicle","motorcar")): continue
        ay,ax,by,bx=(r[k]/1e7 for k in ("ay","ax","by","bx"))
        length=math.hypot((by-ay)*111195,(bx-ax)*111195*math.cos(math.radians((ay+by)/2)))
        if not 120<=length<=800: continue
        groups[direction].append([r["id"],ay,ax,by,bx,direction])
        seen.add(r["id"])
        print("DIRECTION_FIXTURE",r["id"],direction,round(length,1),flush=True)
        if all(len(v)>=2 for v in groups.values()): break
assert all(len(v)==2 for v in groups.values()), "Insufficient independent controls: "+str({k:len(v) for k,v in groups.items()})
output.write_text("\n".join("\t".join(map(str,row)) for v in groups.values() for row in v)+"\n")
