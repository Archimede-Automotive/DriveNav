"""Check the real public download, never credentials, before signing 0.3.25."""
import hashlib, json, pathlib, subprocess, tempfile, zipfile
from urllib.parse import urlsplit

BASE = "https://github.com/Archimede-Automotive/DriveNav/releases/download/data-IT-47306287174/"
ASSETS = [
    ("manifest-library.json", 3820, "74177b5b59267f525ba3c05854ea91bc981d3b57b3bd7a2b085a3f22621b7101"),
    ("DriveNav-Italia-01-di-02.zip", 2128223366, "ba2a09cadccdd874cbba87175c28b6ee6268d7c3a74df219418bd8479397a420"),
    ("DriveNav-Italia-02-di-02.zip", 570542117, "e9d4d380cd96aa4eeee7e797a7fce6aeace080f35c24caa22068dba1658cd54a"),
]
ALLOWED = {"maps", "routing", "cities", "search", "voices", "metadata"}

def hash_stream(stream):
    digest=hashlib.sha256()
    size=0
    while chunk := stream.read(1024*1024):
        size+=len(chunk)
        digest.update(chunk)
    return size,digest.hexdigest()

def download(folder, spec):
    name,size,sha=spec
    path=folder/name
    host=subprocess.check_output(["curl","--fail","--silent","--show-error","--location",
        "--proto","=https","--proto-redir","=https","--max-redirs","3","--connect-timeout","15",
        "--max-time","1200","--retry","1","--output",str(path),"--write-out","%{url_effective}",BASE+name],
        text=True).strip()
    # GitHub can serve small release assets directly from the exact origin URL.
    # Keep the exact size/hash checks; do not accept arbitrary github.com pages.
    final=urlsplit(host)
    assert final.scheme=="https" and (host==BASE+name or final.hostname in {"release-assets.githubusercontent.com","objects.githubusercontent.com","github-releases.githubusercontent.com"}), final.hostname
    with path.open("rb") as f:
        assert hash_stream(f)==(size,sha), name
    print("Verified anonymous asset:",name,size,sha,flush=True)
    return path

with tempfile.TemporaryDirectory() as tmp:
    folder=pathlib.Path(tmp)
    raw=download(folder,ASSETS[0]).read_bytes()
    manifest=json.loads(raw)
    assert manifest["scope"]=="IT"
    expected={}
    for entry in manifest["files"]:
        path=entry["path"]
        if path=="README.md": continue
        pieces=path.split("/")
        assert len(pieces)==2 and pieces[0] in ALLOWED and pieces[1] not in ("",".","..") and path not in expected
        expected[path]=(entry["bytes"],entry["sha256"])
    assert {"maps/italy.pmtiles","cities/IT.sqlite","cities/IT.zip","search/IT-NORTH.sqlite.gz","search/IT-NORTH.tsv.gz"}<=expected.keys()
    assert {f"routing/E{x}_N{y}.rd5" for x in (5,10,15) for y in (35,40,45)}<=expected.keys()
    seen=set()
    for spec in ASSETS[1:]:
        path=download(folder,spec)
        with zipfile.ZipFile(path) as archive:
            for info in archive.infolist():
                assert info.filename.startswith("DriveNav/")
                rel=info.filename.removeprefix("DriveNav/").rstrip("/")
                if info.is_dir():
                    assert rel in ALLOWED or rel==""
                    continue
                assert rel not in seen, rel
                seen.add(rel)
                with archive.open(info) as f:
                    if rel=="metadata/manifest-library.json":
                        assert info.file_size==len(raw) and f.read()==raw
                    elif rel=="README.md":
                        assert info.file_size<=1024*1024
                        hash_stream(f)
                    else:
                        assert rel in expected and info.file_size==expected[rel][0]
                        assert hash_stream(f)==expected[rel], rel
        path.unlink()
    assert set(expected)<=seen and "metadata/manifest-library.json" in seen
    print("PASS: both independent ZIPs form a complete pinned Italy snapshot; every manifest payload hash verified.",flush=True)
