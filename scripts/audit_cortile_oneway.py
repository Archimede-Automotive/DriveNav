"""Read-only public-road fixture from the independently pinned Nord-Est graph."""
import sys, sqlite3, json, pathlib, math
dbpath,output=map(pathlib.Path,sys.argv[1:])
with sqlite3.connect(dbpath.as_uri()+"?mode=ro",uri=True) as db:
    db.row_factory=sqlite3.Row
    roads=db.execute("""SELECT id,name,tags_json FROM way WHERE lower(name) LIKE '%morbidina%' OR lower(name) LIKE '%chiesa di cortile%'""").fetchall()
    mor=[r for r in roads if 'morbidina' in r['name'].lower()]
    chiesa=[r['id'] for r in roads if 'chiesa di cortile' in r['name'].lower()]
    assert mor and chiesa, "Named roads absent from local snapshot"
    placeholders=','.join('?' for _ in chiesa)
    junctions=set()
    for r in db.execute(f"SELECT from_node,to_node FROM edge WHERE way_id IN ({placeholders})",chiesa):
        junctions.update(r)
    fixtures=[]
    for w in mor:
        edges=db.execute("SELECT * FROM edge WHERE way_id=? ORDER BY seq",(w['id'],)).fetchall()
        adjacent=[e for e in edges if e['from_node'] in junctions or e['to_node'] in junctions]
        east=[e for e in adjacent if (e['from_node'] in junctions and e['bx']>e['ax']) or (e['to_node'] in junctions and e['ax']>e['bx'])]
        if not east: continue
        tags=json.loads(w['tags_json'])
        print("JUNCTION_WAY",json.dumps({"id":w['id'],"name":w['name'],"tags":tags,"edges":len(edges),"east_connections":len(east)},ensure_ascii=False),flush=True)
        def length(e):
            return math.hypot((e['by']-e['ay'])/1e7*111195,(e['bx']-e['ax'])/1e7*111195*math.cos(math.radians(e['ay']/1e7)))
        # Use the longest segment of the connected OSM way, not the user's GPS.
        e=max(edges,key=length)
        if length(e)<25: continue
        direction=tags.get("oneway:motorcar",tags.get("oneway:motor_vehicle",tags.get("oneway","unknown")))
        print("FIXTURE",w['id'],"direction",direction,"segment_metres",round(length(e),1),flush=True)
        fixtures.append([w['id'],e['ay']/1e7,e['ax']/1e7,e['by']/1e7,e['bx']/1e7,direction])
    assert 0<len(fixtures)<=8,"No unambiguous east-side fixture of sufficient length; inspect source manually"
    output.write_text('\n'.join('\t'.join(map(str,row)) for row in fixtures)+'\n')
