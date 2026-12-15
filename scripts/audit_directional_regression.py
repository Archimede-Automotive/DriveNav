"""Diagnostic only: select explicit one-way and two-way control fixtures from pinned public graph."""
import sys, sqlite3, json, pathlib, math
dbpath,output=map(pathlib.Path,sys.argv[1:])
groups={"yes":[], "-1":[], "no":[]}
with sqlite3.connect(dbpath.as_uri()+"?mode=ro",uri=True) as db:
    db.row_factory=sqlite3.Row
    # Keep Cortile controls first; expand only missing categories to both verified tiles.
    # Margin from tile boundaries; no fixture relies on an uninstalled tile.
    seen=set()
    for region, bounds, classes in (
        ("Cortile", (446500000,449500000,108000000,111000000), ("residential","tertiary","secondary","unclassified")),
        ("Nord-Est RD5", (401000000,479000000,101000000,149000000), ("residential","tertiary","secondary","unclassified","primary","living_street")),
    ):
        for wanted in groups:
            if len(groups[wanted])>=2: continue
            aliases={"yes":("yes","true","1"),"no":("no","false","0"),"-1":("-1",)}[wanted]
            ch=",".join("?" for _ in classes)
            th=",".join("?" for _ in aliases)
            y0,y1,x0,x1=bounds
            rows=db.execute(f"""SELECT w.id,w.tags_json,e.seq,e.ay,e.ax,e.by,e.bx
                FROM way w JOIN edge e ON e.way_id=w.id
                WHERE w.highway IN ({ch})
                  AND json_extract(w.tags_json,'$.oneway') IN ({th})
                  AND w.name IS NOT NULL AND e.ay BETWEEN ? AND ?
                  AND e.by BETWEEN ? AND ?
                  AND e.ax BETWEEN ? AND ?
                  AND e.bx BETWEEN ? AND ?
                ORDER BY w.id,e.seq""", (*classes,*aliases,y0,y1,y0,y1,x0,x1,x0,x1))
            for r in rows:
                if r["id"] in seen: continue
                t=json.loads(r["tags_json"])
                if t.get("junction") or any(k.startswith(("oneway:","access:","vehicle:","motor_vehicle:","motorcar:","restriction:")) for k in t): continue
                if any(t.get(k,"yes") not in ("yes","designated","permissive") for k in ("access","vehicle","motor_vehicle","motorcar")): continue
                ay,ax,by,bx=(r[k]/1e7 for k in ("ay","ax","by","bx"))
                length=math.hypot((by-ay)*111195,(bx-ax)*111195*math.cos(math.radians((ay+by)/2)))
                if not 120<=length<=800: continue
                groups[wanted].append([r["id"],ay,ax,by,bx,wanted])
                seen.add(r["id"])
                print("DIRECTION_FIXTURE",r["id"],wanted,round(length,1),region,flush=True)
                if len(groups[wanted])>=2: break
            print("DIRECTION_COVERAGE",region,wanted,len(groups[wanted]),flush=True)
assert all(len(v)==2 for v in groups.values()), "Insufficient independent controls: "+str({k:len(v) for k,v in groups.items()})
output.write_text("\n".join("\t".join(map(str,row)) for v in groups.values() for row in v)+"\n")
