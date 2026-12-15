#!/usr/bin/env python3
"""Prepare immutable download parts from the already verified DriveNav limits release.
No network, credentials, uploads or sharing changes. Python standard library only.
"""
import argparse
import gzip
import hashlib
import json
from pathlib import Path
import shutil
import tempfile

TAG = 'data-limits-it-nord-est-20261213'
PINS = {
    'DriveRoad-nord-est-v2-pilot.sqlite.gz': (362628232, '079765f292fed73cdedc593cc3741557b50c908436858b4fc9616e95e5e2bc3e'),
    'manifest.json': (724, '70d170d637733890ac6475768f347a5c23a4b333707477cb436a3ea8972811ac'),
    'ATTRIBUTION.txt': (273, '896e1c014d40dbff47a60e74908519b9c0000af32a20835dee619929ff8ed014'),
}
EXPANDED = (957931520, 'cb85a1a2680ee1600b85023d3edf4f2d802e4f9903ec6db1def32843d38348a9')
SOURCE = 'ae9e9a4739f9089d4499d49e14351409cf8be234b9661c42c2fe5b0e39e70c37'
PART_BYTES = 8 * 1024 * 1024


def measure(stream, maximum):
    n = 0
    digest = hashlib.sha256()
    while True:
        data = stream.read(1024 * 1024)
        if not data:
            return n, digest.hexdigest()
        n += len(data)
        if n > maximum:
            raise ValueError('Size exceeds pinned limit')
        digest.update(data)


def verify(path, expected):
    if not path.is_file() or path.stat().st_size != expected[0]:
        raise ValueError(f'Unexpected file size: {path.name}')
    with path.open('rb') as stream:
        if measure(stream, expected[0]) != expected:
            raise ValueError(f'Unexpected digest: {path.name}')


def split_verified(source, target, expected, part_bytes=PART_BYTES):
    if not 1 <= part_bytes <= 16 * 1024 * 1024:
        raise ValueError('Invalid part size')
    if (expected[0] + part_bytes - 1) // part_bytes > 128:
        raise ValueError('Too many parts for Android installer')
    digest = hashlib.sha256()
    total = 0
    parts = []
    with source.open('rb') as stream:
        while True:
            data = stream.read(part_bytes)
            if not data:
                break
            total += len(data)
            if total > expected[0]:
                raise ValueError('Unexpected compressed size')
            digest.update(data)
            name = f'limits-{len(parts)+1:03d}.gz.part'
            with (target / name).open('xb') as out:
                out.write(data)
            parts.append({'file': name, 'bytes': len(data), 'sha256': hashlib.sha256(data).hexdigest()})
    if (total, digest.hexdigest()) != expected:
        raise ValueError('Unexpected compressed digest')
    # Re-read ordered parts and verify both individual hashes and the reassembly.
    assembled = hashlib.sha256()
    for part in parts:
        path = target / part['file']
        verify(path, (part['bytes'], part['sha256']))
        with path.open('rb') as stream:
            for block in iter(lambda: stream.read(1024 * 1024), b''):
                assembled.update(block)
    if assembled.hexdigest() != expected[1]:
        raise ValueError('Reassembly mismatch')
    return parts


def prepare(source, target):
    if target.exists():
        raise FileExistsError(target)
    for name, pin in PINS.items():
        verify(source / name, pin)
    manifest = json.loads((source / 'manifest.json').read_text(encoding='utf-8'))
    compressed = PINS['DriveRoad-nord-est-v2-pilot.sqlite.gz']
    if (manifest['gzip_bytes'], manifest['gzip_sha256']) != compressed or (manifest['sqlite_bytes'], manifest['sqlite_sha256']) != EXPANDED or manifest['source_sha256'] != SOURCE:
        raise ValueError('Manifest differs from reviewed release')
    packed = source / 'DriveRoad-nord-est-v2-pilot.sqlite.gz'
    with gzip.open(packed, 'rb') as stream:
        if measure(stream, EXPANDED[0]) != EXPANDED:
            raise ValueError('Expanded SQLite mismatch')
    target.parent.mkdir(parents=True, exist_ok=True)
    stage = Path(tempfile.mkdtemp(prefix='.limits-', dir=target.parent))
    try:
        parts = split_verified(packed, stage, compressed)
        for name in ('manifest.json', 'ATTRIBUTION.txt'):
            shutil.copyfile(source / name, stage / name)
            verify(stage / name, PINS[name])
        (stage / 'parts.json').write_text(json.dumps({'release': TAG, 'source_sha256': SOURCE, 'compressed_bytes': compressed[0], 'compressed_sha256': compressed[1], 'expanded_bytes': EXPANDED[0], 'expanded_sha256': EXPANDED[1], 'parts': parts, 'publication_status': 'LOCAL_ONLY_NOT_VERIFIED_PUBLIC'}, indent=2) + '\n', encoding='utf-8')
        if target.exists():
            raise FileExistsError(target)
        stage.rename(target)
    finally:
        if stage.exists():
            shutil.rmtree(stage)
    return len(parts)


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('release_directory', type=Path)
    p.add_argument('output_directory', type=Path)
    args = p.parse_args()
    print(f'Prepared {prepare(args.release_directory, args.output_directory)} verified local parts; publication NOT performed.')
