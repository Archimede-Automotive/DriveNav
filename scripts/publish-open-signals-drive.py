#!/usr/bin/env python3
"""Publish only the three reviewed ODbL data files, never backups or folders."""
import configparser
import hashlib
import json
import os
from pathlib import Path
import re
import subprocess
import tempfile
from urllib.parse import urlparse, parse_qs, urlencode

FILES = {
    "ATTRIBUTION.txt": (363, "44f7e57fdde9834a7a4a0e69bcb6ca17e3e24d4a74203877193c298815ac5ac8"),
    "SHA256SUMS.txt": (96, "af306877059eda1e11c9e2466c0dc4bbd7d864a5efbd5d0f24dcd61c3f03657e"),
    "DriveNav-nord-est-signals.csv": (226134, "42f3826bfab57658bf50338aedcb24cae7d8ded4f981068c177e8225dfa2a158"),
}
DEST = "automotive:DriveNav-OpenData/signals-it-nord-est-20261213/"
def verify(path, expected):
    size, sha = expected
    assert path.is_file() and path.stat().st_size == size, "Unexpected file size"
    assert hashlib.sha256(path.read_bytes()).hexdigest() == sha, "Unexpected SHA256"

def direct_link(link):
    url = urlparse(link.strip())
    assert url.scheme == "https" and url.netloc == "drive.google.com"
    query = parse_qs(url.query)
    match = re.fullmatch(r"/file/d/([A-Za-z0-9_-]+)/view/?", url.path)
    fid = match.group(1) if match else query.get("id", [""])[0]
    assert re.fullmatch(r"[A-Za-z0-9_-]+", fid)
    args = {"id": fid, "export": "download"}
    key = query.get("resourcekey", [""])[0]
    if key:
        assert re.fullmatch(r"[A-Za-z0-9_-]+", key)
        args["resourcekey"] = key
    return "https://drive.usercontent.google.com/download?" + urlencode(args)

def main():
    source = Path("reviewed")
    assert set(p.name for p in source.iterdir()) == set(FILES)
    for name, expected in FILES.items():
        verify(source/name, expected)
    config = os.environ.get("AUTOMOTIVE_DRIVE_CONFIG", "")
    assert config, "Existing dedicated Drive connection unavailable"
    parsed = configparser.ConfigParser(interpolation=None)
    parsed.read_string(config)
    assert set(parsed.sections()) == {"automotive"}
    section = parsed["automotive"]
    assert section.get("type") == "drive" and section.get("scope") == "drive.file"
    assert re.fullmatch(r"[A-Za-z0-9_-]+", section.get("root_folder_id", ""))
    assert json.loads(section["token"]).get("refresh_token")
    env = dict(os.environ)
    env.pop("AUTOMOTIVE_DRIVE_CONFIG", None)
    env.pop("GH_TOKEN", None)
    with tempfile.TemporaryDirectory(prefix="drivenav-open-data-") as directory:
        root = Path(directory)
        conf = root/"rclone.conf"
        conf.write_text(config)
        conf.chmod(0o600)
        def run(*args, capture=False):
            return subprocess.run(args, check=True, text=True, stdout=subprocess.PIPE if capture else None, env=env).stdout
        remote = ("rclone", "--config", str(conf))
        # Never change sharing on a folder or on an existing backup; only exact new data files.
        for name, expected in FILES.items():
            dest = DEST + name
            run(*remote, "copyto", str(source/name), dest, "--immutable", "--checksum", "--retries", "2")
            downloaded = root/("private-"+name)
            run(*remote, "copyto", dest, str(downloaded), "--retries", "2")
            verify(downloaded, expected)
            link = run(*remote, "link", dest, capture=True)
            url = direct_link(link)
            public = root/("public-"+name)
            status = run("curl", "--fail", "--silent", "--show-error", "--proto", "=https",
                         "--max-time", "90", "--max-filesize", "1000000",
                         "--output", str(public), "--write-out", "%{http_code}", url, capture=True)
            assert status == "200", "Direct anonymous download must return HTTP 200 without redirect"
            verify(public, expected)
            print("PUBLIC VERIFIED", name, expected[1], url)
        print("PASS: exact three ODbL files anonymously downloadable; no backup sharing changed")
if __name__ == "__main__":
    main()
