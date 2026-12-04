# Northern Italy pilot

Prioritize detailed search coverage for the eight regions in the Geofabrik Nord-Ovest and Nord-Est extracts. The lightweight nationwide city catalog remains unchanged. Existing map and RD5 files are not removed or downgraded. Source boundaries may include limited cross-border or boundary spill.

The North Italy validation workflow selects a common dated official HTTPS snapshot, checks source checksums, merges filtered PBFs, builds a text catalog and preindexes SQLite. It records source hashes, input/accepted row counts and skipped unsearchable rows, and actual compressed/uncompressed sizes. Empty normalized text is skipped rather than inventing tokens; malformed records still fail validation. Whole-Italy preindex is now manual only. The existing national packs/releases remain untouched.

Output is an experimental Actions artifact, not an app-installable file. The current app identifies search packs by country, not geographic scope. Before release, add an authenticated manifest and region-aware storage/status, validate database compatibility on Android and avoid replacing a larger existing pack with a partial pack. Then offer North as default, other regions optionally; map and routing coverage must be reported independently.

## 0.4.14.2.5 direct installation
Pinned uncompressed SHA-256 56935341af2184f21e77d1d3325c80ee5b20c2ac239af982ea7da26cdc0868c9 and exact compressed/uncompressed sizes in signed APK. The data-only release workflow retrieves the specific validated artifact from run 47201934747, rehashes decompressed contents, and publishes a distinct v2 release. App privately stages gzip and resumes decompression from partial bytes (replays compressed prefix; hashes full candidate before SQLite open); read-only schema/count/search validation then atomic installation as IT-NORTH.sqlite. Full IT database takes precedence when both present; MA unaffected. UI explicitly shows northern scope. Download is still through browser on private GitHub, no embedded credentials. Device SQLite compatibility and import performance not yet verified.

## POI-only update pilot
Keep the installed 979 MB base address/street index. Generate a separate expanded POI-only SQLite candidate and measure it before choosing the authenticated overlay format. Do not install experimental artifacts. Existing trusted v2 database remains usable. A future pinned overlay should replace or supplement POI results without deleting base address data; measure duplicates and regressions before activation. No microphone permission in this release.
