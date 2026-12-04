// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.ScheduledFuture;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import me.jxl.kiosk.plugins.KioskPlugin;
import me.jxl.kiosk.plugins.PluginHost;
import me.jxl.kiosk.plugins.flights.enrich.AdsbImRoutes;
import me.jxl.kiosk.plugins.flights.enrich.AdsbLolHex;
import me.jxl.kiosk.plugins.flights.enrich.AdsbdbLookup;
import me.jxl.kiosk.plugins.flights.enrich.Enricher;
import me.jxl.kiosk.plugins.flights.enrich.MergedHexLookup;
import me.jxl.kiosk.plugins.flights.nativeview.NativeScope;
import me.jxl.kiosk.plugins.flights.source.AdsbFiTrackSource;
import me.jxl.kiosk.plugins.flights.source.MergedSource;
import me.jxl.kiosk.plugins.flights.source.NetCooldown;
import me.jxl.kiosk.plugins.flights.source.ReadsbJsonSource;
import me.jxl.kiosk.plugins.flights.source.SourceAdapter;
import me.jxl.kiosk.plugins.flights.track.RowSync;
import me.jxl.kiosk.plugins.flights.track.TrackEntries;
import me.jxl.kiosk.plugins.flights.track.TrackRows;
import me.jxl.kiosk.plugins.flights.track.Tracker;
import me.jxl.kiosk.plugins.flights.weather.HaWeatherSource;
import me.jxl.kiosk.plugins.flights.weather.Weather;
import me.jxl.kiosk.plugins.flights.weather.WeatherSource;

/**
 * Wires settings, sources and the Engine to the host. All network work runs on one daemon thread.
 */
public final class FlightsPlugin implements KioskPlugin {
  static final String USER_AGENT =
      "nearby-flights-screensaver (+https://github.com/mpjanofsky/nearby-flights-screensaver)";
  private static final String TITLE = "Nearby Flights";

  /** KS names a plugin screensaver `plugin:PLUGIN_ID:KEY` (the id is the manifest's). */
  static final String MODE_ID = "plugin:nearby-flights:" + NativeScope.KEY;

  private PluginHost host;
  private ScheduledExecutorService worker;
  private Map<String, Object> applied;

  /** Why the weather line will not show (null: fine or off); part of the status line. */
  private volatile String weatherProblem;

  /** The settings the running engine was built from, weather left out; null: none running. */
  private Map<String, Object> engineKey;

  private volatile Engine engine;

  /** The tracked flights (null: none listed) and what was wrong with the list, for the status. */
  private Tracker tracker;

  private volatile String trackProblem;
  private RowSync rowSync;
  private boolean rowWriteWarned;
  private static final long SUMMARY_EVERY_MS = 5 * 60_000L;
  private long lastSummaryMs;
  private Enricher enricher;
  private int generation; // bumped on every configure so a superseded loop stops rescheduling

  /**
   * True while our screensaver is known not to be showing: none is active, or another mode is.
   * Fetching stops and the screen is the idle sky. Starts false and stays false if the host cannot
   * tell us, so a refused or failed read means polling as before.
   */
  private volatile boolean paused;

  // Both inputs assume "showing" until the host says otherwise (fail open). Guarded by this.
  private boolean screensaverActive = true;
  private boolean ourModeShowing = true;

  /** True when the tick loop ended because of {@link #paused} and must be restarted on resume. */
  private boolean loopParked;

  /** Why the host refused the last publish, or null. Shown on the status line (issue #10). */
  private volatile String publishProblem;

  /** The name KS gives the screensaver showing now (its own label, else the id), or null. */
  private volatile String modeLabel;

  /** Why the mode read failed, or null. Shown on the status line so a fail-open is visible. */
  private volatile String modeProblem;

  /** Follows the chosen weather entity, or null when weather is off. */
  private volatile WeatherSource weatherSource;

  /** The latest weather from it (null: none to show). */
  private volatile Weather latestWeather;

