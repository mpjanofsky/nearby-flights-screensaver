# 🎯 Routes and accuracy

[← Back to the README](../README.md)

## About the routes

ADS-B doesn't carry a flight's route, so the plugin looks the callsign up in a community database
of scheduled flights. It's a good guess, not a promise, so the screen shows how sure it is:

| You see | Details |
|---|---|
| `ATL → MCO` | Origin and destination, both believed. |
| `CVG →` in grey italics | Only the origin is trusted. |
| Nothing after the callsign | No route. Private, military and small-airline flights usually don't get one. |
| `~234BA0` and "Position only" | A target with no proper aircraft address, so no callsign or details. Altitude and distance are still real. |


## How accurate is it?

- **Positions and altitude** come straight from ADS-B: the latest fix your receiver or adsb.lol
  has for each aircraft, usually a few seconds old. Anything older than a minute is dropped.
  Between updates the scope slides each aircraft along its last known track.
- **Airline and type** come from the callsign prefix (a table built into the plugin) and lookups by
  the aircraft's hex code.
- **Routes** are matched by callsign against a community database of scheduled flights. Airlines
  reuse a callsign on different legs, so occasionally you'll see the other leg of the same flight
  number, and out-and-back routes such as LGA-BOS-LGA could show the leg not being flown. The plugin
  uses the aircraft's position, course and whether it is climbing or descending near an airport to
  pick the leg, hides a route that doesn't fit, and would rather show less than guess.

