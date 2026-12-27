"""Legacy comparison only. Exact functions from DriveHome main 0054df47ae2ec188520e4aafae14835bb432b354, scripts/build_road_limits.py. Do not change semantics."""
import math
import re
CELL = 5000
APP_ID = 1145588813
REGIONS = ("nord-ovest", "nord-est", "centro", "sud", "isole", "italy")
MOTOR_ROADS = set("motorway motorway_link trunk trunk_link primary primary_link secondary secondary_link tertiary tertiary_link unclassified residential living_street service track road busway escape".split())
# Unknown maxspeed variants (lanes, conditional, variable, vehicle, weather...) may change the limit.
SUPPORTED = {"maxspeed", "maxspeed:forward", "maxspeed:backward",
             "maxspeed:motorcar", "maxspeed:motorcar:forward", "maxspeed:motorcar:backward",
             "maxspeed:forward:motorcar", "maxspeed:backward:motorcar",
             "maxspeed:type", "maxspeed:source", "maxspeed:advisory"}
def numeric(value):
    m = re.fullmatch(r"([0-9]{1,3})(?:\s*(km/h|kph|mph))?", (value or "").strip().lower())
    if not m:
        return 0
    n = int(m[1])
    if m[2] == "mph":
        n = math.floor(n * 1.609344 + 0.5)
    return n if 5 <= n <= 150 else 0

def limits(t):
    if any((k.startswith("maxspeed:") and k not in SUPPORTED) or
           k.startswith("oneway:") or k in ("access:conditional", "vehicle:conditional", "motor_vehicle:conditional", "motorcar:conditional")
           for k in t):
        return 0, 0
    if t.get("highway") not in MOTOR_ROADS:
        return 0, 0
    if any(t.get(k) in ("no", "private", "destination", "customers", "permit") for k in ("access", "vehicle", "motor_vehicle", "motorcar")):
        return 0, 0
    general = t.get("maxspeed:motorcar", t.get("maxspeed"))
    def direction(d):
        keys = (f"maxspeed:motorcar:{d}", f"maxspeed:{d}:motorcar")
        if all(k in t for k in keys) and t[keys[0]] != t[keys[1]]:
            return 0
        for k in keys:
            if k in t:
                return numeric(t[k])
        if "maxspeed:motorcar" in t and f"maxspeed:{d}" in t:
            return 0 # conflicting general vehicle vs directional restriction
        return numeric(t.get(f"maxspeed:{d}", general))
    a, b = direction("forward"), direction("backward")
    oneway = t.get("oneway", "yes" if t.get("junction") in ("roundabout", "circular") or t.get("highway") == "motorway" else "no")
    if oneway in ("yes", "1", "true"):
        b = 0
    elif oneway == "-1":
        a = 0
    elif oneway not in ("no", "0", "false"):
        a = b = 0
    return a, b

def cells(ay, ax, by, bx, forward, backward):
    if (ay, ax) == (by, bx):
        return
    n = max(1, math.ceil(max(abs(by-ay), abs(bx-ax))/CELL))
    if n > 2000:
        raise ValueError("unreasonable segment length")
    y1, x1 = ay, ax
    for i in range(1, n+1):
        y2 = round(ay+(by-ay)*i/n)
        x2 = round(ax+(bx-ax)*i/n)
        if (y1,x1) != (y2,x2):
            for cy in range(min(y1,y2)//CELL,max(y1,y2)//CELL+1):
                for cx in range(min(x1,x2)//CELL,max(x1,x2)//CELL+1):
                    yield cy,cx,y1,x1,y2,x2,forward,backward
        y1,x1 = y2,x2

