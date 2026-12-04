# 🧭 Followed flights

[← Back to the README](../README.md)

Add a flight under **Followed flights** in the plugin's settings
(for example `DL843`, with the person's name if you like) and it takes the top band while it is
airborne, wherever it is. The nearest aircraft drops to an ordinary row in the list.

![A followed flight in the top band: the chip, route, name, a countdown and estimated arrival, and a progress bar from origin to destination](images/screen-followed.png)

| You see | Details |
|---|---|
| A cyan line at the bottom, "Tracking DL843 · Mia · not seen yet" | The flight has not been picked up yet (it hasn't taken off, or isn't in the data yet). |
| The flight's chip, "Mia · lands in 1h 38m · 3:12 PM est.", and a progress bar | In the air. The plane moves along the bar from the origin to the destination. The time is the plugin's estimate from distance and speed, not an airline schedule. |
| "Landing soon · 3:12 PM est." | Under 5 minutes to go. |
| A grey bar and "Last seen 4 min ago" | Out of coverage. The flight isn't being reported right now. It comes back by itself when it is. |
| A gold bar and "LANDED at TPA 3:12 PM" | On the ground. The row disappears 6 hours later. |
| "From PIT" with an empty bar | Only the origin is known, so there is no estimate. |

- A second flight in the air shows as the cyan line at the bottom ("Tracking AAY2596 · Kate and Tom · lands 4:05 PM est.").
- A flight that never shows up is dropped when its day is over (6 AM the next morning, device time).
- The plugin's status line in Plugin Manager says what it knows about each one, such as
  `Followed: Mia DL843: ATL → SAN, waiting for it to fly`.
- **Regional flights:** a flight sold under one airline's number but flown by a partner (many Delta
  and American flights) flies under the partner's callsign, such as EDV5039 for DL3902. Enter that
  callsign. The status line tells you when a flight has no route on file.

