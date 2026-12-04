// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights.track;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import me.jxl.kiosk.plugins.flights.Geo;
import me.jxl.kiosk.plugins.flights.source.Aircraft;

/**
 * The tracking state machine for the flights the person named. It never touches the network and
 * never changes {@code Selector}: it is fed aircraft (the normal feed plus the results of {@link
 * TrackSource} calls) and says what to ask for next ({@link #due}).
 *
 * <p>States: WAITING (not seen transmitting; quiet), AIRBORNE, LOST (not heard for a while; the
 * last fix is kept, dimmed), LANDED (lingers, then REMOVED), AMBIGUOUS (several airborne aircraft
 * share the callsign and nothing tells them apart: show nothing, say so). The first airborne match
 * inside the entry's window locks the aircraft's hex; landing ends the entry, so a later flight on
 * the same callsign never takes over.
 */
public final class TrackedFlights {
  public enum State {
    WAITING,
    AIRBORNE,
    LOST,
    LANDED,
    AMBIGUOUS,
    REMOVED
  }

  public static final long LOST_AFTER_MS = 4 * 60_000L, // no fix this long: dim it
      LANDED_INFER_AFTER_MS = 10 * 60_000L, // lost this long, low, near the destination
      LANDED_LINGER_MS = 30 * 60_000L,
      POLL_AIRBORNE_MS = 150_000L, // out of range: one request per flight, every 2.5 min
      POLL_WAITING_MIN_MS = 10 * 60_000L,
      POLL_WAITING_MAX_MS = 20 * 60_000L;
  static final double LOW_ALT_M = 914, NEAR_DEST_M = 40_000;

  /** One entry's state, readable by the payload code and the tests. */
  public static final class Flight {
    public final TrackEntry entry;
    public State state = State.WAITING;
    public String hex; // locked aircraft, null until the first airborne match
    public Aircraft last; // last fix, kept when lost or landed
    public long lastSeenMs, firstSeenMs, landedAtMs;
    public double destLat = Double.NaN, destLon = Double.NaN;
    long nextPollMs = Long.MIN_VALUE;
    int misses;

    Flight(TrackEntry e) {
      entry = e;
    }

    /** Seconds to land from the last fix, or NaN (hidden). Not for landed or waiting flights. */
    public double etaS() {
      if (state != State.AIRBORNE && state != State.LOST) return Double.NaN;
      return Eta.seconds(last, destLat, destLon);
    }
  }

  /** What to ask a {@link TrackSource} for. Exactly one of callsign and hex is set. */
  public static final class Poll {
    public final String callsign, hex;

    Poll(String callsign, String hex) {
      this.callsign = callsign;
      this.hex = hex;
    }
  }

  private final List<Flight> flights = new ArrayList<>();

  public TrackedFlights(List<TrackEntry> entries) {
    for (TrackEntry e : entries) flights.add(new Flight(e));
  }

  /** Keeps what an earlier instance learned about the same flights (a settings edit mid-flight). */
  public void carryOver(TrackedFlights old) {
    for (Flight f : flights) {
      for (Flight o : old.flights) {
        if (!o.entry.key().equals(f.entry.key())) continue;
        f.state = o.state;
        f.hex = o.hex;
        f.last = o.last;
        f.lastSeenMs = o.lastSeenMs;
        f.firstSeenMs = o.firstSeenMs;
        f.landedAtMs = o.landedAtMs;
        f.destLat = o.destLat;
        f.destLon = o.destLon;
        f.nextPollMs = o.nextPollMs;
        f.misses = o.misses;
      }
    }
  }

  public List<Flight> all() {
    return flights;
  }

  /** The route's destination airport, once the enricher knows it, for ETA and landing inference. */
  public void setDestination(Flight f, double lat, double lon) {
    f.destLat = lat;
    f.destLon = lon;
  }

  /**
   * Feed aircraft observed at {@code nowMs}: the whole normal feed, or the answer to one lookup
   * (extra aircraft are ignored). Call {@link #tick} after.
   */
  public void observe(List<Aircraft> seen, long nowMs) {
    for (Flight f : flights) {
      if (f.state == State.REMOVED || f.state == State.LANDED) continue;
      if (f.hex != null) {
        for (Aircraft a : seen) {
          if (!f.hex.equalsIgnoreCase(a.hex)) continue;
          if (a.onGround) land(f, a, nowMs);
          else if (hasFix(a)) fix(f, a, nowMs);
          break;
        }
        continue;
      }
      if (nowMs < f.entry.windowStartMs || nowMs > f.entry.windowEndMs) continue;
      Aircraft found = null;
      int n = 0;
      for (Aircraft a : seen) {
        if (a.onGround || !hasFix(a) || a.callsign == null) continue;
        if (!f.entry.callsign.equalsIgnoreCase(a.callsign)) continue;
        if (found == null || !found.hex.equalsIgnoreCase(a.hex)) n++;
        found = a;
      }
      if (n == 1) {
        f.hex = found.hex;
        f.firstSeenMs = nowMs;
        fix(f, found, nowMs);
      } else if (n > 1) {
        f.state = State.AMBIGUOUS; // never guess
      }
    }
  }

