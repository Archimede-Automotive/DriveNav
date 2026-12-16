"""Bounded same-snapshot pilot only. Never install or publish these tiles."""
import math,json,pathlib,sys
fixtures,output=map(pathlib.Path,sys.argv[1:])
boxes=[]
for row in fixtures.read_text().splitlines():
    f=row.split("\t")
    pts=[tuple(map(float,p.split(","))) for p in f[3:]]
    ys=[p[0] for p in pts];xs=[p[1] for p in pts]
    # At least 3 km of surrounding network in every direction.
    dy=3000/111195
    dx=3000/(111195*math.cos(math.radians(max(ys))))
    boxes.append([min(xs)-dx,min(ys)-dy,max(xs)+dx,max(ys)+dy])
# Merge touching or overlapping rectangles before creating the single multipolygon.
while True:
    hit=None
    for i,a in enumerate(boxes):
        for j in range(i+1,len(boxes)):
            b=boxes[j]
            if a[0]<=b[2] and b[0]<=a[2] and a[1]<=b[3] and b[1]<=a[3]:
                hit=i,j;break
        if hit:break
    if not hit:break
    i,j=hit;a,b=boxes[i],boxes[j]
    boxes[i]=[min(a[0],b[0]),min(a[1],b[1]),max(a[2],b[2]),max(a[3],b[3])]
    boxes.pop(j)
polygons=[[[[x0,y0],[x1,y0],[x1,y1],[x0,y1],[x0,y0]]] for x0,y0,x1,y1 in boxes]
area=sum((x1-x0)*111.195*math.cos(math.radians((y0+y1)/2))*(y1-y0)*111.195 for x0,y0,x1,y1 in boxes)
assert 0<area<=500, f"Unexpected pilot coverage: {area:.1f} km2"
print("PILOT_COVERAGE",len(boxes),"regions",round(area,1),"km2",flush=True)
output.write_text(json.dumps({"extracts":[{"output":"graph.pbf","multipolygon":polygons,"description":"Local direction test only"}]},indent=2)+"\n")
