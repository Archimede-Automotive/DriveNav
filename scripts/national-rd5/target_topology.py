"""Read-only topology evidence for the single unresolved Lucca road. No permission inference."""
import gzip,hashlib,json,math,pathlib,sqlite3,sys,zipfile
from audit_tags import decode_tags
archive,w=map(pathlib.Path,sys.argv[1:])
target=972227789
expected="a099c9552897b89e6399e6e0254b75aaa8efff73704de96f3a8ea0c82b697f56"
with archive.open("rb") as f:assert hashlib.file_digest(f,"sha256").hexdigest()==expected
def unpack(z,s):
    p=w/"topology.sqlite"
    with z.open("road-shards/"+s["key"]+".sqlite.gz") as src,gzip.GzipFile(fileobj=src) as gz,p.open("wb") as out:
        h=hashlib.sha256();n=0
        for b in iter(lambda:gz.read(1024*1024),b""):
            n+=len(b);assert n<=s["sqlite_bytes"];h.update(b);out.write(b)
    assert n==s["sqlite_bytes"] and h.hexdigest()==s["sqlite_sha256"]
    return p
def point(y,x):return (y/1e7,x/1e7)
def distance(a,b):return math.hypot((a[0]-b[0])*111195,(a[1]-b[1])*111195*math.cos(math.radians(a[0])))
def along(pts,q):
    lengths=[distance(a,b) for a,b in zip(pts,pts[1:])];d=sum(lengths)*q
    for a,b,n in zip(pts,pts[1:],lengths):
        if d<=n and n>0:return tuple(x+(y-x)*d/n for x,y in zip(a,b))
        d-=n
    return pts[-1]
with zipfile.ZipFile(archive) as z:
    m=json.loads(z.read("road-shards/manifest.json"))
    assert m["source_sha256"]=="78943814900fec53086df1ecb7cbea5561572485b09a383ad6987436765dd4af"
    rd=json.loads(z.read("rd5/research-manifest.json"))
    assert rd["source"]["sha256"]==m["source_sha256"]
    (w/"old").mkdir(exist_ok=True)
    for t in rd["tiles"]:
        b=z.read("rd5/segments/"+t["file"])
        assert len(b)==t["bytes"] and hashlib.sha256(b).hexdigest()==t["sha256"]
        (w/"old"/t["file"]).write_bytes(b)
    # First find the exact complete way, then search every shard whose actual extent
    # intersects its geometry. A geographic tile key alone is insufficient.
    near=[s for s in m["shards"] if s["bounds"][0]<=43.845 and s["bounds"][2]>=43.836 and s["bounds"][1]<=10.506 and s["bounds"][3]>=10.496]
    edges=[];meta=None
    for s in near:
        p=unpack(z,s)
        with sqlite3.connect(f"file:{p}?mode=ro",uri=True) as db:
            row=db.execute("SELECT highway,name,ref,tags_json FROM way WHERE id=?",(target,)).fetchone()
            if row:
                assert meta is None
                meta={"name":row[1],"ref":row[2],"tags":decode_tags(row[0],row[3]),"shard":s["key"]}
                edges=list(db.execute("SELECT seq,from_node,to_node,ay,ax,by,bx FROM edge WHERE way_id=? ORDER BY seq",(target,)))
        p.unlink()
    assert meta is not None and edges
    pts=[point(edges[0][3],edges[0][4])]
    for i,e in enumerate(edges):
        if i:assert e[1]==edges[i-1][2] and e[3:5]==edges[i-1][5:7]
        pts.append(point(e[5],e[6]))
    nodes={e[1] for e in edges}|{e[2] for e in edges}
    assert len(nodes)<5000
    print("TARGET_WAY",json.dumps({"id":target,**meta,"nodes":len(nodes),"length_m":sum(distance(a,b) for a,b in zip(pts,pts[1:])),"geometry":pts},sort_keys=True),flush=True)
    ymin=min(p[0] for p in pts);ymax=max(p[0] for p in pts);xmin=min(p[1] for p in pts);xmax=max(p[1] for p in pts)
    adjacent={}
    for s in m["shards"]:
        south,west,north,east=s["bounds"]
        if south>ymax or north<ymin or west>xmax or east<xmin:continue
        p=unpack(z,s)
        with sqlite3.connect(f"file:{p}?mode=ro",uri=True) as db:
            for wid,fn,tn,h,name,t in db.execute("SELECT e.way_id,e.from_node,e.to_node,w.highway,w.name,w.tags_json FROM edge e JOIN way w ON w.id=e.way_id WHERE e.way_id<>? AND min(e.ay,e.by)<=? AND max(e.ay,e.by)>=? AND min(e.ax,e.bx)<=? AND max(e.ax,e.bx)>=?",(target,math.ceil(ymax*1e7),math.floor(ymin*1e7),math.ceil(xmax*1e7),math.floor(xmin*1e7))):
                common=nodes.intersection((fn,tn))
                if common:
                    a=adjacent.setdefault(wid,{"name":name,"tags":decode_tags(h,t),"shared_nodes":set()})
                    a["shared_nodes"].update(common)
        p.unlink()
    for wid,a in sorted(adjacent.items()):
        print("TARGET_ADJACENCY",json.dumps({"id":wid,**a,"shared_nodes":sorted(a["shared_nodes"])},sort_keys=True),flush=True)
    print("TARGET_ADJACENCY_COUNT",len(adjacent),flush=True)
    a,b=along(pts,.2),along(pts,.8)
    q=(43.840143839999996,10.50080919)
    rows=[("local-forward",*a,*b),("local-reverse",*b,*a),("local-to-original",*a,*q),("known-road-to-target",43.83964036,10.5031994,*q),("target-to-known-road",*q,43.83964036,10.5031994)]
    (w/"target-cases.tsv").write_text("".join("\t".join(map(str,row))+"\n" for row in rows))
