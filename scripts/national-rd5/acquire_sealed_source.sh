#!/usr/bin/env bash
# Exact dated source only. Bounded recovery of transport interruptions.
# No mutable latest, no substitute snapshot, no disabled TLS verification.
set -euo pipefail
test "$#" -eq 2
lock=$(realpath "$1")
dest=$(realpath -m "$2")
root=$(cd "$(dirname "$0")/../.." && pwd)
url=https://download.geofabrik.de/europe/italy/italy-261213.osm.pbf
bytes=2261648481
sha=78943814900fec53086df1ecb7cbea5561572485b09a383ad6987436765dd4af
python3 - "$lock" <<'PY'
import json,sys
m=json.load(open(sys.argv[1]))
assert m["source_url"]=="https://download.geofabrik.de/europe/italy/italy-261213.osm.pbf"
assert m["bytes"]==2261648481 and m["sha256"]=="78943814900fec53086df1ecb7cbea5561572485b09a383ad6987436765dd4af"
assert m["replication_timestamp"]=="2026-12-13T21:20:59Z" and m["status"]=="SEALED_RESEARCH"
PY
part="$dest.part"
test ! -e "$dest" && test ! -L "$part"
touch "$part"
for attempt in 1 2 3 4; do
  have=$(stat -c %s "$part")
  test "$have" -le "$bytes"
  if [ "$have" -eq "$bytes" ]; then break; fi
  echo "SOURCE_ACQUIRE_ATTEMPT $attempt/4 resume_bytes=$have"
  family=()
  # Last two attempts use IPv4 if the runner has a failing dual-stack path.
  if [ "$attempt" -ge 3 ]; then family=(--ipv4); fi
  set +e
  curl "${family[@]}" --fail --silent --show-error --location --max-redirs 3 \
    --proto '=https' --proto-redir '=https' --connect-timeout 30 \
    --max-time 2700 --speed-limit 32768 --speed-time 90 \
    --max-filesize "$bytes" --continue-at - --output "$part" "$url"
  rc=$?
  set -e
  have=$(stat -c %s "$part")
  echo "SOURCE_ACQUIRE_RESULT attempt=$attempt curl_exit=$rc bytes=$have"
  test "$have" -le "$bytes"
  if [ "$rc" -eq 0 ]; then
    test "$have" -eq "$bytes"
    break
  fi
  # Only transient transport failures. No retry on 404/403, certificate,
  # invalid resume range, disk error or integrity failure.
  case "$rc" in 5|6|7|18|28|52|55|56|92) ;; *) exit "$rc";; esac
  if [ "$attempt" -eq 4 ]; then exit "$rc"; fi
  sleep "$((attempt*15))"
done
test "$(stat -c %s "$part")" -eq "$bytes"
printf '%s  %s\n' "$sha" "$part" | sha256sum -c -
python3 "$root/scripts/national-rd5/source_contract.py" verify "$lock" "$part"
mv -- "$part" "$dest"
echo "SOURCE_ACQUIRE_VERIFIED $sha $bytes"
