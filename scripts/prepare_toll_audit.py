#!/usr/bin/env python3
"""Extract only requested tiles from original release archives; verify exact manifest bytes."""
import pathlib, json, zipfile, hashlib, shutil, re, sys
root=pathlib.Path(sys.argv[1])
out=pathlib.Path(sys.argv[2])
out.mkdir(parents=True,exist_ok=True)
manifest=json.loads((root/"manifest-library.json").read_text())
wanted={"routing/E10_N40.rd5","routing/E10_N45.rd5"}
files={f["path"]:f for f in manifest["files"] if f["path"] in wanted}
assert set(files)==wanted
for zpath in sorted(root.glob("DriveNav-Italia-*.zip")):
    with zipfile.ZipFile(zpath) as z:
        for path, spec in files.items():
            entry="DriveNav/"+path
            if entry not in z.namelist():
                continue
            info=z.getinfo(entry)
            assert info.file_size==spec["bytes"]
            target=out/pathlib.Path(path).name
            assert not target.exists()
            with z.open(info) as inp,target.open("wb") as dst:
                shutil.copyfileobj(inp,dst,1024*1024)
            with target.open("rb") as f:
                assert hashlib.file_digest(f,"sha256").hexdigest()==spec["sha256"]
            print("verified",path,spec["sha256"])
assert {p.name for p in out.glob("*.rd5")}=={pathlib.Path(p).name for p in wanted}
profile=out.parent/"profiles"
profile.mkdir(exist_ok=True)
assets=pathlib.Path("app/src/main/assets/brouter")
shutil.copyfile(assets/"lookups.dat",profile/"lookups.dat")
raw=(assets/"car-vario.brf").read_text()
for short in ("true","false"):
    for avoid in ("true","false"):
        p=raw
        for key,value in {"avoid_toll":avoid,"avoid_motorways":"false","avoid_unpaved":"false","vmax":"130","turnInstructionMode":"3"}.items():
            pattern=r"(?m)^assign\s+"+key+r"\s*=\s*[^#\r\n]+"
            p,n=re.subn(pattern,"assign "+key+" = "+value+" ",p)
            assert n==1
        p=p.replace("---context:way","assign drivenav_shortest = "+short+"\nassign drivenav_avoid_ferry = false\nassign processUnusedTags = true\nassign turnInstructionRoundabouts = true\n\n---context:way")
        assert "else if is_avoided_motorway then 10" in p
        p=p.replace("else if is_avoided_motorway then 10","else if is_avoided_motorway then 10000\n  else if and drivenav_avoid_ferry route=ferry then 10000")
        (profile/f"route-{short}-{avoid}.brf").write_text(p)
