"""Public endpoint diagnostics, sealed SQLite shards only; no routing policy changes."""
import gzip, hashlib, json, math, pathlib, sqlite3, sys, zipfile
from audit_tags import decode_tags
archive,w=map(pathlib.Path,sys.argv[1:])
centres={"Pisa":(43.716,10.401),"Lucca":(43.843,10.504)}
def distance(a,b):
    return math.hypot((a[0]-b[0])*111195,(a[1]-b[1])*111195*math.cos(math.radians(a[0])))
def public(t):
    return (t.get("highway") in {"residential","living_street","unclassified","tertiary","secondary","primary"}
            and t.get("oneway","no") in {"no","0","false"} and not t.get("junction")
            and all(t.get(k,"yes") in {"yes","permissive","designated"} for k in ("access","vehicle","motor_vehicle","motorcar"))
            and not any(k.startswith(("oneway:","access:","vehicle:","motor_vehicle:","motorcar:","restriction:")) for k in t))
def project(p,a,b):
    scale=math.cos(math.radians(p[0]))
    x=(b[1]-a[1])*scale;y=b[0]-a[0]
    q=((p[1]-a[1])*scale*x+(p[0]-a[0])*y)/(x*x+y*y) if x*x+y*y else 0
    q=max(.1,min(.9,q))
    return (a[0]+q*(b[0]-a[0]),a[1]+q*(b[1]-a[1]))
hits={k:[] for k in centres}
with archive.open("rb") as f:assert hashlib.file_digest(f,"sha256").hexdigest()=="a099c9552897b89e6399e6e0254b75aaa8efff73704de96f3a8ea0c82b697f56"
with zipfile.ZipFile(archive) as z:
    m=json.loads(z.read("road-shards/manifest.json"))
    assert m["source_sha256"]=="78943814900fec53086df1ecb7cbea5561572485b09a383ad6987436765dd4af"
    for s in m["shards"]:
        south,west,north,east=s["bounds"]
        relevant=[k for k,(y,x) in centres.items() if south<=y+.008 and north>=y-.008 and west<=x+.012 and east>=x-.012]
        if not relevant:continue
        f=w/"endpoint.sqlite"
        with z.open("road-shards/"+s["key"]+".sqlite.gz") as src,gzip.GzipFile(fileobj=src) as gz,f.open("wb") as out:
            h=hashlib.sha256();count=0
            for chunk in iter(lambda:gz.read(1024*1024),b""):
                count+=len(chunk);assert count<=s["sqlite_bytes"];h.update(chunk);out.write(chunk)
        assert count==s["sqlite_bytes"] and h.hexdigest()==s["sqlite_sha256"]
        with sqlite3.connect(f"file:{f}?mode=ro",uri=True) as db:
            for k in relevant:
                y,x=centres[k]
                bounds=(int((y+.008)*1e7),int((y-.008)*1e7),int((x+.012)*1e7),int((x-.012)*1e7))
                for wid,seq,ay,ax,by,bx,highway,t in db.execute("SELECT e.way_id,e.seq,e.ay,e.ax,e.by,e.bx,w.highway,w.tags_json FROM edge e JOIN way w ON w.id=e.way_id WHERE min(e.ay,e.by)<=? AND max(e.ay,e.by)>=? AND min(e.ax,e.bx)<=? AND max(e.ax,e.bx)>=?",bounds):
                    tags=decode_tags(highway,t)
                    a=(ay/1e7,ax/1e7);b=(by/1e7,bx/1e7)
                    if distance(a,b)<4:continue
                    p=project((y,x),a,b);d=distance((y,x),p)
                    if d<=750:hits[k].append((d,wid,seq,p,public(tags),tags))
        f.unlink()
def unique(rows):
    seen=set()
    for r in sorted(rows,key=lambda a:(a[0],a[1],a[2])):
        if r[1] not in seen:
            seen.add(r[1]);yield r
selected={}
for k,rows in hits.items():
    allroads=list(unique(rows));eligible=list(unique(r for r in rows if r[4]))
    print("ENDPOINT_DB_NEAREST",k,json.dumps([{"metres":round(d,2),"way":wid,"point":p,"public_candidate":ok,"tags":tags} for d,wid,seq,p,ok,tags in allroads[:8]],sort_keys=True),flush=True)
    print("ENDPOINT_DB_PUBLIC",k,json.dumps([{"metres":round(d,2),"way":wid,"point":p,"tags":tags} for d,wid,seq,p,ok,tags in eligible[:3]],sort_keys=True),flush=True)
    assert eligible,("No eligible road fixture",k)
    selected[k]=eligible[:3]
rows=[("original-Pisa-Lucca",*centres["Pisa"],*centres["Lucca"])]
# Deterministic nearest eligible ways, independent of routing outcome.
for i,(_,wid,seq,p,ok,tags) in enumerate(selected["Lucca"]):
    rows.append((f"original-start-public-Lucca-{wid}",*centres["Pisa"],*p))
    rows.append((f"public-Pisa-public-Lucca-{wid}",*selected["Pisa"][0][3],*p))
(w/"endpoint-cases.tsv").write_text("".join("\t".join(map(str,row))+"\n" for row in rows))
