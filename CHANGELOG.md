# Change log

What changed for the person using the app, by day. Each entry names the DESIGN.md section that holds the rule, where there is one; the commit history has the rest. Newest first.

## 0.2.2-2027-01-01.3 (versionCode 13), for the Google Play test

- **Five more charging zones, for testing**: Aberdeen, Bath, Dundee, Newcastle and Gateshead, and Portsmouth. Only in the Google Play test, until the councils give permission (DESIGN §6.6).
- **Charging zones are on the car's map**, in purple with their road sign along the edge, for electric cars too, which aren't warned of most of them. **Show on map** in a zone's card takes it off (DESIGN §6.6).

## 0.2.2-2027-01-01 (versionCode 11)

On GitHub Releases, without Network Rail's low bridges. Google Play gets versionCode 13 instead.

- **The map moves smoothly on a phone with animations turned off.** It jumped once a second there (DESIGN §19.5).
- **On a side street, the app no longer tells you the limit of the road you just left.** With no route set, it could take a turn round the street's roundabout and back out as your way (DESIGN §19.6a).
- **Speed limits are spoken in the right order after a turn**, the road you are on first. A new limit that only shows in the last 30 m is now spoken just after its sign, once you are on that road, so one on a road you don't take is not told (DESIGN §8.4a, §19.6c).

## 0.2.1-2026-12-31 (versionCode 10)

On GitHub Releases, **without Network Rail's low bridges**: they wait for its permission. The Google Play internal test has them.

- **Charging zones**: a new **Zones** tab, with nothing to download: London's Congestion Charge, Birmingham, Bradford, Bristol, Sheffield, Edinburgh and Glasgow, each with its official road sign and a switch. You are warned once as you come up to one. They are built only from the outlines Transport for London and the councils publish, with no PocketGPSWorld data; any zones downloaded from there are removed. There is no warning for London's ULEZ, nor in Aberdeen, Bath, Dundee, Newcastle or Portsmouth (DESIGN §6.6).
- **Low bridges say whose they are**: PocketGPSWorld's are now "PGW Bridge - 13ft 6in" on the map and in the lists, those already on your phone too. The spoken alert is unchanged. Every bridge has the same icon, the Highway Code's height limit sign with its own height on it (DESIGN §6.5, §6.5b).
- **Nothing on a side road alerts before you turn onto it.** With no route set, the app could take Mapbox's guess at a turn for your road (DESIGN §19.6a).
- **The Bridges tab is now called Safety**, grouped by whose list each thing is from, with a switch for each list (DESIGN §6.5, §6.5b).
- **Official low bridges come with the app**, with no PocketGPSWorld login needed: 4,017 from Network Rail, and 1,020 from London, Northern Ireland, Highland and Perth & Kinross. Where they and PocketGPSWorld have a bridge, the official height is used; bridges side by side show as one, the lowest (DESIGN §6.5b).
- **Road tunnels with a height limit**: Rotherhithe, Blackwall, Silvertown, Dartford, Mersey and Tyne, each at its published height and told only on the way in (DESIGN §6.5c).
- **Every height is in your unit**, feet and inches or metres, by Settings → Show heights in: bridge and tunnel names, signs and alerts too (DESIGN §6.5a).
- **Before a camera round a bend, the final alert comes at its proper time**: it was up to 25 m early (DESIGN §11.1).
- **More fits on a big car screen**: the panels there are smaller, a camera alert no longer gives the distance or limit twice, and the road's name moves up a line for an alert instead of going (DESIGN §12.1).
- **OpenStreetMap's cameras**, a group of their own on the Cameras tab, switched on from the start, with **Update now** to fetch the latest. Your own cameras come first where both have one (DESIGN §6.8).
- **More cameras if you want them**: **Get cameras** under Lufop on the Cameras tab fetches a second free list, used where OpenStreetMap and your own have none. It has no directions, so they alert both ways (DESIGN §6.8a).
- **Level crossings**: 1,418 on public roads from Network Rail, and 152 on heritage railways from OpenStreetMap, on the map and told like cameras, with the road sign for their kind. They come with the app; switch any kind off on the Safety tab. Not tramways or Northern Ireland's main railway (DESIGN §6.7).
- **Each route on the preview says which charging zones it goes through**, and how far off, so you can take one that goes round. A congestion charge is in red. Low bridges are on every route now too. A reroute into another one is said too (DESIGN §6.6).
- **Electric cars aren't warned of clean air or low emission zones**, which don't charge them. A congestion charge is told whatever the fuel (DESIGN §6.6).
- **"This route has an unpaved road" is now said of the route that has it**: it was the first route's, shown on whichever you picked (DESIGN §19.6e).
- **The PocketGPSWorld login is on the Settings tab**, since the cameras and the bridges both use it (DESIGN §13 item 8).
- **Third-party software and data**: Settings lists every library in the app, the data and artwork that come with it (the charging zones, Northern Ireland's border, the road signs, Google's Material Icons), and the PocketGPSWorld data on your phone, with versions and licences (DESIGN §13 item 13).
- **"Navigate to" links from other apps now work in the car.** A `google.navigation:` link did nothing, and a `geo:0,0?q=` link lost its position (DESIGN §9.1).
- **Downloading the low bridges twice within 4 hours could give you the old ones** under the new date. The app now always gets the file made for it, and refuses one that isn't what it asked for (DESIGN §6.5).
- **PocketGPSWorld's copyright mark is no longer a low bridge**: each height had one extra, far from any bridge. Press **Force re-download low bridges** once to be rid of them (DESIGN §6.6).
- **No POIs change while you are navigating**, even if the route starts during a download. Importing a file by hand waits too (DESIGN §6.2).

