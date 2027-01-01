# Installing AutoNavAlerts (Mapbox version)

This guide takes you from nothing to a working car screen, with the Mapbox version of the app.
Please follow the steps in order.

> **Testing for Google Play?** The version on Google Play still uses Google's maps.
> Its guide is [this same page as it was before the change](https://github.com/damo2929/AutoNavAlerts/blob/a844f27/docs/INSTALLATION.md).

Test releases of the Mapbox version are on the [releases page](https://github.com/damo2929/AutoNavAlerts/releases).
You need a computer to put it on the phone.

How to use the app, with pictures, is in [MANUAL.md](MANUAL.md).
Every setting is explained in [SETTINGS.md](SETTINGS.md).

## What is in this document

1. [What you need](#1-what-you-need)
2. [Put the app on the phone](#2-put-the-app-on-the-phone)
3. [Set the app up on the phone](#3-set-the-app-up-on-the-phone)
4. [Android Auto](#4-android-auto)
5. [Add cameras and low bridges](#5-add-cameras-and-low-bridges)
6. [In the car](#6-in-the-car)
7. [Reporting what you find](#7-reporting-what-you-find)
8. [Quick reference](#8-quick-reference)

## 1. What you need

| | You need | Notes |
|---|---|---|
| Phone | A 64-bit ARM phone with Android 9 or later and **Android Auto** | The app itself runs from Android 8.0. This version has been run on emulators and on one phone so far |
| Car | A car or head unit with Android Auto, wired or wireless | A wired car needs a **data** cable, not a charge-only one. This version has been driven in one real car so far, without a route |
| Mapbox account | Your own, free to create | Map use is on **your** account. Each month has a free amount. With no payment card, Mapbox stops at a monthly limit. With one, it bills you past the free amount, and there is no spending limit you can set |
| PocketGPSWorld (optional) | Your own subscription login, for UK speed cameras and low bridges | Without it you can still import your own POI files |

**A phone without Google (microG).**
The app itself needs nothing from Google.
On /e/OS it installs, logs in and downloads its cameras.
Two things to know first:

- /e/OS's own speech engine, eSpeak, sets up its voice the first time the app opens, which takes a few seconds. If Settings still shows a red **Speech** card after that, press **Install the voice**.
- The car screen still needs Google's Android Auto app, and Android Auto needs three more Google apps. See [section 4](#4-android-auto). It works on an /e/OS 16 emulator. It has not been tried on a real phone without Google.

## 2. Put the app on the phone

1. Download the newest `.apk` from the [releases page](https://github.com/damo2929/AutoNavAlerts/releases) on your computer.
   Or build it yourself, as in [README section 6](../README.md#6-building-and-installing-it): `./gradlew :app:assembleRelease`.
2. On the phone, turn on **USB debugging**: Settings → About phone → tap **Build number** 7 times, then Settings → System → **Developer options** → **USB debugging**.
3. Connect the cable, run `adb devices`, and accept the prompt on the phone.
   adb is the Android Debug Bridge, a command-line tool for phones. It comes with the Android SDK.
4. Install it, with the Play Store recorded as the installer, which Android Auto looks for:
   ```bash
   adb install -r -i com.android.vending app/build/outputs/apk/release/app-release.apk
   ```
   For a downloaded file, put its name in place of the path.

**Already have the Google version?**
Both use the same package, `uk.damiendye.autonav`, so this one replaces it.
If you see `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, the two were signed with different keys:

1. Save a backup in the app first: Settings → Backup → **Save settings backup…**.
2. Run `adb uninstall uk.damiendye.autonav`. This deletes the app's data.
3. Install again, and restore the backup.

## 3. Set the app up on the phone

Open **AutoNavAlerts**.
It opens on the **Settings** tab until setup is complete.
Please work down the page.

### 3.1 Mapbox account

1. Press **Log in to Mapbox**, or **Create an account** if you have none. Mapbox's site opens.
2. Create a token called AutoNavAlerts, and copy it. A token is a code that lets the app use Mapbox on your account.
   If Mapbox won't let you create one, copy your default public token.
3. Go back to the app and press **Paste token**.

You see "✓ Billed to the Mapbox account …" when it has worked.

Please keep your token private. Anyone who has it can use Mapbox at your cost.

### 3.2 Permissions

Press **Allow**. Accept location (precise), notifications, car speed and the car's fuel type.
For location, choose **While using the app**. That is enough, with the phone locked too.

### 3.3 Contacts (optional)

**Allow contacts** lets you drive to a contact's address from the car.

When this is done, the setup sections collapse into one line: "✓ Logged in to Mapbox, permissions allowed."

## 4. Android Auto

A build installed with a cable needs Android Auto's developer mode:

1. Open Android Auto's settings.
2. Tap **Version** about 10 times, then accept the prompt.
3. Open **⋮ → Developer settings** and turn on **Unknown sources**.

The app is not kept in Android Auto's **Customise Launcher** list when installed this way.
That is expected. It still appears on the car.

### On a phone without Google (/e/OS, microG)

Android Auto won't start until these are installed as well. Get them from your app store (App Lounge on /e/OS):

- **Android Auto**
- **Google** (the Google app)
- **Google Maps**
- **Speech Recognition & Synthesis** (Google's text-to-speech app)

If one is missing, the phone says "Something went wrong. To use Android Auto, first download these apps to your phone".
AutoNavAlerts itself uses none of them.

To keep /e/OS's own voice, open Android's text-to-speech settings and choose **eSpeak** as the preferred engine.

This was done on an /e/OS 16 emulator with Android Auto 18.3. Please tell us how it goes on a real phone.

## 5. Add cameras and low bridges

**PocketGPSWorld login.** On the **Settings** tab, under **PocketGPSWorld login**, enter your username and password and press **Save and test**. It serves all three downloads below.

**Cameras.** On the **Cameras** tab, press **Sync now**.
Every file in the download becomes its own set, grouped by camera type.
From then on the app checks for new releases daily.
Your login and the data stay on your phone.

**Low bridges.** On the **Safety** tab, press **Download low bridges**.
Then set your vehicle's height in **Settings → Low bridges**. Without a height, no bridge alerts.

**Charging zones** come with the app, so there is nothing to do. They were built only from the outlines Transport for London and the councils publish, with no PocketGPSWorld data: [where they came from](../README.md#where-the-charging-zones-came-from).
Switch off any that don't apply to your car. London's ULEZ is not among them.

**Your own POI files.** On the **POIs** tab, press **Import file**.
TomTom OV2, KML, GPX or CSV, zipped or not.

**Speed limits** need no download. They come from Mapbox.

## 6. In the car

1. Open AutoNavAlerts on the phone once after setup. Then connect to the car as you normally do.
2. On the car screen, open the app grid and tap **AutoNavAlerts**.
3. The first time you connect a vehicle, it asks how tall the vehicle is. Answer it, or choose **Don't ask for this vehicle**.
4. You should see the map with your position, the speed limit and your speed at the bottom right, search, camera report and More at the top right, and the sound button under them.
   Zoom with **+** and **−**, under the sound button.
5. Search for a destination and press **Go**.

**AutoNavAlerts is not in the car's app grid?**

1. Open the app on the phone once, disconnect from the car, and reconnect. Android Auto only notices a newly installed app at the start of a session.
2. Still missing: force stop Android Auto on the phone and reconnect.
3. Check developer mode and **Unknown sources** (section 4), and the installer:
   `adb shell dumpsys package uk.damiendye.autonav | grep installerPackageName` must say `com.android.vending`.

**The car screen says to log in to Mapbox?**
Go back to section 3.1.

## 7. Reporting what you find

The app keeps two debug logs on the phone, in private storage, unless you turn **Diagnostics** off in Settings. It can also record a drive.
They contain where you drove and which cameras you passed, so please share them only with the maintainer.
**Please never attach them to a public issue.**

1. **Before a test drive:** Settings → **Diagnostics → Show** → check the switch is on → **Clear** both logs, and turn **Drive recording** on.
2. **During the drive:** if something is wrong, note the time once you have stopped, or tap the **camera with a plus** on the car screen and go back without picking a type. Each tap leaves a time in the logs, and nothing is saved.
3. **After the drive:** Settings → Diagnostics → **Share** for each log. Send them to the maintainer with a short description, the car and the head unit.
   Settings → **About** shows the exact build. Please include it.

**Camera reports** you tapped in the car wait on the **Reports** tab.
**Send** really submits them to PocketGPSWorld under your login, so please only send the ones you have checked.

## 8. Quick reference

| What you see | Why | What to do |
|---|---|---|
| "Log in to Mapbox in the phone app's Settings" on the car | No Mapbox token saved | Section 3.1 |
| Blank map | No data connection, or the token was deleted on Mapbox's site | Check the phone has data. Log out and in again in the app |
| Not in the car's app grid | The session started before the install, or **Unknown sources** is off | Section 6 |
| Not in Customise Launcher | Expected for a build installed with a cable | Nothing |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | A build signed with a different key is installed | Section 2 |
| `INSTALL_FAILED_NO_MATCHING_ABIS` | The phone or emulator cannot run 64-bit ARM code | On an emulator, build with `-PbenchX86` |
| A red **Speech** card in Settings, or "No speech engine on your phone" in the car | The phone has no text-to-speech engine, or it has no voice | Press the button on the card: **Install the voice**, or install an engine from your app store and choose it in Android's text-to-speech settings |
| No speech | The voice is off or muted, the volume is down | Settings → Alerts → **Voice**, the sound button on the car map, the car's volume |
| No bridge alerts | No vehicle height is set | Settings → **Low bridges** |

---

First published: 2026-10-24
Last updated: 2026-12-30
