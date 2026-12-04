// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights.track;

import java.io.IOException;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.function.LongSupplier;

/**
 * Keeps the "Followed flights" list honest: pins Today/Tomorrow to dates, drops rows that are done,
 * looks a flight's route up once when a row first appears, and keeps a one-line summary of every
 * flight ("Mia DL843: in the air ATL → SAN") for the plugin's status line. It writes back only when
 * something changed, so the settings echo of its own write settles at once. Work runs on its own
 * daemon thread; the lookup (callsign only, never a position) sits behind {@link RouteLookup}.
 */
public final class RowSync {
  /** "ATL to LGA" for a callsign, null when the source has no route, IOException on a failure. */
  public interface RouteLookup {
    String route(String callsign) throws IOException;
  }

  private static final long NOT_FOUND_RETRY_MS = 3_600_000L, ERROR_RETRY_MS = 120_000L;
  private static final long EVERY_MS = 30_000L;

  private final RouteLookup lookup;
  private final Consumer<Map<String, Object>> writer;
  private final LongSupplier clock;
  private final LongSupplier utcOffsetMs;
  private List<Map<String, Object>> rows = new ArrayList<>();
  private Tracker tracker;
  private volatile String summary = "";
  private Runnable onPass = () -> {};
  private ScheduledExecutorService thread;

  private static final class Cached {
    final String route; // null: not found (unless error)
    final boolean error; // the lookup failed: say "checking", never "not found"
    final long retryAtMs;

    Cached(String route, boolean error, long retryAtMs) {
      this.route = route;
      this.error = error;
      this.retryAtMs = retryAtMs;
    }
  }

  private final Map<String, Cached> routes = new HashMap<>();

  public RowSync(
      RouteLookup lookup,
      Consumer<Map<String, Object>> writer,
      LongSupplier clock,
      LongSupplier utcOffsetMs) {
    this.lookup = lookup;
    this.writer = writer;
    this.clock = clock;
    this.utcOffsetMs = utcOffsetMs;
  }

  /** The settings changed: the list as saved. */
  public synchronized void set(List<Map<String, Object>> saved, Tracker tracker) {
    rows = new ArrayList<>(saved);
    this.tracker = tracker;
  }

  /** One line for the plugin's status: how each followed flight is doing. Empty with no rows. */
  public String summary() {
    return summary;
  }

  /** Called at the start of every pass (the plugin refreshes the Date picker's days from it). */
  public synchronized void onPass(Runnable r) {
    onPass = r;
  }

  /** The rows with Today and Tomorrow pinned: what the tracker should follow. */
  public synchronized List<Map<String, Object>> resolved() {
    return TrackRows.resolve(rows, clock.getAsLong(), utcOffsetMs.getAsLong());
  }

  public synchronized void start() {
    if (thread != null) return;
    thread =
        Executors.newSingleThreadScheduledExecutor(
            r -> {
              Thread t = new Thread(r, "flights-track-rows");
              t.setDaemon(true);
              return t;
            });
    thread.scheduleWithFixedDelay(this::refreshQuietly, 2_000, EVERY_MS, TimeUnit.MILLISECONDS);
  }

  /** Runs one pass soon, e.g. right after a save, so the row answers within seconds. */
  public synchronized void kick() {
    if (thread != null) thread.schedule(this::refreshQuietly, 500, TimeUnit.MILLISECONDS);
  }

  public synchronized void stop() {
    if (thread != null) thread.shutdownNow();
    thread = null;
  }

  private void refreshQuietly() {
    try {
      refresh();
    } catch (RuntimeException e) {
      // A bug here must not end the schedule; the rows keep their last status and the next pass
      // tries again.
    }
  }

  /** One pass; public so tests can run it without a thread. */
  public void refresh() {
    Runnable pass;
    synchronized (this) {
      pass = onPass;
    }
    pass.run();
    List<Map<String, Object>> base;
    Tracker t;
    synchronized (this) {
      base = resolved();
      t = tracker;
    }
    long now = clock.getAsLong();
    long off = utcOffsetMs.getAsLong();
    Map<String, TrackRows.Seen> seen = t == null ? new HashMap<>() : t.seen();
    List<Map<String, Object>> next = new ArrayList<>();
    List<String> parts = new ArrayList<>();
    for (Map<String, Object> row : base) {
      String line = TrackRows.line(row);
      TrackEntries.Result parsed = TrackEntries.parse(line, now, off);
      TrackEntry entry = parsed.entries.isEmpty() ? null : parsed.entries.get(0);
      TrackRows.Seen sn = entry == null ? null : seen.get(entry.key());
      if (entry != null && TrackRows.expired(sn, entry, now)) continue;
      Map<String, Object> out = new HashMap<>(row);
      out.remove("status"); // an older build wrote one; the list has no such field now
      if (entry == null) {
        if (line != null && !parsed.problems.isEmpty()) parts.add(parsed.problems.get(0));
      } else {
        Cached c = route(entry.callsign, now);
        parts.add(TrackRows.status(row, sn, c.route, c.error, entry));
      }
      next.add(out);
    }
    summary = String.join("; ", parts);
    synchronized (this) {
      // The user may have edited meanwhile; write only if the list is still what we started from.
      if (!resolvedEquals(base)) return;
      boolean changed = !next.equals(rows);
      if (!changed) return;
      Map<String, Object> values = new HashMap<>();
      values.put("trackedList", next);
      rows = next;
      writer.accept(values);
    }
  }

  private boolean resolvedEquals(List<Map<String, Object>> base) {
    return base.equals(resolved());
  }

  /** The route for a callsign: cached; looked up when missing or past its retry time. */
  private Cached route(String callsign, long now) {
    Cached c;
    synchronized (this) {
      c = routes.get(callsign);
    }
    if (c != null && now < c.retryAtMs) return c;
    Cached fresh;
    try {
      String r = lookup.route(callsign);
      fresh = new Cached(r, false, now + (r == null ? NOT_FOUND_RETRY_MS : Long.MAX_VALUE / 2));
    } catch (IOException e) {
      // Could not ask (offline, throttled): not "not found"; ask again soon.
      fresh = new Cached(null, true, now + ERROR_RETRY_MS);
    }
    synchronized (this) {
      routes.put(callsign, fresh);
    }
    return fresh;
  }
}