## 0.2.0-2026-12-31 (versionCode 9)

- **Settings no longer has "Connecting to a car"**, nor the developer-mode steps. They are in [docs/INSTALLATION.md](docs/INSTALLATION.md) (DESIGN §13 item 12).
- **Satellite view is gone**, because its pictures often didn't load. Its buttons and switch are gone and the car always shows the road map (DESIGN §8).
- **Nothing of Google's navigation is left**, old place IDs and limit sources on an updated phone included. Your recents and reports stay (DESIGN §19.2).
- **Alert lead time now sets the final alert**: 5 to 30 seconds before the camera. The 2nd and 1st come 7.5 and 15 seconds before it. It starts at 5, which is what it was (DESIGN §11.1).
- **You choose how many seconds ahead a new speed limit is said**: Settings → Alerts → Speed limit lead time, 5 to 30, starting at 20 (DESIGN §8.4a).
- **The chime before the passing alert is gone**; it never worked (DESIGN §12.3).
- **The small screen with music open is laid out again**: all the buttons, the 3 dots included, are smaller and together at the top right, so the trip, the camera alert and the road's name have the whole bottom row (DESIGN §8).
- **The recentre button shows when the map isn't following the car, and only then**, on a route too. The button for the whole route, which looked like it, is gone (DESIGN §19.5a).
- **+ and − are at the right-hand edge under the sound button** (DESIGN §19.5a).
- **The limit and your speed are at the bottom right, over the road's name**, on every screen (DESIGN §19.5a).
- **The turn at the top left is 12% bigger** (DESIGN §19.5a).
- **The trip card, the road's name, the limit with your speed and the camera alert are bigger**, the same with music open or closed and on every screen (DESIGN §19.5a).
- **Only Mapbox's logo stays on the car map**: the copyright text is in the phone's About (DESIGN §19.5).
- **Save current zoom as default**, in the 3-dots menu: that car's map starts at that zoom from then on; each car keeps its own (DESIGN §19.5a).
- **Zoom in and zoom out stay on the car's map**. They used to show only for a few seconds after a tap (DESIGN §19.5a).
- **Unpaved roads are always avoided**, with no setting; the preview says so when there is no other way (DESIGN §19.6e).
- **Diagnostics can be switched off** in Settings (DESIGN §15.5).
- **The Alerts settings are shorter and clearer** (DESIGN §13).
- **A new speed limit is said sooner**: about 20 seconds ahead; sooner after a turn; and in time when two changes come close together or you pass the same place twice (DESIGN §8.4a).
- **The speed-limit download is gone.** Limits come from Mapbox and the cameras; where neither has one, the sign shows "–". An older version's file is deleted from the phone (DESIGN §19.6c).
- **Location "While using the app" is enough.** The app no longer asks for location all the time; alerts and the map carry on with the phone locked and its screen off (DESIGN §9.3).
- **Nothing is shared with Mapbox for its statistics unless you turn it on.** Updating turns it off too. The traffic report button on the car's map is hidden while it is off, and Settings says so (DESIGN §19.5, §19.5b).
- **Settings → About links to the privacy policy** (DESIGN §13.3).

