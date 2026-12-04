// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights.track;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The "Followed flights" settings list as pure data. A row holds a flight, a date and a name. The
 * date is an ISO day picked from the plugin-filled list ({@link #dayChoices}), or whatever a user
 * of an older Kiosk Satellite typed; empty means today. The tracker still reads the text form
 * ({@link TrackEntries}), so {@link #toText} turns rows into it. {@link #resolve} pins an empty
 * date to today the first time the plugin sees the row, so "today" does not stay today forever.
 */
public final class TrackRows {
  /** Days offered in the Date picker, today first. */
  public static final int CHOICE_DAYS = 14;

  /** A landed flight's row goes this long after landing; a never-seen one when its window ends. */
  public static final long EXPIRE_AFTER_LANDING_MS = 6 * 3_600_000L;

  private static final long DAY_MS = 86_400_000L;

  private TrackRows() {}

  /** What the tracker knows about a row's flight, as far as its status line needs. */
  public static final class Seen {
    public final TrackedFlights.State state;
    public final long landedAtMs;

    public Seen(TrackedFlights.State state, long landedAtMs) {
      this.state = state;
      this.landedAtMs = landedAtMs;
    }
  }

  private static String s(Map<String, Object> row, String key) {
    Object o = row.get(key);
    return o == null ? "" : o.toString().trim();
  }

  /** ISO date of a local day number, which {@link TrackEntries} reads back. */
  static String iso(long day) {
    long z = day + 719468;
    long era = Math.floorDiv(z, 146097);
    long doe = z - era * 146097;
    long yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
    long doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    long mp = (5 * doy + 2) / 153;
    long d = doy - (153 * mp + 2) / 5 + 1;
    long m = mp < 10 ? mp + 3 : mp - 9;
    long y = yoe + era * 400 + (m <= 2 ? 1 : 0);
    return String.format(Locale.ROOT, "%04d-%02d-%02d", y, m, d);
  }

  /** Pins an empty date to today. Returns the rows, copied; the input is never changed. */
  public static List<Map<String, Object>> resolve(
      List<Map<String, Object>> rows, long nowMs, long utcOffsetMs) {
    long today = Math.floorDiv(nowMs + utcOffsetMs, DAY_MS);
    List<Map<String, Object>> out = new ArrayList<>();
    for (Map<String, Object> r : rows) {
      Map<String, Object> c = new HashMap<>(r);
      c.remove("day"); // an earlier build had a Day field; the date is all there is now
      if (s(r, "date").isEmpty()) c.put("date", iso(today));
      out.add(c);
    }
    return out;
  }

  /**
   * The Date picker's choices: {@code [ids, labels]}, {@link #CHOICE_DAYS} days from today. IDs are
   * ISO dates (what {@link TrackEntries} reads), labels "Today", "Tomorrow", "Sat, Dec 6".
   */
  public static String[][] dayChoices(long nowMs, long utcOffsetMs) {
    long today = Math.floorDiv(nowMs + utcOffsetMs, DAY_MS);
    String[] ids = new String[CHOICE_DAYS], labels = new String[CHOICE_DAYS];
    for (int i = 0; i < CHOICE_DAYS; i++) {
      long d = today + i;
      ids[i] = iso(d);
      labels[i] =
          i == 0
              ? "Today"
              : i == 1
                  ? "Tomorrow"
                  : WEEKDAY[(int) Math.floorMod(d + 4, 7L)] + ", " + shortDate(ids[i]);
    }
    return new String[][] {ids, labels};
  }

  private static final String[] WEEKDAY = {"Sun", "Mon", "Tue", "Wed", "Thu", "Fri", "Sat"};

  private static final String[] MON = {
    "Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"
  };

  /** "2026-12-05" as "Dec 5"; anything else (a date typed as "5 Dec") is left as typed. */
  static String shortDate(String d) {
    java.util.regex.Matcher m =
        java.util.regex.Pattern.compile("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$").matcher(d);
    if (!m.matches()) return d;
    int mo = Integer.parseInt(m.group(2));
    if (mo < 1 || mo > 12) return d;
    return MON[mo - 1] + " " + Integer.parseInt(m.group(3));
  }

  /** One row in the text form, or null when it has no flight yet. */
  public static String line(Map<String, Object> row) {
    String flight = s(row, "flight");
    if (flight.isEmpty()) return null;
    String date = s(row, "date"), name = s(row, "name");
    StringBuilder b = new StringBuilder(flight);
    if (!date.isEmpty()) b.append(" · ").append(date);
    if (!name.isEmpty()) b.append(" · ").append(name.replace(";", ",").replace("·", "-"));
    return b.toString();
  }

  /** All rows as the text {@link TrackEntries#parse} takes. */
  public static String toText(List<Map<String, Object>> rows) {
    StringBuilder b = new StringBuilder();
    for (Map<String, Object> r : rows) {
      String l = line(r);
      if (l != null) b.append(b.length() == 0 ? "" : "\n").append(l);
    }
    return b.toString();
  }

  /**
   * One flight's part of the plugin's status line: "Mia DL843: ATL → LGA, waiting for it to fly".
   * {@code route} is "ATL → LGA" from the lookup, null when the lookup found nothing, or {@code
   * checking} when it has not answered or could not (never reported as "not found").
   */
  public static String status(
      Map<String, Object> row, Seen seen, String route, boolean checking, TrackEntry entry) {
    String name = s(row, "name"), flight = s(row, "flight");
    String label = name.isEmpty() ? flight : name + " " + flight;
    String where = route == null ? "" : " " + route;
    if (seen != null) {
      switch (seen.state) {
        case AIRBORNE:
          return label + ": in the air" + where;
        case LOST:
          return label + ": out of coverage" + where;
        case LANDED:
        case REMOVED:
          return label + ": landed";
        case AMBIGUOUS:
          return label + ": several aircraft use this callsign";
        default:
          break;
      }
    }
    if (checking) return label + ": checking…";
    if (route != null) return label + ": " + route + ", waiting for it to fly";
    return label
        + ": no route on file, still followed (regional flights use the partner's callsign,"
        + " EDV5039 not DL3902)";
  }

  /** True when the row should go: landed long enough ago, or never seen and its day is over. */
  public static boolean expired(Seen seen, TrackEntry entry, long nowMs) {
    boolean landed =
        seen != null
            && (seen.state == TrackedFlights.State.LANDED
                || (seen.state == TrackedFlights.State.REMOVED && seen.landedAtMs > 0));
    if (landed) {
      return nowMs - seen.landedAtMs > EXPIRE_AFTER_LANDING_MS;
    }
    boolean neverSeen = seen == null || seen.state == TrackedFlights.State.WAITING;
    return neverSeen && entry != null && nowMs > entry.windowEndMs;
  }
}
