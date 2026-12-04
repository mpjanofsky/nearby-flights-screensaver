// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights.track;

/** One flight the person asked to follow: what to look for, when, and what to call it. */
public final class TrackEntry {
  /** The callsign to match (ICAO form, e.g. DAL1324), upper case. */
  public final String callsign;

  /** What the person typed for the flight, for the status line. */
  public final String typed;

  /** The user's name for it ("Sam"), or null. */
  public final String nickname;

  /** Window in epoch ms: a first sighting outside it is ignored; once airborne, until landing. */
  public final long windowStartMs, windowEndMs;

  /** A caution for the status line ("unknown airline code, tracking as callsign"), or null. */
  public final String note;

  TrackEntry(
      String callsign,
      String typed,
      String nickname,
      long windowStartMs,
      long windowEndMs,
      String note) {
    this.callsign = callsign;
    this.typed = typed;
    this.nickname = nickname;
    this.windowStartMs = windowStartMs;
    this.windowEndMs = windowEndMs;
    this.note = note;
  }

  /** Same flight, same day: identity for carrying state across a settings re-read. */
  public String key() {
    return callsign + "@" + windowStartMs;
  }
}
