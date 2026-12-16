"""Use real adjacent-shard road geometry from the verified draft; no private GPS.
Select a shared OSM node whose ways are assigned to different shards.
Extract only the relevant DB files after verifying the whole ZIP digest."""
import sys,pathlib,zipfile,hashlib,json,gzip,sqlite3,math,shutil
archive,out=map(pathlib.Path,sys.argv[1:])
with archive.open("rb") as f:assert hashlib.file_digest(f,"sha256").hexdigest()=="a099c9552897b89e6399e6e0254b75aaa8efff73704de96f3a8ea0c82b697f56"
out.mkdir(parents=True,exist_ok=False)
with zipfile.ZipFile(archive) as z:
    m=json.loads(z.read("road-shards/manifest.json"))
    assert m["source_sha256"]=="78943814900fec53086df1ecb7cbea5561572485b09a383ad6987436765dd4af"
    shards=m["shards"]; assert len(shards)==78
    def unpack(s):
        p=out/(s["key"]+".sqlite")
        if p.exists():return p
        h=hashlib.sha256();n=0
        with z.open("road-shards/"+s["key"]+".sqlite.gz") as raw,gzip.GzipFile(fileobj=raw) as src,p.open("wb") as dst:
            for chunk in iter(lambda:src.read(1024*1024),b""):
                n+=len(chunk);assert n<=s["sqlite_bytes"];h.update(chunk);dst.write(chunk)
        assert n==s["sqlite_bytes"] and h.hexdigest()==s["sqlite_sha256"]
        return p
    # Prefer the two adjacent Emilia/Lombardia cells; they contain the 45N seam.
    pairs=[("E10_N44","E10_N45"),("E11_N44","E11_N45"),("E9_N44","E9_N45"),("E10_N44","E11_N44")]
    by={s["key"]:s for s in shards}
    fixture=None
    for a,b in pairs:
        if a not in by or b not in by:continue
        pa,pb=unpack(by[a]),unpack(by[b])
        with sqlite3.connect(f"file:{pa}?mode=ro",uri=True) as db:
            db.execute("ATTACH DATABASE ? AS other",(f"file:{pb}?mode=ro",))
            # Small temporary node index, covering both endpoints of ways near the seam.
            # IDs are true OSM node IDs, not inferred from proximity.
            if a.split("_")[0]==b.split("_")[0]:
                condition="(ay BETWEEN 449950000 AND 450050000 OR by BETWEEN 449950000 AND 450050000)"
            else:
                condition="(ax BETWEEN 109950000 AND 110050000 OR bx BETWEEN 109950000 AND 110050000)"
            db.execute(f"CREATE TEMP TABLE n AS SELECT from_node AS id,ay AS y,ax AS x,way_id AS w FROM main.edge WHERE {condition} UNION ALL SELECT to_node,by,bx,way_id FROM main.edge WHERE {condition}")
            db.execute("CREATE INDEX n_id ON n(id)")
            row=db.execute(f"SELECT n.y,n.x,n.w,e.way_id FROM other.edge e JOIN n ON n.id=e.from_node AND n.y=e.ay AND n.x=e.ax WHERE {condition} AND n.w!=e.way_id LIMIT 1").fetchone()
            if row:
                fixture=row;break
    if fixture is None:raise ValueError("No verified boundary fixture")
    y,x,wa,wb=fixture;lat=y/1e7;lon=x/1e7
    dy=30/110000;dx=30/(110000*math.cos(math.radians(abs(lat)+dy)))
    def overlaps(s):
        south,west,north,east=s["bounds"]
        return south<=lat+dy and north>=lat-dy and west<=lon+dx and east>=lon-dx
    selected=[s for s in shards if overlaps(s)]
    assert 2<=len(selected)<=16
    for s in selected:unpack(s)
    (out/"shards.tsv").write_text("".join("\t".join(map(str,[s["key"],s["sqlite_bytes"],s["sqlite_sha256"],*s["bounds"]]))+"\n" for s in selected))
    # Include the entire bounds index in the fixture, but only extract intersecting
    # files. Test must never select an out-of-region file for this query.
    (out/"shards.tsv").write_text("".join("\t".join(map(str,[s["key"],s["sqlite_bytes"],s["sqlite_sha256"],*s["bounds"]]))+"\n" for s in selected))
    (out/"query.properties").write_text(f"source={m['source_sha256']}\ntimestamp={m['source_timestamp']}\nlat={lat}\nlon={lon}\nways={wa},{wb}\n")
    print("NATIONAL_BOUNDARY_FIXTURE",a,b,wa,wb,"shards",len(selected),flush=True)