  private ScheduledFuture<?> next; // the waiting tick, cancelled on pause
  private boolean ticking; // a tick is running now, and will schedule the next itself

  @Override
  public synchronized void start(PluginHost host, Map<String, Object> settings) {
    this.host = host;
    registerNative();
    configure(settings);
    watchScreensaver();
    migrateOldMode();
    host.log("Nearby Flights started");
  }

  /**
   * Registers the native-view screensaver. The host refuses when the screensaver capability is not
   * granted, screensavers are unavailable, or Kiosk Satellite is older than native views (issue
   * #10): the plugin then never appears in its screensaver list while the data side looks healthy,
   * so say so on the status line. The host's message is about the host, never about our data, so it
   * is safe to show, shortened.
   */
  private void registerNative() {
    try {
      NativeScope.register(host);
      publishProblem = null;
    } catch (RuntimeException | LinkageError e) {
      String msg = e.getMessage() == null ? "" : ": " + e.getMessage();
      publishProblem =
          e.getClass().getSimpleName() + (msg.length() > 80 ? msg.substring(0, 80) : msg);
      host.log("screensaver not registered: " + publishProblem);
      host.status("Screensaver not registered (" + publishProblem + ")", true);
    }
  }

  /**
   * Subscribes first, then reads the starting state (the host does not replay events). The read's
   * callback only flips a flag, so the 3 s lifecycle deadline is never at risk. If the host refuses
   * (capability not granted, older host) we keep polling and say so in the log.
   */
  private void watchScreensaver() {
    try {
      host.subscribe("screensaver.state");
      host.executeCommand(
          "isScreensaverActive",
          Collections.<String, Object>emptyMap(),
          (ok, data, error) -> {
            if (ok && data instanceof Boolean) setActive((Boolean) data);
          });
    } catch (RuntimeException e) {
      // Safe: without the signal we poll whenever the plugin is enabled, as before.
      host.log("screensaver state unavailable: " + e.getClass().getSimpleName());
    }
  }

  /** The 0.10.x beta screensaver key; 0.11.0 registers the native view as plain `flights`. */
  static final String OLD_BETA_MODE_ID = "plugin:nearby-flights:flights_native";

  /** Shown on the status line after a switch from the old beta mode (null: none happened). */
  private volatile String migrateNote;

  /**
   * A device left on the 0.10.x beta mode would show a black screen, because that key no longer
   * exists. Switch it to the native view's new key. Called at start and whenever the mode is read;
   * the callbacks only record a note, so the 3 s lifecycle deadline is never at risk.
   */
  private void migrateOldMode() {
    try {
      host.executeCommand(
          "getScreensaverMode",
          Collections.<String, Object>emptyMap(),
          (ok, data, error) -> {
            if (ok
                && data instanceof Map
                && OLD_BETA_MODE_ID.equals(((Map<?, ?>) data).get("mode"))) switchFromOldMode();
          });
    } catch (RuntimeException e) {
      host.log("old mode check unavailable: " + e.getClass().getSimpleName());
    }
  }

  private void switchFromOldMode() {
    try {
      host.executeCommand(
          "setScreensaverMode",
          Collections.<String, Object>singletonMap("mode", MODE_ID),
          (ok, data, error) -> {
            String e = error == null ? "" : ": " + error;
            migrateNote =
                ok
                    ? "Switched the screensaver from the old beta to Nearby Flights"
                    : "Could not leave the old beta screensaver"
                        + (e.length() > 60 ? e.substring(0, 60) : e);
            host.log(migrateNote);
          });
    } catch (RuntimeException e) {
      migrateNote = "Could not leave the old beta screensaver: " + e.getClass().getSimpleName();
      host.log(migrateNote);
    }
  }

