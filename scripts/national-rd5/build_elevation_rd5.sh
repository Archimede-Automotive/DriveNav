#!/usr/bin/env bash
# Explicit research-only execution, never a production library or installable data pack.
set -euo pipefail
test "$#" -eq 5 || { echo "usage: build_elevation_rd5.sh sealed-source.json source.pbf NEW_WORK_DIRECTORY HGT_DIR DEM_MANIFEST" >&2; exit 2; }
lock=$(realpath "$1")
source=$(realpath "$2")
w=$(realpath -m "$3")
terrain=$(realpath "$4")
dem=$(realpath "$5")
root=$(cd "$(dirname "$0")/../.." && pwd)
cd "$root"
test ! -e "$w"
test -d "$(dirname "$w")"
python3 scripts/national-rd5/source_contract.py verify "$lock" "$source"
PYTHONPATH=scripts/national-rd5 python3 - "$lock" "$(dirname "$w")" <<'PY'
import json,pathlib,sys
from source_contract import resources
p=json.loads(pathlib.Path(sys.argv[1]).read_text())
r=resources(pathlib.Path(sys.argv[2]),p["bytes"])
print("NATIONAL_BUILD_RESOURCES",json.dumps(r))
if not r["eligible"]:raise SystemExit("Resource gate: use adequately provisioned runner")
PY
mkdir -p "$w/classes"
bash scripts/prepare_drivenav_brouter.sh
rev=4d2639af77ea5ed9c30d3e400764eb6f9e8522da
git init -q "$w/upstream"
git -C "$w/upstream" fetch --no-tags --depth=1 https://github.com/abrensch/brouter.git "$rev"
git -C "$w/upstream" checkout -q --detach FETCH_HEAD
test "$(git -C "$w/upstream" rev-parse HEAD)" = "$rev"
python3 scripts/national-rd5/patch_elevation.py "$w/upstream"
python3 - "$dem" "$terrain" <<'PY'
import pathlib,json,hashlib,sys
m=json.loads(pathlib.Path(sys.argv[1]).read_text());d=pathlib.Path(sys.argv[2])
for t in m["tiles"]:
    if t["status"]=="VERIFIED_INPUT":
        p=d/(t["tile"]+".hgt")
        assert p.stat().st_size==1201*1201*2 and hashlib.sha256(p.read_bytes()).hexdigest()==t["sampled_sha256"]
assert any(t["status"]=="VERIFIED_INPUT" for t in m["tiles"])
PY
cat > "$w/pom.xml" <<'POM'
<project xmlns="http://maven.apache.org/POM/4.0.0"><modelVersion>4.0.0</modelVersion><groupId>local.audit</groupId><artifactId>direction</artifactId><version>1</version><dependencies><dependency><groupId>org.openstreetmap.osmosis</groupId><artifactId>osmosis-osm-binary</artifactId><version>0.48.3</version></dependency></dependencies></project>
POM
mvn -B -q -f "$w/pom.xml" org.apache.maven.plugins:maven-dependency-plugin:3.8.1:copy-dependencies -DoutputDirectory="$w/deps"
find "$w/upstream/brouter-map-creator/src/main/java" -name '*.java' -print > "$w/map-sources"
javac --release 11 -cp "app/libs/brouter-core-pinned.jar:$w/deps/*" -d "$w/classes" @"$w/map-sources"
cp="$w/classes:app/libs/brouter-core-pinned.jar:$w/deps/*"
p="$w/upstream/misc/profiles2"
mkdir -p "$w"/{nodes,ways,nodes55,ways55,unodes55,segments,elevation}
java -Xmx6g -Ddeletetmpfiles=true -DavoidMapPolling=true -cp "$cp" btools.mapcreator.OsmFastCutter "$p/lookups.dat" "$w/nodes" "$w/ways" "$w/nodes55" "$w/ways55" "$w/border.dat" "$w/rel.dat" "$w/res.dat" "$p/all.brf" "$p/trekking.brf" "$p/softaccess.brf" "$source"
java -Xmx6g -Ddeletetmpfiles=true -cp "$cp" btools.mapcreator.PosUnifier "$w/nodes55" "$w/unodes55" "$w/border.dat" "$w/bordernodes.dat" "$terrain" | tee "$w/elevation-coverage.log"
java -Xmx6g -Ddeletetmpfiles=false -cp "$cp" btools.mapcreator.WayLinker "$w/unodes55" "$w/ways55" "$w/bordernodes.dat" "$w/res.dat" "$p/lookups.dat" "$p/all.brf" "$w/segments" rd5 2>&1 | tee "$w/waylinker.log"
# Worker exceptions can escape the JVM exit status. Refuse the graph rather than seal it.
if grep -E "Exception in thread|got Exception:|java\\.(io|lang)\\..*Exception" "$w/waylinker.log"; then
  echo "WayLinker worker error: refusing to seal graph" >&2
  exit 1
