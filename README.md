# AutoNavAlerts (Mapbox version)

AutoNavAlerts is a navigation app for Android Auto.
It shows a map on your car's screen and guides you turn by turn.
On top of that it warns you about speed cameras, low bridges and other points of interest ahead.

A point of interest (POI) is a place marked on the map, such as a speed camera.
The first POI source is PocketGPSWorld, a UK speed camera database you subscribe to yourself.

The app is written in Kotlin.
It is built on the Mapbox Navigation SDK (software development kit) and the Android for Cars App Library.

> **This version uses Mapbox instead of Google.**
> Everything the app took from Google is gone, so that it can run on a phone without Google's services, for example with microG.
> The Google version it replaces is at [commit a844f27](https://github.com/damo2929/AutoNavAlerts/tree/a844f27), and is still the one on Google Play.
> The Mapbox version is not finished. Test releases are on the [releases page](https://github.com/damo2929/AutoNavAlerts/releases).

> **AI-assisted code.**
> This project is written with the help of Claude, Anthropic's AI assistant, through Claude Code.
> A person reviews, tests and is responsible for the code.
> Commits with AI-generated changes carry a `Co-Authored-By: Claude` line.

![The car screen on a route, with the next turn, the speed limit, the trip and a camera alert](docs/images/manual/car-05-route-day.jpg)

*The car screen on a route. The cameras in the picture are made up. **[The manual](docs/MANUAL.md) has pictures of every main screen.***

## What is in this document

1. [Where it stands](#1-where-it-stands)
2. [Which document to read](#2-which-document-to-read)
3. [What the app does](#3-what-the-app-does)
4. [Your Mapbox account](#4-your-mapbox-account)
5. [What is planned but not built](#5-what-is-planned-but-not-built)
6. [Building and installing it](#6-building-and-installing-it)
7. [Signing](#7-signing)
8. [Testing without a car](#8-testing-without-a-car)
9. [How the code is laid out](#9-how-the-code-is-laid-out)
10. [Data and licensing](#10-data-and-licensing)

## 1. Where it stands

**Working on the bench.** The bench is Android Auto's Desktop Head Unit on a computer, with an emulated phone.

- Map, traffic, search, routes, guidance and spoken directions, all from Mapbox.
- PocketGPSWorld cameras and low bridges, downloaded and alerting.
- Charging zones, built in: London's Congestion Charge, Birmingham, Bradford, Bristol, Sheffield, Edinburgh and Glasgow, with their official signs. Not yet driven past in a car. No ULEZ yet.
- Alerts only for cameras on the road you are on.

**Not done yet**

- It has been driven in a real car **only twice, without a route**.
- The full test checklist has not been run on this version.
- Steering a route around a low bridge has not been proved on a real one. The warning on the route preview has been seen working.
- On /e/OS (Android without Google, using microG) the app installs, logs in and downloads its cameras. Its eSpeak speech engine works after a few seconds' set-up on first use.
- Android Auto runs on an /e/OS 16 emulator with microG, once the Google app, Maps and speech app it insists on are installed. It has not been tried on a real phone without Google.

**Before anyone else uses it:** Mapbox's terms ask for a separate licence for in-vehicle apps. That question is still open.

The core logic has 516 unit tests. The Android side has 574 more.

## 2. Which document to read

| You want to | Read |
|---|---|
| See every screen and learn to use the app | [docs/MANUAL.md](docs/MANUAL.md) |
| Know what the app does with your data | [docs/PRIVACY.md](docs/PRIVACY.md) |
| Install this version | [docs/INSTALLATION.md](docs/INSTALLATION.md) |
| Understand every setting | [docs/SETTINGS.md](docs/SETTINGS.md) |
| Know what changed, by day | [CHANGELOG.md](CHANGELOG.md) |
| See open bugs and what is not built yet | [ISSUES.md](ISSUES.md) |
| Test it without a car | [TESTING.md](TESTING.md) |
| Continue the work where it stopped | [CHECKPOINT.md](CHECKPOINT.md) |
| Change the code | [AGENTS.md](AGENTS.md), then [DESIGN.md](DESIGN.md) |

DESIGN.md is the source of truth for how the app behaves.
Section 19 covers Mapbox, and wins where an older section disagrees.
Please read it before changing anything, and write design changes there first.

## 3. What the app does

### Navigation on the car screen

- A Mapbox map with live traffic, in light or dark with the car.
- As much map as possible. The next turn is at the top left, the speed limit and your speed are at the bottom right over the road's name, and the trip's time, distance and arrival are at the bottom left with a stop button.
- Search, camera report and More at the top right. Buttons down the right: sound, and traffic reports if you share usage statistics with Mapbox (off until you turn it on). Zoom in and zoom out are under the sound button.
- Search for a place. Your recent places show before you type.
- Drive to a contact's address. Only the address you pick is sent to Mapbox.
- A route preview with the arrival time and traffic, and up to three routes to choose from.
- Turn-by-turn guidance, spoken in your phone's own voice.
- **It carries on without signal.** The map and roads around you, along your route and around its end are kept on the phone. Search and live traffic need signal.

### Works alongside music

- Music keeps playing in split screen.
- When the app speaks, the music gets quieter. It does not stop.

### Camera and POI alerts

- Three alerts for each camera:
  - a final alert 5 seconds before the camera (you can choose up to 30), never less than 50 yards away. This one always plays while sound is on.
  - a 2nd alert and a 1st alert before it, 7.5 and 15 seconds earlier.
- **Only cameras on your own road alert.** One down a side road stays silent until you turn onto that road, or your route goes that way.
- Alerts know which way a camera faces. One facing the other way does not alert. It is drawn dimmed, so you can see why.
- A camera stays on the map until you have passed it.
- Average speed zones are recognised only when there is another camera with the same limit ahead. The zone ends at its last camera.
- If you are over the limit, the alert says so and names the limit.
- Alerts appear at the bottom of the car map. Tap one to dismiss it.
  When another app fills the screen, the alert comes as a navigation notification instead.
- Import your own POI files: KML, GPX, TomTom OV2 or CSV, zipped or not.
  Each set gets its own icon and spoken text.

### Speed limits

- The limit for the road is always shown next to your speed, in mph or km/h for the country you are in.
- A change of limit ahead is shown on the map as a road sign, and spoken once.
- When you turn onto a road with a different limit, that is spoken too.

### Low bridges

- Set your vehicle's height, in feet and inches or in metres. The car screen asks for it the first time you connect a new vehicle.
- Bridges too low for you alert like cameras. The route preview warns you if one is on the route.
- The height is also sent with each route request, so Mapbox can avoid roads it knows are too low.
- The bridges come from your own PocketGPSWorld subscription.

### Route options

- **Avoid** tolls (on by default), motorways, ferries, tunnels, cash-only tolls, country borders and state borders. Unpaved roads are always avoided where there is another way.
- **Allow** car-share lanes: 2+, 3+ and those that charge a toll.
- They are in the car under **More → Route options**, and on the phone in **Settings**.

### Tell Mapbox about the road

- With statistics sharing on, the speech-bubble button reports a traffic jam, slow traffic, no traffic, a closed road, a wrong speed limit or an accident, in two taps.
- It sends the place and what you chose. It never sends a picture of the map, or any camera.

### Report a camera with two taps

- Tap the camera with a plus in the car. The app takes your position, speed and direction at that moment, and the limit of the camera you are being warned about, if there is one. Pick Fixed, Mobile or Specs to save it; without a pick nothing is kept.
- **You review and send reports to PocketGPSWorld only in the phone app, never while driving.**

### Speed and position from the car

- When the car shares them through Android Auto, the app uses the car's own speed and GPS position.
  The phone's GPS stays ready as a backup.
- The phone's position comes from Android itself, not from Google's location service.

### PocketGPSWorld cameras, with your own subscription

- Uses the **TomTom OV2** download. Every file in it becomes its own set, and sets are never merged.
- The app checks PocketGPSWorld's update feed once a day and downloads a new release by itself.
- New cameras are never swapped in while you are navigating.

## 4. Your Mapbox account

Maps, search and routes are billed to the person using them.
So each user logs in to their own Mapbox account, and there is no built-in token.
A token is a code that lets the app use Mapbox on your account.

1. In the phone app, open **Settings → Mapbox account**.
2. Press **Log in to Mapbox**, or **Create an account**.
3. On Mapbox's site, create a token called AutoNavAlerts and copy it.
4. Back in the app, press **Paste token**.

The token is stored encrypted on the phone, and used straight away.

**Billing.** Each month has a free amount.
With no payment card on your account, Mapbox can't bill you. It stops at a monthly limit instead, and the map, search and routes stop with it until you add a card. See [Mapbox's page on this](https://docs.mapbox.com/accounts/guides/demo-access/).
With a card, you are billed for anything past the free amount, and there is no spending limit you can set. Please check your use on Mapbox's site.

## 5. What is planned but not built

- Mapbox's own speed cameras alongside PocketGPSWorld's.
- Electric car charging and routing, once Mapbox offers them on its free tier.
- A Home Assistant people finder: navigate to a family member's live location.

The full list is in [ISSUES.md](ISSUES.md).

## 6. Building and installing it

Test releases are on the [releases page](https://github.com/damo2929/AutoNavAlerts/releases). This section is for building it yourself.

You need:

- a Java runtime to start Gradle. Gradle downloads JDK 21 itself.
- the Android SDK, with platform 37.0, build-tools 37 and platform-tools.
  Put its path in `local.properties` as `sdk.dir`. That file is never committed.

You do not need a Mapbox token to build.

```bash
echo "sdk.dir=$HOME/Android/Sdk" >> local.properties
./gradlew :core:test :app:testDebugUnitTest   # unit tests
./gradlew :app:assembleDebug                  # app/build/outputs/apk/debug/app-debug.apk
```

The app is built for 64-bit ARM phones only.
For an emulator that cannot run ARM code, such as /e/OS, add `-PbenchX86` to a debug build.

[docs/INSTALLATION.md](docs/INSTALLATION.md) covers putting it on a phone and setting it up.

## 7. Signing

All official builds are signed with one shared key, kept in a private repository and never here.
A build you make without it is signed with your own debug key, and works the same.

Technical detail: DESIGN.md §13.3.

## 8. Testing without a car

Use Android Auto's **Desktop Head Unit** on a computer.
[TESTING.md](TESTING.md) has the full bench set-up, test data and a checklist.

- `tools/bench.sh` starts the emulator and the head unit.
- `tools/drive.py` moves the emulator's GPS along real roads.
- `tools/scenario.sh` runs scripted camera drives. `tools/scenario.sh one-drive` does several in one. For another example, `tools/scenario.sh turn-in` checks that a camera down a side road is silent until you turn in, and prints PASS or FAIL.

## 9. How the code is laid out

| Module | What it holds |
|---|---|
| `:core` | Plain Kotlin logic, tested without Android: geo maths, the grid index, importers, the alert engine, templates, the PocketGPSWorld feed and page parsing |
| `:app` | The Android app: car screens (Car App Library), the Mapbox map and guidance, the Room database, WorkManager jobs, and the Compose phone screens |

Every source file starts with a comment that names its DESIGN.md section, the thread it runs on and the rule it upholds.

Main versions: AGP 9.4.1, Kotlin 2.4.21, Gradle 9.8.1, Car App Library 1.8.0, Mapbox Navigation SDK 3.37.1.
Android: minSdk 26, targetSdk 36, compileSdk 37.

## 10. Data and licensing

- The code is licensed under the **Apache License 2.0**. See [LICENSE](LICENSE) and [NOTICE](NOTICE).
- **Everything in the app that isn't ours, with its version and licence,** is listed in it: Settings → Third-party software and data. The build makes the list (`assets/sbom.json`, CycloneDX): the libraries, the charging zones, and [the other data and artwork](app/third-party-data.txt).
- Northern Ireland's border is © OpenStreetMap contributors, under the Open Database Licence. Most of the plain button pictures are Google's Material Icons, under the Apache License 2.0.
- **PocketGPSWorld data is never included in this repository or in the app.**
  - Each user signs in with their own subscription and gets their own watermarked copy, under PocketGPSWorld's licence.
  - That copy stays in private app storage and is excluded from backups. No camera position is sent to Mapbox.
  - Test fixtures are made up, and `.gitignore` blocks PocketGPSWorld files.
- **The charging zones** are built only from what Transport for London and six councils publish. **No PocketGPSWorld data was used.** How they were made is in full below.
- Mapbox's maps and services are used under Mapbox's terms, with your own account. Map data © Mapbox, © OpenStreetMap.

### Where the charging zones came from

1. **Finding them.** The outlines were found on 2026-12-31 in public catalogues: ArcGIS Online, data.gov.uk, opendata.scot and the councils' own open data pages. Only one that the body running the zone publishes, under the Open Government Licence, was taken.
2. **Fetching them.** `tools/zone-outlines.py` asks each publisher's own server, at the address below, for the whole outline in latitude and longitude (`f=geojson`, `outSR=4326`). The server does that conversion.
3. **Writing them.** The tool copies every ring and every corner, in the figures it was given, into `core/src/main/resources/io/autonav/alerts/core/nav/zone-outlines.txt`. Nothing is simplified, moved, added or left out. The file starts with where it came from, the date it was fetched, and each publisher and address.
4. **What was not used.** **No PocketGPSWorld data was used to build them**, and the tool never reads any. None came from OpenStreetMap either. Both were laid over the outlines once afterwards, to judge them; nothing was changed as a result. The app's rule that a road counts once it is 15 m inside was picked by trying sample routes against OpenStreetMap's outlines.
5. **Keeping them right.** They change only when someone runs the tool again and a new version of the app goes out. Edinburgh's is labelled "Proposed" by its council; it is the same shape as the zone in force.

| Zone | Published by | Their last edit | Open Government Licence | Address |
|---|---|---|---|---|
| London Congestion Charge | Transport for London | 2026-07-31 | stated on its page | <https://services1.arcgis.com/YswvgzOodUvqkoCN/arcgis/rest/services/Congestion_Charge_Zone/FeatureServer/8> |
| Birmingham Clean Air Zone | Birmingham City Council, on Transport for West Midlands' server | not given | stated on its page | <https://maps.tfwm.org.uk/server/rest/services/Hosted/Clean_Air_Zone/FeatureServer/0> |
| Bradford Clean Air Zone | City of Bradford Metropolitan District Council | not given | linked from its page | <https://gis.bradford.gov.uk/server/rest/services/Open_Data/Clean_Air_Zone_Boundary/MapServer/0> |
| Bristol Clean Air Zone | Bristol City Council | 2023-11-08 | stated on its page, no version | <https://services2.arcgis.com/a4vR8lmmksFixzmB/arcgis/rest/services/Clean_air_zone_hosted/FeatureServer/0> |
| Sheffield Clean Air Zone | Sheffield City Council | not given | stated on its page and data.gov.uk | <https://sheffieldcitycouncil.cloud.esriuk.com/server/rest/services/AGOL/OpenData/MapServer/28> |
| Edinburgh Low Emission Zone | City of Edinburgh Council | 2023-11-08 | stated on opendata.scot | <https://services-eu1.arcgis.com/FgpikkYuSUOuITxp/arcgis/rest/services/Low_Emission_Zone/FeatureServer/59> |
| Glasgow Low Emission Zone | Glasgow City Council | not given | stated on its page; Crown copyright and database right 2022, OS licence 100023379 | <https://www.mapping.glasgow.gov.uk/arcgis_web/rest/services/OPEN_DATA/Low_Emission_Zone/MapServer/0> |

**Aberdeen, Bath, Dundee, Newcastle and Portsmouth** are only in the Google Play test. Their councils publish an outline but no licence, and have been asked for permission. The file isn't in this repository, and a build without it works.

Contains public sector information licensed under the [Open Government Licence v3.0](https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/). Contains OS data © Crown copyright and database rights.

The icons are the official road signs' symbols, made by `tools/road-signs.py` into the SVGs in `docs/signs/` and the same shapes for Android, which can't draw an SVG itself:
- **Clean air zone**, the cloud with the zone's class: the Department for Transport's drawing S 68, from its authorisation of Bristol's signs (<https://assets.dft.gov.uk/trafficauths/case-4905.pdf>, last page). The class is GOV.UK's (<https://www.gov.uk/guidance/driving-in-a-clean-air-zone>): D for Birmingham and Bristol, C for Bradford and Sheffield.
- **Low emission zone**: Transport Scotland's drawing S 69 (S) (<https://www.transport.gov.scot/media/51876/working-drawing-s69.pdf>).
- **Congestion charge**, the C: drawn by us to the proportions in the Department for Transport's drawing NS 67, in the red GOV.UK gives for sign images. That drawing says it must not be reproduced, so it was not copied; GOV.UK lets anyone reproduce the signs themselves, accurately (<https://www.gov.uk/guidance/traffic-sign-images>).

Traffic signs are Crown copyright.

**Network Rail's low bridges:** 4,017 with their signed heights, from [its own list](https://www.networkrail.co.uk/running-the-railway/looking-after-the-railway/bridges-tunnels-and-viaducts/the-risk-of-bridge-strikes/prevention-of-bridge-strikes/) of 2025-08-11. The file isn't in this repository, as Network Rail has been asked for permission and hasn't answered; a build without it works, with PocketGPSWorld's bridges only (DESIGN §6.5b).

**Four more official low bridge lists:** Transport for London (862), Northern Ireland's Department for Infrastructure (88), Highland Council (48) and Perth & Kinross Council (22), under open licences ([NOTICE](NOTICE)). No PocketGPSWorld data was used. `tools/update-lists.sh` fetches every list again.

**Road tunnels with a height limit:** eight, each at the height the law or its operator gives, and 11 more points from Transport for London's list. Entrances are from OpenStreetMap, © OpenStreetMap contributors, Open Database Licence (DESIGN §6.5c).

**OpenStreetMap's cameras:** 3,421, © OpenStreetMap contributors, in a [file of their own](core/src/main/resources/io/autonav/alerts/core/poi/osm-cameras.txt) under the [Open Database Licence](https://opendatacommons.org/licenses/odbl/1-0/). They start switched on, and are never mixed with PocketGPSWorld's (DESIGN §6.8).

**Lufop's cameras** are not in this repository or the app: the user can fetch them from a public site that says they are Lufop.net's, with no licence given (DESIGN §6.8a).

**Level crossings:** 1,418 on public roads, from [Network Rail's own list](https://www.data.gov.uk/dataset/level-crossings-data) of 2025-07-20, under the Open Government Licence, fetched by `tools/level-crossings.py` with nothing changed. Another 152 on heritage and narrow gauge railways are from OpenStreetMap, © OpenStreetMap contributors, in a [file of their own](core/src/main/resources/io/autonav/alerts/core/poi/heritage-crossings.txt) under the [Open Database Licence](https://opendatacommons.org/licenses/odbl/1-0/). No PocketGPSWorld data was used. The icons are the Highway Code's two level crossing signs. Tramways and Northern Ireland's main railway are not in it (DESIGN §6.7).

---

First published: 2026-10-11
Last updated: 2026-12-30
