# Technology and source notes

Initial technology evaluation: September 29–30, 2026. Updated for the Android submission build.

## Why Kotlin and Compose

Kotlin is the Android-focused choice for this single-platform tablet. Jetpack Compose is Android's recommended modern UI toolkit and supports responsive layouts and native accessibility. Java/XML would add more UI plumbing; Flutter and React Native would add a second framework/runtime without a current cross-platform requirement. An installed Android application supports local campus-data storage and operation on the mounted tablet.

A plain Kotlin core shares contracts and demo behavior with a small Kotlin/JVM backend. The production Jetson stack may use a different language; consistency here does not require rewriting that stack.

Primary references:

- Android Compose-first: https://developer.android.com/develop/ui/compose/first
- Kotlin for Android: https://kotlinlang.org/docs/android-overview.html
- Architecture recommendations: https://developer.android.com/topic/architecture/recommendations
- Adaptive app guidance: https://developer.android.com/develop/ui/compose/build-adaptive-apps
- Physical-device installation: https://developer.android.com/studio/run/device
- Compose compiler setup: https://developer.android.com/develop/ui/compose/setup-compose-dependencies-and-compiler
- AGP 8.9 compatibility: https://developer.android.com/build/releases/agp-8-9-0-release-notes

The build deliberately pins a compatible stable set rather than mixing the newest releases: Kotlin/Compose compiler 2.1.20, AGP 8.9.2, Gradle 8.11.1, Compose BOM 2025.04.01, SDK 35. AGP's documented Gradle/JDK/API requirements were checked. Versions can be upgraded as a coordinated change after this demo. These are not claimed to be the latest versions.

## Campus content

- Official interactive map: https://maps.rit.edu/explore
- Map source page: https://www.rit.edu/parking/
- Bundled PDF: https://www.rit.edu/parking/sites/rit.edu.parking/files/2026-08/Campus%20Map_PATS_2026-08-11.pdf
- Student Alumni Union: https://www.rit.edu/facilities/student-alumni-union
- Gordon Field House: https://www.rit.edu/venues/gordon-field-house
- SHED: https://www.rit.edu/news/inside-the-shed
- Dining locations: https://www.rit.edu/dining/locations
- Artesano: https://www.rit.edu/dining/location/artesano-bakery-cafe
- Transportation: https://www.rit.edu/parking/

The map was downloaded from the current printable-map link on RIT Parking, inspected visually, and included unchanged. Its publisher identifies it as an August 2026 parking/campus map. Retain copyright/source attribution. No claim of official endorsement is made. Distribution beyond the project should review campus branding and map reuse requirements.

Building names and abbreviations correspond to the map. Descriptions are brief paraphrases of campus source material. Highlight points are approximate image positions estimated from labeled buildings, not surveyed or geographic coordinates.

The current application uses collected dining hours, shuttle timetables, public events and academic dates. Each dataset carries source and coverage information. Full dining menus remain unavailable. Earlier sample catalogs and scripted responses remain in legacy development code but are not used by the current Android entry point. See [API and scraping handoff](API_AND_SCRAPING_HANDOFF.md) for collection and maintenance details.