  /**
   * The screensaver started or stopped. "Active" is true for any mode (black, clock, another
   * plugin), so on a start we also ask which mode it is; a device left on another mode would
   * otherwise keep polling all day.
   */
  private synchronized void setActive(boolean active) {
    screensaverActive = active;
    if (active) readMode();
    applyPaused();
  }

  /**
   * Reads the mode that shows now. The callback only flips a flag (the 3 s lifecycle deadline), and
   * a failed or unreadable answer counts as ours, so the worst case is polling as before.
   */
  private void readMode() {
    try {
      host.executeCommand(
          "getScreensaverMode",
          Collections.<String, Object>emptyMap(),
          (ok, data, error) -> {
            boolean ours = true;
            modeProblem = null;
            if (ok && data instanceof Map) {
              Object mode = ((Map<?, ?>) data).get("mode");
              if (mode instanceof String) {
                ours = MODE_ID.equals(mode);
                if (OLD_BETA_MODE_ID.equals(mode)) switchFromOldMode();
                // KS labels ours "Title (Plugin Name)", which repeats itself here.
                modeLabel = ours ? TITLE : labelOf((String) mode, ((Map<?, ?>) data).get("modes"));
              } else {
                modeProblem = "no mode in the answer";
              }
            } else {
              // The host's text is about the host, never about our data; shortened like a publish
              // refusal.
              String e = error == null ? "" : ": " + error;
              modeProblem =
                  ok ? "unexpected answer" : "refused" + (e.length() > 60 ? e.substring(0, 60) : e);
            }
            setModeOurs(ours);
          });
    } catch (RuntimeException e) {
      modeProblem = e.getClass().getSimpleName();
      host.log("screensaver mode unavailable: " + modeProblem);
    }
  }

  /** The label KS lists for this mode id, or the id itself when it lists none. */
  private static String labelOf(String id, Object modes) {
    if (modes instanceof Iterable) {
      for (Object m : (Iterable<?>) modes) {
        if (m instanceof Map && id.equals(((Map<?, ?>) m).get("id"))) {
          Object label = ((Map<?, ?>) m).get("label");
          if (label instanceof String && !((String) label).isEmpty()) return (String) label;
        }
      }
    }
    return id;
  }

  private synchronized void setModeOurs(boolean ours) {
    ourModeShowing = ours;
    applyPaused();
  }

  /** Pauses or resumes fetching when our screensaver hides or shows. */
  private synchronized void applyPaused() {
    boolean wantPaused = !(screensaverActive && ourModeShowing);
    if (wantPaused == paused) return;
    paused = wantPaused;
    if (engine == null) return; // settings error: its message screen stays either way
    if (paused) {
      if (next != null) next.cancel(false); // a running tick parks itself when it ends
      loopParked = !ticking;
      host.status(
          screensaverActive
              ? "Paused. Screensaver: " + (modeLabel == null ? "another one" : modeLabel)
              : "Paused: screensaver not showing",
          false);
      publish(PayloadEncoder.idle(System.currentTimeMillis()), 0);
    } else {
      engine.forcePublish(); // the idle screen replaced the last one behind the gate's back
      if (loopParked) {
        loopParked = false;
        schedule(generation, 0);
      }
    }
  }

