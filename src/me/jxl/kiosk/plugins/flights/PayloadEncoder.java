// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights;

import java.util.Collections;
import java.util.List;
import java.util.Locale;
import me.jxl.kiosk.plugins.flights.enrich.NNumber;
import me.jxl.kiosk.plugins.flights.source.Aircraft;
import me.jxl.kiosk.plugins.flights.track.Eta;
import me.jxl.kiosk.plugins.flights.track.TrackedFlights;
import me.jxl.kiosk.plugins.flights.weather.Weather;

/**
 * Encodes payload v3 (docs/payload.md) as compact JSON with a fixed key order, so equal content
 * gives equal strings. Hand-written: a dozen lines beat a dependency, and org.json's key order
 * differs between the JVM and Android.
 */
public final class PayloadEncoder {
  private PayloadEncoder() {}

  /** Connection state at encode time. `fetchAgeS` is NaN when nothing has ever been fetched. */
  public static final class Health {
    final double fetchAgeS;
    final boolean stale;
    final String sourceId;

    public Health(double fetchAgeS, boolean stale, String sourceId) {
      this.fetchAgeS = fetchAgeS;
      this.stale = stale;
      this.sourceId = sourceId;
    }
  }

  /**
   * A payload with a one-line message and no aircraft, for a problem retrying cannot fix (invalid
   * settings). Not stale: the screen should say what is wrong, not count minutes.
   */
  public static String message(String text, long genMs) {
    // Hand-built, like the rest of the encoder: the device's org.json throws checked exceptions,
    // and
    return "{\"v\":3,\"gen\":"
        + genMs
        + ",\"fa\":null,\"st\":false,\"src\":\"local\",\"r\":27780,\"u\":\"av\",\"ac\":[],\"ap\":[],\"msg\":"
        + str(text)
        + "}";
  }

  /**
   * The screen left behind while fetching is paused (screensaver hidden): an empty sky the view
   * shows as the quiet sky and never as stale, so the first frame after a wake is not old flights.
   */
  public static String idle(long genMs) {
    return "{\"v\":3,\"gen\":"
        + genMs
        + ",\"fa\":null,\"st\":false,\"src\":\"local\",\"r\":27780,\"u\":\"av\",\"ac\":[],\"ap\":[],\"idle\":true}";
  }

  /** `observedAtMs` is when the rows' positions were fetched; ages are relative to `genMs`. */
  public static String encode(
      List<Tracked> rows, Config c, Health h, long genMs, long observedAtMs) {
    return encode(rows, c, h, genMs, observedAtMs, null);
  }

  /** `featuredId` is the aircraft the top band shows; omitted when null. */
  public static String encode(
      List<Tracked> rows, Config c, Health h, long genMs, long observedAtMs, String featuredId) {
    return encode(rows, c, h, genMs, observedAtMs, featuredId, Collections.emptyList());
  }

  /** `airports` are the scope markers (already limited to the radius and to 8 entries). */
  public static String encode(
      List<Tracked> rows,
      Config c,
      Health h,
      long genMs,
      long observedAtMs,
      String featuredId,
      List<Airports.Marker> airports) {
    return encode(rows, c, h, genMs, observedAtMs, featuredId, airports, null);
  }

  /** `weather` is the current weather to show (null: none, `wx` omitted). */
  static String encode(
      List<Tracked> rows,
      Config c,
      Health h,
      long genMs,
      long observedAtMs,
      String featuredId,
      List<Airports.Marker> airports,
      Weather weather) {
    return encode(rows, c, h, genMs, observedAtMs, featuredId, airports, weather, null);
  }

