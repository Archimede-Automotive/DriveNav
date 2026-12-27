"""Research-only national cartography: no mutable latest URLs and no implicit source replacement."""
import argparse, datetime as dt, hashlib, json, pathlib, re, shutil, subprocess
URL="https://download.geofabrik.de/europe/italy/italy-261213.osm.pbf"
REV="4d2639af77ea5ed9c30d3e400764eb6f9e8522da"
GIB=1024**3
def digest(path,algorithm):
    h=hashlib.new(algorithm)
    with path.open("rb") as f:
        for chunk in iter(lambda:f.read(1024*1024),b""): h.update(chunk)
    return h.hexdigest()
def resources(path,size):
    mem=int(next(line.split()[1] for line in pathlib.Path("/proc/meminfo").read_text().splitlines() if line.startswith("MemTotal:")))*1024
    free=shutil.disk_usage(path).free
    # Deliberately conservative initial estimate; not a measured national build footprint.
    needed=6*size+8*GIB
    return {"ram_bytes":mem,"free_disk_bytes":free,"required_ram_bytes":12*GIB,
            "estimated_disk_bytes":needed,"eligible":mem>=12*GIB and free>=needed}
def parse_probe(headers,md5text):
    # curl -L -I can include several response blocks; inspect the final status.
    blocks=[b for b in re.split(r"\r?\n\r?\n",headers.strip()) if b.startswith("HTTP/")]
    if not blocks: raise ValueError("Missing HTTP response")
    lines=blocks[-1].splitlines()
    if lines[0].split()[1]!="200": raise ValueError("Source unavailable")
    fields=dict((k.lower(),v.strip()) for k,v in (line.split(":",1) for line in lines[1:] if ":" in line))
    size=int(fields["content-length"])
    if not GIB<=size<=4*GIB: raise ValueError("Unexpected national extract size")
    m=re.fullmatch(r"([0-9a-fA-F]{32})\s+\*?italy-261213\.osm\.pbf\s*",md5text)
    if not m: raise ValueError("Publisher checksum missing or wrong filename")
    return {"schema":1,"source_url":URL,"source_date":"2026-12-13","bytes":size,
            "publisher_md5":m.group(1).lower(),"http_last_modified":fields.get("last-modified"),
            "brouter_revision":REV,"status":"UNSEALED"}
def validate_probe(plan):
    if plan.get("schema")!=1 or plan.get("source_url")!=URL or plan.get("source_date")!="2026-12-13" or plan.get("brouter_revision")!=REV:
        raise ValueError("Unreviewed source identity")
    if type(plan.get("bytes")) is not int or not GIB<=plan["bytes"]<=4*GIB or not re.fullmatch("[0-9a-f]{32}",str(plan.get("publisher_md5",""))):
        raise ValueError("Invalid source size/checksum")
def validate_bytes(path,plan,sealed=True):
    validate_probe(plan)
    if path.stat().st_size!=plan["bytes"]: raise ValueError("Source size mismatch")
    if digest(path,"md5")!=plan["publisher_md5"]: raise ValueError("Source MD5 mismatch")
    sha=digest(path,"sha256")
    if sealed and (plan.get("status")!="SEALED_RESEARCH" or sha!=plan.get("sha256")):
        raise ValueError("Source SHA256 mismatch or not sealed")
    return sha
def timestamp(path):
    stamp=subprocess.check_output(["osmium","fileinfo","--input-format=pbf","-g","header.option.osmosis_replication_timestamp",str(path)],text=True).strip()
    parsed=dt.datetime.fromisoformat(stamp.replace("Z","+00:00"))
    if parsed.tzinfo is None or parsed.date()!=dt.date(2026,12,13): raise ValueError("Unexpected replication timestamp")
    return stamp
def main():
    p=argparse.ArgumentParser()
    sub=p.add_subparsers(dest="cmd",required=True)
    a=sub.add_parser("probe");a.add_argument("headers",type=pathlib.Path);a.add_argument("md5",type=pathlib.Path);a.add_argument("output",type=pathlib.Path)
    for name in ("seal","verify"):
        a=sub.add_parser(name);a.add_argument("plan",type=pathlib.Path);a.add_argument("pbf",type=pathlib.Path)
        if name=="seal":a.add_argument("output",type=pathlib.Path)
    a=p.parse_args()
    if a.cmd=="probe":
        plan=parse_probe(a.headers.read_text(),a.md5.read_text())
        plan["resource_preflight"]=resources(a.output.parent,plan["bytes"])
        a.output.write_text(json.dumps(plan,indent=2,sort_keys=True)+"\n")
        print("NATIONAL_PREFLIGHT",json.dumps(plan,sort_keys=True))
    else:
        plan=json.loads(a.plan.read_text())
        sha=validate_bytes(a.pbf,plan,a.cmd=="verify")
        stamp=timestamp(a.pbf)
        if a.cmd=="seal":
            plan.update(status="SEALED_RESEARCH",sha256=sha,replication_timestamp=stamp)
            a.output.write_text(json.dumps(plan,indent=2,sort_keys=True)+"\n")
        elif stamp!=plan.get("replication_timestamp"):raise ValueError("Timestamp mismatch")
        print("NATIONAL_SOURCE",sha,stamp)
if __name__=="__main__":main()
