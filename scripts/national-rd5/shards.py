"""Build research-only SQLite shards from the exact sealed national PBF.
Whole ways remain intact, including segments across shard boundaries.
No app reader or catalogue is changed."""
import sys,pathlib,sqlite3,json,gzip,shutil,hashlib,math,contextlib
import osmium
sys.path.insert(0,str(pathlib.Path(__file__).resolve().parents[1]/"localroad"))
from build_pilot_v2 import Builder,PolicyProcess,eligible,MAX_DB,RULE,SCHEMA,CELL,SCALE,digest
from source_contract import validate_bytes,timestamp

def shard_key(lat,lon):
    x=math.floor(lon);y=math.floor(lat)
    return ("E" if x>=0 else "W")+str(abs(x))+("_N" if y>=0 else "_S")+str(abs(y))

def main():
    lock,source,jar,out=map(pathlib.Path,sys.argv[1:])
    plan=json.loads(lock.read_text())
    validate_bytes(source,plan,True)
    if timestamp(source)!=plan["replication_timestamp"]:raise ValueError("Source timestamp mismatch")
    out.mkdir(parents=True,exist_ok=False)
    manifest={"status":"RESEARCH_ONLY_NOT_INSTALLABLE","source_sha256":plan["sha256"],
              "source_timestamp":plan["replication_timestamp"],"policy":RULE,
              "assignment":"whole way by first node one-degree cell; extent can cross cell boundaries",
              "shards":[],"license":"ODbL-1.0"}
    builders={};bounds={}
    with contextlib.ExitStack() as stack:
        policy=stack.enter_context(PolicyProcess(jar))
        class Handler(osmium.SimpleHandler):
            def way(self,w):
                t=dict(w.tags)
                if not eligible(t):return
                pts=[]
                for n in w.nodes:
                    if not n.location.valid():raise ValueError("Missing geometry")
                    pts.append((n.ref,n.lat,n.lon))
                if len(pts)<2:return
                key=shard_key(pts[0][1],pts[0][2])
                if key not in builders:
                    if len(builders)>=128:raise ValueError("Too many shards")
                    db=sqlite3.connect(out/(key+".sqlite"))
                    stack.callback(db.close)
                    db.execute("PRAGMA foreign_keys=ON")
                    db.execute("PRAGMA journal_mode=OFF")
                    db.execute("PRAGMA synchronous=OFF")
                    db.execute("PRAGMA temp_store=FILE")
                    db.execute("PRAGMA cache_size=-4096")
                    builders[key]=Builder(db,policy.resolve)
                    bounds[key]=[90.,180.,-90.,-180.]
                b=bounds[key]
                for _,y,x in pts:
                    b[0]=min(b[0],y);b[1]=min(b[1],x);b[2]=max(b[2],y);b[3]=max(b[3],x)
                builders[key].way(w.id,t,pts)
        Handler().apply_file(str(source),locations=True,idx="flex_mem")
        for key,builder in sorted(builders.items()):
            meta={"schema":str(SCHEMA),"country":"IT","region":key,"source_url":plan["source_url"],
                  "source_sha256":plan["sha256"],"source_timestamp":plan["replication_timestamp"],
                  "policy":RULE,"license":"ODbL-1.0","attribution":"© OpenStreetMap contributors","status":"research-national-shard"}
            report=builder.finish(meta)
            raw=out/(key+".sqlite")
            size=raw.stat().st_size
            if size>MAX_DB:raise ValueError("Shard exceeds current archive budget: "+key)
            packed=out/(key+".sqlite.gz")
            with raw.open("rb") as src,packed.open("wb") as file:
                with gzip.GzipFile(filename="",fileobj=file,mode="wb",compresslevel=5,mtime=0) as dst:shutil.copyfileobj(src,dst,1024*1024)
            entry={"key":key,"bounds":bounds[key],"sqlite_bytes":size,"sqlite_sha256":digest(raw),
                   "gzip_bytes":packed.stat().st_size,"gzip_sha256":digest(packed),
                   "ways":report["totals"]["ways"],"edges":report["totals"]["edges"]}
            with gzip.open(packed,"rb") as f:assert hashlib.file_digest(f,"sha256").hexdigest()==entry["sqlite_sha256"]
            manifest["shards"].append(entry)
            print("NATIONAL_ROAD_SHARD",json.dumps(entry,sort_keys=True),flush=True)
            raw.unlink()
    assert manifest["shards"]
    (out/"manifest.json").write_text(json.dumps(manifest,indent=2,sort_keys=True)+"\n")
    print("NATIONAL_ROADS_COMPLETE",len(manifest["shards"]),sum(x["ways"] for x in manifest["shards"]),flush=True)
if __name__=="__main__":main()
