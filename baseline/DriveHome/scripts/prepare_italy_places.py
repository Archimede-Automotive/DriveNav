"""Fetch data only from the official GeoNames country dump over HTTPS.
The upstream daily snapshot is mutable. Record the exact SHA256 for this build.
No executable content or ZIP paths are extracted."""
import hashlib
import io
import pathlib
import urllib.request
import zipfile
import math
import datetime

URL = "https://download.geonames.org/export/dump/IT.zip"
MAX_ZIP = 16 * 1024 * 1024
MAX_RAW = 128 * 1024 * 1024
class NoRedirect(urllib.request.HTTPRedirectHandler):
    def redirect_request(self, *args, **kwargs):
        raise ValueError("Unexpected redirect")
with urllib.request.build_opener(NoRedirect()).open(URL, timeout=60) as response:
    if response.status != 200:
        raise ValueError("Unexpected HTTP status")
    data = response.read(MAX_ZIP + 1)
if not 0 < len(data) <= MAX_ZIP:
    raise ValueError("Unexpected country ZIP size")
with zipfile.ZipFile(io.BytesIO(data)) as archive:
    entries = archive.infolist()
    if len(entries) > 8:
        raise ValueError("Unexpected ZIP entries")
    entry = archive.getinfo("IT.txt")
    if not 0 < entry.file_size <= MAX_RAW:
        raise ValueError("Unexpected uncompressed size")
    count = 0
    with archive.open(entry) as raw:
        for line in raw:
            if len(line) > 65536:
                raise ValueError("Oversized row")
            f = line.decode("utf-8").rstrip("\r\n").split("\t")
            if len(f) >= 19 and f[6] == "P" and f[8] == "IT" and f[1].strip():
                lat, lon = float(f[4]), float(f[5])
                if math.isfinite(lat) and math.isfinite(lon) and 35 <= lat <= 48 and 6 <= lon <= 19:
                    count += 1
    if not 1000 <= count <= 500000:
        raise ValueError("Unexpected Italian place count")
out = pathlib.Path("app/src/main/assets/geonames")
out.mkdir(parents=True, exist_ok=True)
(out / "IT.zip").write_bytes(data)
notice = f"GeoNames — https://www.geonames.org/ — CC BY 4.0 https://creativecommons.org/licenses/by/4.0/\nSource: {URL}\nDownloaded UTC: {datetime.datetime.now(datetime.timezone.utc).isoformat()}\nSHA-256: {hashlib.sha256(data).hexdigest()}\nItalian populated places checked: {count}\nDriveHome filters populated places locally. No street addresses.\n"
(out / "SOURCE.txt").write_text(notice, encoding="utf-8")
print(notice)

# Build a searchable country catalog from the same validated snapshot.
# Keep the raw ZIP for compatibility with the earlier import format.
import sqlite3
import unicodedata
import re

def normalize(value):
    value = unicodedata.normalize("NFKD", value).lower()
    value = "".join(c for c in value if not unicodedata.category(c).startswith("M"))
    return " ".join("".join(c if c.isalnum() else " " for c in value).split())

db_path = out / "IT-search.sqlite"
db_path.unlink(missing_ok=True)
with zipfile.ZipFile(io.BytesIO(data)) as archive:
    with archive.open("IT.txt") as raw:
        rows = [line.decode("utf-8").rstrip("\r\n").split("\t") for line in raw]
regions = {r[10]: r[1] for r in rows if len(r) >= 19 and r[8] == "IT" and r[7] == "ADM1"}
provinces = {(r[10], r[11]): r[1] for r in rows if len(r) >= 19 and r[8] == "IT" and r[7] == "ADM2"}
# A populated place can share the full administrative key with its municipality.
# Resolve only unambiguous ADM3 keys, never use nearest-city guessing.
municipality_candidates = {}
for r in rows:
    if len(r) >= 19 and r[8] == "IT" and r[7] == "ADM3" and all(r[10:13]) and r[1].strip():
        municipality_candidates.setdefault(tuple(r[10:13]), set()).add(r[1].strip())
municipalities = {key: next(iter(names)) for key, names in municipality_candidates.items() if len(names) == 1}

def short_province(value):
    for prefix in ("Provincia di ", "Provincia del ", "Provincia della ", "Città metropolitana di "):
        if value.startswith(prefix):
            return value[len(prefix):]
    return value