## 2026-12-30

- **Version 0.1.0-2026-12-30.2 (versionCode 8)**, the first release of the Mapbox version, with everything below, on GitHub Releases.
- **The map no longer goes blank without signal.** The map and roads around you, along your route and around its end are kept on the phone (DESIGN §19.5c).
- **A route worked out without signal no longer says "light traffic"** (DESIGN §19.5c).
- **There is a privacy policy**: [docs/PRIVACY.md](docs/PRIVACY.md).
- **There is a manual** with pictures of every main screen: [docs/MANUAL.md](docs/MANUAL.md).
- **Mapbox's logo stays in view** when the music card opens beside the map, and when you come back from a list (DESIGN §19.5).
- **Bridge heights are spoken properly**: "12 foot 9 inches" or "3.9 metres", not "12 ft 9 in" or "3.9 m" (DESIGN §7.2).
- **The map opens over the UK** until the first GPS position, not over Africa (DESIGN §19.5).
- **The map comes back facing the way you are going** when you close a list, or the last way when you are parked. It used to come back facing north and turn round for about 3 seconds (DESIGN §19.5).
- **Android Auto works on /e/OS 16**, on an emulator so far. It needs three Google apps installed beside it (docs/INSTALLATION.md section 4).
- **The voice works on /e/OS**: the app gave up before /e/OS's speech engine had set up its voice (DESIGN §12.3).
- **A phone that can't speak now says so**, in the car and in Settings, with a button to fix it; alerts still show and beep (DESIGN §12.3).
- **Reporting a camera takes two taps**: the button is now a camera with a plus, and it takes your position, speed and direction at that moment. Pick Fixed, Mobile or Specs to save it for checking on the phone; without a pick nothing is kept. The spoken comment is gone, and the app no longer asks for the microphone. Your speed is never sent (DESIGN §8.5).
- **Satellite or map from the More menu**: its first row switches the view and goes back to the map (DESIGN §8).
- **All the buttons on the car map match**, light by day and dark at night, in one shape. Search, camera report and More stayed dark by day (DESIGN §8).
- **The turn card is light by day and dark at night**, like the rest of the screen; it was dark all the time (DESIGN §19.5a).
- **Only cameras on your own road alert**: one down a side road stays silent until you turn onto it (DESIGN §19.6a).
- **Turn onto a road with a different speed limit and it is spoken**; changes ahead now come from Mapbox (DESIGN §19.6c).
- **Cameras stay on the map until you pass them**, whichever way you drive; they vanished on most headings (DESIGN §19.5).
- **Tell Mapbox about traffic**: a speech-bubble button on the car map reports a jam, slow or clear traffic, a closed road, a wrong speed limit or an accident in two taps (DESIGN §19.5b).
- **More route options**: avoid motorways, ferries, tunnels, unpaved roads, cash-only tolls and borders, and allow car-share lanes, in the car and on the phone (DESIGN §19.6).
- **Maps, routes, guidance, traffic and search are Mapbox's**, on your own Mapbox account; nothing from Google is left in the app (branch `mapbox-navigation` only; DESIGN §19).
- **A new car screen, made of Mapbox's own panels**, with as much map as possible: the turn at the top left, the limit and your speed side by side at the top, the trip with Stop at the bottom left, the road's name at the bottom right. Satellite, + and − come up when you tap the map. All of it follows the car's light or dark (DESIGN §19.5a).
- **A camera alert no longer pushes the trip or the road's name off the screen** where they all fit (DESIGN §19.5a).
- **Routes avoid roads too low for your vehicle** where Mapbox knows the height, if you set one (DESIGN §19.6). Not yet tried on a real low bridge.
- **Recents moved into Search**, with their address, each place once (DESIGN §8.2).
- **Speed limit changes ahead are shown as round, red-ringed signs** on the car map, like the ones on the road, instead of grey boxes (DESIGN §8.4a).
- **iGO camera files are no longer supported**: PocketGPSWorld cameras always come from the TomTom OV2 download, and importing an iGO file says why it is refused (DESIGN §5.2).
- **The car screen asks how tall a new vehicle is**, the first time you connect to it and only while stopped. Each vehicle keeps its own height for the low bridge alerts. Type it in feet and inches or in metres; **Show heights in** picks the one you see, whatever units the app uses for speed (DESIGN §6.5a).
- The speed limit on the car screen has its unit under it, like the speed (DESIGN §8.4).
- **Units follow the country you're in**: mph in the UK, km/h in Ireland and the rest of Europe, from the GPS. Settings → Car screen → Units still lets you fix them (DESIGN §13.5).
- The phone's position comes from Android's own GPS, not Google's location service (DESIGN §19.4).
- **An electric car turns on Energy-efficient routes by itself**, if it tells Android Auto what it runs on, or if you pick Electric under Settings → Vehicle → Fuel type. The car's own answer comes first. Turn it off and it stays off. This needs a new permission, "Car fuel type" (DESIGN §10.6b).

