# National RD5 research stage

The successful 224.7 km² same-source pilot is the reference. This branch is **not installable** and cannot publish releases.

1. Preflight: dated Geofabrik Italy extract, publisher MD5 metadata, byte size, actual runner resource check. No full PBF download on push.
2. On a suitable runner, download the dated file once. Seal it with source_contract.py seal using the reviewed preflight JSON; check byte length, MD5, SHA256 and PBF replication timestamp. Verify the sealed lock before each build. Do not mix independent regional extracts or use latest.
3. build_rd5.sh creates a national research graph from the sealed PBF using the same reviewed BRouter map creator as the pilot. Requires at least 12 GiB RAM and an initial conservative disk budget (6 x PBF size + 8 GiB). No elevation yet; the estimate is not a measured footprint. No old tiles copied into this graph.
4. Pending: generate road-information shards from the exact same sealed source, preserve current Android reader and trust contracts, add source-bound elevation and cross-border coverage, and verify turn/access restrictions, tile seams, real route samples, alternatives, rerouting and ETA before migration. Italy-only extract may not cover full rectangular legacy tiles or foreign routes; do not silently substitute it. Via Morbidina remains unresolved. Map rendering/search coverage are separate gates.

No publication permission or release command in this branch.
