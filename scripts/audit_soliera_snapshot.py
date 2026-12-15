"""Read-only regression audit of the pinned Italy search snapshot. Never publish coordinates."""
import gzip, hashlib, json, pathlib, sqlite3, sys, zipfile
root=pathlib.Path(__file__).resolve().parents[1]
pin=json.loads((root/"docs/data/IT-NORTH-47306287174.json").read_text())
archive,manifest_path,work=map(pathlib.Path,sys.argv[1:])
manifest_raw=manifest_path.read_bytes()
if hashlib.sha256(manifest_raw).hexdigest()!=pin["manifest_sha256"]:
    raise ValueError("Manifest hash mismatch")
manifest=json.loads(manifest_raw)
entry=next(e for e in manifest["files"] if e["path"]=="search/IT-NORTH.sqlite.gz")
target=work/"IT-NORTH.sqlite"
with zipfile.ZipFile(archive) as z:
    info=z.getinfo("DriveNav/"+entry["path"])
    if info.file_size!=entry["bytes"]:
        raise ValueError("Compressed entry size mismatch")
    compressed=work/"IT-NORTH.sqlite.gz"
    digest=hashlib.sha256()
    n=0
    with z.open(info) as inp, compressed.open("wb") as out:
        while chunk:=inp.read(1024*1024):
            n+=len(chunk)
            if n>entry["bytes"]:raise ValueError("Oversized compressed entry")
            digest.update(chunk);out.write(chunk)
    if n!=entry["bytes"] or digest.hexdigest()!=entry["sha256"]:raise ValueError("Compressed hash mismatch")
    digest=hashlib.sha256()
    n=0
    with gzip.open(compressed,"rb") as inp,target.open("wb") as out:
        while chunk:=inp.read(1024*1024):
            n+=len(chunk)
            if n>pin["sqlite_bytes"]:raise ValueError("Oversized SQLite")
            digest.update(chunk);out.write(chunk)
    if n!=pin["sqlite_bytes"] or digest.hexdigest()!=pin["sqlite_sha256"]:raise ValueError("SQLite hash mismatch")
    compressed.unlink()
with sqlite3.connect(target.as_uri()+"?mode=ro",uri=True) as db:
    if db.execute("PRAGMA user_version").fetchone()[0]!=1:raise ValueError("Schema mismatch")
    from collections import Counter
    import re, unicodedata
    for v in ("iv","4","quattro"):
        for civic in (True,False):
            term='"via" "'+v+'" "novembre"'+(' "12"' if civic else '')+' "soliera"'
            rows=db.execute("""SELECT p.kind,count(*) FROM place_search JOIN place p ON p.id=place_search.docid
                WHERE place_search MATCH ? AND p.kind IN ('ADDRESS','STREET') GROUP BY p.kind""",(term,)).fetchall()
            print(json.dumps({"terms":term,"counts":dict(rows)},ensure_ascii=False))
    rows=db.execute("""SELECT p.kind,p.name,p.context FROM place_search JOIN place p ON p.id=place_search.docid
        WHERE place_search MATCH ? AND p.kind IN ('ADDRESS','STREET')
        AND p.lat BETWEEN 44.70 AND 44.83 AND p.lon BETWEEN 10.80 AND 11.03""",('"novembre"',)).fetchall()
    def norm(s):
        return " ".join(re.sub(r"[^a-z0-9]+"," ",unicodedata.normalize("NFKD",s.lower())).split())
    matched=[r for r in rows if re.search(r"\b(?:iv|4|quattro) novembre\b",norm(r[1]))]
    print(json.dumps({"area_candidates":len(matched),"kinds":dict(Counter(r[0] for r in matched)),
      "street_spellings":sorted({r[1] for r in matched if r[0]=="STREET"}),
      "town_context":sum("soliera" in norm(r[2] or "").split() for r in matched),
      "missing_context":sum(not (r[2] or "").strip() for r in matched),
      "civic_12_candidates":sum(r[0]=="ADDRESS" and norm(r[1]).endswith(" 12") for r in matched),
      "civic_12_with_soliera_context":sum(r[0]=="ADDRESS" and norm(r[1]).endswith(" 12") and "soliera" in norm(r[2] or "").split() for r in matched)},ensure_ascii=False))
target.unlink()
