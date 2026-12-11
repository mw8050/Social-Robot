# Campus data updater — Stage 1

This is a Kotlin/JVM companion to the Android app. It collects public campus information into a portable JSON package. The updater runs on a computer now and is intended to run on the Jetson later. It does not control the robot, use a language model, or require the tablet to browse RIT websites.

The 0.3 offline preview now consumes the validated v2 package through shared validation and durable local storage, and includes Calendar and PIN-protected file import. Wireless synchronization remains unfinished. The older 0.2 demonstration stays separate. Ask the Assistant remains in the planned layout: typed questions go to the AGX; answers return to the tablet. Subtitle mode is separate. These interfaces and the AGX transport belong to Stage 3.

## Run a collection

Requirements: JDK 17 or newer, Gradle dependencies downloaded, and internet access from the machine running the updater. Use the project's Gradle wrapper with your normal development environment:

```sh
./gradlew :core:test :backend:test
./gradlew :backend:updateCampusData
```

Output defaults to `data/generated/`. To choose another directory:

```sh
./gradlew :backend:updateCampusData -PcampusOutput=/absolute/path/campus-data
```

After a full collection, update only selected sections without fetching every event page:

```sh
./gradlew :backend:updateCampusData -PcampusOnly=shuttles,dining_hours
```

The command-line equivalent is `--only shuttles,dining_hours`. Unselected sections keep their original timestamps and records. An initial collection must cover all sections.

The runtime can also be packaged without requiring Gradle on the Jetson:

```sh
./gradlew :backend:installDist
java -cp 'backend/build/install/backend/lib/*' edu.rit.campus.backend.updater.UpdateMainKt --output /absolute/path/campus-data
```

Copy the installation's `lib` directory and the `scripts/run-campus-updater.sh` launcher together as described in the launcher. Do not copy the old demo server's start script and assume it starts the updater. The pure JVM runtime uses the same JARs on macOS and ARM64 Linux; actual Jetson execution is still to be verified.

## Files produced

- `campus-data.json`: authoritative package, schema version 2, campus timezone `America/New_York`.
- `campus-data.previous.json`: previous package retained when replacing an existing package.
- `campus-data.sha256`: checksum for the current package. This detects accidental corruption, not malicious replacement; authenticated local transport is Stage 2/3 work.
- `update-report.md`: dataset results, counts, coverage, and warnings.
- `recordings/<timestamp>/`: exact source responses and a manifest with URLs, retrieval times, and SHA-256 checksums.
- `update.lock`: prevents simultaneous writers to the same output directory.

The updater validates a complete package and a read-back of its staging file before atomically replacing the current JSON. The JSON is the authoritative transaction boundary; checksum/report sidecars can be regenerated if a process stops immediately after publication. A corrupt existing package stops the run rather than being silently discarded. Preserve a copy for diagnosis and restore the reviewed previous package deliberately.

Exit status `0` means operational collection succeeded (the separately reported menu capability gap may remain). `2` means a package was saved with an operational source failure or incomplete collection. `1` means the package could not be published. Do not interpret exit 0 as confirmation of menu availability or source correctness.

## What each dataset contains

| ID | Records | Important interpretation |
|---|---|---|
| places | Names, abbreviations, building numbers, map IDs, categories, coordinates | Building geometry is reduced to a bounding-box center; this is not a door, accessible entrance, or navigation target. |
| dining_locations | Public location name, page, website location description, linked map ID and menu URL | Stable join uses RIT's legacy location ID, not name matching. |
| dining_hours | One location/date per record, opening periods, published schedule/status and visiting chefs | Current and next Sunday–Saturday week, when available. Missing active schedule means unknown, not closed. |
| menus | Explicit coverage status per location | No full menu items collected yet; menu links and visiting chefs are not meals. |
| shuttles | Weekday/weekend/break route groups, ordered stops and trip rows | Scheduled times only. Exact term boundaries and special service dates are not inferred. |
| shuttle_notices | Source notice text and confirmed dates where explicit | Notices lacking a year need date confirmation. Do not call them current alerts. |
| events | Individual dated occurrences, time description, location, audience, summary, source link | Public RIT listing, not all CampusGroups/private student events. Filter date and audience in the UI. |
| academic_calendar | Term, description, explicit dates, original source date text | University closure does not imply every dining location or shuttle is closed. |

If a refresh is incomplete or fails validation, the updater keeps that entire previously usable section and its original freshness/coverage. It never merges old rows into a newly dated section. On a first collection, usable but incomplete results are marked partial.

