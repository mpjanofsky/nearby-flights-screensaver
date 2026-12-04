# ✈️ Nearby Flights

A screensaver plugin for [Kiosk Satellite](https://kiosksatellite.com) that shows the aircraft flying over
coordinates you enter, tracks flights you specify, and shows the weather. Flights can be fed from your own
ADS-B receiver or an external source.

![The screensaver running: the closest aircraft in the top band, three more in a list, and a radar-style scope with a sweeping wedge](docs/images/demo.gif)

*The sample screens in this README use made-up traffic. The scope is a sketch of where things are,
not a map.*

> 🆕 **0.11.0:** the screensaver is now drawn natively, with labels that glide into place and aircraft
> that fade in. It replaces the earlier page-based version and the "beta (native)" choice. If you
> were on the beta, the plugin switches you to **Nearby Flights** by itself. This version needs
> **Kiosk Satellite 2026.10.35 or newer**. New in this release: [followed flights](#-followed-flights)
> and a settings page grouped by topic.
>
> Notice anything strange? Open an issue and include your screen size and device.

## Contents

- [What you get](#-what-you-get)
- [Supported devices](#-supported-devices)
- [Install](#-install)
- [What's on the screen](#-whats-on-the-screen)
- [Settings](#-settings) ([full reference](docs/settings.md))
- [Privacy](#-privacy)
- [Troubleshooting](#-troubleshooting) ([more](docs/troubleshooting.md))
- [Data and credits](#-data-and-credits)
- [More](#-more)

## 🛫 What you get

- 🎯 **The closest aircraft up top:** callsign, route, airline, type, registration, distance,
  direction and altitude, with a little arrow if it's climbing or descending.
- 📋 **A list of the next ones**, closest first, with altitude colors from green (low) to purple (high).
- 📡 **A radar-style scope** with you at the center, nearby airports, and a short trail behind every aircraft.
- 🏙️ **City names instead of airport codes**: for example, Chicago
  to Tampa instead of ORD to TPA.
- 🌤️ **Your weather under the clock**: temperature, conditions
  and wind from a Home Assistant weather entity.
- 🧭 **Follow a flight**: type in a flight number, say a friend's
  inbound flight, and it takes over the top band with where it is and when it lands, even when it is
  far outside your radius.
- 🌙 **A quiet-sky screen** for when nothing is around, and a clock in the corner.
- 🔒 **Private by default:** your exact location stays on your device. See Privacy below.

Aircraft positions come from your own ADS-B receiver, the free [adsb.lol](https://adsb.lol) service,
or both. No account or key needed.

## 📱 Supported devices

Requires Kiosk Satellite 2026.10.35 or newer.

Layouts rescale to landscape and portrait screens of any shape, from 800 × 480 up to 2560 × 1600.
Tried it on something else? Please report how it looks.

<table>
<tr>
<td><img src="docs/images/screen-main.png" alt="Echo Show 5, 960 by 480 landscape: the featured aircraft on top, four more in a list, and the scope" width="360"></td>
<td><img src="docs/images/screen-portal-landscape.png" alt="Portal Mini, 1280 by 800 landscape: the same layout with the weather under the clock" width="360"></td>
<td><img src="docs/images/screen-portal-portrait.png" alt="Portal Mini rotated, 800 by 1280 portrait: the clock and weather, the featured aircraft, the scope, then the list" width="200"></td>
</tr>
<tr>
<td align="center">Echo Show 5 (960 × 480)</td>
<td align="center">Portal Mini (1280 × 800) with weather</td>
<td align="center">Portal Mini, portrait (800 × 1280)</td>
</tr>
</table>

## 🚀 Install

### Community Plugins (Recommended)

Nearby Flights is listed in Kiosk Satellite's Community Plugins directory.

[![Install in Kiosk Satellite](https://kiosksatellite.com/img/badges/plugin-add.svg)](https://kiosksatellite.com/redirect/plugin/?repository=mpjanofsky/nearby-flights-screensaver)

Or search for `Nearby Flights` in **Settings > Plugin Manager > Browse plugins**. Then enable the plugin from its row,
fill in your latitude and longitude, and pick **Nearby Flights** under **Screensaver > Screensaver mode**.

### Manual

1. In Kiosk Satellite, open **Settings > Plugin Manager** (or **Plugin Manager** in Remote Admin)
   and turn on **Enable Plugins**.
2. Choose **Add plugin**, paste this repository's GitHub URL, and choose **Preview**.
3. Read the manifest and this README, then choose **Trust and install**.
4. Enable the plugin from its row in the list, then open the row to reach its settings.
   Fill in your latitude and longitude at least.
5. Under **Screensaver > Screensaver mode**, pick **Nearby Flights**.

**Check that it works.** Open Kiosk Satellite's remote web UI and read the plugin's status line (on the device itself it
only says paused, and the screensaver has to be dismissed to see settings). `Primary source, N aircraft`
means positions are arriving. The plugin fetches only while its own screensaver is showing; if the device is on
another screensaver mode the status reads `Paused. Screensaver: <name>`, and it needs the *Choose which
screensaver shows* permission only to read which mode that is. Start the screensaver from Kiosk Satellite and within about 30 seconds
you should see aircraft, or "Quiet sky" if nothing is in range. Turn on **Demo: quiet sky** if you
want to see the empty screen on purpose.

One Kiosk Satellite setting can get in the way: **its screensaver schedule wins.** A schedule that picks a
screensaver by time of day overrides this plugin during those hours. Turn the schedule off or leave gaps in it.

## 👀 What's on the screen

- **Top band:** the featured aircraft, usually the closest one. It stays for at least 20 seconds,
  and changes after that only if something else is clearly closer, or when the **Featured aircraft hold**
  runs out (90 seconds by default).
- **List:** up to four more aircraft, closest first.
- **Scope:** a radar-style view centered on the location you entered, with nearby airports marked.
  The closest aircraft gets a yellow circle.
- **Bottom left:** the data feed source (local feed, internet feed, or both).
- **Weather (optional):** with **Show weather** on, one line under the
  clock shows the parts you chose, for example `83° Partly cloudy · NE 10 mph`.

### 🧭 Followed flights

Add a flight under **Followed flights** in the plugin's settings (for example `DL843`, with the person's
name if you like). While it is airborne it takes the top band, wherever it is, with its route, a progress
bar and an estimated arrival. Before takeoff and after landing it shows as a line at the bottom.
Details, and what each state looks like: **[Followed flights](docs/followed-flights.md)**.

![A followed flight in the top band: the chip, route, name, a countdown and estimated arrival, and a progress bar from origin to destination](docs/images/screen-followed.png)

### 🛣️ Routes

The route under a callsign (`ATL → MCO`) is a good guess from a community database, not a promise.
What the different forms mean, and how accurate positions, airlines and routes are:
**[Routes and accuracy](docs/how-it-works.md)**.

### 💤 Other screens

| Screen | Details |
|---|---|
| ![Quiet sky](docs/images/screen-empty.png) | Nothing is inside your radius. With Soft radius on, it first looks farther out. |
| ![Data stale](docs/images/screen-stale.png) | The plugin can't reach its data source, so what's on screen is getting old ("No new data · 3 min" in yellow). That means the receiver or adsb.lol is down or the network dropped. It keeps retrying and recovers by itself. |

## 🔧 Settings

Open the plugin's row in Plugin Manager. Changes apply straight away. Only your latitude and longitude
are required. The settings are grouped:

- **📍 Location:** home coordinates, radius, and whether it may reach farther when the sky is empty.
- **📡 Sources:** your own receiver, adsb.lol, or both.
- **🎨 Display:** units, clock, text size, rows, city names, hiding general aviation.
- **🧭 Followed flights:** the flights you want to follow.
- **🌤️ Weather:** a Home Assistant weather line under the clock.
- **🛠️ Advanced:** featured-aircraft hold, refresh rate, demo mode.

Every setting, its default and what it does: **[Settings reference](docs/settings.md)**. That page also
covers connecting a receiver, or running without one.

## 🔒 Privacy

- **Your coordinates stay on your device.** The only place they're saved is Kiosk Satellite's own
  plugin settings. The plugin writes nothing else to storage, and its lookup caches live in memory
  and disappear on restart.
- **Receiver only?** If you use your own receiver and set Fallback to None, your location never
  leaves your network.
- **adsb.lol** gets your location rounded to two decimals (about 1 km), with the radius plus
  1 nm, and sees your IP address. That applies whenever it's used: as primary, as the default
  fallback, or for the farther steps of Soft radius.
- **Followed flights** ask [adsb.fi](https://adsb.fi) for each flight you follow, by callsign or aircraft
  address only. No location is sent. Without any followed flights nothing is requested. The route lookup
  for a followed flight goes to adsb.im like any other.
- **Weather** comes from your own Home Assistant through Kiosk Satellite. The plugin makes no network
  call for it and never sees your Home Assistant credentials.
- **Aircraft lookups** (airline, type, route) send only an aircraft's hex code or callsign, never a
  location. Over weeks they add up to a list of the aircraft that fly near you. Route lookups go
  to adsb.im over plain `http`, because its API asks for that, so a callsign is visible to your
  network. They go out in batches, about one request every 30 seconds at most.
- No analytics, and nothing is contacted that isn't in [docs/DATA-SOURCES.md](docs/DATA-SOURCES.md).

## 🧰 Troubleshooting

The most common ones:

- **The screensaver doesn't appear:** is the plugin switched on and Screensaver mode set to **Nearby
  Flights**? A Kiosk Satellite schedule can override it.
- **"Quiet sky" all the time:** the radius may be too small, or Hide general aviation is on.
- **"No new data":** the source isn't answering. Check the local feed URL in a browser.

More, including the weather line, followed flights and the status line: **[Troubleshooting](docs/troubleshooting.md)**.

## 🙏 Data and credits

What each service gives us, its terms and exactly what we send it are in
[docs/DATA-SOURCES.md](docs/DATA-SOURCES.md).

- Positions: your own receiver and/or [adsb.lol](https://adsb.lol). Contains information from
  adsb.lol, made available under the
  [Open Database License (ODbL)](https://opendatacommons.org/licenses/odbl/1-0/).
- Routes: [adsb.im](https://adsb.im)'s route API, which serves community-maintained
  [standing data](https://github.com/vradarserver/standing-data) (CC0).
- Followed flights: [adsb.fi](https://adsb.fi) opendata, personal non-commercial use.
- Aircraft registration and type: [adsbdb.com](https://www.adsbdb.com), which credits PlaneBase.
  Queried live, not stored or republished.
- Airports and city names: [OurAirports](https://ourairports.com) (public domain) and the Virtual Radar
  Server [standing data](https://github.com/vradarserver/standing-data) (CC0), bundled with the plugin.
- Aircraft icons: ADS-B Radar for macOS, https://adsb-radar.com.

These are free community services, so the plugin keeps its requests small (one lookup per second
at most, results cached for hours) and backs off when a service is slow. If you fork it, please
keep to those limits.

## 📚 More

- Ideas or problems? Open an issue.
- Guides: [Settings reference](docs/settings.md), [Followed flights](docs/followed-flights.md),
  [Routes and accuracy](docs/how-it-works.md), [Troubleshooting](docs/troubleshooting.md).
- For developers: [building and changing it](docs/DEVELOPING.md) and the
  [payload format](docs/payload.md).

🤖 Built with a lot of help from Claude, who worked with me on
most of the design, code, tests and docs.

Code is Apache-2.0 (see [LICENSE](LICENSE) and [NOTICE](NOTICE)).
