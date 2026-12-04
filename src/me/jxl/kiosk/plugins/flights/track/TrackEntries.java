// SPDX-License-Identifier: Apache-2.0
package me.jxl.kiosk.plugins.flights.track;

import java.util.ArrayList;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/**
 * Parses the settings text: one flight per line, "flight number · date · nickname", the date and
 * nickname optional and in any order. Fields are separated by · | or a comma; flights by a new line
 * or a semicolon (the settings field is one line on some devices). The date is the person's local
 * date (default today); the window runs from that date 00:00 to the next day 06:00 local, and the
 * tracker extends it until landing once airborne. A bad line is skipped with a message in {@link
 * Result#problems}; nothing is guessed.
 */
public final class TrackEntries {
  public static final int MAX_ENTRIES = 12;
  private static final long DAY_MS = 86_400_000L, WINDOW_END_AFTER_DAY_MS = 6 * 3_600_000L;
  private static final String[] MONTHS = {
    "jan", "feb", "mar", "apr", "may", "jun", "jul", "aug", "sep", "oct", "nov", "dec"
  };
  private static final Pattern ICAO = Pattern.compile("^([A-Z]{3})0*(\\d{1,4}[A-Z]{0,2})$");
  private static final Pattern IATA =
      Pattern.compile("^([A-Z][A-Z0-9]|[0-9][A-Z])0*(\\d{1,4}[A-Z]?)$");
  private static final Pattern ISO = Pattern.compile("^(\\d{4})-(\\d{1,2})-(\\d{1,2})$");
  private static final Pattern US = Pattern.compile("^(\\d{1,2})/(\\d{1,2})(?:/(\\d{2,4}))?$");
  private static final Pattern DAY_MON = Pattern.compile("^(\\d{1,2})\\s*([A-Za-z]{3,9})$");
  private static final Pattern MON_DAY = Pattern.compile("^([A-Za-z]{3,9})\\s*(\\d{1,2})$");

  public static final class Result {
    public final List<TrackEntry> entries = new ArrayList<>();
    public final List<String> problems = new ArrayList<>();
  }

  private TrackEntries() {}

  /**
   * @param utcOffsetMs the device's UTC offset now (local = UTC + offset), so the code needs no
   *     time-zone data and stays testable.
   */
  public static Result parse(String text, long nowMs, long utcOffsetMs) {
    Result r = new Result();
    if (text == null) return r;
    long localToday = Math.floorDiv(nowMs + utcOffsetMs, DAY_MS); // days since 1970-01-01, local
    int n = 0;
    for (String raw : text.split("\\r?\\n|;")) {
      String line = raw.trim();
      if (line.isEmpty()) continue;
      if (++n > MAX_ENTRIES) {
        r.problems.add("Only the first " + MAX_ENTRIES + " flights are used");
        break;
      }
      String[] parts = line.split("\\s*[·|,]\\s*");
      String flight = parts[0].trim().toUpperCase(java.util.Locale.ROOT).replace(" ", "");
      String note = null;
      String callsign;
      Matcher m;
      if ((m = ICAO.matcher(flight)).matches()) {
        callsign = m.group(1) + m.group(2);
      } else if ((m = IATA.matcher(flight)).matches()) {
        String icao = IataCodes.icao(m.group(1));
        if (icao != null) {
          callsign = icao + m.group(2);
        } else {
          callsign = flight;
          note = "unknown airline code, tracking as callsign";
        }
      } else if (flight.matches("^[A-Z0-9]{3,8}$")) {
        callsign = flight; // a raw callsign or registration-style callsign, tracked as typed
      } else {
        r.problems.add("Not a flight number: " + parts[0].trim());
        continue;
      }
      long day = localToday;
      String nick = null;
      boolean bad = false;
      for (int i = 1; i < parts.length; i++) {
        String p = parts[i].trim();
        if (p.isEmpty()) continue;
        long d = parseDate(p, localToday);
        if (d == Long.MIN_VALUE) {
          if (nick == null) nick = p.length() > 24 ? p.substring(0, 24) : p;
          else bad = true;
        } else if (d == Long.MAX_VALUE) {
          r.problems.add("Not a date: " + p);
          bad = true;
        } else {
          day = d;
        }
      }
      if (bad) continue;
      long start = day * DAY_MS - utcOffsetMs;
      r.entries.add(
          new TrackEntry(
              callsign,
              parts[0].trim(),
              nick,
              start,
              start + DAY_MS + WINDOW_END_AFTER_DAY_MS,
              note));
    }
    return r;
  }

  /**
   * Local day number; MIN_VALUE when the text is not date-shaped (so a nickname); MAX_VALUE when it
   * is but invalid.
   */
  private static long parseDate(String s, long today) {
    int y = -1, mo, d;
    Matcher m;
    if ((m = ISO.matcher(s)).matches()) {
      y = Integer.parseInt(m.group(1));
      mo = Integer.parseInt(m.group(2));
      d = Integer.parseInt(m.group(3));
    } else if ((m = US.matcher(s)).matches()) {
      mo = Integer.parseInt(m.group(1));
      d = Integer.parseInt(m.group(2));
      if (m.group(3) != null) {
        y = Integer.parseInt(m.group(3));
        if (y < 100) y += 2000;
      }
    } else if ((m = DAY_MON.matcher(s)).matches() && month(m.group(2)) > 0) {
      d = Integer.parseInt(m.group(1));
      mo = month(m.group(2));
    } else if ((m = MON_DAY.matcher(s)).matches() && month(m.group(1)) > 0) {
      mo = month(m.group(1));
      d = Integer.parseInt(m.group(2));
    } else {
      return Long.MIN_VALUE;
    }
    if (mo < 1 || mo > 12 || d < 1 || d > 31) return Long.MAX_VALUE;
    if (y < 0) {
      int cy = yearOf(today);
      y = cy;
      // A date more than ~6 months behind is next year's (a December itinerary read in January).
      if (daysFromCivil(y, mo, d) < today - 183) y = cy + 1;
    }
    return daysFromCivil(y, mo, d);
  }

  private static int month(String name) {
    String l = name.toLowerCase(java.util.Locale.ROOT);
    for (int i = 0; i < 12; i++) if (l.startsWith(MONTHS[i])) return i + 1;
    return 0;
  }

  /** Days since 1970-01-01 of a civil date (Howard Hinnant's algorithm). */
  static long daysFromCivil(int y, int m, int d) {
    y -= m <= 2 ? 1 : 0;
    long era = Math.floorDiv(y, 400);
    long yoe = y - era * 400;
    long doy = (153L * (m + (m > 2 ? -3 : 9)) + 2) / 5 + d - 1;
    long doe = yoe * 365 + yoe / 4 - yoe / 100 + doy;
    return era * 146097 + doe - 719468;
  }

  static int yearOf(long days) {
    long z = days + 719468;
    long era = Math.floorDiv(z, 146097);
    long doe = z - era * 146097;
    long yoe = (doe - doe / 1460 + doe / 36524 - doe / 146096) / 365;
    long doy = doe - (365 * yoe + yoe / 4 - yoe / 100);
    long mp = (5 * doy + 2) / 153;
    long m = mp < 10 ? mp + 3 : mp - 9;
    return (int) (yoe + era * 400 + (m <= 2 ? 1 : 0));
  }
}