## 2026-12-27

- **Version 0.1.0-2026-12-27 (versionCode 6)** on Google Play internal testing and GitHub Releases, with everything under 2026-12-26.
- **POI layers closes if it is opened while the car is already moving**, when Android Auto doesn't know you're driving (DESIGN §8).

## 2026-12-26

- **Our map buttons follow light and dark like Android Auto's own**: Satellite, zoom, recentre and the Stop X are white with dark icons by day and dark with white icons at night. They were dark all the time (DESIGN §8).
- **The icons in the car's menus show by day**: on More, Search and Contacts they were white on white in light mode (DESIGN §8).
- **POI layers in the car can only be changed while parked**; the page closes when you drive off, and lists the cameras first (DESIGN §8).
- **With km/h units, camera reports save the right limit**: it was the km/h figure labelled mph. More → GPS and the alert slider's examples are in km/h too, and the passing alert's minimum in metres (DESIGN §8.5).
- **A camera download that can't be read never removes the cameras you have**: switching between OV2 and iGO did, if every new file failed. The error is now one line (DESIGN §5.2).
- **The Cameras page and Settings say what really happens**: a refused PocketGPSWorld login is no longer shown as saved, old login messages clear, a sync held back by navigation says so, and the texts on deleting sets, Wi-Fi, the alert lead time, the over-limit warning and the Google APIs a key uses are corrected (DESIGN §13).
- **The final camera alert comes 5 seconds before the camera** at your speed, never less (it was meant to be 3 seconds, and came 2 to 2.6 seconds before on the last drives). The 1st and 2nd alerts come 2 seconds earlier with it, and the "now" card stays up until you reach the camera (DESIGN §11.1).
- **The car is in the middle of the map in right-hand-drive cars**: with the music panel on the left and the map on the right, the car was drawn well to the left of the map's middle. The app took the map's true area for one of Android Auto's cards (DESIGN §8 "The car centres itself").
- **More of the road ahead during a route**: the car now sits as low on the screen with a route as without one, on every size of car screen; it sat higher on short, wide screens (DESIGN §8).
- **A smaller camera alert**: the alert card on the map is a third less high, with the timer bar straight under the icon and larger text on sharp screens. It and the speed display grow with the size of the car's screen. It and the speed panel sit lower, level with the bottom of Android Auto's own bar (DESIGN §12.1).
- **The recentre button no longer covers the speed on small screens**: the buttons start higher and close up when the screen is short (DESIGN §8).
- **The map starts one step further out**: zoom 16 instead of 17. + and − work as before, and your chosen zoom still lasts the whole drive (DESIGN §8).

## 2026-12-24

