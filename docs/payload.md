# Payload contract (Java → view)

The only interface between the plugin and the native view (`nativeview/Model` parses it). It is
versioned with a `v` key that the parser checks. Any change updates this file and
`fixtures/payload/` (regenerate with `scripts/gen-fixtures.py`) in the same commit.

**Status:** v3 (v2 minus the transition keys `pn`, `pv`, `gone`, `jx`, `jy`, which only the removed HTML page used to animate; the view keeps its own state). Golden fixtures: `fixtures/payload/*.json`.

## Delivery

Java hands the compact JSON string to the view (`NativeScope.update`) on every change; there is no
document to rebuild, so the host's publish limits do not apply. The target is still ≤8 KiB (the
4-aircraft fixture is ~1.2 KiB). The view keeps the last payload it parsed and draws from it every
frame.

## Conventions

- Raw SI: metres, metres/second, degrees. The view converts for display.
- **Positions are metres east (`x`) / north (`y`) of home**, computed by Java from
  the exact home. No lat/lon and no home coordinate ever reaches the view. The
  view owns projection and dead-reckoning in this local plane.
- **Time needs no cross-clock correction.** Java and the view share the device
  clock. `gen` is Java's wall clock (epoch ms) at encode time; every `a`/`fa` is an
  age in seconds *at `gen`*. The view's age of anything is
  `age + (Date.now() - gen) / 1000`.
- Absent or unknown optional fields are `null` or omitted; the view never
  prints "null" or leaves a hole.

## Top level

| Key | Type | Meaning |
|---|---|---|
| `v` | int | Contract version. `3`. Any other value is refused by the parser, and the view keeps its last payload. |
| `gen` | number | Epoch ms when Java encoded the payload. |
| `fa` | number\|null | Seconds since the last successful fetch, at `gen`. `null` = never fetched. |
| `st` | bool | Java's stale flag (N consecutive failures). |
| `src` | `"local"`\|`"net"`\|`"mix"` | Active source, for the footer indicator. `mix` = both feeds merged (added 2026-10-07, additive: an older view would reject it). |
| `r` | number | Radius in metres. Blips beyond it are not drawn. |
| `u` | `"av"`\|`"met"`\|`"imp"` | Display units: aviation (nm, ft, kt), metric (km, m, km/h), imperial (mi, ft, mph). |
| `clock` | `"12"`\|`"24"`\|omitted | Clock hour cycle. Omitted follows the device locale; `"24"` uses 00 at midnight. Device time zone and date format are unchanged. Additive: no version bump. |
| `mr` | int\|omitted | The "Rows" setting (1 to 4); omitted means 4. Lets the view size the scope for the most list rows that can appear, so it does not resize when the count changes. Additive: no version bump. |
| `ts` | number\|omitted | Text size in percent (the "Text size" setting, 80 to 125). Omitted means 100. The view scales font sizes only, so long lines elide sooner. Additive: no version bump. |
| `rp` | `"b"`\|omitted | The "Radar position (portrait only)" setting. `"b"` puts the scope below the list in a stacked (portrait) layout; omitted (the "Top" option) puts it right under the band. Landscape ignores it. Additive: no version bump. |
| `ft` | string\|omitted | Id of the featured aircraft (the top band). Must match an `ac[].id`; the view falls back to the first row if it does not or if `ft` is absent. |
| `msg` | string\|omitted | A calm one-line message shown in place of the aircraft (used for a settings problem Java cannot fix by retrying). Sent with `ac` empty; the view shows it in the top band and the stale treatment is not applied. Additive: no version bump. |
| `idle` | bool\|omitted | True while Java has paused fetching because our screensaver is not showing (none is active, or another mode is). Sent with `ac` empty and `fa` null; the view shows the quiet sky with "Looking for aircraft…" and never applies the stale treatment, because the screen may be shown hours later and is replaced within seconds. Additive: no version bump. |
| `ac` | array ≤5 | The featured aircraft plus the list rows (up to 4), in list order (Java decides; see below). Usually near-closest-first but deliberately **not** re-sorted on every publish. |
| `ap` | array ≤8 | Airports within the radius: `{c: code, x, y}` (metres east/north of home). Java picks them from the bundled OurAirports subset (`Airports`): large airports first, then nearest. |
| `wx` | object\|omitted | Current weather at home, from the owner's Home Assistant weather entity; sent only when the "Show weather" setting is on and the entity gave a usable temperature (an unavailable entity omits it, never shows 0). `c`: HA condition (`clear-night`, `cloudy`, `exceptional`, `fog`, `hail`, `lightning`, `lightning-rainy`, `partlycloudy`, `pouring`, `rainy`, `snowy`, `snowy-rainy`, `sunny`, `windy`, `windy-variant`), omitted when the entity reported anything else; `t`: temperature in °C (one decimal); `tu`: `"C"` or `"F"`, the unit the owner's HA reports, which the renderer displays it in (it does not follow `u`); `w`, `wu`, `wd`: wind speed in m/s (one decimal), the unit HA reports it in (`m/s`, `km/h`, `mph`, `kn` or `ft/s`, which the renderer shows it in) and the direction it blows from in whole degrees; `w` and `wu` are omitted when the entity has no usable speed or a unit we do not know, and `wd` when the bearing is unknown (HA gives a number or a compass point); `sh`: the pieces chosen to show, as letters `t` (temperature), `c` (condition word), `i` (icon), `w` (wind speed), `d` (wind direction, with `w`), omitted when it is `tci` (the renderer lays out only the listed pieces and never shows one that is not listed; wind is shown only when `w` is listed). Additive: no version bump. |
| `tf` | array\|omitted | The flights the person follows (setting "Followed flights"), at most two, the main one first; omitted when none is listed or none is worth showing (an entry whose window passed without the flight is dropped, and a callsign that matches several airborne aircraft is left out). Each: `s` state, `a` airborne, `l` lost (not heard for 4 minutes; the last position is kept, dim it), `x` landed (lingers 30 minutes), `w` waiting (not seen transmitting; nothing else but `cs`, `nn`); `cs` the callsign tracked; `nn` the person's name for it, omitted when none; `id` the locked aircraft's hex code, once locked; `o`, `d` route airport codes, when known (from the route lookup, never typed); `ta` metres left to the destination, `pg` progress 0 to 1 along the route, `te` estimated arrival as epoch ms (all three estimates, omitted when the route or the speed is unknown); `ls` seconds since last heard (`l` only); `la` landing time as epoch ms (`x` only); `ia` true when the aircraft is also in `ac` (in range), in which case `ft` names it so the scope's featured ring marks it. An out-of-range flight has no blip. Additive: no version bump. |

