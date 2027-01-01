# AutoNavAlerts privacy policy

This policy covers the AutoNavAlerts app for Android, package `uk.damiendye.autonav`, from version 0.2.0-2026-12-31.
The app is made by Damien Dye, a private developer in the United Kingdom.

Last changed: 1st January 2027.

## In short

- **The developer collects nothing.** There is no server of ours, no account with us, no advertising and no analytics of ours.
- **Mapbox gets your position and speed** while the map or navigation runs, because it supplies the maps and routes. You use your own Mapbox account.
- **Your cameras, your imported places and your drive logs stay on your phone** unless you send or share them yourself.

## What the app uses, and why

| What | Why | Where it goes |
|---|---|---|
| **Your precise position, direction and speed**, also while your phone is locked or another app is on the screen | To show you on the map, guide you, and warn you about cameras and low bridges during a drive | Mapbox, while the map or navigation runs. Also kept in the logs on your phone |
| **Your car's speed, GPS position and fuel type**, when the car shares them | A more accurate speed and position | The speed and position are used in place of the phone's, and go to Mapbox the same way. The fuel type stays on your phone |
| **What you search for, and where you ask to go** | To find the place and work out a route | Mapbox. Recent places are kept on your phone |
| **Your contacts' names and postal addresses**, only if you allow it | To drive to a contact | Read on your phone. Only the address you pick is sent to Mapbox, to find it on the map. Names and other contacts are never sent |
| **Your vehicle's height**, if you set it | To warn about low bridges and avoid them | Your phone, and Mapbox with a route request |
| **Your Mapbox token** | To use Mapbox on your account | Encrypted on your phone. Sent to Mapbox only |
| **Your PocketGPSWorld login**, if you use it | To download the cameras and bridges you subscribe to | Encrypted on your phone. Sent to PocketGPSWorld only |
| **Camera reports you save** | So you can report a camera you have seen | Your phone. Sent to PocketGPSWorld only when you press **Send** |
| **Traffic reports you make** | To tell Mapbox about a jam or a closed road | Mapbox, with the place, when you pick one. Only offered if you share usage statistics with it |

The app has no advertising and does not use an advertising ID.
It does not sell your data.

## While your phone is locked

While your phone is connected to the car, the app goes on reading your position with the phone locked or another app on the screen, so that guidance and alerts carry on.
It stops when you disconnect.
It does not ask for location "all the time".

## Other companies

- **Mapbox** supplies maps, search, routes and traffic. Its SDK can also send usage statistics, which can include positions, crash and fault reports, and an ID made for your installation. The app has these **turned off** unless you turn them on in **Settings → Mapbox account → Share usage statistics with Mapbox**. See [Mapbox's privacy policy](https://www.mapbox.com/legal/privacy).
- **PocketGPSWorld** supplies cameras and bridges, if you subscribe. See its own site, [pocketgpsworld.com](https://www.pocketgpsworld.com/).
- **OpenStreetMap**'s query server, overpass-api.de, supplies its speed cameras, only when you press **Update now** on the Cameras tab. It is asked for the whole of the United Kingdom, never for where you are.
- **free-speed-cam-updates.web2diz.net** supplies Lufop's speed cameras, only when you press **Get cameras** or **Update now** under Lufop on the Cameras tab. It is asked for one file, the same for everyone.
- **Android Auto**, made by Google, shows the app in your car. See [Google's privacy policy](https://policies.google.com/privacy).

Each of these also sees your internet address, as any site you connect to does.
All connections are encrypted.

## Logs and recordings

The app keeps two logs on your phone, to help find faults. They record where you drove, the names of the roads, which cameras you passed and your speed.
They are limited in size, and the oldest part is overwritten.
You can turn them off in **Settings → Diagnostics**. What is already there stays until you clear it.
A drive recording is made only if you turn it on.
None of this leaves your phone unless you press **Save** or **Share**.

## Keeping and deleting

- Everything the app stores stays until you delete it in the app, clear the app's data, or uninstall it. Uninstalling removes all of it.
- It is left out of Android's cloud backup.
- A settings backup is made only when you ask for one. **That file holds your Mapbox token and PocketGPSWorld password in plain text, so keep it private.**

## Deleting your account and data

AutoNavAlerts has no accounts of its own, and its developer holds none of your data. You use your own accounts with Mapbox and, if you subscribe, PocketGPSWorld.

1. **On your phone:** Settings → Mapbox account → **Log out** removes the token. Uninstalling AutoNavAlerts removes everything it stored there. Files you saved or shared yourself stay where you put them.
2. **Your Mapbox account:** log in at Mapbox, open your account settings, and press **Delete account** at the bottom of the page. This can't be undone, and its tokens stop working at once. See [Mapbox's own steps](https://docs.mapbox.com/accounts/faq/how-can-i-delete-an-account/). Mapbox's privacy policy says what it keeps, and for how long.
3. **Your PocketGPSWorld account and the reports you sent:** ask PocketGPSWorld, on its own site.

## Children

The app is for drivers and learner drivers aged 16 and over. It is not meant for anyone younger.

## Questions and changes

Ask at [github.com/damo2929/AutoNavAlerts/issues](https://github.com/damo2929/AutoNavAlerts/issues). Please don't put personal details there, because anyone can read it.
If this policy changes, the new text and its date will be on this page. Every earlier version can be seen in the page's history.
