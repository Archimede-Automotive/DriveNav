"""Pinned public road evidence; no invented restrictions and no user GPS.
Use complete ordered OSM ways for reverse tags and long single-edge controls."""
import sys,sqlite3,pathlib,json,math
dbpath,output=map(pathlib.Path,sys.argv[1:])
def metres(a,b):
    return math.hypot((b[0]-a[0])*111195,(b[1]-a[1])*111195*math.cos(math.radians((a[0]+b[0])/2)))
def point(row,end):
    return (row[end+"y"]/1e7,row[end+"x"]/1e7)
def allowed_tags(t):
    return not t.get("junction") and not any(k.startswith(("oneway:","access:","vehicle:","motor_vehicle:","motorcar:","restriction:")) for k in t) and all(t.get(k,"yes") in ("yes","designated","permissive") for k in ("access","vehicle","motor_vehicle","motorcar"))
fixtures=[]
with sqlite3.connect(dbpath.resolve().as_uri()+"?mode=ro",uri=True) as db:
    db.row_factory=sqlite3.Row
    for wid,direction in ((24961413,"yes"),(28093910,"yes"),(26498352,"no"),(28147584,"no"),(489131455,"-1"),(282668998,"-1"),(457647174,"-1"),(185504890,"no")):
        w=db.execute("SELECT id,name,tags_json FROM way WHERE id=?",(wid,)).fetchone()
        assert w is not None, f"Missing pinned way {wid}"
        t=json.loads(w["tags_json"])
        assert t.get("oneway")==direction and allowed_tags(t), f"Unexpected tags {wid}: {t}"
        edges=db.execute("SELECT * FROM edge WHERE way_id=? ORDER BY seq",(wid,)).fetchall()
        assert edges, f"Missing geometry {wid}"
        if direction=="-1":
            pts=[point(edges[0],"a")]
            prev=edges[0]["from_node"]
            for e in edges:
                assert e["from_node"]==prev and point(e,"a")==pts[-1], f"Discontinuous way {wid}"
                pts.append(point(e,"b"));prev=e["to_node"]
        else:
            e=max(edges,key=lambda r:metres(point(r,"a"),point(r,"b")))
            pts=[point(e,"a"),point(e,"b")]
        length=sum(metres(a,b) for a,b in zip(pts,pts[1:]))
        # Require actual tile coverage; retain very short inverse ways, with explicit inconclusive handling.
        assert all(40.1<=y<=47.9 and 10.1<=x<=14.9 for y,x in pts),f"Outside verified tiles {wid}"
        role="disputed" if wid==185504890 else "control"
        print("PUBLISHED_FIXTURE",wid,direction,role,"edges",len(pts)-1,"metres",round(length,1),flush=True)
        fixtures.append([str(wid),direction,role]+[f"{y:.7f},{x:.7f}" for y,x in pts])
assert len(fixtures)==8
output.write_text("\n".join("\t".join(row) for row in fixtures)+"\n")
