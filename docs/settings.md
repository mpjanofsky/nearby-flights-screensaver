# 🔧 Settings

[← Back to the README](../README.md)

Open the plugin's row in Plugin Manager. Changes apply straight away.

**📍 Location**

| Setting | Default | What it does |
|---|---|---|
| Home latitude / longitude | empty | Decimal degrees, like `27.1234` and `-82.1234`. Required. |
| Radius (nm) | 15 | How far out to look, 5 to 50. |
| Radius limit | Hard | **Hard** stays inside the radius. **Soft** reaches farther while the list has empty rows. |
| Soft reach (nm) | 60 | How far Soft may reach. Shown only when Radius limit is Soft. |

**📡 Sources**

| Setting | Default | What it does |
|---|---|---|
| Primary source | Local feed | **Local feed**, **adsb.lol**, or **Local + adsb.lol** (uses both and merges them, so you see farther than your antenna reaches). |
| Local feed URL | empty | Your receiver's `aircraft.json`, like `http://receiver.local:8080/data/aircraft.json`. |
| Fallback source | adsb.lol | What to use when the primary source is unavailable. Choose None to turn it off. Hidden when the primary is Local + adsb.lol, which already uses both. |

**🎨 Display**

| Setting | Default | What it does |
|---|---|---|
| Units | Aviation | **Aviation** (nautical miles, feet), **Metric** (km, m) or **Imperial** (miles, feet). |
| Clock format | Device default | Follow the device locale, or choose **12 hour** or **24 hour**. Uses the device time zone. |
| Text size (%) | 100 | Scales the type, 80 to 125. Larger text elides long lines sooner, and four rows may not fit on a short screen. |
| Rows | 4 | List rows under the top band, 1 to 4. |
| Radar position (portrait only) | Top | **Top**: under the featured aircraft. **Bottom**: below the list. Landscape ignores it. |
| Show city names | Off | Show the route as city names (for example Chicago to Tampa) instead of airport codes, where the line has room. The text shrinks a little to fit, down to 85 %; otherwise the codes show. |
| Hide general aviation | off | Hides light aircraft, helicopters and bare-registration callsigns. |

**🧭 Followed flights**

| Setting | Default | What it does |
|---|---|---|
| Followed flights | empty | Up to 12 rows. **Add flight** to add one. |
| Flight Number | | Required, like `DL843` or `B6325`. A regional partner's callsign works too (see [Followed flights](followed-flights.md)). |
| Date | Today | Which day the flight flies, from the next 14 days. Leave it for today. |
| Name (optional) | | Shown in front of the status, for example `Mia`. |

Each row's route is looked up as soon as you add it, so the plugin status line can show it before the
flight leaves. Rows remove themselves after the flight has landed.

**🌤️ Weather**

| Setting | Default | What it does |
|---|---|---|
| Show weather | Off | Show the current weather under the clock, from a Home Assistant weather entity. |
| Weather entity | (none) | The Home Assistant weather entity to show, such as `weather.home`. Required for the weather line. Temperature and wind show in the units that entity uses. |
| Temperature | On | Show the temperature in the weather line. |
| Conditions | Icon and word | How the conditions (Sunny, Rain) show: **Icon and word**, **Word only**, **Icon only** or **Off**. |
| Wind | Off | Add the wind to the line: **Speed**, or **Speed and direction** (for example `NW 8 mph`). It is the first thing dropped when the line is too long. |

The rows after Show weather appear only while it is on. If the line is too long for the screen it gives way
in this order: wind direction, wind, the condition word. The temperature stays.

**🛠️ Advanced**

| Setting | Default | What it does |
|---|---|---|
| Featured aircraft hold (s) | 90 | Longest the top band keeps one aircraft while others are in range, 10 to 300. A clearly closer aircraft can still take it sooner. |
| Refresh (s) | 10 | How often to fetch positions, 5 to 60 seconds. |
| Demo: quiet sky | off | Always shows the empty-sky screen. |

## No receiver?

Leave the local feed URL empty and the plugin uses adsb.lol on its own.

## Have a receiver?

Open your tar1090 page and add `/data/aircraft.json` to the same host and port. A page of JSON
with a long `"aircraft"` list is the right address. The plugin only reads it.

## Want to run your own receiver?

A cheap USB radio and a Raspberry Pi are enough. The
[ADS-B Ultrafeeder](https://github.com/sdr-enthusiasts/docker-adsb-ultrafeeder) project bundles
everything (readsb and tar1090 included) in one Docker container, with a quick-start guide.

Home receivers often don't hear callsigns or aircraft details for every plane, so the plugin fills
those in from lookups a few seconds later. A new row can change as details arrive.

