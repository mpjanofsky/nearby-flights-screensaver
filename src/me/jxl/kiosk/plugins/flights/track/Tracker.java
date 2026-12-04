// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights.track;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.BooleanSupplier;
import java.util.function.LongSupplier;
import me.jxl.kiosk.plugins.flights.source.Aircraft;
import me.jxl.kiosk.plugins.flights.source.SourceException;
import me.jxl.kiosk.plugins.flights.source.TrackSource;

/**
 * Glue between the state machine and the network: the engine thread feeds it the normal feed and
 * reads what to show; its own daemon thread asks the {@link TrackSource} for whatever is due. All
 * state sits behind one lock, held only for the in-memory work, never across a request.
 */
public final class Tracker {
  private static final long POLL_EVERY_MS = 5_000;

  private TrackedFlights flights;
  private final TrackSource source;
  private final LongSupplier clock;
  private final BooleanSupplier active; // false while the screensaver is not showing: no requests
  private ScheduledExecutorService thread;
  private String lastError;

  public Tracker(
      List<TrackEntry> entries, TrackSource source, LongSupplier clock, BooleanSupplier active) {
    this.flights = new TrackedFlights(entries);
    this.source = source;
    this.clock = clock;
    this.active = active;
  }

  /** The user edited the list: same flights keep their state, new ones start waiting. */
  public synchronized void setEntries(List<TrackEntry> entries) {
    TrackedFlights next = new TrackedFlights(entries);
    next.carryOver(flights);
    flights = next;
  }

  /** The normal feed, whole: a tracked flight already in range needs no request. */
  public synchronized void observeFeed(List<Aircraft> feed, long nowMs) {
    flights.observe(feed, nowMs);
    flights.tick(nowMs);
  }

  /** The flights to show, best first, at most {@code max}. */
  public synchronized List<TrackedFlights.Flight> shown(long nowMs, int max) {
    flights.tick(nowMs);
    List<TrackedFlights.Flight> r = flights.ranked();
    return new ArrayList<>(r.subList(0, Math.min(max, r.size())));
  }

  public synchronized void setDestination(TrackedFlights.Flight f, double lat, double lon) {
    flights.setDestination(f, lat, lon);
  }

  /** State by entry key, for the settings list's status lines. */
  public synchronized java.util.Map<String, TrackRows.Seen> seen() {
    java.util.Map<String, TrackRows.Seen> m = new java.util.HashMap<>();
    for (TrackedFlights.Flight f : flights.all()) {
      m.put(f.entry.key(), new TrackRows.Seen(f.state, f.landedAtMs));
    }
    return m;
  }

  /** One line for the settings page: counts by state and the last lookup problem. Never a hex. */
  public synchronized String status() {
    int air = 0, wait = 0, landed = 0, amb = 0;
    for (TrackedFlights.Flight f : flights.all()) {
      switch (f.state) {
        case AIRBORNE:
        case LOST:
          air++;
          break;
        case LANDED:
          landed++;
          break;
        case AMBIGUOUS:
          amb++;
          break;
        case WAITING:
          wait++;
          break;
        default:
          break;
      }
    }
    String s = "Tracking: " + air + " airborne, " + wait + " waiting, " + landed + " landed";
    if (amb > 0) s += ", " + amb + " ambiguous callsign";
    if (lastError != null) s += " (" + source.id() + ": " + lastError + ")";
    return s;
  }

  /** Asks the source for everything due, one request at a time. Call off the main thread. */
  public void pollOnce() {
    List<TrackedFlights.Poll> due;
    synchronized (this) {
      due = flights.due(clock.getAsLong());
    }
    for (TrackedFlights.Poll p : due) {
      List<Aircraft> got = null;
      String error = null;
      try {
        got = p.hex != null ? source.byHex(p.hex) : source.byCallsign(p.callsign);
      } catch (SourceException e) {
        error = e.getMessage();
      }
      synchronized (this) {
        long now = clock.getAsLong();
        lastError = error;
        if (got != null) {
          flights.observe(got, now);
          flights.tick(now);
        }
        flights.polled(p, now);
      }
    }
  }

  public synchronized void start() {
    if (thread != null) return;
    thread =
        Executors.newSingleThreadScheduledExecutor(
            r -> {
              Thread t = new Thread(r, "flights-track");
              t.setDaemon(true); // a stuck request must never hold up the host
              return t;
            });
    thread.scheduleWithFixedDelay(
        () -> {
          try {
            if (active.getAsBoolean()) pollOnce();
          } catch (RuntimeException e) {
            // A bug must not end the schedule (it would stop tracking silently): say so on the
            // status line and try again next round.
            synchronized (Tracker.this) {
              lastError = "internal error (" + e.getClass().getSimpleName() + ")";
            }
          }
        },
        1_000,
        POLL_EVERY_MS,
        TimeUnit.MILLISECONDS);
  }

  public synchronized void stop() {
    if (thread != null) thread.shutdownNow();
    thread = null;
  }
}
