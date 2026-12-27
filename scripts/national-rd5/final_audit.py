"""Final evidence on preserved graph and road shards, not a release approval.
Derive public road fixtures from actual DB edges, count geographic tile coverage
and exercise connections/access without modifying data or relaxing restrictions."""
import pathlib,sys,zipfile,json,hashlib,gzip,sqlite3,math,collections
from audit_tags import decode_tags
archive,out=map(pathlib.Path,sys.argv[1:])
EXPECTED="a099c9552897b89e6399e6e0254b75aaa8efff73704de96f3a8ea0c82b697f56"
with archive.open("rb") as f:assert hashlib.file_digest(f,"sha256").hexdigest()==EXPECTED
out.mkdir(parents=True,exist_ok=False)
(out/"segments").mkdir()
ids={73851088,108020001,110317420,235193073,422966378,423074299}
ways={};near={};tile_count=collections.Counter();edge_count=0;covered=0;cross=0
def tile(y,x):
    y=y//50000000*5;x=x//50000000*5
    return ("E" if x>=0 else "W")+str(abs(x))+("_N" if y>=0 else "_S")+str(abs(y))+".rd5"
def point(y,x):return (y/1e7,x/1e7)
def dist(a,b):return math.hypot((a[0]-b[0])*111195,(a[1]-b[1])*111195*math.cos(math.radians(a[0])))
def validtags(t):
    return t.get("highway") in {"residential","living_street","unclassified","tertiary","secondary","primary"} and t.get("oneway","no") in {"no","0","false"} and not t.get("junction") and all(t.get(k,"yes") in {"yes","permissive","designated"} for k in ("access","vehicle","motor_vehicle","motorcar")) and not any(k.startswith(("oneway:","access:","vehicle:","motor_vehicle:","motorcar:","restriction:")) for k in t)
def extract(z,name,dest,n,h,compressed=False):
    sha=hashlib.sha256();count=0
    with z.open(name) as src:
        stream=gzip.GzipFile(fileobj=src) if compressed else src
        with dest.open("wb") as target:
            for chunk in iter(lambda:stream.read(1024*1024),b""):
                count+=len(chunk);assert count<=n;sha.update(chunk);target.write(chunk)
        if compressed:stream.close()
    assert count==n and sha.hexdigest()==h
def build_geom(edges):
    # Ordered edge chain, node identities and geometry both must match.
    edges=sorted(edges)
    if not edges:return None
    pts=[point(edges[0][3],edges[0][4])]
    for i,e in enumerate(edges):
        if i and (e[1]!=edges[i-1][2] or (e[3],e[4])!=(edges[i-1][5],edges[i-1][6])):return None
        pts.append(point(e[5],e[6]))
    return pts,edges[0][1],edges[-1][2]
def along(pts,f):
    ls=[dist(a,b) for a,b in zip(pts,pts[1:])];d=sum(ls)*f
    for a,b,n in zip(pts,pts[1:],ls):
        if d<=n and n>0:return tuple(x+(y-x)*d/n for x,y in zip(a,b))
        d-=n
    return pts[-1]
with zipfile.ZipFile(archive) as z:
    rd=json.loads(z.read("rd5/research-manifest.json"))
    m=json.loads(z.read("road-shards/manifest.json"))
    assert rd["source"]["sha256"]==m["source_sha256"]=="78943814900fec53086df1ecb7cbea5561572485b09a383ad6987436765dd4af"
    available={s["file"] for s in rd["tiles"]}
    for s in rd["tiles"]:
        extract(z,"rd5/segments/"+s["file"],out/"segments"/s["file"],s["bytes"],s["sha256"])
    seam=None
    for s in m["shards"]:
        f=out/"working.sqlite"
        extract(z,"road-shards/"+s["key"]+".sqlite.gz",f,s["sqlite_bytes"],s["sqlite_sha256"],True)
        with sqlite3.connect(f"file:{f}?mode=ro",uri=True) as db:
            # Full edge-endpoint tile inventory, using floor on signed coordinates.
            # This proves file presence only, not connectivity or legal access.
            for ay,ax,by,bx,n in db.execute("SELECT CAST(floor(ay/50000000.0) AS INTEGER),CAST(floor(ax/50000000.0) AS INTEGER),CAST(floor(by/50000000.0) AS INTEGER),CAST(floor(bx/50000000.0) AS INTEGER),count(*) FROM edge GROUP BY 1,2,3,4"):
                a=tile(ay*50000000,ax*50000000);b=tile(by*50000000,bx*50000000)
                tile_count[a]+=n
                if b!=a:tile_count[b]+=n;cross+=n
                edge_count+=n
                if a in available and b in available:covered+=n
            south,west,north,east=s["bounds"]
            if south<=44.97 and north>=44.93 and west<=11.01 and east>=10.94:
                for wid,highway,t in db.execute("SELECT id,highway,tags_json FROM way WHERE id IN (73851088,108020001,110317420,235193073,422966378,423074299)"):
                    assert wid not in ways
                    geom=build_geom(list(db.execute("SELECT seq,from_node,to_node,ay,ax,by,bx FROM edge WHERE way_id=? ORDER BY seq",(wid,))))
                    assert geom is not None
                    ways[wid]=(decode_tags(highway,t),*geom)
                # Select adjacent public ways using endpoint node IDs; include nearby candidates
                # only, no residential addresses, GPS trace or personal route.
                for wid,highway,t in db.execute("SELECT DISTINCT w.id,w.highway,w.tags_json FROM way w JOIN edge e ON e.way_id=w.id WHERE min(e.ay,e.by)<=449700000 AND max(e.ay,e.by)>=449300000 AND min(e.ax,e.bx)<=110100000 AND max(e.ax,e.bx)>=109400000"):
                    tags=decode_tags(highway,t)
                    if wid in ids or not validtags(tags):continue
                    geom=build_geom(list(db.execute("SELECT seq,from_node,to_node,ay,ax,by,bx FROM edge WHERE way_id=? ORDER BY seq",(wid,))))
                    if geom and sum(dist(a,b) for a,b in zip(geom[0],geom[0][1:]))>=30:near[wid]=(tags,*geom)
            if seam is None and south<45<north:
                rows=db.execute("SELECT e.ay,e.ax,e.by,e.bx,w.highway,w.tags_json FROM edge e JOIN way w ON w.id=e.way_id WHERE ((e.ay<450000000 AND e.by>=450000000) OR (e.by<450000000 AND e.ay>=450000000)) AND abs(e.by-e.ay)>3000 LIMIT 2000")
                for ay,ax,by,bx,highway,t in rows:
                    if validtags(decode_tags(highway,t)) and tile(ay,ax)!=tile(by,bx) and tile(ay,ax) in available and tile(by,bx) in available:
                        a,b=point(ay,ax),point(by,bx)
                        if dist(a,b)>45:
                            seam=(tuple(a[i]+.1*(b[i]-a[i]) for i in range(2)),tuple(a[i]+.9*(b[i]-a[i]) for i in range(2)));break
        f.unlink()
