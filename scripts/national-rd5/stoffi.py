"""Select public OSM geometries of Via Stoffi near Quistello / San Giacomo delle Segnate.
Only tests, not production exceptions. Do not equate tags with legal authority."""
import sys,pathlib,xml.etree.ElementTree as ET,math,json
source,out=map(pathlib.Path,sys.argv[1:])
root=ET.parse(source).getroot()
nodes={n.attrib["id"]:(float(n.attrib["lat"]),float(n.attrib["lon"])) for n in root.findall("node")}
rows=[]
for w in root.findall("way"):
    t={a.attrib["k"]:a.attrib["v"] for a in w.findall("tag")}
    if t.get("name","").casefold()!="via stoffi":continue
    pts=[nodes[n.attrib["ref"]] for n in w.findall("nd")]
    if not pts or not any(44.80<=y<=45.10 and 10.80<=x<=11.20 for y,x in pts):continue
    wid=w.attrib["id"]
    print("STOFFI_SOURCE",wid,"version",w.attrib.get("version"),"tags",json.dumps(t,sort_keys=True),"coords",pts,flush=True)
    # No inference for tracks, conditional restrictions or unknown access.
    if t.get("highway") not in {"residential","unclassified","tertiary","secondary","living_street"} or t.get("junction") or any(k.startswith(("oneway:","access:","vehicle:","motor_vehicle:","motorcar:","restriction:")) for k in t) or any(t.get(k,"yes") not in ("yes","designated","permissive") for k in ("access","vehicle","motor_vehicle","motorcar")):
        print("STOFFI_REVIEW_ACCESS",wid,flush=True);continue
    tag=t.get("oneway","no")
    if tag not in ("yes","no","-1"):continue
    length=sum(math.hypot((b[0]-a[0])*111195,(b[1]-a[1])*111195*math.cos(math.radians(a[0]))) for a,b in zip(pts,pts[1:]))
    if length<20:continue
    rows.append([wid,tag,"control"]+[f"{y:.7f},{x:.7f}" for y,x in pts])
if not rows:raise RuntimeError("No unambiguous Via Stoffi sample; inspect source, do not relax restrictions")
out.write_text("\n".join("\t".join(row) for row in rows)+"\n")
print("STOFFI_FIXTURE_COUNT",len(rows),flush=True)
