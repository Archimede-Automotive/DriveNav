#!/usr/bin/env python3
"""Extract ordinary traffic signal nodes from a public OSM PBF, not enforcement cameras."""
import argparse
import csv
import hashlib
import pathlib
import tempfile
import os
import datetime as dt

def eligible(tags):
    return tags.get("highway") == "traffic_signals" and tags.get("traffic_signals") not in {"no", "disused", "abandoned", "construction", "proposed"}

def build(pbf, output, expected):
    import osmium
    pbf, output = pathlib.Path(pbf), pathlib.Path(output)
    if output.exists():
        raise FileExistsError(output)
    h = hashlib.sha256()
    with pbf.open("rb") as f:
        for chunk in iter(lambda: f.read(1024*1024), b""):
            h.update(chunk)
    if h.hexdigest() != expected:
        raise ValueError("PBF checksum")
    reader = osmium.io.Reader(str(pbf))
    try:
        stamp = reader.header().get("osmosis_replication_timestamp")
    finally:
        reader.close()
    parsed = dt.datetime.fromisoformat(stamp.replace("Z","+00:00"))
    if parsed.tzinfo is None or parsed > dt.datetime.now(dt.timezone.utc):
        raise ValueError("source timestamp")
    fd, name = tempfile.mkstemp(prefix=".signals-", dir=output.parent)
    try:
        with os.fdopen(fd,"w",encoding="utf-8",newline="") as out:
            w = csv.writer(out,lineterminator="\n")
            w.writerow(["DRIVE_SIGNAL_V1",expected,parsed.isoformat().replace("+00:00","Z")])
            w.writerow(["id","latitude","longitude"])
            class Handler(osmium.SimpleHandler):
                count=0
                def node(self,n):
                    if not eligible(dict(n.tags)):
                        return
                    if not n.location.valid() or not -85 <= n.location.lat <= 85:
                        return
                    self.count += 1
                    if self.count > 1_000_000:
                        raise ValueError("too many signals")
                    w.writerow([n.id, f"{n.location.lat:.7f}", f"{n.location.lon:.7f}"])
            handler=Handler()
            handler.apply_file(str(pbf))
            if handler.count == 0:
                raise ValueError("empty signals")
        if pathlib.Path(name).stat().st_size>24*1024*1024:
            raise ValueError("size")
        os.link(name,output)
        print(f"signals={handler.count} source={stamp} sha256={expected}")
    finally:
        pathlib.Path(name).unlink(missing_ok=True)

if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("pbf")
    p.add_argument("output")
    p.add_argument("--source-sha256",required=True)
    a=p.parse_args()
    build(a.pbf,a.output,a.source_sha256)
