"""Read-only public-road corridor fixture from the already sealed OSM snapshot.
No private journey, no access exception, no data generation/activation."""
import sys, pathlib, hashlib, zipfile, json, sqlite3, math, gzip
from audit_tags import decode_tags
archive, work = map(pathlib.Path, sys.argv[1:])
expected = "a099c9552897b89e6399e6e0254b75aaa8efff73704de96f3a8ea0c82b697f56"
with archive.open("rb") as f:
    assert hashlib.file_digest(f, "sha256").hexdigest() == expected
known = {73851088,108020001,110317420,235193073,422966378,423074299}
bounds = (44.93,10.94,44.98,11.02)
ways = {}
def extract(z, name, path, size, digest, expand=False):
    h = hashlib.sha256(); n = 0
    with z.open(name) as src:
        stream = gzip.GzipFile(fileobj=src) if expand else src
        with path.open("wb") as out:
            for chunk in iter(lambda: stream.read(1024*1024), b""):
                n += len(chunk); assert n <= size
                h.update(chunk); out.write(chunk)
        if expand: stream.close()
    assert n == size and h.hexdigest() == digest
def point(y,x): return (y/1e7,x/1e7)
def distance(a,b):
    return math.hypot((a[0]-b[0])*111195,(a[1]-b[1])*111195*math.cos(math.radians(a[0])))
def along(pts,q):
    lengths = [distance(a,b) for a,b in zip(pts,pts[1:])]
    d = sum(lengths)*q
    for a,b,n in zip(pts,pts[1:],lengths):
        if d <= n and n > 0: return tuple(x+(y-x)*d/n for x,y in zip(a,b))
        d -= n
    return pts[-1]
def eligible(tags):
    # A tag-based candidate, not an assertion of current legal status.
    return (tags.get("highway") in {"residential","living_street","unclassified","tertiary","secondary","primary"}
            or tags.get("highway") in {"service","track"} and tags.get("motorcar") in {"yes","designated","permissive"}) and (
        tags.get("oneway","no") in {"no","false","0"} and not tags.get("junction")
        and all(tags.get(k,"yes") in {"yes","designated","permissive"} for k in ("access","vehicle","motor_vehicle","motorcar"))
        and not any(k.startswith(("oneway:","access:","vehicle:","motor_vehicle:","motorcar:","restriction:")) for k in tags))
with zipfile.ZipFile(archive) as z:
    m=json.loads(z.read("road-shards/manifest.json"))
    rd=json.loads(z.read("rd5/research-manifest.json"))
    assert rd["source"]["sha256"] == m["source_sha256"] == "78943814900fec53086df1ecb7cbea5561572485b09a383ad6987436765dd4af"
    (work/"aligned").mkdir()
    for t in rd["tiles"]:
        extract(z,"rd5/segments/"+t["file"],work/"aligned"/t["file"],t["bytes"],t["sha256"])
    for s in m["shards"]:
        south,west,north,east=s["bounds"]
        if south>bounds[2] or north<bounds[0] or west>bounds[3] or east<bounds[1]: continue
        p=work/"corridor.sqlite"
        extract(z,"road-shards/"+s["key"]+".sqlite.gz",p,s["sqlite_bytes"],s["sqlite_sha256"],True)
        with sqlite3.connect(f"file:{p}?mode=ro",uri=True) as db:
            rows=db.execute("SELECT DISTINCT w.id,w.highway,w.name,w.ref,w.tags_json FROM edge e JOIN way w ON w.id=e.way_id WHERE min(e.ay,e.by)<=? AND max(e.ay,e.by)>=? AND min(e.ax,e.bx)<=? AND max(e.ax,e.bx)>=?",(round(bounds[2]*1e7),round(bounds[0]*1e7),round(bounds[3]*1e7),round(bounds[1]*1e7)))
            for wid,highway,name,ref,t in rows:
                assert wid not in ways
                edges=list(db.execute("SELECT seq,from_node,to_node,ay,ax,by,bx FROM edge WHERE way_id=? ORDER BY seq",(wid,)))
                if not edges: continue
                for a,b in zip(edges,edges[1:]):
                    assert a[2]==b[1] and a[5:7]==b[3:5], wid
                pts=[point(edges[0][3],edges[0][4])]+[point(e[5],e[6]) for e in edges]
                nodes={e[1] for e in edges}|{e[2] for e in edges}
                ways[wid]=(decode_tags(highway,t),name,ref,pts,nodes)
        p.unlink()
assert known <= ways.keys(), sorted(known-ways.keys())
named_nodes=set().union(*(ways[i][4] for i in known))
adjacent={i:w for i,w in ways.items() if i in known or w[4]&named_nodes}
# Include actual shared-node neighbours, not just segments sharing the road name.
candidates=[]
for i,(tags,name,ref,pts,nodes) in sorted(adjacent.items()):
    length=sum(distance(a,b) for a,b in zip(pts,pts[1:]))
    ok=eligible(tags) and length>=40
    print("CORRIDOR_ROAD",json.dumps({"id":i,"name":name,"ref":ref,"tags":tags,"length_m":round(length,1),"shared_nodes":sorted(nodes&named_nodes),"candidate":ok},sort_keys=True),flush=True)
    if ok:candidates.append(i)
assert 108020001 in candidates and 110317420 in candidates
assert len(candidates) <= 100, "Unexpected corridor size; inspect evidence rather than silently omit ways"
targets=[(i,along(ways[i][3],.5)) for i in (108020001,110317420)]
cases=[]
for i in candidates:
    a=along(ways[i][3],.5)
    for j,b in targets:
        if i!=j and distance(a,b)>100:
            cases.append((f"way-{i}-towards-{j}",*a,*b))
assert cases and any(i not in known for i in candidates)
(work/"corridor.tsv").write_text("".join("\t".join(map(str,row))+"\n" for row in cases))
print("CORRIDOR_FIXTURES",len(cases),"candidate_ways",len(candidates),"adjacent_ways",len(adjacent),flush=True)
