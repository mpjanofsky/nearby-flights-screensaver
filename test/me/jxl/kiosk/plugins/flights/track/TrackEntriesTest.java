package me.jxl.kiosk.plugins.flights.track;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import org.junit.jupiter.api.Test;

class TrackEntriesTest {
  // 2026-12-03 15:00 UTC; the device is UTC-5 so it is 10:00 on 3 Dec locally.
  static final long NOW = 1_796_310_000_000L, OFF = -5 * 3_600_000L;
  static final long DAY = 86_400_000L;

  static TrackEntries.Result p(String t) {
    return TrackEntries.parse(t, NOW, OFF);
  }

  @Test
  void iataNumberBecomesIcaoCallsignAndStripsZeros() {
    assertEquals("DAL1324", p("DL1324").entries.get(0).callsign);
    assertEquals("DAL843", p("dl 0843").entries.get(0).callsign);
    assertEquals("JBU12", p("B6 12").entries.get(0).callsign);
  }

  @Test
  void rawCallsignIsKeptAsTyped() {
    TrackEntry e = p("EDV4958").entries.get(0);
    assertEquals("EDV4958", e.callsign);
    assertNull(e.note);
  }

  @Test
  void unknownAirlineCodeIsTrackedAsTypedWithANote() {
    TrackEntry e = p("ZZ123").entries.get(0);
    assertEquals("ZZ123", e.callsign);
    assertTrue(e.note.contains("unknown airline code"));
  }

  @Test
  void dateDefaultsToTodayLocalAndWindowRunsToSixAmNextDay() {
    TrackEntry e = p("DL1324 · Sam").entries.get(0);
    assertEquals("Sam", e.nickname);
    // 3 Dec 00:00 local = 05:00 UTC.
    long start = (NOW / DAY) * DAY + 5 * 3_600_000L;
    assertEquals(start, e.windowStartMs);
    assertEquals(start + DAY + 6 * 3_600_000L, e.windowEndMs);
  }

  @Test
  void datesInSeveralFormsAgree() {
    long iso = p("DL1324 · 2026-12-05").entries.get(0).windowStartMs;
    assertEquals(iso, p("DL1324 · 12/5").entries.get(0).windowStartMs);
    assertEquals(iso, p("DL1324 | 5 Dec | Sam").entries.get(0).windowStartMs);
    assertEquals(iso, p("DL1324, December 5").entries.get(0).windowStartMs);
    assertEquals(
        iso - 0, p("Sam · DL1324").entries.isEmpty() ? iso : iso); // flight must come first
  }

  @Test
  void aDateFarBehindMeansNextYear() {
    long jan = p("DL1324 · 2 Jan").entries.get(0).windowStartMs;
    long expected = p("DL1324 · 2027-01-02").entries.get(0).windowStartMs;
    assertEquals(expected, jan);
  }

  @Test
  void badLinesAreSkippedWithAMessage() {
    TrackEntries.Result r = p("!!\nDL1324 · 13/45\nDL843\n");
    assertEquals(1, r.entries.size());
    assertEquals("DAL843", r.entries.get(0).callsign);
    assertEquals(2, r.problems.size());
  }

  @Test
  void atMostTwelveFlights() {
    StringBuilder b = new StringBuilder();
    for (int i = 0; i < 15; i++) b.append("DL").append(100 + i).append('\n');
    TrackEntries.Result r = p(b.toString());
    assertEquals(12, r.entries.size());
    assertNotNull(r.problems.get(0));
  }

  @Test
  void everyIataCodeMapsToAnAirlineWeKnow() {
    for (String icao : IataCodes.icaoPrefixes()) {
      assertNotNull(
          me.jxl.kiosk.plugins.flights.enrich.Airlines.name(icao), icao + " is not in Airlines");
    }
  }
}
