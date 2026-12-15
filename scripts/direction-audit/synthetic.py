"""Artificial graph only, not a real map. Three independent rectangular loops."""
import sys,xml.etree.ElementTree as ET
root=ET.Element("osm",version="0.6",generator="DriveNav-synthetic-direction")
ways=[]
for i,tag in enumerate(("yes","-1","no")):
    y=1.10+i*.03
    # A-B-C-D direct; B-E-F-C bidirectional detour.
    points=[(y,1.10),(y,1.101),(y,1.105),(y,1.106),(y+.003,1.101),(y+.003,1.105)]
    nodes=[100+i*10+j for j in range(len(points))]
    for n,(lat,lon) in zip(nodes,points):
        ET.SubElement(root,"node",id=str(n),lat=f"{lat:.6f}",lon=f"{lon:.6f}",version="1")
    a,b,c,d,e,f=nodes
    for j,(ns,direction) in enumerate((( (a,b),"no"),((b,c),tag),((c,d),"no"),((b,e,f,c),"no"))):
        ways.append((1000+i*10+j,ns,direction))
for wid,ns,tag in ways:
    w=ET.SubElement(root,"way",id=str(wid),version="1")
    for n in ns: ET.SubElement(w,"nd",ref=str(n))
    for k,v in (("highway","residential"),("oneway",tag),("maxspeed","50"),("surface","asphalt")):
        ET.SubElement(w,"tag",k=k,v=v)
ET.ElementTree(root).write(sys.argv[1],encoding="utf-8",xml_declaration=True)
