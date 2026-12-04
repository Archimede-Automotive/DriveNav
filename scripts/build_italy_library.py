import pathlib, hashlib, json, zipfile, shutil, struct, sys, datetime
root=pathlib.Path("bundle/DriveNav")
out=pathlib.Path("dist-data")
limit=2*1024**3-16*1024**2
def digest(p):
    with p.open("rb") as f: return hashlib.file_digest(f,"sha256").hexdigest()
def extract_map():
    src=pathlib.Path("italy-map.zip")
    dst=root/"maps/italy.pmtiles"
    with zipfile.ZipFile(src) as z:
        entries=[i for i in z.infolist() if not i.is_dir() and i.filename.lower().endswith(".pmtiles")]
        if len(entries)!=1 or not 127<entries[0].file_size<limit: raise ValueError("Unexpected PMTiles entry or size")
        with z.open(entries[0]) as inp, dst.open("wb") as target: shutil.copyfileobj(inp,target,1024*1024)
    with dst.open("rb") as f:
        h=f.read(127)
        if h[:8]!=b"PMTiles\x03": raise ValueError("Not PMTiles v3")
        size=dst.stat().st_size
        for offset in range(8,72,16):
            start,length=struct.unpack_from("<QQ",h,offset)
            if start+length>size: raise ValueError("PMTiles section out of bounds")
        if h[99]!=1: raise ValueError("Expected vector MVT")
    src.unlink()
def package():
    required=[root/"maps/italy.pmtiles",root/"cities/IT.zip",root/"cities/IT.sqlite",root/"search/IT-NORTH.sqlite.gz",root/"search/IT-NORTH.tsv.gz"]
    required.extend(root/f"routing/E{x}_N{y}.rd5" for x in (5,10,15) for y in (35,40,45))
    for p in required:
        if not p.is_file() or p.stat().st_size<=0: raise ValueError(f"Missing {p}")
    (root/"README.md").write_text("""# DriveNav — Italia
Estrarre tutti gli ZIP nella stessa directory: Download/DriveNav. Non creare DriveNav/DriveNav. Selezionare DriveNav nell'app e aggiornare la libreria.
Mappe: Italia PMTiles Shortbread; routing: 9 tessere RD5 che coprono il rettangolo 5–20 E, 35–50 N (incluse aree estere). Catalogo GeoNames Italia. Ricerca: Nord Italia, non nazionale; indice SQLite nuovo, non ancora autorizzato dal motore Android, e sorgente testuale DRIVEHOME-SEARCH-1 per reindicizzazione futura. Voci non disponibili. App 0.1.0 rileva soltanto file candidati, non naviga.
Non sostituire dati già attivi senza collaudo; non cancellare preferiti o dati DriveHome. Controllare manifest e SHA256, che documentano integrità ma non sostituiscono un trust anchor firmato.
Fonti e attribuzioni in metadata/; OSM ODbL 1.0, GeoNames CC BY 4.0. Dati non esaustivi. Aggiornamenti solo manuali da release verificate.
""",encoding="utf-8")
    files=sorted(p for p in root.rglob("*") if p.is_file())
    manifest={"scope":"IT","search_scope":"IT-NORTH","status":"data-only; Android compatibility pending","created_utc":datetime.datetime.now(datetime.timezone.utc).isoformat(),"files":[{"path":p.relative_to(root).as_posix(),"bytes":p.stat().st_size,"sha256":digest(p)} for p in files]}
    (root/"metadata/manifest-library.json").write_text(json.dumps(manifest,ensure_ascii=False,indent=2)+"\n")
    files=sorted((p for p in root.rglob("*") if p.is_file()),key=lambda p:-p.stat().st_size)
    groups=[]
    for p in files:
        size=p.stat().st_size
        if size>=limit: raise ValueError(f"Single file too large: {p}")
        for g in groups:
            if sum(q.stat().st_size for q in g)+size<limit:
                g.append(p);break
        else: groups.append([p])
    out.mkdir(exist_ok=True)
    for i,group in enumerate(groups,1):
        name="DriveNav-Italia.zip" if len(groups)==1 else f"DriveNav-Italia-{i:02d}-di-{len(groups):02d}.zip"
        target=out/name
        with zipfile.ZipFile(target,"w",compression=zipfile.ZIP_STORED) as z:
            for d in ("maps","routing","cities","search","voices","metadata"): z.writestr(f"DriveNav/{d}/","")
            for p in group:z.write(p,p.relative_to(root.parent))
        if target.stat().st_size>=2*1024**3: raise ValueError("Release asset too big")
        with zipfile.ZipFile(target) as z:
            if z.testzip() is not None: raise ValueError("ZIP CRC mismatch")
        print(name,target.stat().st_size)
    shutil.copyfile(root/"metadata/manifest-library.json",out/"manifest-library.json")
    (out/"SHA256SUMS.txt").write_text("".join(f"{digest(p)}  {p.name}\n" for p in sorted(out.iterdir()) if p.is_file()))
if __name__=="__main__":
    if sys.argv[1:]==["extract-map"]: extract_map()
    elif sys.argv[1:]==["package"]: package()
    else: raise SystemExit("extract-map or package")
