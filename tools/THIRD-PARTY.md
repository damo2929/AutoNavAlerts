# What the tools, the build and the tests use

None of this is in the app. What is in the app is in [NOTICE](../NOTICE) and, on the phone, in Settings → Third-party software and data.

## Our own tools

They are Python 3 with its standard library only, or shell scripts. What each one needs or fetches besides:

| Tool | Uses | Whose, and its licence |
|---|---|---|
| `bridge-heights.py` | The low bridge lists, which go into the app; `pdftotext` | Network Rail, Transport for London, the Department for Infrastructure in Northern Ireland, Highland Council and Perth & Kinross Council: [NOTICE](../NOTICE); Poppler, GNU General Public License |
| `zone-outlines.py` | The zones' outlines, which go into the app | Transport for London and six councils, Open Government Licence: [NOTICE](../NOTICE) |
| `road-signs.py` | The road signs' official drawings, which go into the app; `pdftocairo` | Department for Transport and Transport Scotland, Crown copyright, Open Government Licence: [NOTICE](../NOTICE); Poppler, GNU General Public License |
| `bridge-signs.py` | The height limit sign's drawing P 629.2A and the Transport Heavy alphabet, TH 2 and TH 3, which go into the app; `pdftocairo` | Department for Transport, Crown copyright, Open Government Licence: [NOTICE](../NOTICE); Poppler, GNU General Public License |
| `tunnels.py` | The heights of eight road tunnels, and their entrances through the Overpass API, which go into the app; `pdftotext` | legislation.gov.uk, Transport for London, Merseytravel and TT2; © OpenStreetMap contributors, Open Database Licence: [NOTICE](../NOTICE) |
| `osm-cameras.py` | Speed and red light cameras, and the roads beside them, through the Overpass API, read by the app's own `OsmCameras`; the cameras go into the app | © OpenStreetMap contributors, Open Database Licence: [NOTICE](../NOTICE) |
| `level-crossings.py` | The lists of level crossings, which go into the app; the second through the Overpass API | Network Rail, Open Government Licence; © OpenStreetMap contributors, Open Database Licence: [NOTICE](../NOTICE) |
| `update-lists.sh` | Runs the ones above that fetch lists | |
| `drive.py` | Test routes from the OSRM demonstration server; roads and cameras from the Overpass API | © OpenStreetMap contributors, Open Database Licence |
| `bench.sh`, `scenario.sh`, `drive.py` | The Android SDK's `adb` and emulator, and Android Auto's Desktop Head Unit | Google, Android SDK licence |
| `camera_icons.py`, `check-docs.py`, `open_data.py` (shared by the data tools) | Nothing else | |

The scenarios in `scenarios/` are made up.

## The build and the tests

Versions are in `gradle/libs.versions.toml` and `gradle/wrapper/gradle-wrapper.properties`.

- **Apache License 2.0:** Gradle and its wrapper, the Android Gradle plugin, the Kotlin compiler, KSP, the Room and Hilt compilers, AndroidX's test libraries, OkHttp's MockWebServer.
- **MIT License:** Robolectric.
- **Eclipse Public License 1.0:** JUnit 4.
