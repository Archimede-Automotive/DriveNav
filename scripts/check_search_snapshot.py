"""Check APK trust anchor and the published package manifest (no binary download)."""
import hashlib, json, pathlib, re, sys
root=pathlib.Path(__file__).resolve().parents[1]
pin=json.loads((root/"docs/data/IT-NORTH-47306287174.json").read_text())
source=(root/"app/src/main/java/com/archimede/drivenav/NorthSearchIndex.kt").read_text()
assert re.search(r'const val BYTES=(\d+)L',source).group(1)==str(pin["sqlite_bytes"])
assert re.search(r'const val RECORDS=(\d+)',source).group(1)==str(pin["records"])
assert re.search(r'const val SHA="([0-9a-f]{64})"',source).group(1)==pin["sqlite_sha256"]
assert sum(pin["kinds"].values())==pin["records"]
raw=pathlib.Path(sys.argv[1]).read_bytes()
assert hashlib.sha256(raw).hexdigest()==pin["manifest_sha256"],"Published manifest differs"
manifest=json.loads(raw)
assert manifest["scope"]=="IT" and manifest["search_scope"]=="IT-NORTH"
entries=[e for e in manifest["files"] if e["path"]=="search/IT-NORTH.sqlite.gz"]
assert len(entries)==1
entry=entries[0]
assert 0<entry["bytes"]<=pin["sqlite_bytes"]+1024*1024
assert re.fullmatch("[0-9a-f]{64}",entry["sha256"])
assert any(e["path"]=="metadata/manifest-IT-NORTH.json" for e in manifest["files"])
print("Search package contract matches",pin["release"],entry["bytes"],entry["sha256"])
