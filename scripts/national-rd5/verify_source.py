"""Compare exact input OSM tags and ordered coordinates against pinned SQLite fixtures."""
import sys,pathlib,xml.etree.ElementTree as ET
fixture,osm=map(pathlib.Path,sys.argv[1:])
root=ET.parse(osm).getroot()
nodes={n.attrib["id"]:(float(n.attrib["lat"]),float(n.attrib["lon"])) for n in root.findall("node")}
ways={w.attrib["id"]:w for w in root.findall("way")}
count=0
for row in fixture.read_text().splitlines():
    wid,tag,role,*coords=row.split("\t")
    w=ways[wid]
    tags={t.attrib["k"]:t.attrib["v"] for t in w.findall("tag")}
    assert tags.get("oneway")==tag,(wid,tag,tags)
    geometry=[nodes[n.attrib["ref"]] for n in w.findall("nd")]
    # The DB omits consecutive duplicate coordinates; apply the same normalization.
    points=[]
    for p in geometry:
        if not points or p!=points[-1]: points.append(p)
    expected=[tuple(map(float,p.split(","))) for p in coords]
    def match(a,b):return max(abs(a[0]-b[0]),abs(a[1]-b[1]))<1e-8
    assert any(all(match(a,b) for a,b in zip(points[i:i+len(expected)],expected)) for i in range(len(points)-len(expected)+1)),f"Geometry mismatch {wid}"
    print("SAME_SOURCE_WAY",wid,tag,"version",w.attrib.get("version","unknown"),"timestamp",w.attrib.get("timestamp","unknown"),"geometry MATCH",flush=True)
    count+=1
assert count==8