with sqlite3.connect(db_path) as db:
    db.executescript("""
      CREATE TABLE place(id INTEGER PRIMARY KEY, name TEXT NOT NULL, context TEXT NOT NULL,
        kind TEXT NOT NULL, lat REAL NOT NULL, lon REAL NOT NULL, population INTEGER NOT NULL,
        priority INTEGER NOT NULL, admin_key TEXT NOT NULL);
      CREATE TABLE alias(id INTEGER PRIMARY KEY, place_id INTEGER NOT NULL, normalized TEXT NOT NULL);
      CREATE VIRTUAL TABLE alias_search USING fts4(normalized, tokenize=unicode61);
      PRAGMA user_version=3;
    """)
    places = 0
    aliases = 0
    for r in rows:
        if len(r) < 19 or r[8] != "IT" or not r[1].strip():
            continue
        if not (r[6] == "P" or (r[6] == "A" and r[7] == "ADM3")):
            continue
        if r[7] in ("PPLQ", "PPLH", "PPLW"):
            continue
        try:
            identifier, lat, lon, pop = int(r[0]), float(r[4]), float(r[5]), max(0, int(r[14] or "0"))
        except ValueError:
            continue
        if not (35 <= lat <= 48 and 6 <= lon <= 19):
            continue
        name = r[1].strip()[:120]
        if r[7] == "PPLC" and "Roma" in [name, *r[3].split(",")]:
            name = "Roma"
        municipality = municipalities.get(tuple(r[10:13]), "")
        if municipality and normalize(municipality) == normalize(name):
            municipality = ""
        province = short_province(provinces.get((r[10], r[11]), ""))
        context = ", ".join(dict.fromkeys(x for x in (municipality, province, regions.get(r[10], ""), "IT") if x))
        priority = 0 if r[7] == "PPLC" else 1 if r[7] in ("PPLA", "PPLA2", "PPLA3", "PPLA4") else 2 if r[7] == "ADM3" else 3
        admin_key = ".".join(r[10:13]) if all(r[10:13]) else ""
        db.execute("INSERT INTO place VALUES(?,?,?,?,?,?,?,?,?)", (identifier, name, context, r[7], lat, lon, pop, priority, admin_key))
        places += 1
        names = {normalize(v[:160]) for v in [name, r[2], *r[3].split(",")[:128]] if v.strip()}
        for alias in sorted(names):
            if not alias:
                continue
            cur = db.execute("INSERT INTO alias(place_id, normalized) VALUES(?,?)", (identifier, alias))
            db.execute("INSERT INTO alias_search(docid, normalized) VALUES(?,?)", (cur.lastrowid, alias))
            aliases += 1
    if not 1000 <= places <= 500000 or not places <= aliases <= 3000000:
        raise ValueError("Unexpected search catalog size")
    # Verify a known capital can be found before shipping a searchable catalog.
    hit = db.execute("SELECT COUNT(*) FROM place WHERE kind='PPLC' AND name IN ('Rome','Roma')").fetchone()[0]
    if hit < 1:
        raise ValueError("Italian capital missing from catalog")
    # Exercise the actual full-text path and ensure capital wins exact-match ties.
    result = db.execute("""
        SELECT p.kind FROM alias_search s JOIN alias a ON a.id=s.docid
        JOIN place p ON p.id=a.place_id WHERE alias_search MATCH ?
        GROUP BY p.id ORDER BY MIN(CASE WHEN a.normalized=? THEN 0
            WHEN substr(a.normalized,1,length(?))=? THEN 1 ELSE 2 END),
            p.priority,p.population DESC,p.name,p.id LIMIT 1
        """, ("roma*", "roma", "roma", "roma")).fetchone()
    if not result or result[0] != "PPLC":
        raise ValueError("Capital search ranking regression")
    db.execute("INSERT INTO alias_search(alias_search) VALUES('optimize')")
    if db.execute("PRAGMA quick_check").fetchone()[0] != "ok":
        raise ValueError("Search database validation failed")
if db_path.stat().st_size > 96 * 1024 * 1024:
    raise ValueError("Italian search catalog too large")
with (out / "SOURCE.txt").open("a", encoding="utf-8") as file:
    file.write(f"Search catalog: {places} places, {aliases} aliases; SHA-256 {hashlib.sha256(db_path.read_bytes()).hexdigest()}\n")
print(f"Italian search catalog: {places} places, {aliases} aliases, {db_path.stat().st_size} bytes")