Each dataset records `attemptedAt`, `lastSuccessAt`, `refreshAfter`, source URLs, coverage dates where meaningful, warnings, and status. Retrieval time and schedule validity are deliberately separate. A fresh fetch can still contain an expired source notice.

Statuses: `ok` = parsed and validated; `partial` = known incomplete collection/capability; `retained` = previous data kept after failure; `unavailable` = no usable data. The tablet must display these distinctions rather than simply show “synced.”

## Source adapters

- Map: the public HTML at https://maps.rit.edu/ contains the geometry and labels used by the map. The parser decodes the embedded data as JSON, never executes page scripts. Its shape is not a guaranteed public API; format changes fail validation.
- Dining: https://www.rit.edu/dining/hours identifies location IDs and links. That page itself uses `https://clic.rit.edu/api/v4/locations/hours/week?date=YYYY-MM-DD`. This was observed and fetched without credentials. It is treated as an undocumented website dependency, not a supported RIT API contract. It already resolves per-day exceptions; those dates/statuses are preserved.
- Dining details: each linked RIT location page supplies its building description, map link, and full-menu link. The collector does not invent missing details.
- Shuttles: https://www.rit.edu/parking/campus-shuttles identifies route pages. Each route page contains an HTML timetable. A blank/omitted final cell means no listed time, never an inferred departure. Midnight crossings use an explicit day offset.
- Events: https://www.rit.edu/events/ is paginated. Detail pages publish individual event-schedule blocks, audience restrictions, and location. The collector follows up to 15 listing pages/300 unique event pages and reports if it reaches the cap. It saves events overlapping the next 30 days. Repeated dates become distinct occurrences; multi-day events remain ranges. Display-time precision remains the source's own time description.
- Academic calendar: https://www.rit.edu/calendar publishes tables. The parser expands date ranges and lists, including December–January rollover, while preserving original text.

## Menu investigation

RIT's full-menu links lead to FD MealPlanner. The public guest search displayed RIT locations, including Gracie's. Selecting a location opened a meal-period chooser explicitly stating that selecting a meal period agrees to its Terms & Conditions. That acceptance was not performed. No provider account, credentials, or private endpoint was used.

Full-menu collection therefore remains unavailable in this stage. Next actions: have an authorized person review/accept the provider terms for the intended use, or request an approved export from RIT Dining. Do not seed the real package with the old invented demo dishes. A future menu adapter needs dated items, meal periods, source attribution, and explicit incomplete/unknown states. Do not infer allergen safety from item names.

## Refresh and failure behavior

The updater performs one requested collection; `--due` selects only expired or failed sections and does nothing if none are due. Linux timer templates are supplied in `deployment/`, but no background scheduler has been installed. `refreshAfter` recommends daily updates for dining, shuttles, and events, and weekly checks for buildings and the academic calendar. See deployment/README.md for hourly deadline checks and missed-run catch-up. The tablet currently imports a package manually through Admin.

Sources are requested serially with a short delay, bounded response size, timeouts, and checked redirects restricted to known campus hosts. Retrieved content is cached within a run. No scripts from the source are executed. The collector saves evidence for debugging and repeatable parser tests.

Do not automatically reapply a previous week's dining hours to a later week. Do not compute live bus arrivals. A frontend may eventually compute *scheduled* departures only after exact service-date rules are confirmed. Do not infer dining or shuttle closures from academic holidays.

## Repeat a run without internet

Use an existing recording and its original run timestamp (see `campus-data.json`). Use a **separate output directory** so test replay cannot replace operational data:

```sh
java -cp 'backend/build/install/backend/lib/*' edu.rit.campus.backend.updater.UpdateMainKt \
  --output /tmp/rit-data-replay \
  --replay /absolute/path/recordings/RUN_DIRECTORY \
  --at 2026-10-27T16:00:00Z
```

Replay verifies source checksums and fails on missing recordings instead of reaching the network. The displayed timestamp is an example: use the actual original `generatedAt`, especially around a week boundary.

## Handoff boundaries

Stage 1 built the collectors. The subsequent 0.3 offline preview added shared validation, persistent imports, PIN protection and the new screens. USB/wireless connections and live AGX integration remain unfinished. The current seven public sections are: Map, Dining, Shuttles, Directory, Campus Life, Calendar, and Ask the Assistant. Keep My Visit as a checklist and remove movement previews from the public flow. Use the robot router's local network for data/questions/captions; USB-C charging and any future USB transport need hardware verification.