  @Override
  public synchronized void configure(Map<String, Object> settings) {
    if (settings.equals(applied)) return; // each edit re-sends everything; skip no-ops
    applied = new HashMap<>(settings);
    PluginSettings s = PluginSettings.parse(settings);
    Map<String, Object> key = PluginSettings.engineKey(settings);
    if (engineKey != null && key.equals(engineKey)) {
      // Only weather settings changed: keep the engine and its aircraft, swap the weather source.
      startWeather(s);
      startTracking(s);
      return;
    }
    engineKey = key;
    stopWorker();
    stopEnricher();
    if (s.error != null) {
      engine = null;
      startWeather(s); // closes the old source and logs the problem
      stopTracking();
      host.status(s.error, true);
      // Say so on the screen too, instead of leaving the last screen to count up as stale.
      publish(PayloadEncoder.message(s.error, System.currentTimeMillis()), 0);
      return;
    }
    // One adsb.lol cooldown for positions, wider probes and hex lookups: a 429 pauses all three.
    NetCooldown net = new NetCooldown();
    // adsbdb for hex -> registration/type; adsb.im for callsign routes.
    enricher =
        new Enricher(
            new MergedHexLookup(
                new AdsbdbLookup(USER_AGENT),
                new AdsbLolHex(USER_AGENT, net),
                new AdsbImRoutes(USER_AGENT)));
    enricher.start();
    final int myGen = generation + 1; // the generation schedule() below will start
    engine =
        new Engine(
            s.config,
            source(s.primary, s.localUrl, net),
            NONE_OR(s.fallback, s.localUrl, net),
            // A tick still running when settings change must not publish the old settings' screen.
            (json, genMs) -> {
              synchronized (this) {
                if (myGen != generation || paused) return;
                publish(json, genMs); // under the lock: a tick finishing mid-pause must not win
              }
            },
            s.refreshMs,
            enricher);
    // After the engine exists: the host delivers the first snapshot at once, and it must land here.
    startWeather(s);
    startTracking(s);
    // Daemon thread: a stuck request must never hold up the host's 3 s lifecycle deadline.
    worker =
        Executors.newSingleThreadScheduledExecutor(
            r -> {
              Thread t = new Thread(r, "flights-fetch");
              t.setDaemon(true);
              return t;
            });
    // Edited while the screensaver is hidden: stay parked, the resume starts the new loop.
    loopParked = paused;
    ++generation;
    if (!paused) schedule(generation, 0);
  }

  /**
   * (Re)starts the weather source for these settings, closing the old one first. The engine, if
   * there is one, is told there is no weather until the new source delivers its snapshot.
   */
  private void startWeather(PluginSettings s) {
    if (weatherSource != null)
      weatherSource.close(); // the entity changed, or weather was turned off
    weatherSource = null;
    latestWeather = null;
    Engine old = engine;
    if (old != null) old.setWeather(null);
    weatherProblem = s.weatherProblem;
    if (s.weatherProblem != null) host.log(s.weatherProblem);
    if (s.error != null || s.weatherEntity.isEmpty()) return;
    WeatherSource ws = new HaWeatherSource(host, s.weatherEntity);
    weatherSource = ws;
    // The listener runs on the host's callback thread; the engine reads it at its next refresh.
    ws.start(
        w -> {
          Weather shown = w == null ? null : w.showing(s.weatherShow);
          latestWeather = shown;
          Engine e = engine;
          if (e != null) e.setWeather(shown);
        });
  }

  /**
   * (Re)reads the "Tracked flights" list. No list means no tracker and no requests at all. The
   * lookups run on their own thread and pause while the screensaver is not showing.
   */
  private void startTracking(PluginSettings s) {
    long now = System.currentTimeMillis();
    if (rowSync == null) {
      rowSync =
          new RowSync(
              callsign -> {
                // adsb.im route by callsign only, never a position (docs/DATA-SOURCES.md).
                me.jxl.kiosk.plugins.flights.enrich.Info i =
                    new AdsbImRoutes(USER_AGENT).route(callsign);
                if (i == null || i.origin == null || i.destination == null) return null;
                return i.stops != null && i.stops.length >= 2
                    ? String.join(" → ", i.stops)
                    : i.origin + " → " + i.destination;
              },
              this::writeRows,
              System::currentTimeMillis,
              () -> java.util.TimeZone.getDefault().getOffset(System.currentTimeMillis()));
      rowSync.onPass(this::publishDayChoices);
      rowSync.start();
    }
    publishDayChoices();
    // The list reaches the tracker as the text form it always read.
    TrackEntries.Result r =
        TrackEntries.parse(
            TrackRows.toText(
                TrackRows.resolve(
                    s.trackedRows, now, java.util.TimeZone.getDefault().getOffset(now))),
            now,
            java.util.TimeZone.getDefault().getOffset(now));
    trackProblem = r.problems.isEmpty() ? null : r.problems.get(0);
    if (trackProblem != null) host.log("Tracked flights: " + trackProblem);
    Engine e = engine;
    if (r.entries.isEmpty()) {
      stopTracking();
      rowSync.set(s.trackedRows, null);
      rowSync.kick();
      if (e != null) e.setTracker(null);
      return;
    }
    if (tracker == null) {
      tracker =
          new Tracker(
              r.entries,
              new AdsbFiTrackSource(USER_AGENT, new NetCooldown()),
              System::currentTimeMillis,
              () -> !paused);
      tracker.start();
    } else {
      tracker.setEntries(r.entries);
    }
    if (e != null) e.setTracker(tracker);
    rowSync.set(s.trackedRows, tracker);
    rowSync.kick();
  }

