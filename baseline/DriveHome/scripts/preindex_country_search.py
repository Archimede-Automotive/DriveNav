"""Build the Android-compatible FTS4 search database on CI, from the published v1 text pack.
Data-only experimental output. Do not install an arbitrary external SQLite database in the app.
"""
import argparse
import gzip
import hashlib
import json
import math
import pathlib
import re
import sqlite3
import unicodedata

def normalized(text):
    text = unicodedata.normalize("NFKD", text).lower()
    text = "".join(c for c in text if not unicodedata.category(c).startswith("M"))
    return " ".join("".join(c if c.isalnum() else " " for c in text).split())

def build(source, target, expected_country):
    if target.exists():
        raise ValueError("Refusing to overwrite an existing database")
    db = sqlite3.connect(target)
    count = 0
    input_count = 0
    skipped_empty = 0
    decoded = 0
    kinds = {"ADDRESS": 0, "STREET": 0, "POI": 0}
    try:
        db.executescript("""
        PRAGMA journal_mode=DELETE;
        CREATE TABLE place(id INTEGER PRIMARY KEY, kind TEXT NOT NULL, name TEXT NOT NULL,
          context TEXT NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL);
        CREATE VIRTUAL TABLE place_search USING fts4(tokens, tokenize=unicode61);
        PRAGMA user_version=1;
        """)
        with gzip.open(source, "rb") as stream:
            header = stream.readline(4097).decode("utf-8").rstrip("\n").split("\t")
            if len(header)!=3 or header[:2]!=["DRIVEHOME-SEARCH-1",expected_country] or not re.fullmatch("[0-9a-f]{64}",header[2]):
                raise ValueError("Invalid source header")
            rows, tokens = [], []
            def flush():
                db.executemany("INSERT INTO place VALUES(?,?,?,?,?,?)",rows)
                db.executemany("INSERT INTO place_search(docid,tokens) VALUES(?,?)",tokens)
                db.commit()
                rows.clear()
                tokens.clear()
                if target.stat().st_size>4*1024**3:
                    raise ValueError("Index exceeds storage limit")
            while True:
                raw=stream.readline(16385)
                if not raw or len(raw)>16384 or not raw.endswith(b"\n"):
                    raise ValueError("Truncated or oversized line")
                decoded+=len(raw)
                if decoded>3*1024**3:
                    raise ValueError("Expanded input exceeds bound")
                line=raw.decode("utf-8").rstrip("\n")
                if line.startswith("END\t"):
                    if line!=f"END\t{input_count}" or stream.read(1):
                        raise ValueError("Invalid final record count")
                    break
                f=line.split("\t")
                if len(f)!=6 or f[0] not in kinds or not f[1].strip() or len(f[1])>240 or len(f[2])>500 or len(f[5])>1400:
                    raise ValueError("Invalid record")
                lat,lon=map(float,f[3:5])
                limits=(35,48.5,5,20) if expected_country=="IT" else (20,37,-18,0)
                if not (math.isfinite(lat) and math.isfinite(lon) and limits[0]<=lat<=limits[1] and limits[2]<=lon<=limits[3]):
                    raise ValueError("Invalid location")
                input_count+=1
                if input_count>8_000_000:
                    raise ValueError("Record limit")
                token=normalized(" ".join([f[1],f[2],f[5]]))
                if not token:
                    skipped_empty+=1
                    continue
                count+=1
                kinds[f[0]]+=1
                rows.append((count,f[0],f[1],f[2],lat,lon))
                tokens.append((count,token))
                if len(rows)>=10000:
                    flush()
            flush()
        if count==0 or min(kinds.values())==0:
            raise ValueError("Incomplete country data")
        db.execute("INSERT INTO place_search(place_search) VALUES('optimize')")
        db.commit()
        if db.execute("PRAGMA quick_check").fetchone()[0]!="ok":
            raise ValueError("Integrity check failed")
        if db.execute("SELECT COUNT(*) FROM place").fetchone()[0]!=count or db.execute("SELECT COUNT(*) FROM place_search").fetchone()[0]!=count:
            raise ValueError("Index count mismatch")
        if target.stat().st_size>4*1024**3:
            raise ValueError("Index exceeds storage limit")
        sample=db.execute("SELECT s.tokens FROM place_search s JOIN place p ON p.id=s.docid WHERE p.kind='POI' ORDER BY p.id LIMIT 1").fetchone()[0]
        term=sample.split()[0]
        if db.execute("SELECT 1 FROM place_search WHERE place_search MATCH ? LIMIT 1",('"'+term+'"',)).fetchone() is None:
            raise ValueError("Search regression")
    finally:
        db.close()
    return {"schema":1,"country":expected_country,"source_sha256":header[2],"records":count,"input_records":input_count,"skipped_empty_tokens":skipped_empty,"kinds":kinds,"sqlite_bytes":target.stat().st_size}

def digest(path):
    with open(path,"rb") as f:
        return hashlib.file_digest(f,"sha256").hexdigest()

if __name__=="__main__":
    p=argparse.ArgumentParser()
    p.add_argument("country",choices=["IT","MA"])
    p.add_argument("source",type=pathlib.Path)
    p.add_argument("target",type=pathlib.Path)
    p.add_argument("manifest",type=pathlib.Path)
    args=p.parse_args()
    info=build(args.source,args.target,args.country)
    info["sqlite_sha256"]=digest(args.target)
    info["input_sha256"]=digest(args.source)
    args.manifest.write_text(json.dumps(info,indent=2)+"\n",encoding="utf-8")
    print(json.dumps(info))
