# AutoNavAlerts settings

This document explains every setting in the app: where it is, what it does, and its default.

Settings are stored on the phone only.
They are not backed up to the cloud.
After a reinstall, the app starts from the defaults.
You can keep a settings backup file yourself (section 1.7).

The phone app has six tabs along the bottom: **POIs · Cameras · Bridges · Zones · Reports · Settings**.
The setup steps (Mapbox account, permissions, Android Auto) are the first sections of **Settings**.
The app opens on Settings until you have logged in to Mapbox.
A few settings are also on the car screen, under **More**.

A point of interest (POI) is a place marked on the map, such as a speed camera.
PocketGPSWorld (PGW) is the UK speed camera database you subscribe to yourself.

Technical readers: each section names the DESIGN.md section that specifies it.

## What is in this document

1. [Settings tab](#1-settings-tab)
   - 1.1 Units · 1.2 Alerts · 1.2a Vehicle and Low bridges · 1.3 Speed and location source · 1.4 Speed panel · 1.4b Routing · 1.5 GPS rate · 1.6 Bench testing · 1.7 Backup · 1.8 Diagnostics · 1.8a Third-party software and data · 1.9 About
2. [Setup](#2-setup)
3. [POIs tab](#3-pois-tab)
4. [Cameras tab](#4-cameras-tab), 4a. [Safety tab](#4a-safety-tab), and 4b. [Zones tab](#4b-zones-tab)
5. [Reports tab](#5-reports-tab)
6. [Car screen settings](#6-car-screen-settings)
7. [Storage and privacy](#7-storage-and-privacy)
8. [Defaults at a glance](#8-defaults-at-a-glance)

---

## 1. Settings tab

One scrolling page of cards.
Once setup is complete, its setup sections collapse to one **Setup** row with a **Show** button.
**Units**, **Speed panel** and **Camera icons** share one card, called **Car screen**.
**Diagnostics** is folded behind **Show**. Closed, it is one line.
Each control has at most one short line of help on the phone. The detail is here.

### 1.1 Units

| Control | Options | Default | What it changes |
|---|---|---|---|
| Units | **By country**, **mph, miles** or **km/h, km** | By country | By country, the car's position picks them: mph in the UK, the Isle of Man and the Channel Islands, km/h in the rest of Europe, about 10 seconds after you cross. Outside Europe the last units stay, so pick them by hand. They set the speed panel and its limit sign. Distances in spoken and on-screen alerts. Distances to the next turn and the destination. The distance fields when you edit a POI set |

Camera speed limits keep the unit they were imported in.
PocketGPSWorld UK data is in mph.
The app converts limits for display and speech, so a 30 mph camera reads "48 km/h" in metric.

### 1.2 Alerts

Technical detail: DESIGN.md §11.1, §12.3, §8.4a.

| Control | Options | Default | What it does |
|---|---|---|---|
| **Voice** | On / Off | On | Speaks POI alerts on the navigation audio channel. Off silences all POI speech, including the final alert. Cards and notifications still appear. It does not affect the turn-by-turn **directions**: the app speaks those itself, in the same voice, and they are always spoken |
| **Over-limit warning** | Slider, −5% to +20% in 0.1% steps, plus **Reset to −0.1%** | −0.1% | When an alert fires and your speed is above the camera's limit (or the average speed zone's limit) by more than this, the spoken alert adds "you are over the limit". A negative value warns before the limit: −0.1% warns just below it, −5% warns at 95% of it (28.5 mph in a 30). 0% warns as soon as you are over. A positive value allows a margin: +10% warns above 33 mph in a 30. In an average speed zone the warning repeats at most every 15 seconds |
| **Announce speed limit changes** | On / Off | On | As you approach a change in the road's limit, the new limit is spoken once ("Speed limit changes to thirty ahead"), as far ahead as **Speed limit lead time** below says. When you turn onto a road with a different limit, that is spoken too ("Speed limit thirty"), about a second after the turn. So is a new limit that only becomes known in the last 30 m. The map shows the new limit as a round, red-ringed sign where the change starts, until you are under the new limit. The limits come from Mapbox. Where it doesn't know the road, nothing is said |
| **Speed limit lead time** | Slider, 5 to 30 seconds | 20 seconds | How long before a new limit starts it is spoken, at your current speed and never under 50 yd (46 m). The distances at 30, 50 and 70 mph are underneath. Shown while the switch above is on. **Alert lead time** doesn't change it |
| **Alert lead time** | Slider, 5 to 30 seconds | 5 seconds | How long before the camera the **final alert** comes, at your current speed and never under 50 yd (46 m). The other two are worked backwards from it: the **2nd alert** 7.5 seconds earlier and the **1st alert** 15 seconds earlier. So at the default they come 20, 12.5 and 5 seconds before the camera. The distances the final alert gives at 30, 50 and 70 mph are underneath. The 1st never comes closer than 242 m (265 yd) and the 2nd never closer than 142 m (155 yd). A set in "distance" mode keeps its own 1st and 2nd distances; if the final alert comes from further out than one of them, that one is skipped. The final alert's words say "now" unless you change them in the set, which you may want to with a long lead time |

The voice used is the phone's default text-to-speech voice (Android Settings → text-to-speech output).
Changing it there changes both the alerts and the directions.

If the phone has no text-to-speech engine, or the engine has no voice, a red **Speech** card at the top of Settings says so, and the car says it once when it connects.
Alerts still show and beep. Press **Install the voice**, or install a text-to-speech app, and the card goes when you come back to the app.

The over-limit setting applies to camera and POI limits, from your imported data.

The lead-time slider changes **when** alerts fire, not **whether** they fire.
A camera facing the other way still never alerts (section 3.3).

### 1.2a Vehicle and Low bridges (two cards)

| Setting | Default | What it does |
|---|---|---|
| **Fuel type** | Not set | Petrol, Diesel, Hybrid, Electric or Other. Used when your car doesn't tell Android Auto what it runs on. If it does, the car's answer is used instead and the page says so. Energy-efficient routes are not offered in this version, so for now it changes nothing on the road. |
| **Vehicle height** | Not set | Your vehicle's height, in feet and inches or in metres: pick either, whatever units the app uses. Type it and press **Save**; **Clear** removes it. With none set, no low bridge alerts. **Each vehicle keeps its own height:** the first time you connect to one, the car screen asks for it while you are stopped, and the right height comes back whenever you connect. The card names the vehicle last connected. Cars that don't tell Android Auto their make and model share one height. |
| **Show heights in** | As the app | The unit heights are shown and spoken in: the app's own units, feet and inches, or metres. You can type a height in either and it is converted, so a car manual that only gives metres is fine. Bridges and tunnels too: their names, signs and alerts are converted, rounded down, whatever unit the list has them in. Whether one alerts is judged on the list's own height. |
| **Safety height** | 8 cm (3 in) | A slider from 0 to 1 m. Low bridges alert when they are no higher than your vehicle plus this. |
| **Force re-download low bridges** | — | Downloads the low bridges again whatever the version. Not while navigating. |

Both heights go in the settings backup. Technical detail: DESIGN.md §6.5.

### 1.3 Speed and location source

Technical detail: DESIGN.md §10.6, §10.7.

| Control | Options | Default | What it does |
|---|---|---|---|
| **Speed and location source** | **Car when available** / Phone only | Car when available | Where your speed and position come from. With **Car when available**, the app reads the car's own speed and GPS position through Android Auto whenever the car shares them. If the car stops reporting for 3 seconds, the phone takes over at once. The car takes over again after two car reports in a row. **Phone only** ignores the car |

What the car's data is used for:

- **Speed panel**: the car's speedometer figure, so it matches your dashboard. Cars usually read a few percent high.
- **Alerts**: the car's measured road speed, for "seconds ahead" alert distances and the over-limit warning. It is more accurate than GPS in tunnels, under trees and at low speed.
- **Position**: the car's GPS, for camera alerts, marker updates and report positions. A car's GPS aerial is usually better placed than a phone in a pocket.
- The phone's GPS keeps running as a backup, at the rate the phone offers.

*[Image: a car and a phone, with an arrow showing the car's data used first and the phone's as backup]*

The map, the route and the alerts all use the same position.
The phone's own comes from Android, not from Google's location service.

The car screen's **More → GPS** row shows where the location and speed are coming from, for example "Location from car · speed from car".
Not every car or head unit shares its speed or GPS.
Some aftermarket units do not. The app needs car API level 3 or higher.

### 1.4 Speed panel

Technical detail: DESIGN.md §8.4.

| Control | Options | Default | What it does |
|---|---|---|---|
| **Show speed and limit on the map** | On / Off | On | Shows the speed limit sign and your current speed, side by side at the bottom right of the car map |
| **Camera icons** | AutoNavAlerts / From the download | AutoNavAlerts | How cameras look on the car map and in the lists. **AutoNavAlerts** draws every camera sharply: a speed limit sign with the limit, and a small coloured tab for the camera type (yellow fixed, blue mobile, purple average speed, black red light, red red light and speed, grey pending site, orange for roadworks cameras). **From the download** uses the pictures that came with your PocketGPSWorld download instead. A set whose icon you chose yourself keeps it either way |

What the panel shows:

- **Your speed**: the car's speedometer reading when the car shares it (section 1.3), otherwise the phone's GPS speed. It updates on every position fix, in your units.
- **The limit**, with its unit under it:
  - Mapbox's limit for the road.
  - Otherwise, the limit of the camera you are being warned about.
  - If none is known, the sign shows "–".
- Your speed turns **red** as soon as it is over the limit shown.

### 1.4b Routing

Technical detail: DESIGN.md §19.6.

- **Avoid tolls**: on by default. Routes avoid toll roads where there is a reasonable way round. If the only way is a toll road, it is still used.
- **Also avoid**: motorways, ferries, tunnels, cash-only tolls, country borders and state borders. All off to begin with. **Unpaved roads** are always avoided where there is another way, so there is no switch for them. When a route can't avoid something you chose, the preview says so.
- **Allow car-share lanes**: 2+ lanes, 3+ lanes, and toll car-share lanes, which charge when you have too few in the car. Turn these on only when you have enough people.
- The same switches are on the car under **More → Route options**, on two pages. Changes apply to the next route.
- **Up to three routes** are listed on the preview. You pick one before **Go**.
- **Energy-efficient routes** for electric cars are not offered in this version. Mapbox's electric car routing is not open to everyone yet.

### 1.5 GPS rate

Technical detail: DESIGN.md §10.2.

There is nothing to set, and no card on the phone.
The app asks the phone for one position a second, and accepts any faster fix the phone already delivers.
It never forces the phone faster.
The car's speed and GPS arrive as fast as the car provides them (section 1.3).

The car screen's **More → GPS** row shows the requested rate, the rate actually delivered, and your speed.

### 1.6 Bench testing (debug builds only)

| Control | Options | Default | What it does |
|---|---|---|---|
| **Simulate speed** | 1×, 2×, 4× | 1× | The speed of the **Simulate** drive started from the car's route preview. 1× is real time. Alerts and the speed panel work during a simulation. See [TESTING.md](../TESTING.md) |

This section is not shown in release builds.

### 1.7 Backup

Technical detail: DESIGN.md §13.4.

| Control | What it does |
|---|---|
| **Save settings backup…** | Opens Android's file picker to save `autonavalerts-settings-YYYY-MM-DD.json` wherever you choose (Downloads, Drive, a USB stick). The file holds the settings on this tab, your Mapbox token, your PocketGPSWorld username and password, and each camera set's own settings (show, alerts, sound, icon, spoken text, alert distances), by set name |
| **Restore from backup…** | Pick a backup file. The app checks it is an AutoNavAlerts backup it understands, shows what is in it (the date, whether the token and PGW login are included, how many camera sets match this phone), and asks before changing anything. **Restore** puts back the settings, the token and the login, and the settings of every camera set with the same name |

- **The file is plain text.** Anyone who has it can use your Mapbox token (billed to you) and your PocketGPSWorld login. Please keep it somewhere private, and do not share or commit it.
- **Not in the file**: camera data and imported POIs (download or import them again), camera reports, and recent and favourite places.
- **On a new phone or after a reinstall**: install → Restore (the token and login come back) → Cameras → download → **Restore again**, so the downloaded camera sets get their alert settings. Restoring twice is safe.
- A value the app cannot read (for example a typing mistake in a hand-edited file) is skipped and keeps its current setting. Sets in the file that are not on this phone are skipped and counted in the message. A set's icon is only restored if that icon is on this phone. PGW icons come back with the camera download.

### 1.8 Diagnostics

Technical detail: DESIGN.md §15.5.

The app keeps two debug logs on the phone, so a drive that goes wrong leaves evidence.
They are on unless you turn **Diagnostics** off.

| File | What it records |
|---|---|
| `debug-nav` | Routes, the map and navigation: destinations set, route status, guidance start and stop (and who stopped it: you, Android Auto, arrival, or a new Mapbox login), reroutes, the directions spoken, what Mapbox says about the road ahead with the roads' names, the map and your taps on it, the location feed (a sample every 5 seconds, car and phone handovers, heading and speed sources, gaps), and the speed panel's limit source |
| `alert-debug` | Alerts and camera details: the cameras loaded, each camera entering and leaving the lookahead, why one was **not** alerted (direction, off the road, not ahead, not moving, no heading, muted, quiet), each stage fired with its distance, speed, heading and the camera's bearing, every speech decision (queued, replaced, spoken, dropped, interrupted), and one `PASSED` line per camera as you pass it, saying what was done |

- Lines are collected in memory and written in 15-second blocks. Each block is headed with its time span and a summary of the fixes seen. If the app is killed, up to the last 15 seconds is lost. The block headers show any gap.
- Each file is capped at 1 MB with one rotation (`*.1.log`), so the pair never takes more than about 4 MB.
- Debug builds mirror the lines to logcat. On some phones (OPPO, ColorOS) logcat drops app lines altogether. The files are the record.

| Control | What it does |
|---|---|
| **Diagnostics** (switch, default **On**) | Off, nothing is logged or recorded from then on. What is already on the phone stays until you press **Clear**, and can still be saved or shared. Turn it on before a test drive |
| Status line per file | Its size and the time of its oldest entry |
| **Show last 200 lines** | Shows the end of each file on the phone |
| **Save debug-nav… / Save alert-debug…** | Android's file picker, to save `autonavalerts-<name>-YYYY-MM-DD.log` wherever you choose |
| **Share** | The Android share sheet, to send a file by email, chat or Drive |
| **Clear** | Empties both files |
| **Engine now** | Shows, and writes to `alert-debug`, a snapshot of the alert engine: the last fix, the location statistics, the cameras cached, the route state, mutes, the 5 nearest cameras with their distance, bearing and verdict, and the speech queue |
| **Drive recording** (switch, default **Off**) | Records every GPS fix the app receives (phone and car, with speed, bearing, accuracy and which one was used) to a CSV file, so a drive can be replayed on the bench exactly as the phone saw it. About 1 to 8 MB an hour. The newest 3 recordings are kept. It is not in the settings backup and is off again after a reinstall |
| **Save drive recording…** | Saves the latest `drive-YYYYMMDD-HHMM.csv` through the file picker |

**Privacy.** The logs and recordings stay on the phone only, in private app storage, and are excluded from cloud backup.
They contain where you drove and which cameras you passed.
Nothing is sent anywhere unless you press **Save** or **Share**. What you then do with the file is up to you.
Uninstalling the app deletes them.

### 1.8a Third-party software and data (SBOM)

Tap **Show** to open it.
First the PocketGPSWorld data on your phone, with its versions and what its licence allows. Then the data and artwork that come with the app: the charging zones, Northern Ireland's border, the road signs and the button pictures, each with who made it and the address it came from. Then every library in the app, and what Mapbox's map code is made of, with their versions, under their licences: tap a licence to read it.
The list is made when the app is built, so it always matches the version you have.

### 1.9 About

The app name and version, by Damien Dye.
The **build** line: the git commit the app was built from, with `-dirty` if the tree had uncommitted changes, and "(debug)" for debug builds.
The source repository, github.com/damo2929/AutoNavAlerts (tap to open it).
The **privacy policy** (tap to open it).
Then the map's credits, Mapbox and OpenStreetMap, with links to their licences: the car map shows only Mapbox's logo. Then the licence (Apache 2.0) and a note that the code is AI-assisted.
There is nothing to set here.

---

## 2. Setup

Technical detail: DESIGN.md §13, §19.7a.

These sections come first on the Settings tab, in this order: **Mapbox account**, **Permissions**, **Android Auto**.
Until you are logged in, the app opens on this tab.
Once the permissions are allowed too, the sections collapse into one **Setup** row: "✓ Logged in to Mapbox, permissions allowed."
**Show** opens them again, for example to log out.

Maps, search and routes are billed to your own Mapbox account.
A token is a code that lets the app use Mapbox on that account.

| Item | What it does | Notes |
|---|---|---|
| **Log in to Mapbox**, **Create an account** | Opens Mapbox's site in your browser | Each month has a free amount. With no payment card on the account, Mapbox stops at a monthly limit. With one, it bills you past the free amount, and there is no spending limit you can set. Please check your use on its site |
| **Paste token** | Takes the token you copied, checks it with Mapbox, and saves it encrypted on the phone | On Mapbox's site, create a token called AutoNavAlerts and copy it. If it won't let you create one, copy your default public token. "✓ Billed to the Mapbox account …" shows when it worked |
| **Or type the token**, **Save token** | The same, typed by hand | The keyboard is told not to learn it or show it as a suggestion |
| **Log out** | Removes the token from this phone. The map, search and navigation stop | To delete the token itself, use Mapbox's site |
| **Share usage statistics with Mapbox** | Off until you turn it on | The button for traffic and road reports on the car's map (section 6) needs it, so the button is hidden while this is off. Updating from a version before 0.2.0-2026-12-31 also turns it off |
| **Permissions → Allow** | Asks for precise location, notifications (Android 13 and later), car speed and the car's fuel type | Location is required; "While using the app" is enough, with the phone locked too. Notifications are needed for alerts while another app fills the car screen, and for camera database update messages. Car speed lets the speed panel show the car's own speedometer figure. Without it, the phone's GPS speed is used |
| Contacts status, **Allow contacts** | Shows whether the contacts permission is granted. The button asks for it | Optional, for driving to a contact's address. Search a name on the car screen, or open **Contacts** from the empty Search screen. It lists your contacts with addresses, recently used first, then A to Z. The last row, **Search contacts…**, opens a typed search for long address books. Only the address you pick is sent to Mapbox, to find it on the map |
| **Clear contact locations** | Forgets where contacts' addresses were found | Shown once contacts are allowed. Each address is looked up again the next time you pick it. Locations are kept for 90 days anyway |
| Permission lines (✓ / ✗) | Each permission's current state, refreshed whenever you return to the app | **Allow** only appears if something is missing. If Android stops showing the prompt, **Open app settings** appears instead. When everything is granted: "✓ All permissions allowed." |
| **Android Auto → Open Android Auto settings** | Opens Android Auto's settings | Used to choose this app as your navigation app. For a build installed with a cable, see [INSTALLATION.md](INSTALLATION.md) section 4 |
| **PocketGPSWorld login: Username / Password → Save and test** | Saves your own PocketGPSWorld login (encrypted) and tests it straight away. A login PocketGPSWorld refuses is not kept, and the reason is shown. You need an active subscription. Only `www.pocketgpsworld.com` is ever contacted | Serves the cameras and the low bridges. It has its own card, under Setup |
| **Forget login** | Deletes the saved login and session, and stops automatic updates | Automatic updates stop until you log in again |

If something here is not done, the car screen says so: log in to Mapbox, or allow location access.

---

## 3. POIs tab

Technical detail: DESIGN.md §5, §7, §11.1, §13.

### 3.1 Set list

This tab lists only the POI files you imported yourself.
Camera sets (PocketGPSWorld and **My reports**) are on the **Cameras** tab (section 4.1).

| Control | What it does |
|---|---|
| **Import file** | Picks a POI file: KML, GPX, TomTom OV2 or CSV, or a zip containing them. Free and third-party POI files are only ever loaded by hand. Nothing is downloaded automatically except PocketGPSWorld (Cameras tab) |
| Set card | Tap to edit the set (section 3.3). It shows the icon, name, POI count, source and version |
| Switch on each card | Turns the whole set on or off: markers, alerts and speech. The same as the toggle on the car screen under **More → POI layers** |
| **Swipe left** on a card | Reveals **Delete**. A confirmation follows. The card returns to its place if you cancel. You can also delete from the set's editor |

### 3.2 Import dialogue

| Field | What it does |
|---|---|
| (no set name to type) | Set names come from what you load. A single file is named after the file. A zip creates one set per POI file inside it, never merged, each named after its file. For example `Croydon_Tramlink_Stop_PGPSW.ov2` becomes "Croydon Tramlink Stop". Each set uses the file's matching `.bmp` or `.png` icon from the zip if there is one. Importing the same zip again updates those sets instead of adding duplicates. The dialogue lists the sets it will create. You can rename a set later in its editor |
| **CSV columns** (CSV files only): **Lat, Lon, Name, Speed, Heading, Dir** | Column numbers, where 0 is the first column. Leave a box blank if the file has no such column. **Heading** is the direction of travel the POI applies to, in degrees. **Dir** is the direction type, read as `0/1/2`, `any/one/both` or `a/o/b`. With a heading but no Dir column, the POI applies one way. With neither, it applies in any direction. The separator (`,` `;` tab or `|`) and header row are detected automatically, and the first rows are shown as a preview |
| **Import** | Reads the file. The result says how many POIs were imported and how many rows were skipped, with the first problem shown. The import fails as a whole if more than 20% of the rows are bad |

Importing a file creates a new set. Each new set starts with the defaults in section 3.3.

### 3.3 Editing a set

| Section | Control | Default | What it does |
|---|---|---|---|
| Show and alert | **Show on map** | On | Draws this set's markers on the car map (at zoom 11 or closer, up to 200 markers, nearest first). A camera with a bearing in its data gets a small direction arrow beside its icon, pointing the way the camera faces (one head for one-way cameras, two for both ways, none when the data has no bearing). Cameras facing the other way on your road are drawn dimmed with their arrow, so you can see why they do not alert. They never alert |
| | **Alerts** | On | Whether this set's POIs trigger alerts at all |
| | **Sound** | On | Spoken alerts for this set. While on, the final alert (Alert lead time, at least 50 yards) is compulsory. Off gives cards and notifications only |
| Icon | (from the download) | PocketGPSWorld sets | Each PocketGPSWorld set keeps the icon supplied for its file (for example a Gatso "30" sign); it is shown when **Camera icons** is set to **From the download** (section 1.4), otherwise the AutoNavAlerts camera icon is drawn. A sync updates it unless you have chosen your own |
| Icon | **Choose** | A camera icon for PGW, a pin for files | Picks from the built-in icons (camera types, red light, pending site, pin, hazard, school, fuel, EV charger, star) or icons you have added |
| | **From file** | | Adds your own image (scaled to 256 px wide) and uses it for this set |
| **1st alert** | **Distance / Seconds ahead**, minimum distance | Seconds ahead, minimum 265 yd (242 m) | When the first warning fires. "Seconds ahead" uses your current speed each moment, 15 seconds before the final alert (section 1.2): about 626 m at 70 mph (156 m + 469 m) and 447 m at 50 mph, and never fires closer than the minimum. **Distance** fires at a fixed distance instead. The 1st alert cannot be switched off. Turn off the set's Alerts instead |
| **2nd alert** | **On**, Distance / Seconds ahead, minimum distance | On, seconds ahead, minimum 155 yd (142 m) | A second, closer warning 7.5 seconds before the final alert (about 391 m at 70 mph with the default lead time). The minimum keeps it outside the final alert. It can be switched off |
| **Final alert** | none | 5 seconds ahead at the current speed, at least 50 yd | Fixed and compulsory while Sound is on. It comes 5 to 6 seconds before the camera (about 67 m at 30 mph, 112 m at 50 mph, 156 m at 70 mph, or a little more), so the words end well before it. It also fires if a GPS jump skips past the mark. It is never dropped, and it cuts in on anything else being said, which is then said again if it still matters |
| **Spoken text** | **1st alert**, **2nd alert**, **Passing** templates | `{category} ahead, {speed} limit` · `{category}, {distance}` · `{category} now` | What is said and shown. Each field has a live preview and a **Test speak** button. **Test speak** (and the preview line) says what that alert would really say for one of this set's own cameras: its type and limit, at the distance that stage is spoken at |
| | **Save** | | Saves the set. It is disabled while a distance check fails (below) |
| | **Delete set** | | Removes the set and its POIs from the phone, after asking you to confirm. A downloaded camera set comes back with the next new release or **Force re-download**; to keep it away, switch it off instead |

**Distance rules**, checked as you edit:

- The 2nd alert must be at least 155 yd (142 m), so it stays outside the final alert.
- The 1st alert must be at least 110 yd (100 m) before the 2nd.
- In seconds-ahead mode the same rules apply while driving. If your speed would bring the stages too close together, the 2nd is held back.
- Once a camera is in range, the 1st alert's distance never shrinks. Braking towards it does not delay the warning.

**Template placeholders**:

| Placeholder | Becomes |
|---|---|
| `{category}` | Its category (for example "Fixed camera", "Red light camera"), or the set name if it has no category |
| `{speed}` | The speed limit in your units |
| `{units}` | "mph" or "km/h" on screen; "miles per hour" or "kilometres per hour" spoken |
| `{distance}` | For example "300 yd" on screen; "300 yards" or "a quarter of a mile" spoken |
| `{direction}` | "ahead", "on your left" or "on your right" |

- If a value is missing, the comma-separated part of the text that uses it is dropped. For example `{category} ahead, {speed} limit` with no limit says "Mobile camera site ahead".
- The over-limit phrase (section 1.2) is added automatically when it applies.

**PocketGPSWorld sets.** A sync creates one set per file in the download (section 4).
With the default TomTom OV2 download that is one set per camera type and speed limit, grouped by type on the Cameras tab.
Pending mobile sites are unverified. Their alerts are on by default. Turn that set off in Camera sets if you would rather not hear them.
Your icon, text and switch choices are kept across updates.

---

## 4. Cameras tab

Technical detail: DESIGN.md §5.2, §5.2a, §6.
The PocketGPSWorld login it uses is on the Settings tab ([section 2](#2-setup)).

| Control | Default | What it does |
|---|---|---|
| Installed / Latest in feed / summary | | The camera database version on the phone, the newest version announced on PocketGPSWorld's update feed with its release notes, when the feed was last checked, and when the last sync ran with its result |
| **Sync now** | | Checks the feed, then downloads and imports only if there is a newer version than the one installed |
| **Force re-download** | | Downloads and imports the current database whatever the version |
| **Update automatically when a new release is announced** | On | Checks PocketGPSWorld's update feed once a day. On a new release, the app logs in, downloads the chosen package (a small zip) and imports it by itself. If no sync has succeeded for 14 days, it syncs anyway. Updates are never swapped in while you are navigating. They wait until guidance ends |
| **Automatic updates on Wi-Fi only** | Off | Holds automatic downloads until you are on Wi-Fi. The daily feed check, a tiny request, still runs on mobile data |
| **Import file** (Manual import) | | Imports camera files you have from anywhere, not only PocketGPSWorld: OV2, KML, GPX, CSV, or a zip of them. It works exactly like **Import file** on the POIs tab (the same preview, the same CSV column boxes, one set per file named after it, with its icon if the zip has one), but the sets are camera sets: they are listed here, alert like cameras, and each camera type gets its camera icon |
| **Open download page** | | Opens PocketGPSWorld's download page in the browser, if you would rather download a file yourself and import it with **Import file** |

**Nothing is updated while you are navigating**: not the cameras or bridges, nor a file you import by hand.

You get a notification when the database updates, when your login fails, or when your subscription has lapsed.
The camera data you download stays in private app storage, is not backed up, and is never shared. Your login is included in the settings backup file when you save one (section 1.7).

### 4.1 Camera sets

All camera sets are listed here rather than on the POIs tab, grouped by camera type.

| Control | What it does |
|---|---|
| Summary line | The total, for example "19,826 cameras in 33 sets" |
| Group row (for example **PGW fixed cameras**) | One row per camera type: its icon, the cameras and sets in it, and an expand arrow. The per-speed sets ("· 20 mph", "· 30 mph" …) are grouped under their type. Pending mobile sites come last, then **My reports** |
| **Group switch** | Turns every set in the group on or off. It shows on while any set in the group is on |
| Group order | The PocketGPSWorld groups in alphabetical order (average speed cameras, fixed cameras, mobile camera sites, red light cameras), then pending mobile sites, then **My reports**, then the two **OpenStreetMap** cards, then **Lufop cameras** if you have fetched them. Inside a group, sets are sorted by speed (20, 30 … 70 mph), then the ones without a number by name |
| Expanded group | Lists its sets, each with its own switch. Tap a set to edit it (section 3.3), or swipe it left to delete it. Deleting a PocketGPSWorld set only removes the phone's copy. The next sync downloads it again unless automatic updates are off |

**OpenStreetMap cameras** are part of the app: 3,421 in the United Kingdom, with no login. They start switched on: a card's switch turns them off. Each type has a set for each limit, as PocketGPSWorld's do. Volunteers make them, so some are missing, gone or wrong.

- Those whose direction could be worked out alert only when you are going that way.
- **Those in "OpenStreetMap cameras, direction not known" alert both ways.** That card has its own switch, so you can leave them off.
- Where a camera of your own (PocketGPSWorld's, a file's or a report) is within 75 m and switched on, yours is used and OpenStreetMap's isn't shown.

**Update now** fetches the latest from OpenStreetMap, about 2 MB, and says how many came. It keeps your switches. It doesn't run while you are navigating, and nothing is fetched unless you press it. If the answer looks wrong, the cameras on the phone stay as they are.

**Lufop cameras** are not part of the app. **Get cameras** fetches about 6,600 for Great Britain from free-speed-cam-updates.web2diz.net, which says they are Lufop.net's. The file gives no licence, so they are for your own use. The site is free and asks for a contribution; **Open the site** takes you there.

- None has a direction, so **all of them alert both ways**. Some may be gone or wrong. The card's switch turns them all off.
- One is used only where neither a camera of your own nor one of OpenStreetMap's is within 75 m and switched on.
- **Update now** fetches the latest and keeps your switches. The site says it updates monthly.

Technical detail: DESIGN.md §6.8, §6.8a.

---

## 4a. Safety tab

Level crossings, official low bridges, and PocketGPSWorld's low bridges (subscriber data), downloaded with your PocketGPSWorld login (Settings, section 2). Technical detail: DESIGN.md §6.5.

| Item | What it shows or does |
|---|---|
| **Your vehicle** | The vehicle height and safety height from Settings → Low bridges, and how many bridge heights alert for it. With no vehicle height set, no bridge alerts. |
| **Installed** | The version on the phone: the site's "Low Bridges {date : count}". Below it, the site's version when last checked, the last download and its result. |
| **Download low bridges** | Downloads the low bridges, one set per signed height ("PGW Bridge - 13ft 6in"), if the site has a newer version. Not while navigating. **Force re-download low bridges** is in Settings. |
| **Bridge sets** | One per height, lowest first, "Unknown Height" last. Each can be switched off or edited like any set. |

A bridge alerts, with the same three stages as a camera, only when it is no higher than your vehicle plus the safety height. The others show on the car map without speaking. A bridge with an unknown height alerts whenever a vehicle height is set.

**The tab is grouped by whose list it is.** Each group's card has how many it holds, its date, and a switch for all of it. Tap it to see its sets, one per signed height or kind of crossing.

**Official bridges** come with the app, one set per signed height, with no PocketGPSWorld login needed. Each name starts with whose it is:

| Starts with | Whose | Bridges |
|---|---|---|
| NR | Network Rail | 4,017 |
| TfL | Transport for London | 862 |
| NI | Department for Infrastructure, Northern Ireland | 88 |
| Highland | Highland Council | 48 |
| Perth | Perth & Kinross Council | 22 |

- **Where several lists have a bridge, one is used**: an official height first, even if it is the higher, then London's ranges, then PocketGPSWorld's. One with no height comes last. Bridges side by side over one road show as one, with the lowest height.
- **London gives ranges, not heights.** "Between 13ft 3in and 14ft 9in" counts as 13ft 3in. "Up to 9ft 10in" alerts for every vehicle, as it could be any lower.
- Switch a card off and the next list's bridge is used there. They can't be deleted.
- They may be out of date: London's is from 2019, and Network Rail says its heights are what has been seen on the signs, not definitive. **Always go by the sign at the bridge.** Technical detail: DESIGN.md §6.5b.

**Road tunnels** are under their own heading, with a card for each source (Transport for London, Merseytravel, TT2 for the Tyne, and UK legislation for Dartford): Rotherhithe, Blackwall, Silvertown, Dartford, the two Mersey tunnels and the Tyne Tunnel, each at the height the law or its operator gives (Blackwall at its lower one, 13ft, both ways), and London's other tunnels ("TfL Tunnel"), which have a range. They alert by your vehicle's height, as bridges do, and only when you are going in. The Clyde Tunnel isn't there: no official height was found. Technical detail: DESIGN.md §6.5c.

**Level crossings** are at the top of the tab: 1,418 on public roads, from Network Rail's own list of 2025-07-20, part of the app with nothing to download. There are four cards, for barriers, half barriers, gates and no barrier. Three more, starting "OSM", are the 152 on heritage and narrow gauge railways, from OpenStreetMap: with barriers, with none, and where it isn't recorded. Volunteers make that list, so some may be missing or wrong. Each card has its road sign and a switch. All start on, for any vehicle. Tap a card to change its words, distances and sound. They can be switched off, not deleted. There is no warning for tramways or Northern Ireland's main railway. Technical detail: DESIGN.md §6.7.

Your height plus the safety height goes with each route request, so Mapbox can avoid roads it knows are too low. If it finds no such route, it is asked again without the height, and the preview says "No route found that avoids low bridges". Mapbox doesn't know every bridge, so please keep watching the signs. The car warns you as well. On the **route preview**, a route that passes one of your alerting bridges says so under the route, with how many there are, how far along the route the first one is, and the lowest: "Low bridge 6ft 3in in 3.2 mi", or "3 low bridges, first in 3.2 mi, lowest 6ft 3in". After a **reroute** while you drive, a new low bridge on the new route is shown and said once: "Rerouted. Low bridge 6ft 3in in 3.2 mi".

## 4b. Zones tab

The charging zones that come with the app: London's Congestion Charge, the clean air zones of Birmingham, Bradford, Bristol and Sheffield, and the low emission zones of Edinburgh and Glasgow. There is nothing to download. Technical detail: DESIGN.md §6.6.

Each has a card with its road sign, who published its outline, and a switch. All start on. Tap a card to change its words, distances and sound. They can be switched off, not deleted.

- **You are told once** as your road goes into a zone, not when you are already in it. With no route set, a turn into a zone is only known once you make it.
- **They are drawn on the map**, whatever you drive: a purple tint and edge with the zone's road sign along it. **Show on map**, inside a zone's card, takes one off the map and leaves its warning.
- **There is no warning** for London's ULEZ or its Low Emission Zone, nor for the zones in Aberdeen, Bath, Dundee, Newcastle and Portsmouth (the Google Play test has those five, for testing, until the councils give permission).
- **Cars and clean air zones:** a private car is only charged in class D zones, Birmingham and Bristol. Bradford and Sheffield are class C, for buses, taxis, lorries, vans and minibuses. The app treats both as charging and warns of both, whatever you drive, unless your fuel type is electric.
- **Each route on the preview names the zones it goes through** and how far off they are, so you can pick one that goes round. A congestion charge is in red. If you are rerouted into another one, you are told. It is a warning, not a promise: a route with no zone named may still have a charge.
- **Electric cars:** with the fuel type Electric (from the car, or Settings → Vehicle), the clean air and low emission zones stay quiet, since they don't charge electric cars. They are still on the map. A congestion charge alerts whatever the fuel. Every other fuel type, Not set included, gets them all.
- **The app can't tell** whether a petrol, diesel or hybrid car has to pay.
- **An official zone** is told only when your road goes inside its outline, never when you are already in it.
- **There is no warning for London's ULEZ or its Low Emission Zone.**

**Where the zones came from**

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

Contains public sector information licensed under the [Open Government Licence v3.0](https://www.nationalarchives.gov.uk/doc/open-government-licence/version/3/). Contains OS data © Crown copyright and database rights.

The icons are the official road signs' symbols, made by `tools/road-signs.py` into the SVGs in `docs/signs/` and the same shapes for Android, which can't draw an SVG itself:
- **Clean air zone**, the cloud with the zone's class: the Department for Transport's drawing S 68, from its authorisation of Bristol's signs (<https://assets.dft.gov.uk/trafficauths/case-4905.pdf>, last page). The class is GOV.UK's (<https://www.gov.uk/guidance/driving-in-a-clean-air-zone>): D for Birmingham and Bristol, C for Bradford and Sheffield.
- **Low emission zone**: Transport Scotland's drawing S 69 (S) (<https://www.transport.gov.scot/media/51876/working-drawing-s69.pdf>).
- **Congestion charge**, the C: drawn by us to the proportions in the Department for Transport's drawing NS 67, in the red GOV.UK gives for sign images. That drawing says it must not be reproduced, so it was not copied; GOV.UK lets anyone reproduce the signs themselves, accurately (<https://www.gov.uk/guidance/traffic-sign-images>).

Traffic signs are Crown copyright.

## 5. Reports tab

Technical detail: DESIGN.md §8.5.

Camera reports are captured in the car with two taps.
They are checked and sent only here, on the phone.
The car screen never shows the review or a Send button.

**In the car**: tap the **camera with a plus** at the top right. At that moment the app takes:

- your position: the car's GPS if available, otherwise the phone's
- your speed, to help you check the report. It is never sent to PocketGPSWorld
- your direction of travel
- the speed limit: that of the camera being alerted on, otherwise none. You can set it when you check the report

Then pick **Fixed**, **Mobile** or **Specs** (average speed). That saves it, with **Undo** for 5 seconds.
If you go back, or pick nothing for 20 seconds, nothing is saved.

**After the drive**: when you arrive or disconnect from the car, the phone shows "N camera reports to check". Tapping it opens this tab.

| Control | What it does |
|---|---|
| Report card header | The type, when it was made, and its status (draft, queued, sending, sent, failed) |
| **Type** chips | Mobile, Fixed, Average, Red light, Red light + speed, Not there, Wrong limit, Not sure. It starts as the one you picked in the car |
| **Your speed** | How fast you were going when you tapped. Only for you: it is not sent |
| **Position** and **N/S/E/W 10 m** | The saved spot, with nudges to move it exactly onto the camera. **Show on map** opens it in a map app |
| **Speed limit** | The captured limit and where it came from: from camera data, unknown, or set by you. Tap 20 to 70 to set it |
| **Direction of travel** | The heading the camera applies to (for example "274° (W)"). Adjust it with **−45° −5° +5° +45° Reverse**, and choose **One way** or **Both ways** |
| **Comment** | Anything you want to add |
| **Send** | Sends this report to PocketGPSWorld's **Submit Speed Cameras** form with your login |
| **Send all N** | Sends every draft at once, after you have checked them |
| **Save** | Keeps your edits without sending |
| **Discard** | Drops the report |
| **Browser** | Copies the details to the clipboard and opens PocketGPSWorld's submission page, to submit by hand |

**Never while driving.** Send and Send all are disabled, with the reason shown in red, while:

- the phone is connected to Android Auto
- a car session is open
- or you have moved faster than 5 mph in the last 2 minutes

A send that was started while still driving waits and tries again once you have stopped.
A send that fails for another reason is marked failed. You can send it again, or use **Browser**.

Review edits are applied to the local **My reports** marker straight away:

- **Not there** removes it, and hides the camera you passed.
- Fixed, average and red light types keep it permanently.
- Mobile reports and unchecked reports are removed after 24 hours.

PocketGPSWorld's tips are shown here: do not report warning signs or Traffic Master cameras, and only report mobile cameras when a unit is actually there.

---

## 6. Car screen settings

These are under **More** on the car screen.
Technical detail: DESIGN.md §8, §12.3.

| Item | What it does |
|---|---|
| **Mute alerts for 30 min / Unmute alerts** | Silences all POI speech for 30 minutes. Cards and notifications still show. While muted, the final alert is silent too. On most cars this is the **sound button** on the map instead |
| **POI layers** | Turns each set on or off, the same as the set switches on the phone's POIs and Cameras tabs. **Only while parked**: Android Auto refuses the tap while driving, and the page closes when the car moves off |
| **GPS** | Read-only and live. It updates once a second while open, and only when something changed, so it does not flicker while parked. It shows the requested GPS rate and the rate actually delivered, the speed the alert engine is using and the speed on the dial with where each comes from (car or phone), and your heading with its source |
| **Alerts** | Read-only and live: how many cameras are ahead and how many facing away, the last stage fired (which camera, distance, whether it was spoken), the last suppression (which camera and why), and the speech records |
| **Route options** | What a route avoids or may use, on two pages (section 1.4b) |
| **Mute 30 min** on an alert card | Silences that one set for 30 minutes. Only on Android Auto's own card, which shows alerts before the map is ready |

**On the car map**

- The next turn is at the top left. Time left, distance left and arrival are at the bottom left, with the **X** that stops the route.
- At the top right: search, the camera with a plus, and the 3 dots for **More**.
- Down the right: the sound button, then the speech bubble for traffic and road reports, if you share usage statistics with Mapbox (section 2). On a route, a button for the whole route and back. + and − are beside the sound button, and **More → Save current zoom as default** makes the map start at the zoom you see now, each time you connect to this car. Each car keeps its own. Cars that don't give their name are told apart by their screen size. It is not in the settings backup.
- **Traffic and road reports** go to Mapbox: traffic jam, slow traffic, no traffic, road closed, wrong speed limit, accident. One tap sends the choice and the place where you pressed the button. No picture of the map and no camera is sent. Mapbox doesn't say how soon it acts on them. An accident goes as a general comment, because Mapbox has no type for it.
- When you arrive, the route ends by itself and a message says "You have arrived at …".
- Searching for somewhere else while navigating shows its route. **Go** switches to it. **Back** returns to the route you were on.

**Search** on the car screen, with the box empty, lists recent places and a **Contacts** row (once contacts are allowed, section 2).
Contacts is a list to pick from: your contacts that have an address, recently used first and then A to Z.
Tapping one finds the address and opens the route preview.
The last row, **Search contacts…**, opens the typed search for long address books.
The microphone on the search box takes a spoken destination, and so does Assistant's "navigate to …".
You see "Searching…" and then results or "No results for …", never a silent empty list.

---

## 7. Storage and privacy

The full policy is in [PRIVACY.md](PRIVACY.md).

- Settings are stored in app-private storage.
- The Mapbox token, the PocketGPSWorld login and its session are encrypted with a key held in the Android Keystore.
- The POI database, settings and secrets are excluded from Android cloud backup and device-to-device transfer, as the PocketGPSWorld licence requires. After a reinstall or on a new phone, restore your own settings backup (section 1.7), or enter the token and login again, then sync.
- The settings backup file (section 1.7) is the only thing that takes your token and login out of the app, and only when you save it. It is plain text. Please keep it private.
- The debug logs and drive recordings (section 1.8) are excluded from backup and transfer too. They record where you drove and which cameras you passed, and leave the phone only when you Save or Share them.
- **The map and roads around you and along your route are kept on the phone**, up to 500 MB, so a drive goes on without signal. They come over whatever connection the phone has, mobile data included: a 17-mile route took about 40 MB on test. There is no setting for it.
- **What Mapbox gets:** your position while the map or navigation runs, your searches, your routes, your vehicle's height with a route, and any traffic report you send. **Never your cameras or imported POIs.**
- Uninstalling the app deletes everything it stored.

## 8. Defaults at a glance

| Setting | Default |
|---|---|
| Units | By country |
| Voice | On |
| Over-limit warning | −0.1% |
| Alert lead time | Final alert 5 seconds before the camera (2nd 12.5, 1st 20) |
| Announce speed limit changes | On, 20 seconds ahead |
| Speed and location source | Car when available |
| Speed panel | On |
| Camera icons | AutoNavAlerts |
| Avoid tolls | On |
| Every other route option | Off |
| GPS rate | Asked for 1 fix a second; faster fixes accepted |
| Simulate speed (debug builds) | 1× |
| Diagnostics | On |
| Drive recording | Off |
| PocketGPSWorld download format | TomTom OV2 |
| PocketGPSWorld auto-update / Wi-Fi only | On / Off |
| New set: 1st / 2nd / final alert | 15 s before the final alert (minimum 265 yd) / on, 7.5 s before it (minimum 155 yd) / Alert lead time, at least 50 yd |
| New set: Show on map / Alerts / Sound | On / On / On |

---

First published: 2026-10-11
Last updated: 2026-12-30
Pictures: not added yet. The lines in square brackets mark where they go.
