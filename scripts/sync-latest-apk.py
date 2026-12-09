#!/usr/bin/env python3
"""Mirror one verified released APK to the dedicated private Google Drive folder."""
import configparser
import hashlib
import json
import os
from pathlib import Path
import re
import shutil
import subprocess
import sys
import tempfile

CERT = {
    "DriveHome": "a75e87839f49a5def15ae0b6ead62c6c631bba1b4be4d084d48e4422f887ab24",
    "DriveNav": "fbdf6057fdf2f55bab8a8664bf565e2354168b7be6285c09512dc6b60c4adcc2",
    "DriveWave": "4e5f5b2728262093b1ab3f5105d7ca8c3c600e233e4f7f80c24a3e825cb165d8",
    "DriveLink": "9a03dbb65fd28cea2487be47f807cacdc075b1c855da66c349b27dbf837406c4",
}
OWNER = "Archimede-Automotive"
REMOTE = "automotive"

def run(*args, capture=False, env=None):
    return subprocess.run(args, check=True, text=True, stdout=subprocess.PIPE if capture else None, env=env).stdout

def select(app, pages):
    candidates = []
    for page in pages:
        for release in page:
            if release["draft"] or not release.get("published_at"):
                continue
            tag = release["tag_name"]
            match = re.fullmatch(r"v(\d+\.\d+\.\d+)" + ("-debug" if app == "DriveWave" else ""), tag)
            if not match:
                continue
            version = match.group(1)
            name = f"{app}-v{version}-debug.apk" if app == "DriveWave" else f"{app}-{version}-test.apk"
            assets = [a for a in release["assets"] if a["name"] == name and a["state"] == "uploaded"]
            if len(assets) == 1:
                candidates.append((tuple(map(int, version.split("."))), tag, assets[0]))
    if not candidates:
        raise ValueError("No matching published APK release")
    _, tag, asset = max(candidates, key=lambda x: x[0])
    if not re.fullmatch(r"sha256:[0-9a-f]{64}", asset.get("digest") or ""):
        raise ValueError("Published asset has no valid SHA256 digest")
    return tag, asset

def verify_config(config):
    parsed = configparser.ConfigParser(interpolation=None)
    parsed.read_string(config)
    section = parsed[REMOTE]
    if set(parsed.sections()) != {REMOTE} or section.get("type") != "drive" or section.get("scope") != "drive.file":
        raise ValueError("Only dedicated drive.file remote is permitted")
    if not re.fullmatch(r"[A-Za-z0-9_-]+", section.get("root_folder_id", "")):
        raise ValueError("Dedicated Drive folder ID must be pinned")
    token = json.loads(section["token"])
    if not token.get("refresh_token"):
        raise ValueError("OAuth refresh token required")

def main():
    if len(sys.argv) != 2 or sys.argv[1] not in CERT:
        raise SystemExit("Usage: sync-latest-apk.py DriveHome|DriveNav|DriveWave|DriveLink")
    app = sys.argv[1]
    repo = f"{OWNER}/{app}"
    config = os.environ.get("AUTOMOTIVE_DRIVE_CONFIG")
    if not config:
        if os.environ.get("GITHUB_ACTIONS") == "true":
            print("::warning::Google Drive mirror not authorized; GitHub Release remains the source of truth.")
            return
        raise SystemExit("Missing AUTOMOTIVE_DRIVE_CONFIG")
    verify_config(config)
    # Never pass the Google token to gh or apksigner child processes.
    env = dict(os.environ)
    env.pop("AUTOMOTIVE_DRIVE_CONFIG", None)
    if not shutil.which("rclone"):
        raise SystemExit("rclone is required")
    signer = shutil.which("apksigner")
    sdk = os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
    if sdk and (Path(sdk)/"build-tools/35.0.0/apksigner").is_file():
        signer = str(Path(sdk)/"build-tools/35.0.0/apksigner")
    if not signer:
        raise SystemExit("apksigner is required")
    with tempfile.TemporaryDirectory(prefix="automotive-apk-") as directory:
        root = Path(directory)
        conf = root/"rclone.conf"
        conf.write_text(config)
        conf.chmod(0o600)
        # Read all release pages, choose highest numeric version rather than GitHub latest
        # (which may exclude prereleases or refer to a data package).
        def latest():
            return select(app, json.loads(run("gh", "api", "--paginate", "--slurp",
                f"repos/{repo}/releases?per_page=100", capture=True, env=env)))
        tag, asset = latest()
        run("gh", "release", "download", tag, "--repo", repo, "--pattern", asset["name"],
            "--dir", directory, env=env)
        apk = root/asset["name"]
        with apk.open("rb") as f:
            sha = hashlib.file_digest(f, "sha256").hexdigest()
        if sha != asset["digest"].split(":")[1] or apk.stat().st_size != asset["size"]:
            raise ValueError("Released APK integrity mismatch")
        output = run(signer, "verify", "--print-certs", str(apk), capture=True, env=env)
        digests = re.findall(r"^Signer #\d+ certificate SHA-256 digest: ([0-9a-f]{64})$", output, re.M)
        if digests != [CERT[app]]:
            raise ValueError("Permanent certificate mismatch")
        # Reject stale selections before write. Normal release jobs are serialized per app.
        tag2, asset2 = latest()
        if (tag2, asset2["id"], asset2["digest"]) != (tag, asset["id"], asset["digest"]):
            raise ValueError("New release appeared; retry mirror")
        dest = f"{REMOTE}:{app}-latest.apk"
        r = ("rclone", "--config", str(conf))
        run(*r, "copyto", str(apk), dest, "--checksum", "--retries", "3", env=env)
        with apk.open("rb") as f:
            md5 = hashlib.file_digest(f, "md5").hexdigest()
        remote_md5 = run(*r, "md5sum", dest, capture=True, env=env).strip().split()
        if not remote_md5 or remote_md5[0].lower() != md5:
            raise ValueError("Google Drive checksum mismatch")
        print(f"PASS: {app} {tag}, SHA256 {sha}, private Drive mirror verified")
        if os.environ.get("GITHUB_STEP_SUMMARY"):
            with open(os.environ["GITHUB_STEP_SUMMARY"], "a") as summary:
                summary.write(f"\nGoogle Drive mirror: {app} {tag} verified.\n")

if __name__ == "__main__":
    main()
