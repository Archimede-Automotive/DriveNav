"""Read-only inventory; no claim that any tag is legal or current."""
import sys,sqlite3,pathlib,json,math,collections
dbpath=pathlib.Path(sys.argv[1]).resolve()
with sqlite3.connect(dbpath.as_uri()+"?mode=ro",uri=True) as db:
    db.row_factory=sqlite3.Row
    for row in db.execute("""SELECT highway, json_extract(tags_json,'$.oneway') AS direction,
        count(*) AS ways FROM way GROUP BY highway,direction ORDER BY highway,direction"""):
        print("DIRECTION_INVENTORY",json.dumps(dict(row)),flush=True)
    stats=collections.Counter()
    classes=collections.Counter()
    longest=[]
    for r in db.execute("""SELECT w.id,w.name,w.highway,w.tags_json,e.ay,e.ax,e.by,e.bx
          FROM way w JOIN edge e ON e.way_id=w.id
          WHERE json_extract(w.tags_json,'$.oneway')='-1' ORDER BY w.id,e.seq"""):
        stats["edges_total"]+=1
        classes[r["highway"]]+=1
        t=json.loads(r["tags_json"])
        ay,ax,by,bx=(r[k]/1e7 for k in ("ay","ax","by","bx"))
        length=math.hypot((by-ay)*111195,(bx-ax)*111195*math.cos(math.radians((ay+by)/2)))
        reasons=[]
        if not r["name"]: reasons.append("unnamed")
        if r["highway"] not in ("residential","tertiary","secondary","unclassified","primary","living_street"): reasons.append("class")
        if not (40.1<=ay<=47.9 and 40.1<=by<=47.9 and 10.1<=ax<=14.9 and 10.1<=bx<=14.9): reasons.append("coverage")
        if t.get("junction") or any(k.startswith(("oneway:","access:","vehicle:","motor_vehicle:","motorcar:","restriction:")) for k in t): reasons.append("complex")
        if any(t.get(k,"yes") not in ("yes","designated","permissive") for k in ("access","vehicle","motor_vehicle","motorcar")): reasons.append("access")
        if not 120<=length<=800: reasons.append("length")
        for reason in reasons: stats["excluded_"+reason]+=1
        if not reasons: stats["eligible"]+=1
        if reasons==["length"]:
            longest.append((round(length,1),r["id"]))
            longest=sorted(longest,reverse=True)[:10]
    print("REVERSE_EDGE_COUNTS",json.dumps(dict(stats),sort_keys=True),flush=True)
    print("REVERSE_CLASSES",json.dumps(dict(classes),sort_keys=True),flush=True)
    print("REVERSE_LENGTH_ONLY_TOP10",json.dumps(longest),flush=True)
