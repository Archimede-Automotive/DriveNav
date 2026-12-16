"""Acquire terrain for exactly the occupied one-degree OSM node cells.
Research only. Public Mapzen/Terrain Tiles on AWS, no credentials. Keep a
checksum manifest and missing data explicit; no invented elevations."""
import argparse, concurrent.futures, datetime, gzip, hashlib, io, json, math, pathlib, time, urllib.request, urllib.error
import numpy as np
import osmium
BASE="https://elevation-tiles-prod.s3.amazonaws.com/skadi/"
ATTR="https://github.com/tilezen/joerd/blob/master/docs/attribution.md"
def name(y,x):
    return f"{'N' if y>=0 else 'S'}{abs(y):02d}{'E' if x>=0 else 'W'}{abs(x):03d}"
def sha(b):return hashlib.sha256(b).hexdigest()
def decode(raw):
    if len(raw)==3601*3601*2:
        # Keep exact 3-arc-second grid points, including both boundaries.
        a=np.frombuffer(raw,dtype=">i2").reshape(3601,3601)[::3,::3].copy()
    elif len(raw)==1201*1201*2:
        a=np.frombuffer(raw,dtype=">i2").reshape(1201,1201).copy()
    else:raise ValueError("Unexpected HGT dimensions")
    a[a==-32767]=-32768
    if np.any((a!=-32768)&((a< -12000)|(a>9000))):raise ValueError("Implausible HGT value")
    return a
def download(cell,out):
    y,x=cell;k=name(y,x);url=BASE+k[:3]+"/"+k+".hgt.gz"
    for attempt in range(3):
        try:
            with urllib.request.urlopen(urllib.request.Request(url,headers={"User-Agent":"Archimede-DriveNav-research/1","Accept-Encoding":"identity"}),timeout=45) as r:
                if r.geturl()!=url:raise ValueError("Unexpected redirect")
                packed=r.read(32*1024*1024+1)
                if len(packed)>32*1024*1024:raise ValueError("Compressed terrain too large")
                etag=r.headers.get("ETag");modified=r.headers.get("Last-Modified")
            with gzip.GzipFile(fileobj=io.BytesIO(packed)) as z:raw=z.read(3601*3601*2+1)
            a=decode(raw);data=a.tobytes()
            (out/(k+".hgt")).write_bytes(data)
            return {"tile":k,"url":url,"status":"VERIFIED_INPUT","gzip_sha256":sha(packed),"raw_sha256":sha(raw),"sampled_sha256":sha(data),"etag":etag,"last_modified":modified,"source_bytes":len(raw),"sampled_bytes":len(data),"nodata":int(np.count_nonzero(a==-32768))}
        except urllib.error.HTTPError as e:
            if e.code==404:return {"tile":k,"url":url,"status":"MISSING_HTTP_404"}
            if attempt==2:raise
        except (OSError,TimeoutError):
            if attempt==2:raise
        time.sleep(2**attempt)
def main():
    parser=argparse.ArgumentParser();parser.add_argument("source",type=pathlib.Path);parser.add_argument("out",type=pathlib.Path);parser.add_argument("manifest",type=pathlib.Path);a=parser.parse_args()
    a.out.mkdir(parents=True,exist_ok=False)
    cells=set();nodes=0
    class Scan(osmium.SimpleHandler):
        def node(self,n):
            nonlocal nodes
            if not n.location.valid():raise ValueError("Invalid source node")
            cells.add((math.floor(n.location.lat),math.floor(n.location.lon)));nodes+=1
            if len(cells)>512:raise ValueError("Unexpected terrain scope")
    Scan().apply_file(str(a.source))
    print("DEM_OCCUPIED_CELLS",len(cells),"source_nodes",nodes,flush=True)
    records=[]
    with concurrent.futures.ThreadPoolExecutor(max_workers=6) as pool:
        for record in pool.map(lambda c:download(c,a.out),sorted(cells)):
            records.append(record);print("DEM_TILE",json.dumps(record,sort_keys=True),flush=True)
    result={"status":"RESEARCH_ONLY","source":"Mapzen / Tilezen AWS terrain tiles, skadi HGT","attribution":ATTR,"attribution_text":"Mapzen; Europe: Copernicus EU-DEM; Austria: offene Daten Österreichs DGM; SRTM/GMTED2010: USGS; ETOPO1: NOAA. See full upstream attribution and source terms.","sampling":"1 arc-second HGT -> 3 arc-second node grid by exact decimation; preserve zero, no-data remains -32768","retrieved_utc":datetime.datetime.now(datetime.timezone.utc).isoformat(),"source_nodes":nodes,"tiles":records}
    a.manifest.write_text(json.dumps(result,indent=2,sort_keys=True)+"\n")
    print("DEM_COMPLETE",len(records),sum(x["status"]=="VERIFIED_INPUT" for x in records),flush=True)
if __name__=="__main__":main()