- **The OpenStreetMap speed limit download works again**: in every installed (release) build since 25 October it stopped before it started and showed "Waiting for Wi-Fi" for ever, and Geofabrik has since moved the files. Both are fixed, and a download that can't start now says it failed (DESIGN §8.4a).
- **Less work for the phone while driving**: the car map draws 20 times a second instead of 60, which halved the app's processor use on the bench (DESIGN §8, §14).
- **Time, distance and arrival are on the turn card at the top**, on their own line ("40 min · 25 mi · 22:52"), and the card at the bottom left is gone. **Stop** is a dark X just under the turn card (DESIGN §8; decided in October, brought over now).
- **Each route names its main road** in the preview: "Fastest via M1 and A38", "Via A61" (DESIGN §8.3a).
- **The map buttons are always dark**, like Android Auto's own (DESIGN §8).
- **Alerts have more room** during a route, so their text is no longer cut short beside the music panel (DESIGN §12.1).
- **The More menu no longer jumps while driving**: Recents and Satellite map are off it again, as decided in October (both are on the map screen), and the shorter list holds its rows still while the GPS figures update (DESIGN §8).
- **More → Alerts and Recents open again**: Refresh and Clear all are now the last row of their lists; as buttons they crashed the car app. The Recents icon is drawn properly.
- **Saving the Maps key no longer closes the app**: saving it again changes nothing, and a different key asks you to close and reopen the app (DESIGN §1.4).
- **A smaller app**: the installable file drops from 59 MB to 25 MB. It now needs a 64-bit phone, which nearly every phone since 2017 is (DESIGN §14).
- **Google's latest navigation software**: Navigation SDK 8.2.0, Android Auto library 1.8.0 (with a security fix) and Places 6.1.0. The new SDK's Bluetooth positioning is left out, so the app asks for no Bluetooth permission (DESIGN §1).
- **The car always centres itself on the map**: beside the media panel the car could sit well to the right, with our buttons and the speed panel hidden behind the panel, because Android Auto hadn't said how much of the screen the map gets. The app now asks for it when a drive starts (a loading card may flash for a moment), and puts the car back in the middle by itself if it is ever drawn off it (DESIGN §8).
- **Two alerts at once now come one after another, the most important first**, on the screen as well as in the voice. Before, the card of a less important alert could cover the passing alert's. Each card shows as its words start (DESIGN §12.1).
- **The passing alert no longer waits its turn to speak**: it cuts in on whatever is being said, a direction included, and the interrupted alert is said again afterwards if it still matters (DESIGN §12.3).

## 2026-11-01 — version 0.1.0-2026-11-01

- **Alternative routes on every preview**: the route preview now lists Google's alternative routes too, up to three rows (Fastest, Energy-efficient when that option is on, Alternative 1, 2), whether or not Energy-efficient routes is on; Go names the one picked (DESIGN §8.3a).
- **Low bridges on your route**: Google's routing can't avoid low bridges, so the route preview now says when the route passes one of yours, how many and how far to the first ("3 low bridges, first in 3.2 mi, lowest 6ft 3in"), and a reroute that brings a new one says so on the car screen and out loud (DESIGN §6.5).
- **Low bridges**: a new **Bridges** tab downloads PocketGPSWorld's low bridges with your camera login, one set per signed height. Set your **Vehicle height** and a **Safety height** (0 to 1 m) in Settings → Vehicle and low bridges: a bridge no higher than your vehicle plus the safety height alerts like a camera, in three stages; the others show on the map only. Download only when you press the button; **Force re-download low bridges** is in Settings (DESIGN §6.5).
- **The camera alert comes in time to hear it**: the final "camera now" alert comes 3 seconds before the camera at your speed, never less than 50 yards (it was 1 second, never less than 20 yards). At motorway speed the old alert was still talking as you passed the camera. The 1st and 2nd alerts are now counted out from it, so at 70 mph with the default 15 seconds they come at about 563 m and 329 m (they were 469 m and 235 m). Average-speed zones still start and end at their cameras (DESIGN §11.1).
- **Easier buttons on the car map**: Satellite, + / − and recentre now react to a tap anywhere on the button, on its edge or just beside it, not only near the middle. A tap between two buttons goes to the nearer one (DESIGN §8).
- **Zoom in half a step further**: + now goes to zoom 17.5 (it stopped at 17). Google's road map still draws traffic there; from 18 it doesn't, so the map stops at 17.5. It still starts at 17, and − from 17.5 goes back to 17 (DESIGN §8).
- **Go waits for the route**: pressing Go before the route has finished loading, or after it failed, no longer starts navigation with no route (no turn card, the car in the middle of the map). The car screen says "The route isn't ready yet" and stays on the route preview (DESIGN §9.3).
- **The map keeps the car in its place**: when Google's navigation camera stops following during a drive, the app now notices as soon as the car moves away from its usual spot near the bottom of the map, and puts it back within a few seconds. Before, it waited until the car had driven off the screen. A new route or a reroute during guidance also puts the camera back on the car (DESIGN §8 "Follow watchdog").
- **The version shows the date**: Settings → About now says 0.1.0-2026-11-01 (version code 3, ready for the next Play upload). Everything below dated 2026-10-25 ships in this version (DESIGN §13.3).

## 2026-10-25 — OV2 skippers; the car screen follows the phone's set-up (uncommitted at the time of writing)

