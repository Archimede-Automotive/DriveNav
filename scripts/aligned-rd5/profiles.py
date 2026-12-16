#!/usr/bin/env python3
"""Diagnostic profiles identical to existing RD5 audit generator."""
import pathlib, shutil, re, sys
out=pathlib.Path(sys.argv[1])
profile=out
profile.mkdir(parents=True,exist_ok=True)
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
