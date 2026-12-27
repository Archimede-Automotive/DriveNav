"""Verify the exact successful national research artifact. No publication/activation."""
import pathlib,zipfile,hashlib,json,gzip,re,sys,stat
source,out=map(pathlib.Path,sys.argv[1:])
SHA="78943814900fec53086df1ecb7cbea5561572485b09a383ad6987436765dd4af"
STAMP="2026-12-13T21:20:59Z"
ARCHIVE="a099c9552897b89e6399e6e0254b75aaa8efff73704de96f3a8ea0c82b697f56"
def measure(f,maximum):
    h=hashlib.sha256();size=0
    for b in iter(lambda:f.read(1024*1024),b""):
        size+=len(b)
        if size>maximum:raise ValueError("Exceeded size")
        h.update(b)
    return size,h.hexdigest()
with source.open("rb") as f:assert measure(f,1836374540)==(1836374540,ARCHIVE)
with zipfile.ZipFile(source) as z:
    names=[x.filename for x in z.infolist() if not x.is_dir()]
    assert len(names)==len(set(names)) and len(names)<120
    for x in z.infolist():
        p=pathlib.PurePosixPath(x.filename)
        assert not p.is_absolute() and ".." not in p.parts and "\\" not in x.filename
        assert not stat.S_ISLNK(x.external_attr>>16)
    def read_json(name):
        assert z.getinfo(name).file_size<1024*1024
        return json.loads(z.read(name))
    lock=read_json("sealed.json")
    rd=read_json("rd5/research-manifest.json")
    roads=read_json("road-shards/manifest.json")
    assert lock["sha256"]==SHA and lock["replication_timestamp"]==STAMP and lock["status"]=="SEALED_RESEARCH"
    assert rd["source"]["sha256"]==SHA and rd["source"]["replication_timestamp"]==STAMP
    assert rd["publication_allowed"] is False and rd["status"]=="RESEARCH_ONLY_NOT_INSTALLABLE"
    assert rd["elevation"]=="absent" and rd["missing_legacy_tiles"]==["E15_N45.rd5"]
    assert roads["source_sha256"]==SHA and roads["source_timestamp"]==STAMP and roads["status"]=="RESEARCH_ONLY_NOT_INSTALLABLE"
    expected={"sealed.json","rd5/research-manifest.json","road-shards/manifest.json","fixtures.tsv","stoffi.tsv"}
    files=[]
    for tile in rd["tiles"]:
        assert re.fullmatch(r"[EW][0-9]{1,3}_[NS][0-9]{1,2}\.rd5",tile["file"])
        path="rd5/segments/"+tile["file"]
        assert path not in expected
        expected.add(path)
        with z.open(path) as f:assert measure(f,tile["bytes"])==(tile["bytes"],tile["sha256"])
        files.append({"path":path,"bytes":tile["bytes"],"sha256":tile["sha256"]})
    for s in roads["shards"]:
        assert re.fullmatch(r"[EW][0-9]{1,3}_[NS][0-9]{1,2}",s["key"])
        path="road-shards/"+s["key"]+".sqlite.gz"
        assert path not in expected
        expected.add(path)
        with z.open(path) as f:assert measure(f,s["gzip_bytes"])==(s["gzip_bytes"],s["gzip_sha256"])
        with z.open(path) as raw:
            with gzip.GzipFile(fileobj=raw) as f:assert measure(f,s["sqlite_bytes"])==(s["sqlite_bytes"],s["sqlite_sha256"])
        files.append({"path":path,"bytes":s["gzip_bytes"],"sha256":s["gzip_sha256"]})
    assert set(names)==expected,(set(names)-expected,expected-set(names))
    assert len(rd["tiles"])==14 and len(roads["shards"])==78
    assert sum(s["ways"] for s in roads["shards"])==5223026
    assert sum(s["edges"] for s in roads["shards"])==51737327
    result={"status":"RESEARCH_ONLY_NOT_INSTALLABLE","source_sha256":SHA,"source_timestamp":STAMP,
            "original_run":49739067693,"artifact_id":16978375581,"archive_sha256":ARCHIVE,
            "archive_bytes":1836374540,"rd5":rd["tiles"],"shards":roads["shards"],
            "activation_allowed":False,"blockers":["elevation","cross_border_coverage","missing_legacy_tile","Morbidina","physical_replay","reader_integration"],
            "license":"ODbL-1.0","attribution":"OpenStreetMap contributors; Geofabrik; BRouter MIT"}
    out.write_text(json.dumps(result,indent=2,sort_keys=True)+"\n")
    print("PRESERVATION_VERIFIED",len(rd["tiles"]),len(roads["shards"]),len(files),SHA,flush=True)