- **New camera icons for fixed, average speed and red light**: a fixed camera's corner badge is the UK speed-camera road sign; an average speed (SPECS) camera has the same sign on yellow; a red light camera shows a traffic light with red, amber and green lamps (red light and speed too). Every camera icon now always shows a speed: when the limit isn't known, "*" takes the number's place (DESIGN §7.1).
- **More camera icon changes**: a mobile camera is the speed-camera sign's camera on a tripod (black on white), a pending mobile site the same in grey; a red light camera is just the traffic light, with no speed circle. The icons in the phone's POI and camera lists are bigger, 64 dp square (DESIGN §7.1).
- **Test speak says the real alert**: in a set's editor, each Test speak button (and the preview under it) now says what that stage's alert would really say for one of the set's own cameras, at the distance it would be spoken, instead of a made-up 30 mph example (DESIGN §13 item 7).
- **Import cameras from anywhere on the Cameras tab**: **Import file** under Manual import takes any supported file or zip, from any source, through the same import as the POIs tab, and lists the result as camera sets (DESIGN §13 item 8).
- **No icon credit or licence screen any more**: the camera icons are our own, and a download's own pictures are your own copy, so the set editor and Settings → About no longer show a credit or "Show icon licence" (DESIGN §5.2a).
- **Free POI zips import again**: PocketGPSWorld's free OV2 files (tram and metro stops, clean air zones, level crossings) imported as 0 POIs, because the reader jumped over the "skipper" blocks those files start with, and so over every POI inside them. Now all 22 files of the current zip come in, 2,953 POIs, one set per file with its icon. The speed-camera download reads OV2 through the same code (DESIGN §5.6).
- **No reconnect after setting up the phone**: with the car screen up, "Finish setup on your phone" now clears as soon as the Maps key is saved and the navigation terms are accepted, and comes back if the key is removed. Before, the card stayed until Android Auto reconnected (DESIGN §1.4, owner 2026-10-25).

## 2026-10-25 — new camera icons (uncommitted at the time of writing)

- **Cameras have sharp new icons of our own**: a speed limit sign with the limit, and a small coloured tab showing the type (fixed, mobile, average speed, red light, red light and speed, pending site; orange for roadworks). "VAR" for a variable limit and "?" for one still to be confirmed. They are drawn from vectors, so they stay crisp on any car screen, and they replace the download's small pictures by default. **Settings → Car screen → Camera icons → From the download** brings those back (DESIGN §7.1; owner chose an original set rather than copying the PocketGPSWorld pictures, hard rule 6).

## 2026-10-25 — the reduction pass and the test tier (uncommitted at the time of writing)

- **No change to what you see or hear.** A second pass of reuse and plainer Kotlin took the code from 10,971 to about 10,330 code lines (11,816 before the reuse pass: −13% over both). The settings file, logs, notifications and screens are the same. The owner was told again that 50% is not reachable with every function kept, and chose this ceiling plus the removal of code no user could reach (owner, 2026-10-25).
- **Removed because nobody could reach it** (owner, 2026-10-25): the stand-by code for Google's incident reporting on the car, which the Navigation SDK does not offer on Android Auto (a quarterly check still watches for it; DESIGN §16 row 21); the unused favourite and undo calls in the places search (favourites from older data still show; §8.2); an unused guidance stop reason (§9.3); an unused speech shutdown (§12.3).
- **Many more automatic tests**, including tests that run Android code on the computer (Robolectric): the car screens' templates, the database, the camera-download jobs, notifications, the map views and speech. They pin today's behaviour so later changes can't drift from the design (DESIGN §15.1).

## 2026-10-25 — the reuse pass (`d573c27`)

- **No change to what you see or hear.** The code was made smaller by reusing what was already there: 11,816 → 10,971 code lines (comments not counted, −7%), across 70 files; the behaviour, settings file, logs and screens are the same. The 50% cut the owner first asked for is not reachable without removing features; the owner chose the reuse pass only (DESIGN §3, the regenerated class map).
- **Mute could no longer wedge speech** (found in passing while NavTts was simplified): muting while a *direction* was being spoken used to leave the speech queue waiting for ever, so every later alert and direction was silent until the app restarted. Now mute stops alerts, leaves the direction to finish, and the queue moves on (DESIGN §12.3).

## 2026-10-24 — `af4e26d`, `d305f02`

