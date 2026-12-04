// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights.nativeview;

import java.text.SimpleDateFormat;
import java.util.Date;
import java.util.Locale;

/**
 * The words of the tracked-flight band (payload `tf`), with no drawing so JUnit can test them. The
 * clock-derived parts (time left, "last seen") take the wall clock, so the countdown moves between
 * payloads instead of jumping at each one.
 */
final class TrackedText {
  private TrackedText() {}

  /** The chip text: always the callsign (the nickname is shown apart, see {@link #nickname}). */
  static String name(Model.Tracked t) {
    return t.cs == null ? "" : t.cs;
  }

  /** The user's own name for the flight, or null. */
  static String nickname(Model.Tracked t) {
    return t.nn == null || t.nn.isEmpty() ? null : t.nn;
  }

  /**
   * "DTW → LAX"; "From DTW" or "To LAX" when only one end is known (a bare arrow reads as a drawing
   * bug); null with no route.
   */
  static String route(Model.Tracked t) {
    if (t.o != null && t.d != null) return t.o + " → " + t.d;
    if (t.o != null) return "From " + t.o;
    return t.d != null ? "To " + t.d : null;
  }

  /** "2h 10m", "45 min", "1 min"; null when the time is past or unknown. */
  static String left(long teMs, long wallMs) {
    if (teMs < 0) return null;
    long min = Math.round((teMs - wallMs) / 60000.0);
    if (min < 1) return "1 min";
    return min < 60 ? min + " min" : (min / 60) + "h " + (min % 60) + "m";
  }

  /** Clock time in the person's format ("12", "24", else the device's), in the device time zone. */
  static String clock(long ms, String clockSetting) {
    Date d = new Date(ms);
    if ("24".equals(clockSetting))
      return new SimpleDateFormat("HH:mm", Locale.getDefault()).format(d);
    if ("12".equals(clockSetting))
      return new SimpleDateFormat("h:mm a", Locale.getDefault()).format(d);
    return java.text.DateFormat.getTimeInstance(java.text.DateFormat.SHORT).format(d);
  }

  /**
   * "Last seen 12 min ago" (a flight over an ocean is normal, not an alarm); from the seconds the
   * payload gave plus the time since it was made.
   */
  static String lastSeen(Model.Tracked t, long genMs, long wallMs) {
    if (t.ls < 0) return "Out of coverage";
    long min = Math.max(0, t.ls + (wallMs - genMs) / 1000) / 60;
    return min < 1 ? "Last seen just now" : "Last seen " + min + " min ago";
  }

  /** The main flight's second line: the nickname if there is one, then the state. */
  static String main(Model.Tracked t, Model m, long wallMs) {
    String state = state(t, m, wallMs);
    return nickname(t) == null ? state : nickname(t) + " · " + state;
  }

  static String state(Model.Tracked t, Model m, long wallMs) {
    switch (t.state) {
      case 'x':
        // Where it landed is the headline for the friend who is waiting.
        String at = t.d == null ? "" : " at " + t.d;
        return t.la < 0 ? "LANDED" + at : "LANDED" + at + " " + clock(t.la, m.clock);
      case 'w':
        return "Not seen yet";
      default:
        String eta = estimate(t, m, wallMs);
        if (t.state == 'l')
          return eta == null
              ? lastSeen(t, m.gen, wallMs)
              : lastSeen(t, m.gen, wallMs) + " · " + guess(t, m);
        return eta == null ? "In the air" : eta;
    }
  }

  /** "lands in 2h 10m · 8:20 PM est.", null without an estimate. */
  static String estimate(Model.Tracked t, Model m, long wallMs) {
    String in = left(t.te, wallMs);
    if (in == null) return null;
    // Under about 5 minutes a minute count is false precision for a friend who is waiting.
    if (t.te - wallMs < 5 * 60000L) return "Landing soon · " + clock(t.te, m.clock) + " est.";
    return "lands in " + in + " · " + clock(t.te, m.clock) + " est.";
  }

  /** The estimate of a flight we cannot see: worded as a guess, with no live countdown. */
  static String guess(Model.Tracked t, Model m) {
    return "est. " + clock(t.te, m.clock);
  }

  /** The second flight on one slim line: "Sam · DTW → LAX · lands 8:20 PM est.". */
  static String slim(Model.Tracked t, Model m, long wallMs) {
    StringBuilder sb = new StringBuilder(name(t));
    if (nickname(t) != null) sb.append(" · ").append(nickname(t));
    String r = route(t);
    if (r != null) sb.append(" · ").append(r.trim());
    switch (t.state) {
      case 'x':
        sb.append(" · LANDED");
        if (t.la >= 0) sb.append(' ').append(clock(t.la, m.clock));
        break;
      case 'w':
        sb.append(" · not seen yet");
        break;
      case 'l':
        sb.append(" · ").append(lastSeen(t, m.gen, wallMs));
        break;
      default:
        sb.append(t.te >= 0 ? " · lands " + clock(t.te, m.clock) + " est." : " · in the air");
    }
    return sb.toString();
  }

  /** Progress 0..1 for the bar, NaN when unknown (a landed flight is full). */
  static double progress(Model.Tracked t) {
    if (t.state == 'x') return 1;
    return Double.isNaN(t.pg) ? Double.NaN : Math.max(0, Math.min(1, t.pg));
  }
}