  private long choicesDay = Long.MIN_VALUE;

  /**
   * Lists the next {@link TrackRows#CHOICE_DAYS} days for the Date picker in the Followed flights
   * rows (ids are ISO dates). Redone when the local day changes. A Kiosk Satellite without plugin
   * choices in list rows keeps a plain text box there, which still takes a typed date.
   */
  private void publishDayChoices() {
    long now = System.currentTimeMillis();
    long off = java.util.TimeZone.getDefault().getOffset(now);
    long day = Math.floorDiv(now + off, 86_400_000L);
    synchronized (this) {
      if (day == choicesDay) return;
      choicesDay = day;
    }
    String[][] c = TrackRows.dayChoices(now, off);
    try {
      host.setSettingChoices("trackedList.date", c[0], c[1]);
    } catch (UnsupportedOperationException | LinkageError ex) {
      host.log("Tracked flights: the date picker needs a newer Kiosk Satellite");
    } catch (RuntimeException ex) {
      synchronized (this) {
        choicesDay = Long.MIN_VALUE; // try again on the next pass
      }
      host.log("Tracked flights: could not list the days (" + ex.getClass().getSimpleName() + ")");
    }
  }

  /** Writes the list through the host; old hosts lack it. */
  private void writeRows(Map<String, Object> values) {
    try {
      host.updateSettings(values);
    } catch (UnsupportedOperationException | LinkageError ex) {
      // KS older than 2026.10.30 cannot take writes from a plugin: the list still works, it just
      // keeps "Today" as typed. Say so once.
      if (!rowWriteWarned)
        host.log("Tracked flights: date pinning and expiry need a newer Kiosk Satellite");
      rowWriteWarned = true;
    } catch (RuntimeException ex) {
      host.log(
          "Tracked flights: could not save the list status ("
              + ex.getClass().getSimpleName()
              + ")");
    }
  }

  private void stopTracking() {
    if (tracker != null) tracker.stop();
    tracker = null;
    trackProblem = null;
  }

  private static SourceAdapter NONE_OR(String name, String url, NetCooldown net) {
    return PluginSettings.NONE.equals(name) ? null : source(name, url, net);
  }

  private static SourceAdapter source(String name, String localUrl, NetCooldown net) {
    if (PluginSettings.BOTH.equals(name)) {
      return new MergedSource(
          ReadsbJsonSource.local(localUrl, USER_AGENT), ReadsbJsonSource.adsbLol(USER_AGENT, net));
    }
    return PluginSettings.LOCAL.equals(name)
        ? ReadsbJsonSource.local(localUrl, USER_AGENT)
        : ReadsbJsonSource.adsbLol(USER_AGENT, net);
  }

  private synchronized void schedule(int gen, long delayMs) {
    if (worker == null || gen != generation) return;
    next = worker.schedule(() -> runTick(gen), delayMs, TimeUnit.MILLISECONDS);
  }