- **README, docs/INSTALLATION.md and docs/SETTINGS.md rewritten in Easy Read** (owner: "update all documentation using the croit-easy-read skill"): short lines, one idea per sentence, plain words with every abbreviation expanded, a contents list, labelled "Technical detail" pointers to DESIGN.md, image placeholders on the harder ideas, and a first-published / last-updated footer. Facts were kept, and the stale ones fixed on the way: the GPS rate (1 Hz asked, not 10 Hz), the 3 s car-to-phone fallback with the two-fix return, pending mobile site alerts on by default, one set per file for the default OV2 download, a single "Announce speed limit changes ahead" row, and the test status (on Play's internal testing track, 214 + 30 unit tests). DESIGN.md, TESTING.md, AGENTS.md, CHECKPOINT.md and ISSUES.md keep their precise wording (owner's choice).
- **Design document made to match the code** (owner: "the design doc must match the code"): §3's class map is regenerated from the real source tree (the old one listed planned names such as PoiAlertEngine, AutoMapRenderer and NavForegroundService); §2, §9.3 and §10.5 now say how the car session keeps location and alerts alive (there is no foreground service of our own); §12.4's POI alert on the cluster is marked designed-not-built. **Twelve Mermaid diagrams** added, drawn from the code's class names and call paths: components and the fix-to-speech sequence (§2), Room entities (§4.1), the staging swap (§4.4), the import pipeline (§5), the PGW sync (§6.1), the car screen graph and the map surface (§8), the location feeds (§10), the alert engine per candidate (§11), dispatch (§12) and the speech scheduler (§12.3). GitHub renders them in place.
- **Source comments for contributors**: every Kotlin file carries a KDoc naming its DESIGN.md section, thread and the hard rule it upholds, with the why behind the numbers; comments only, no code change (AGENTS.md §4).
- **AutoNavAlerts is on Google Play's internal testing track**: testers whose Google account is on the list install it from the Play Store through the link in [docs/INSTALLATION.md](docs/INSTALLATION.md), with no adb, no developer mode and no Unknown sources. Play App Signing uses the shared key, so the SHA-1 and your Maps key are unchanged (§1.3 Distribution, §13.3 "Google Play"). Release 1 is `0.0.2-2026-10-24`; release 2 adds native debug symbols to the bundle and bumps the version code (§13.3).
- **Installing on a phone for the car:** `adb install -r -i com.android.vending …` (the Play Store recorded as installer). The phone's Customise Launcher does not keep a sideloaded Car App Library app, and Google says Unknown sources doesn't cover such apps, so a Google Play internal testing release was chosen as the route, and went live the same evening (above; §1.3 Distribution, §16 row 10). README, docs/SETTINGS.md and TESTING.md updated; `tools/bench.sh install` uses the same flag.
- **Application ID is now `uk.damiendye.autonav`** (was `io.autonav.alerts`), for the Google Play listing (§13.3). Android sees it as a new app: install it, restore your settings backup, then uninstall the old one. Keys made by **Create a key with my Google account** are made again for the new package; a pasted key needs the new package in its Android restriction.
- **New [docs/INSTALLATION.md](docs/INSTALLATION.md)**: the test user's guide from the Releases APK to a working car screen, with the install flag, phone setup, Android Auto's Customise Launcher check, cameras and limits, and how to send the diagnostics logs.
- **The car view is the same with and without a route**, and it is held: tilted, heading up, at the zoom you chose, the car at one spot. The zoom is locked while the map follows the car, so the Navigation SDK's guidance auto-zoom can't change it; it unlocks while you have panned or while the route preview shows its overview (§8 "One view with and without a route").
- **The zoom you pick with + / − lasts the whole car session**, route or no route; recentre only puts the car back (§8).
- **The follow watchdog works during guidance too** and judges "in place" by where the car is drawn (inside the map at the locked zoom), after the SDK dropped its own guidance camera once on a bench drive (§8 "Follow watchdog").
- **Passing alert 1 s before the camera at the current speed**, never less than 20 yd, measured along the track (§11.1). It was a fixed 20 yd, which fell between fixes at 55 mph.
- **Phone GPS at the rate the phone offers**, never forced faster; car GPS and speed stay at the fastest rate the car provides (§10.2). It was a forced 10 Hz.
- **The car is centred across the map panel** the host shows our map in (full width, or either side of the media panel), and the host's cards (route preview, turn card, trip card) float over the map without pushing it (§8 "Where the car sits").
- **Our buttons and the car are back in place after the app restarts under a connected head unit**: the host's last visible areas are kept per surface size and restored (§8 "Visible and stable areas").
- Camera markers use the supplied icon only, no speed badge, so the direction arrow's head stays clear (§7). Markers appear as soon as they are anywhere on the screen, within 3 km of the car (§8.1).
- Limit-change announcements stop at a fork in the road instead of guessing the branch (§8.4a). Free drive re-walks the road ahead after a 10° turn (§11 step 4).
- Pending mobile camera sites alert by default (§5.2).
- Google sign-in for creating a Maps key no longer trips "incremental auth is not allowed" (§13.1).
- Bench: `tools/bench.sh reload` loads a new build cleanly under a connected head unit.

