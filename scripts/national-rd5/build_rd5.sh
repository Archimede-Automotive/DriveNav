#!/usr/bin/env bash
# Explicit research-only execution, never a production library or installable data pack.
set -euo pipefail
test "$#" -eq 3 || { echo "usage: build_rd5.sh sealed-source.json source.pbf NEW_WORK_DIRECTORY" >&2; exit 2; }
lock=$(realpath "$1")
source=$(realpath "$2")
w=$(realpath -m "$3")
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
java -Xmx6g -Ddeletetmpfiles=true -cp "$cp" btools.mapcreator.PosUnifier "$w/nodes55" "$w/unodes55" "$w/border.dat" "$w/bordernodes.dat" "$w/elevation"
java -Xmx6g -Ddeletetmpfiles=true -cp "$cp" btools.mapcreator.WayLinker "$w/unodes55" "$w/ways55" "$w/bordernodes.dat" "$w/res.dat" "$p/lookups.dat" "$p/all.brf" "$w/segments" rd5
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
mapfile -t tiles < <(find "$w/segments" -type f -name '*.rd5' | sort)
java -cp "$w/classes:app/libs/brouter-core-pinned.jar" CheckRd5 "${tiles[@]}"
python3 - "$lock" "$w" <<'PY'
import hashlib,json,pathlib,sys
lock=json.loads(pathlib.Path(sys.argv[1]).read_text())
w=pathlib.Path(sys.argv[2])
files=[]
for f in sorted((w/"segments").glob("*.rd5")):
    with f.open("rb") as src:sha=hashlib.file_digest(src,"sha256").hexdigest()
    files.append({"file":f.name,"bytes":f.stat().st_size,"sha256":sha})
old={f"E{x}_N{y}.rd5" for x in (5,10,15) for y in (35,40,45)}
m={"status":"RESEARCH_ONLY_NOT_INSTALLABLE","source":lock,"tiles":files,
   "missing_legacy_tiles":sorted(old-{f["file"] for f in files}),
   "elevation":"absent","cross_border_coverage":"unverified","road_database":"not_generated",
   "publication_allowed":False,"license":"ODbL-1.0","attribution":"OpenStreetMap contributors; Geofabrik; BRouter MIT"}
(w/"research-manifest.json").write_text(json.dumps(m,indent=2,sort_keys=True)+"\n")
print("NATIONAL_RESEARCH_MANIFEST",json.dumps(m,sort_keys=True))
PY
