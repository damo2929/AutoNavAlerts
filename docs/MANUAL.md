# AutoNavAlerts manual (Mapbox version)

This manual shows every main screen of the app, and what to do on it.
The first part is the car screen. The second part is the phone app.

- To install the app and set it up, read [INSTALLATION.md](INSTALLATION.md).
- For every setting in detail, read [SETTINGS.md](SETTINGS.md).

> **About the pictures.** They were taken on 30th December 2026, on a computer with an emulated phone and car screen.
> The cameras and bridges in them are made up. None of them is real.
> A build for testing has a **Simulate** button on the route preview and a **Bench testing** card in Settings. A release has neither.

A point of interest (POI) is a place marked on the map, such as a speed camera.
PocketGPSWorld is the UK speed camera database you subscribe to yourself.

## What is in this document

**In the car**

1. [Starting](#1-starting)
2. [The map](#2-the-map)
3. [The buttons](#3-the-buttons)
4. [Camera alerts](#4-camera-alerts)
5. [Driving to a place](#5-driving-to-a-place)
6. [Low bridges](#6-low-bridges)
7. [Saving a camera you have seen](#7-saving-a-camera-you-have-seen)
8. [Telling Mapbox about the road](#8-telling-mapbox-about-the-road)
9. [More](#9-more)

**On the phone**

10. [POIs](#10-pois)
11. [Cameras](#11-cameras)
12. [Safety](#12-safety), and 12a. [Zones](#12a-zones)
13. [Reports](#13-reports)
14. [Settings](#14-settings)

---

## In the car

### 1. Starting

Connect the phone to the car and open **AutoNavAlerts** from Android Auto's app list.
The map shows the UK until the phone knows where it is. Then it goes straight to your car.

![The car screen before the first position: a map of the UK](images/manual/car-01-start.jpg)

### 2. The map

Your car is the arrow. The map turns so that the way you are going is up.

![The map while driving, with the speed limit and speed at the bottom right and two cameras ahead](images/manual/car-02-map.jpg)

- **At the top:** the road's speed limit in a red ring, and your speed beside it. A dash means the limit isn't known.
- **On the roads:** live traffic. Green is clear, orange is slow and red is a jam.
- **At the bottom right:** the name of the road you are on.
- **Cameras** are drawn with their limit. The red arrow shows which way the camera faces.
- **A camera facing the other way** is drawn faded. It doesn't alert.

When you close a list, the map comes back facing the way you are going. If you are parked, it keeps the last direction.

### 3. The buttons

All the buttons are on the right.

| Button | What it does |
|---|---|
| Magnifying glass | Search for a place |
| Camera with a plus | Save a camera you have seen |
| Three dots | More |
| Loudspeaker | Turn the voice off or on. Alerts still show |
| Speech bubble | Tell Mapbox about the road. Shown only when **Settings → Mapbox account → Share usage statistics with Mapbox** is on; it is off to begin with |

**+** and **−**, under the loudspeaker, zoom the map in and out. To start every drive at the zoom you see, tap the three dots, then **Save current zoom as default**. Each car keeps its own.

![The map with its buttons, zoom in and zoom out among them](images/manual/car-04-map-buttons.jpg)

With a route running there is one more button, which shows the whole route.

### 4. Camera alerts

Each camera on your road can alert three times.

1. **The 1st alert** gives you time to look at your speed. A slider in Settings sets how early it comes.
2. **The 2nd alert** comes about half way between the first and the last.
3. **The final alert** comes 5 seconds before the camera (you can choose up to 30), and never less than 50 yards before it. It always plays while sound is on.

![A camera alert at the bottom of the map: Demo fixed cameras ahead, 30 mph limit, 280 yards](images/manual/car-03-camera-ahead.jpg)

- The alert shows at the bottom of the map and is spoken. **Tap it to close it.**
- Music gets quieter while the app speaks. It doesn't stop.
- If you are over the limit, the alert says so.
- A camera down a side road stays silent until you turn onto that road, or your route goes that way.

### 5. Driving to a place

**Search.** Tap the magnifying glass and type or say a place. **Contacts** drives to a contact's address.

![The search screen with a box for places and addresses, and a Contacts row](images/manual/car-08-search.jpg)

**Check the route.** The preview shows the time, the distance, the traffic and any low bridge on the way. If there is more than one route, pick one. Then tap **Go**.

![The route preview: 6 minutes, 3.0 miles, light traffic, a low bridge in 1.6 miles, and Go](images/manual/car-07-route-preview.jpg)

**Follow the route.** The blue line is your route.

![Driving a route in daylight, with the next turn, the trip and a camera alert](images/manual/car-05-route-day.jpg)

- **Top left:** the next turn and how far it is.
- **Bottom left:** the time left, the distance and when you arrive.
- **To stop,** tap the cross at the end of that box.

**No signal?** The drive goes on. The app keeps the map and roads around you and along your route on the phone while there is signal.
The directions, a new route if you go wrong, and your camera alerts all still work. Search and live traffic don't.

After dark the whole screen goes dark with the car.

![The same drive at night, with a dark map and dark buttons](images/manual/car-06-route-night.jpg)

### 6. Low bridges

A bridge that is too low for your vehicle alerts like a camera, three times.
Its height is spoken in words, such as "Bridge 12 foot 9 inches now" or "Bridge 3.9 metres now".

![A low bridge alert: Bridge 12ft 9in ahead, 280 yards](images/manual/car-09-low-bridge.jpg)

- The app needs your vehicle's height for this. Set it on the phone (section 14), or on the car screen the first time you connect a new vehicle.
- **Don't rely on it alone.** Always follow the signs on the road.

### 7. Saving a camera you have seen

1. **Tap the camera with a plus.** The app takes your position, speed and direction at that moment.
2. **Pick what it is:** Fixed, Mobile or Specs. If you go back without picking, nothing is saved.

![Which camera? Fixed, Mobile or Specs](images/manual/car-10-which-camera.jpg)

A message says it is saved. Tap **Undo** if it was a mistake.

![Mobile camera saved, 30 mph, heading S, with an Undo button](images/manual/car-11-camera-saved.jpg)

Nothing is sent from the car. You check it and send it later on the phone (section 13).

### 8. Telling Mapbox about the road

First turn on **Share usage statistics with Mapbox** on the phone, in Settings → Mapbox account. The speech bubble then shows on the map.
Tap it, then what you see. Mapbox uses these reports to keep its traffic and speed limits right.

![Tell Mapbox about this road: traffic jam, slow traffic, no traffic, road closed, wrong speed limit or accident](images/manual/car-12-tell-mapbox.jpg)

It sends the place and what you picked. It never sends a camera.

### 9. More

![The More list: POI layers, Route options, Alerts and GPS](images/manual/car-13-more.jpg)

- **POI layers** picks which sets show on the map. It only opens while you are parked.
- **Route options** picks what to avoid.
- **Alerts** and **GPS** show what the app is doing, for finding faults.

![Route options: avoid tolls, motorways, ferries and tunnels](images/manual/car-14-route-options.jpg)

---

## On the phone

The phone app has six tabs along the bottom: **POIs**, **Cameras**, **Safety**, **Zones**, **Reports** and **Settings**.

### 10. POIs

These are files you have added yourself. Tap **Import file** to add one: KML, GPX, TomTom OV2 or CSV, zipped or not.

<img src="images/manual/phone-01-pois.jpg" alt="The POIs tab with two imported sets, each with a switch" width="320">

- Each file is its own set. Its switch turns it off and on.
- Swipe a set to the left to delete it.
- Tap a set to change its name, its icon, its alerts and what is spoken.

<img src="images/manual/phone-02-set.jpg" alt="One set: its name, whether it shows, alerts and sounds, and its icon" width="320"> <img src="images/manual/phone-03-set-alerts.jpg" alt="The same set further down: its 1st, 2nd and passing alerts, and its spoken text" width="320">

### 11. Cameras

This tab is for your PocketGPSWorld subscription. It has no picture here, because it shows PocketGPSWorld's own text.

1. On the **Settings** tab, type your PocketGPSWorld login and press **Save and test**.
2. Here, press **Sync now** to download the cameras.

After that the app looks for a new release once a day. It never changes the cameras while you are navigating.

### 12. Safety

Low bridges from Network Rail, London, Northern Ireland, Highland and Perth & Kinross come with the app; each name starts with whose it is. Always go by the sign at the bridge.

Press **Download low bridges** to add PocketGPSWorld's with the same PocketGPSWorld login. There is one set for each height.

<img src="images/manual/phone-04-bridges.jpg" alt="The Safety tab with two made-up bridge heights, each with a switch" width="320">

The top of this tab says how many of the heights are too low for your vehicle. The rest show on the map only.

Everything is grouped by whose list it is: tap a group to see what is in it, or switch all of it off.

At the top are the **level crossings** on public roads, from Network Rail, and those of heritage railways, from OpenStreetMap. They come with the app. Each kind has a switch. Below them are the **road tunnels** with a height limit, such as Blackwall and Dartford.

### 12a. Zones

The zones come with the app, with nothing to download: London's Congestion Charge, Birmingham, Bradford, Bristol, Sheffield, Edinburgh and Glasgow.

- Each zone has a switch.
- Each route on the preview says which zones it goes through.
- You are warned once as you come up to a zone, such as "Birmingham Clean Air Zone ahead".
- Zones are on the map in purple, with their road sign along the edge.
- An electric car is only warned of a congestion charge, but all zones stay on the map. The app can't tell whether another car has to pay.
- **There is no warning** for London's ULEZ, nor for the zones in Aberdeen, Bath, Dundee, Newcastle and Portsmouth (the Google Play test has those five, for testing).
- The zones were built only from the outlines Transport for London and the councils publish, with no PocketGPSWorld data. In full: [where the charging zones came from](../README.md#where-the-charging-zones-came-from).

### 13. Reports

Cameras you saved in the car wait here. Nothing is sent until you press **Send**.

<img src="images/manual/phone-05-report.jpg" alt="A saved camera report with its time, your speed and its type" width="320">

1. **Unplug or disconnect from the car.** Reports are never sent while driving.
2. **Check the type, the place and the limit.** Your speed is there to help you remember. It is not sent.
3. **Press Send,** or delete it.

Only report a mobile camera when a unit was really there.

### 14. Settings

The first card says whether the app is set up. The rest are on one long page. [SETTINGS.md](SETTINGS.md) explains each one.

<img src="images/manual/phone-06-settings.jpg" alt="Settings: setup, units, speed on the map and camera icons" width="320"> <img src="images/manual/phone-07-alerts.jpg" alt="Alerts: voice, over-limit warning, lead time and speed limit changes" width="320">

- **Alert lead time** sets how long before the camera the final alert comes, from 5 to 30 seconds. The other two come 7.5 and 15 seconds before that.
- **Speed limit lead time** sets how long before a new speed limit you are told.
- **Over-limit warning** sets how far over the limit you can be before the alert says so.

<img src="images/manual/phone-08-vehicle.jpg" alt="Vehicle fuel type and the vehicle height for low bridges" width="320"> <img src="images/manual/phone-09-routing.jpg" alt="Routing: everything a route can avoid" width="320">

- **Low bridges** is where you type your vehicle's height, in feet and inches or in metres.
- **Routing** has the same choices as Route options in the car.

<img src="images/manual/phone-10-backup.jpg" alt="Backup: save or restore the settings, with a warning to keep the file private" width="320">

- **Backup** saves your settings to a file. **The file holds your Mapbox token and your PocketGPSWorld password in plain text, so keep it private.**