## 2026-10-23 — `d64f267` … `12f7702`

- **We speak the directions ourselves**, in the phone's default TTS voice, with the SDK's voice off; one voice for directions and alerts (§12.3).
- **Car screen like Google Maps**: the car arrow fixed in place, templates re-sent only on change, our buttons on the right whatever the driver's side (§8).
- **Free drive measures cameras against the road ahead** (OpenStreetMap connectivity walk), not a straight line, so cameras on a nearby parallel road don't alert (§11 step 4).
- The next speed-limit change is marked on the map (the number on a light-grey square) and announced from its own position (§8.4a).
- Google's derived limit snaps to a real limit, from a fresh update only (§8.4).
- Route matching locates the car once per fix (§11 step 4).
- Settings → Connecting to a car: car set-up and head-unit debugging steps.
- Code-review fixes across speech, alerts, location, the car session and guidance.

## 2026-10-13 — `61a60a0` … `7172fda`

- **Diagnostics**: two always-on 15-second logs on the phone (`debug-nav.log`, `alert-debug.log`), a drive recorder and replay, Settings → Diagnostics (§15.5).
- **Alert engine rebuilt** from the first real-car drive: verdicts per camera, the trace, the corridor, the trigger ratchet, the tracked latch, state hygiene (§11).
- **Hard rules**: nothing on the car screen that doesn't work, nothing shown twice, one cancel (Google's X), no shake (§1.3, §8).
- Lead-time slider for the 1st and 2nd alerts (seconds at the current speed); limit-changes-ahead switch (§11.1, §13).
- The SDK's own on-map controls are turned off (dead on Android Auto); our speed panel, banner and buttons instead (§8).
- Markers: emphasis from the engine's verdict; cameras facing away drawn dimmed with their arrow, never hidden (§8.1).
- Speech: the scheduler, interruption handling, staleness by distance; limit changes spoken as their own kind (§12.3).
- More screen: live GPS and Alerts rows; Recents reload; Settings tab tidied; About shows the build.
- Bench realism for `drive.py` (noise, dropouts, car lag), recording/replay, scripted scenarios, `--es import`.
- Code shrink: dead code deleted, duplicated helpers merged.

## 2026-10-12 — `f32d05f` … `9f8ad49`

- **UK speed limits from OpenStreetMap** (one Geofabrik download, no live lookups) shown next to the speed when Google and the cameras have none (§8.4a).
- EV-efficient and toll-avoiding routing; time-based alerts; traffic layer always on; the alert banner placed from the start (§8, §11).
- Home and Work from Google tried and removed (sign-in and API cost); the Google Cloud pieces cleaned up.
- About shows the git commit the app was built from.
- Design written for the first real-car drive's findings (§16 rows 22–27).

## 2026-10-11 — `dea99f6` … `71a4105` (first build)

- Android Auto navigation with direction-aware POI alerts, three stages, the direction hard rule (§11).
- Car speed and car GPS from the head unit when the car provides them (§10).
- PocketGPSWorld sync: TomTom OV2 download with direction, make and camera ids; one set per file, never merged; the download's own icons per set (§5.2, §6).
- Manual import of iGO, OV2, KML, GPX, CSV and zips; names from the files; swipe-left to delete a set (§5).
- One-tap camera reports in the car with a spoken comment; review and send on the phone only (§8.5).
- Setup: accept the navigation terms once; per-permission status.
- Quarterly GitHub Actions watch for Navigation SDK incident reporting on Android Auto (free runner, 10-minute cap).
- Test bench: emulator + Desktop Head Unit scripts, `drive.py`, settings docs, CHECKPOINT.md.