assert edge_count==51737327
print("FINAL_COVERAGE",json.dumps({"edge_count":edge_count,"endpoints_in_existing_tiles":covered,"cross_tile_edges":cross,"missing":{k:v for k,v in tile_count.items() if k not in available},"E15_N45_endpoint_edges":tile_count["E15_N45.rd5"]}),flush=True)
assert set(ways)==ids,("Missing Stoffi roads",set(ways))
for wid,(tags,pts,a,b) in sorted(ways.items()):
    print("STOFFI_TOPOLOGY",wid,a,b,json.dumps(tags,sort_keys=True),flush=True)
restricted=ways[235193073]
assert restricted[0].get("motorcar")=="destination"
cases=[]
def add(name,a,b,kind):
    if dist(a,b)>=15:cases.append((name,*a,*b,kind))
free={k:v for k,v in ways.items() if validtags(v[0])}
assert len(free)==5, ("Expected five previously verified unrestricted ways", sorted(free))
print("STOFFI_FREE_FIXTURES",sorted(free),flush=True)
# Connect real same-name ways sharing an actual endpoint node.
for i,(_,a,af,at) in sorted(free.items()):
    for j,(_,b,bf,bt) in sorted(free.items()):
        if i>=j:continue
        common={af,at}&{bf,bt}
        if len(common)!=1:continue
        n=next(iter(common))
        aa=along(a,.75 if af==n else .25);bb=along(b,.75 if bf==n else .25)
        add("stoffi-connected-"+str(i)+"-"+str(j),aa,bb,"public")
        add("stoffi-connected-reverse-"+str(i)+"-"+str(j),bb,aa,"public")
# Longer local trip across the named road sections: does not assert that every
# part must be used; legal alternatives remain valid.
longest=max(((dist(along(a[1],.5),along(b[1],.5)),i,j,a,b) for i,a in free.items() for j,b in free.items() if i<j),key=lambda x:x[0])
_,i,j,a,b=longest
add("stoffi-long-"+str(i)+"-"+str(j),along(a[1],.5),along(b[1],.5),"public")
add("stoffi-long-reverse",along(b[1],.5),along(a[1],.5),"public")
# Destination access only at a legitimate endpoint; through traffic must not
# enter a restricted section between two ordinary public road endpoints.
adj={**near,**free};_,rp,rf,rt=restricted
def adjacent(n):
    v=[]
    for wid,(_,pts,f,t) in adj.items():
        if n in (f,t):
            q=along(pts,.6 if f==n else .4)
            if dist(q,rp[0] if n==rf else rp[-1])>=25:v.append((wid,q))
    return sorted(v)
a=adjacent(rf);b=adjacent(rt)
print("STOFFI_RESTRICTED_ADJACENCY",len(a),len(b),flush=True)
if a:
    add("stoffi-destination-from-public",a[0][1],along(rp,.5),"destination")
    add("stoffi-departure-to-public",along(rp,.5),a[0][1],"destination")
if b:
    add("stoffi-destination-other-end",b[0][1],along(rp,.5),"destination")
    add("stoffi-departure-other-end",along(rp,.5),b[0][1],"destination")
if a and b:
    add("stoffi-no-through",a[0][1],b[0][1],"through")
    add("stoffi-no-through-reverse",b[0][1],a[0][1],"through")
else:print("STOFFI_THROUGH_UNPROVEN missing eligible adjacent public way",flush=True)
if seam:
    add("rd5-seam",seam[0],seam[1],"public")
    add("rd5-seam-reverse",seam[1],seam[0],"public")
else:print("RD5_SEAM_UNPROVEN",flush=True)
assert len(cases)>=2
(out/"cases.tsv").write_text("".join("\t".join(map(str,c))+"\n" for c in cases))
(out/"restricted.tsv").write_text("235193073\tno\tdisputed\t"+"\t".join(f"{y:.7f},{x:.7f}" for y,x in rp)+"\n")
print("FINAL_FIXTURES",len(cases),flush=True)
