# 🧰 Troubleshooting

[← Back to the README](../README.md)

| What you see | What to check |
|---|---|
| The screensaver doesn't appear | Plugin switched on? Screensaver mode set to Nearby Flights? A Kiosk Satellite schedule can override it. |
| "Nearby Flights" is missing from Screensaver mode, but the status line shows aircraft | Restart Kiosk Satellite: on one device the entry only appeared after a restart. If it is still missing, look for "Screensaver not registered (...)" on the status line (Kiosk Satellite refused the registration) and open an issue with that text and your Kiosk Satellite version. |
| A message about settings | Latitude and longitude must be decimal numbers. The status line says what's wrong. |
| "Quiet sky" all the time | Radius too small, or Hide general aviation is on. Try a bigger radius or Soft. Check Demo: quiet sky is off. |
| "No new data" | The source isn't answering. Check the local feed URL in a browser. With the fallback on, it recovers by itself. |
| Fewer aircraft than a tracking website | A home antenna hears only part of the sky. Try Local + adsb.lol. |
| Airline or type is blank at first | They fill in a few seconds after an aircraft appears. |
| A route looks wrong | Routes are a best guess. See [Routes and accuracy](how-it-works.md). |
| Kiosk Satellite's clock covers the corner | Switch off its clock and weather widgets for the screensaver. |
| The weather line doesn't show | Is Show weather on and a Weather entity picked? The entity needs a temperature, and a temperature unit the plugin knows. Wind needs a known wind unit too. If the entity is unavailable the line is left out. |
| A followed flight never appears | Does the status line say "no route on file" or "unknown airline code"? Regional flights need the partner's callsign. A flight shows only while it is airborne and being reported, and only on the day chosen. |
| A followed flight shows only "From X" | The route lookup found just the origin, so there is no estimate. It fills in if the lookup improves. |
| A city name looks odd | City names are matched from airport data, so a few airports show a nearby town or an old name. Open an issue with the airport code. |
| Very dim at night | Kiosk Satellite's adaptive brightness may be turning the panel down. |

The status line also shows what the plugin is up to, for example
`Primary source, 5 aircraft | rows with route 88%, airline 56%, callsign 99%; lookups 56 (err: hex 0, route 0), queue 0`.
Low route percentages are normal. Worry about `err:` numbers that keep climbing or a queue that
never empties, which means a lookup service isn't answering. Positions aren't affected. After three
failed fetches it reads `Stale:` and the reason.