## Aircraft (`ac[]`)

| Key | Type | Meaning |
|---|---|---|
| `id` | string | Hex id. Required. |
| `x`, `y` | number | Metres E/N of home at observation time. Required. |
| `a` | number | Age of `x`,`y` in seconds at `gen`. Required. |
| `cs`, `rg`, `ty` | string\|null | Callsign, registration, ICAO type code. |
| `al`, `an` | string\|null | Airline ICAO prefix (e.g. `DAL`), airline name. |
| `o`, `d` | string\|null | Origin and destination, IATA code (ICAO when no IATA exists). Both null when unknown. A multi-stop callsign is narrowed in Java to the leg the aircraft is on (`Enricher.pickLeg`: nearest leg; if several are within 30 km of the nearest, the one the aircraft is flying: closing on its destination and moving away from its origin; below 3,000 m, climbing or descending at 1.5 m/s or more and within 50 km of an end, climbing near a leg's origin or descending near its destination counts for it and the opposite counts against it, so an out-and-back such as LGA-BOS-LGA resolves to the leg being flown). With no track and no clear nearest leg the whole chain is sent: `o` the first airport, `d` the rest joined with ` → `. |
| `oc`, `dc` | string\|omitted | `o` and `d` as city names (OurAirports municipality, e.g. `London`, `Málaga`), same shape as `o`/`d` including the ` → ` chain; a stop with no city in the table stays its code. Sent only when the "Show city names" setting is on and at least one airport of that end has a city; otherwise omitted. The renderer uses them when the line fits and falls back to `o`/`d`. An older renderer ignores them (the payload stays `v` 2). |
| `alt` | number\|null | Altitude, metres. |
| `gs` | number\|null | Ground speed, m/s. |
| `trk` | number\|null | Track, degrees true, 0–360. |
| `vr` | number\|null | Vertical rate, m/s (+ climb). |
| `tr` | array | Trail `[age, x, y]`, oldest first, ages at `gen`. ≥3 points when known. |

## Renderer rules the contract implies

- Dead-reckoning runs `min(age, 60 s)` forward along `trk` at `gs`; beyond 60 s the
  blip stops and takes the stale treatment. With no `gs`/`trk` it never moves.
- Stale state: `st` is true **or** the fetch age exceeds 120 s. Java therefore republishes
  at least every 60 s even when nothing changed (the diff gate's heartbeat), so a healthy
  feed never ages past the limit.
- The view shows the list in `ac` order **without** the featured aircraft (it has the top band) and features `ft`; the scope draws all of `ac`, so every aircraft in the list or the band is on the scope. One beyond `r` (for example during its grace period) is drawn on the ring at its bearing. It does not rank, rotate or
  re-pick; the sweep angle is the only clock-driven part.

## How the list and the featured aircraft are chosen

All of this is Java (`Selector`, `Featuring`; constants in `Featuring`). The view just
displays the result.

**Membership (`Selector`).** Drop aircraft on the ground and, when the setting asks, general
aviation. Keep those within the effective radius (see the radius limit setting and `Engine.widen`),
sort by distance from the exact home, and keep the closest `maxRows + 1` (the Rows setting, ≤4, counts list rows; one more is the featured aircraft). Positions are in the
home plane (metres E/N).

**Calm membership (`Selector`).** Distance ranking alone makes rows pop in and out, so: an aircraft that
has been shown keeps its place for at least 20 s (`MIN_DISPLAY_MS`) even if a closer one appears (the
newcomer waits for a free slot); and a shown aircraft that stops qualifying (just past the radius, or its
position fix aged out) stays for 20 s (`GRACE_MS`) while the feed still reports it. Ground and
general-aviation filters apply at once. Under a Hard radius an aircraft can therefore sit up to 20 s beyond
the limit.

**List order (`Featuring.order`).** Plain distance order flickers when two aircraft are about
equally far, so the order is sticky: aircraft that were already listed keep their relative
order; a newcomer is inserted ahead of the first listed aircraft that is farther; and every
30 s (`RESORT_MS`) the list is fully re-sorted by distance. Sorting therefore settles within
30 s, and nothing swaps places more often than that.

**Featured (`ft`).** The featured aircraft is the closest, with stickiness:
1. At start, or when the featured aircraft leaves the list: the closest aircraft.
2. Otherwise it is kept until one of these:
   - held at least 20 s (`MIN_HOLD_MS`) **and** the closest aircraft is under 0.7× (`SWITCH_RATIO`)
     of the featured one's distance (clearly closer, not marginally), then the closest;
   - held 90 s (`MAX_HOLD_MS`) and another aircraft is listed, then the closest other one. A lone
     aircraft stays featured for as long as it is there.
3. Featured is independent of list position, so it can be any row.

The featured state is held in the Engine and updates once per fetch tick. `ft` and the order
are part of the publish gate's signature, so a change in either publishes.