  private void runTick(int gen) {
    Engine e;
    synchronized (this) {
      if (gen != generation) return;
      if (paused) {
        loopParked = true; // setActive(true) restarts the loop
        return;
      }
      ticking = true;
      e = engine;
    }
    long delay;
    try {
      delay = e.tick(System.currentTimeMillis());
      if (!paused)
        host.status(withPublishProblem(e.statusText()), e.isStale()); // keep "Paused" showing
      for (String line : e.drainEnrichEvents()) host.log(line);
      long nowMs = System.currentTimeMillis();
      if (nowMs - lastSummaryMs >= SUMMARY_EVERY_MS) {
        lastSummaryMs = nowMs;
        host.log(e.enrichSummary()); // counts and durations only: no location, URL or token
      }
    } catch (RuntimeException | Error ex) {
      // An unexpected bug (or an Error such as a failed class load) must not kill the loop
      // silently: report it and retry slowly. The class name only, never the message.
      host.log("tick failed: " + ex.getClass().getSimpleName());
      host.status("Internal error: " + ex.getClass().getSimpleName(), true);
      delay = 30_000;
    }
    synchronized (this) {
      ticking = false;
      if (paused && gen == generation) {
        loopParked = true;
        return;
      }
    }
    schedule(gen, delay);
  }

  /** For tests: sees every payload handed to the view. */
  volatile Consumer<String> tap;

  private void publish(String payloadJson, long genMs) {
    NativeScope.update(payloadJson); // the view redraws from it; no document is rebuilt
    Consumer<String> t = tap;
    if (t != null) t.accept(payloadJson);
  }

  /**
   * The status line, with the host's refusal to register the screensaver appended when there is
   * one.
   */
  private String withPublishProblem(String text) {
    String p = publishProblem, m = modeProblem;
    String out = p == null ? text : text + " | Screensaver not registered (" + p + ")";
    String nativeStats = NativeScope.stats();
    if (nativeStats != null) out += " | " + nativeStats;
    if (migrateNote != null) out += " | " + migrateNote;
    if (trackProblem != null) out += " | Tracked flights: " + trackProblem;
    RowSync rs = rowSync;
    if (rs != null && !rs.summary().isEmpty()) out += " | Followed: " + rs.summary();
    if (weatherProblem != null) out += " | Weather: " + weatherProblem;
    else if (weatherSource != null && latestWeather == null)
      out += " | Weather: waiting for the entity's data";
    if (m != null) return out + " | Cannot tell which screensaver shows (" + m + ")";
    return modeLabel == null || paused ? out : out + " | Screensaver: " + modeLabel;
  }

  private void stopEnricher() {
    if (enricher != null) enricher.stop();
    enricher = null;
  }

  private void stopWorker() {
    if (worker != null) worker.shutdownNow();
    worker = null;
  }

  @Override
  public void execute(String command, Map<String, Object> arguments) {}

  @Override
  public void onEvent(String event, Map<String, Object> payload) {
    WeatherSource ws = weatherSource;
    if (ws != null && ws.onEvent(event, payload)) return;
    if ("settings.choices".equals(event) || "settings.page".equals(event)) {
      synchronized (this) {
        choicesDay = Long.MIN_VALUE; // Refresh, or the page opened: list the days again
      }
      publishDayChoices();
    }
    if ("ks.screensaver.state".equals(event) && payload != null) {
      Object active = payload.get("active");
      if (active instanceof Boolean) setActive((Boolean) active);
    }
  }

  @Override
  public synchronized void stop() {
    generation++;
    paused = false; // a later start() reads the state afresh
    screensaverActive = true;
    ourModeShowing = true;
    loopParked = false;
    weatherSource = null; // the host has revoked its subscription; start() subscribes again
    latestWeather = null;
    engineKey = null;
    applied = null; // a later start() with unchanged settings must rebuild, not skip as a no-op
    stopWorker();
    stopEnricher();
    stopTracking();
    if (rowSync != null) rowSync.stop();
    rowSync = null;
  }
}