  /** `tracked` are the flights the person follows (null or empty: `tf` omitted). */
  static String encode(
      List<Tracked> rows,
      Config c,
      Health h,
      long genMs,
      long observedAtMs,
      String featuredId,
      List<Airports.Marker> airports,
      Weather weather,
      List<TrackedView> tracked) {
    StringBuilder s = new StringBuilder(1024);
    s.append("{\"v\":3,\"gen\":").append(genMs);
    s.append(",\"fa\":").append(Double.isNaN(h.fetchAgeS) ? "null" : num(h.fetchAgeS, 1));
    s.append(",\"st\":").append(h.stale);
    s.append(",\"src\":").append(str(h.sourceId));
    s.append(",\"r\":").append(Math.round(c.radiusM));
    s.append(",\"u\":").append(str(c.units));
    if (c.clockFormat != null) s.append(",\"clock\":").append(str(c.clockFormat));
    if (c.maxRows != 4) s.append(",\"mr\":").append(c.maxRows);
    if (c.textPercent != 100) s.append(",\"ts\":").append(c.textPercent);
    if (c.radarBottom) s.append(",\"rp\":\"b\"");
    if (featuredId != null) s.append(",\"ft\":").append(str(featuredId));
    s.append(",\"ac\":[");
    for (int i = 0; i < rows.size(); i++) {
      if (i > 0) s.append(',');
      aircraft(s, rows.get(i), genMs, observedAtMs, c.cityNames);
    }
    s.append("],\"ap\":[");
    for (int i = 0; i < airports.size(); i++) {
      Airports.Marker m = airports.get(i);
      if (i > 0) s.append(',');
      s.append("{\"c\":").append(str(m.code));
      s.append(",\"x\":").append(Math.round(m.x)).append(",\"y\":").append(Math.round(m.y));
      s.append('}');
    }
    s.append(']');
    if (weather != null) s.append(",\"wx\":").append(wx(weather));
    if (tracked != null && !tracked.isEmpty()) s.append(",\"tf\":").append(tf(tracked, genMs));
    s.append('}');
    return s.toString();
  }

  /**
   * `{c: condition (omitted if unknown), t: degrees C, tu: "C" or "F", w: wind m/s, wu: the unit to
   * show it in, wd: degrees it blows from (the last two omitted when unknown), sh: pieces to show
   * (omitted when the default)}`.
   */
  static String wx(Weather w) {
    StringBuilder s = new StringBuilder(48).append('{');
    if (w.condition != null) s.append("\"c\":").append(str(w.condition)).append(',');
    s.append("\"t\":").append(num(w.tempC, 1));
    s.append(",\"tu\":\"").append(w.fahrenheit ? 'F' : 'C').append('"');
    if (!Double.isNaN(w.windMs)) {
      s.append(",\"w\":").append(num(w.windMs, 1)).append(",\"wu\":").append(str(w.windUnit));
      if (!Double.isNaN(w.windDeg)) s.append(",\"wd\":").append(Math.round(w.windDeg) % 360);
    }
    if (!Weather.ALL.equals(w.show)) s.append(",\"sh\":").append(str(w.show));
    s.append('}');
    return s.toString();
  }

  /**
   * `[{s: a|l|x|w, cs, nn, id, o, d, ta, pg, te, ls, la, ia}]`, at most two, main first. See
   * docs/payload.md. Remaining distance, progress and arrival time are estimates and are omitted
   * whenever the route or the speed is unknown.
   */
  static String tf(List<TrackedView> views, long genMs) {
    StringBuilder s = new StringBuilder("[");
    for (int i = 0; i < views.size(); i++) {
      TrackedView v = views.get(i);
      TrackedFlights.Flight f = v.flight;
      if (i > 0) s.append(',');
      s.append("{\"s\":\"").append(stateLetter(f.state)).append('"');
      s.append(",\"cs\":").append(str(f.entry.callsign));
      opt(s, "nn", f.entry.nickname);
      if (f.hex != null) s.append(",\"id\":").append(str(f.hex));
      if (f.state == TrackedFlights.State.WAITING) {
        s.append('}');
        continue;
      }
      opt(s, "o", v.info.origin);
      opt(s, "d", v.info.destination);
      double ta = Eta.distanceM(f.last, f.destLat, f.destLon);
      if (f.state == TrackedFlights.State.AIRBORNE || f.state == TrackedFlights.State.LOST) {
        optNum(s, "ta", ta, 0);
        double total = Geo.distanceM(v.info.originLat, v.info.originLon, f.destLat, f.destLon);
        if (!Double.isNaN(ta) && total > 1000)
          optNum(s, "pg", Math.max(0, Math.min(1, 1 - ta / total)), 2);
        double eta = f.etaS();
        if (!Double.isNaN(eta)) s.append(",\"te\":").append(genMs + Math.round(eta * 1000));
        if (f.state == TrackedFlights.State.LOST)
          s.append(",\"ls\":").append(Math.max(0, (genMs - f.lastSeenMs) / 1000));
      } else if (f.state == TrackedFlights.State.LANDED) {
        s.append(",\"la\":").append(f.landedAtMs);
      }
      if (v.inRange) s.append(",\"ia\":true");
      s.append('}');
    }
    return s.append(']').toString();
  }