fi
cat > "$w/CheckRd5.java" <<'JAVA'
import java.io.File;
import btools.mapaccess.PhysicalFile;
public class CheckRd5 {
  public static void main(String[] args) throws Exception {
    if(args.length==0) throw new IllegalArgumentException("No RD5 produced");
    for(String arg:args){
      File file=new File(arg);
      if(file.length()<=1024||PhysicalFile.checkVersionIntegrity(file)!=11)
        throw new IllegalArgumentException("Invalid RD5 "+file.getName());
    }
  }
}
JAVA
javac --release 11 -cp app/libs/brouter-core-pinned.jar -d "$w/classes" "$w/CheckRd5.java"
python3 - "$w" <<'PY'
import pathlib,sys
w=pathlib.Path(sys.argv[1])
expected={f.stem for f in (w/"ways55").glob("*.wt5") if f.stat().st_size>0}
actual={f.stem for f in (w/"segments").glob("*.rd5")}
assert expected and actual==expected, ("RD5 tile inventory mismatch",sorted(expected-actual),sorted(actual-expected))
print("RD5_TILE_INVENTORY_PASS",len(actual))
PY
mapfile -t tiles < <(find "$w/segments" -type f -name '*.rd5' | sort)
java -cp "$w/classes:app/libs/brouter-core-pinned.jar" CheckRd5 "${tiles[@]}"
python3 - "$lock" "$w" "$dem" <<'PY'
import hashlib,json,pathlib,sys,re
lock=json.loads(pathlib.Path(sys.argv[1]).read_text())
w=pathlib.Path(sys.argv[2])
files=[]
for f in sorted((w/"segments").glob("*.rd5")):
    with f.open("rb") as src:sha=hashlib.file_digest(src,"sha256").hexdigest()
    files.append({"file":f.name,"bytes":f.stat().st_size,"sha256":sha})
old={f"E{x}_N{y}.rd5" for x in (5,10,15) for y in (35,40,45)}
coverage=[]
for line in (w/"elevation-coverage.log").read_text().splitlines():
    m=re.fullmatch(r"ELEVATION_NODE_COVERAGE (\S+) total=(\d+) known=(\d+) zero=(\d+)",line)
    if m:coverage.append({"tile":m[1],"nodes":int(m[2]),"known":int(m[3]),"zero":int(m[4])})
assert coverage and sum(c["known"] for c in coverage)>0
assert all(0<=c["zero"]<=c["known"]<=c["nodes"] for c in coverage)
print("ELEVATION_COVERAGE_TOTAL",json.dumps({"nodes":sum(c["nodes"] for c in coverage),"known":sum(c["known"] for c in coverage),"zero":sum(c["zero"] for c in coverage)}),flush=True)
m={"status":"RESEARCH_ONLY_NOT_INSTALLABLE","source":lock,"tiles":files,
   "missing_legacy_tiles":sorted(old-{f["file"] for f in files}),
   "elevation":"HGT_RESEARCH","elevation_manifest_sha256":hashlib.sha256(pathlib.Path(sys.argv[3]).read_bytes()).hexdigest(),"elevation_coverage":coverage,"cross_border_coverage":"unverified","road_database":"reuse exact same source shards; not activated",
   "publication_allowed":False,"license":"ODbL-1.0","attribution":"OpenStreetMap contributors; Geofabrik; BRouter MIT"}
(w/"research-manifest.json").write_text(json.dumps(m,indent=2,sort_keys=True)+"\n")
print("NATIONAL_RESEARCH_MANIFEST",json.dumps(m,sort_keys=True))
PY