  private static boolean hasFix(Aircraft a) {
    return !Double.isNaN(a.lat) && !Double.isNaN(a.lon);
  }

  private void fix(Flight f, Aircraft a, long nowMs) {
    f.last = a;
    f.lastSeenMs = nowMs - (long) (Double.isNaN(a.positionAgeS) ? 0 : a.positionAgeS * 1000);
    f.state = State.AIRBORNE;
    f.misses = 0;
    f.nextPollMs = nowMs + POLL_AIRBORNE_MS;
  }

  private void land(Flight f, Aircraft a, long nowMs) {
    f.last = a;
    f.state = State.LANDED;
    f.landedAtMs = nowMs;
  }

  /** Time-driven changes: dimming, inferred landing, removal. */
  public void tick(long nowMs) {
    for (Flight f : flights) {
      if (f.state == State.AIRBORNE && nowMs - f.lastSeenMs > LOST_AFTER_MS) f.state = State.LOST;
      if (f.state == State.LOST && nowMs - f.lastSeenMs > LANDED_INFER_AFTER_MS && looksLanded(f)) {
        f.state = State.LANDED;
        f.landedAtMs = f.lastSeenMs;
      }
      if (f.state == State.LANDED && nowMs - f.landedAtMs > LANDED_LINGER_MS) {
        f.state = State.REMOVED;
      }
      // A window that passed with the flight never seen: nothing left to wait for.
      if (f.state == State.WAITING && f.hex == null && nowMs > f.entry.windowEndMs) {
        f.state = State.REMOVED;
      }
    }
  }

  /** Low when last heard, and near the destination when we know it: a landing out of coverage. */
  private static boolean looksLanded(Flight f) {
    Aircraft a = f.last;
    if (a == null || Double.isNaN(a.altitudeM) || a.altitudeM > LOW_ALT_M) return false;
    if (Double.isNaN(f.destLat)) return true;
    return Geo.distanceM(a.lat, a.lon, f.destLat, f.destLon) < NEAR_DEST_M;
  }

  /**
   * What to request now: a hex poll for each locked flight not heard recently, a callsign poll for
   * each waiting one whose window has opened, at most one per flight. The caller sends them one at
   * a time (adsb.fi: 1 request per second) and reports each with {@link #polled}.
   */
  public List<Poll> due(long nowMs) {
    List<Poll> out = new ArrayList<>();
    for (Flight f : flights) {
      if (nowMs < f.nextPollMs) continue;
      if (f.hex != null && (f.state == State.AIRBORNE || f.state == State.LOST)) {
        out.add(new Poll(null, f.hex));
      } else if (f.hex == null
          && (f.state == State.WAITING || f.state == State.AMBIGUOUS)
          && nowMs >= f.entry.windowStartMs
          && nowMs <= f.entry.windowEndMs) {
        out.add(new Poll(f.entry.callsign, null));
      }
    }
    return out;
  }

  /** A request for this flight finished (found or not): schedules the next one. */
  public void polled(Poll p, long nowMs) {
    for (Flight f : flights) {
      boolean mine =
          p.hex != null
              ? p.hex.equalsIgnoreCase(f.hex)
              : p.callsign.equals(f.entry.callsign) && f.hex == null;
      if (!mine) continue;
      if (f.hex != null) {
        // Airborne but silent (out of coverage or a failed request): keep asking at the same pace.
        f.nextPollMs = nowMs + POLL_AIRBORNE_MS;
      } else {
        f.misses++;
        long wait = Math.min(POLL_WAITING_MAX_MS, POLL_WAITING_MIN_MS + f.misses * 60_000L);
        f.nextPollMs = nowMs + wait;
      }
    }
  }

  private static int showRank(State s) {
    switch (s) {
      case AIRBORNE:
        return 0;
      case LOST:
        return 1;
      case LANDED:
        return 2;
      default:
        return 3;
    }
  }

  /**
   * The flights to show, best first: airborne (soonest landing first), then lost, then landed
   * (latest first), then waiting. Removed and ambiguous entries are left out.
   */
  public List<Flight> ranked() {
    List<Flight> out = new ArrayList<>();
    for (Flight f : flights) {
      if (f.state != State.REMOVED && f.state != State.AMBIGUOUS) out.add(f);
    }
    out.sort(
        Comparator.<Flight>comparingInt(f -> showRank(f.state))
            .thenComparingDouble(
                f ->
                    f.state == State.LANDED
                        ? -f.landedAtMs
                        : Double.isNaN(f.etaS()) ? 1e18 : f.etaS()));
    return out;
  }
}