  private static char stateLetter(TrackedFlights.State st) {
    switch (st) {
      case AIRBORNE:
        return 'a';
      case LOST:
        return 'l';
      case LANDED:
        return 'x';
      default:
        return 'w';
    }
  }

  private static void aircraft(
      StringBuilder s, Tracked t, long genMs, long observedAtMs, boolean cityNames) {
    Aircraft a = t.aircraft;
    double ageS = a.positionAgeS + (genMs - observedAtMs) / 1000.0;
    s.append("{\"id\":").append(str(a.hex));
    s.append(",\"x\":").append(Math.round(t.x)).append(",\"y\":").append(Math.round(t.y));
    s.append(",\"a\":").append(num(Math.max(0, ageS), 1));
    opt(s, "cs", a.callsign != null ? a.callsign : t.info.callsign);
    opt(s, "rg", registration(t));
    opt(s, "ty", a.type != null ? a.type : t.info.type);
    opt(s, "al", t.info.airlineIcao);
    opt(s, "an", me.jxl.kiosk.plugins.flights.enrich.Airlines.tidy(t.info.airlineName));
    opt(s, "o", t.info.origin);
    opt(s, "d", t.info.destination);
    if (cityNames) {
      Airports ap = Airports.shared();
      opt(s, "oc", ap.cityRoute(t.info.origin));
      opt(s, "dc", ap.cityRoute(t.info.destination));
    }
    optNum(s, "alt", a.altitudeM, 0);
    optNum(s, "gs", a.groundSpeedMs, 1);
    optNum(s, "trk", a.trackDeg, 0);
    optNum(s, "vr", a.verticalRateMs, 1);
    s.append(",\"tr\":[");
    for (int i = 0; i < t.trail.size(); i++) {
      TrailStore.Point p = t.trail.get(i);
      if (i > 0) s.append(',');
      s.append('[')
          .append(num(Math.max(0, (genMs - p.tMs) / 1000.0), 1))
          .append(',')
          .append(Math.round(p.x))
          .append(',')
          .append(Math.round(p.y))
          .append(']');
    }
    s.append("]}");
  }

  private static void opt(StringBuilder s, String key, String v) {
    if (v != null) s.append(",\"").append(key).append("\":").append(str(v));
  }

  private static void optNum(StringBuilder s, String key, double v, int decimals) {
    if (!Double.isNaN(v) && !Double.isInfinite(v))
      s.append(",\"").append(key).append("\":").append(num(v, decimals));
  }

  /** Whole numbers print without a decimal point; others keep `decimals` places. */
  static String num(double v, int decimals) {
    if (decimals == 0) return Long.toString(Math.round(v));
    String t = String.format(Locale.US, "%." + decimals + "f", v);
    return t.indexOf('.') < 0 ? t : t.replaceAll("0+$", "").replaceAll("\\.$", "");
  }

  /**
   * Feed, then lookup, then (for a US hex) the N-number worked out from the address, so an aircraft
   * with nothing else still has a name. Display only: the general-aviation filter does not see it.
   */
  private static String registration(Tracked t) {
    if (t.aircraft.registration != null) return t.aircraft.registration;
    if (t.info.registration != null) return t.info.registration;
    return NNumber.fromHex(t.aircraft.hex);
  }

  static String str(String v) {
    StringBuilder b = new StringBuilder("\"");
    for (int i = 0; i < v.length(); i++) {
      char ch = v.charAt(i);
      switch (ch) {
        case '"':
          b.append("\\\"");
          break;
        case '\\':
          b.append("\\\\");
          break;
        case '<':
          b.append("\\u003c");
          break;
        default:
          if (ch < 0x20) b.append(String.format("\\u%04x", (int) ch));
          else b.append(ch);
      }
    }
    return b.append('"').toString();
  }
}
